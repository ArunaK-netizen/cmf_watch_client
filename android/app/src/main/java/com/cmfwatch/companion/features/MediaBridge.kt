package com.cmfwatch.companion.features

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.cmfwatch.companion.ble.WatchCommands
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Mirrors the phone's current media session to the watch's music screen and executes the
 * watch's music buttons. Needs notification access (that is what lets an app see other apps'
 * media sessions); without it, media playback state stays idle though volume/media keys still work.
 */
object MediaBridge {

    data class NowPlayingState(
        val playState: WatchCommands.PlayState = WatchCommands.PlayState.NONE,
        val track: String = "",
        val artist: String = "",
        val packageName: String? = null,
        val volume: Int = 0,
        val maxVolume: Int = 0,
        val hasNotificationAccess: Boolean = false
    ) {
        val isPlaying: Boolean get() = playState == WatchCommands.PlayState.PLAYING
        val hasMedia: Boolean get() = track.isNotBlank() || playState != WatchCommands.PlayState.NONE
    }

    private const val TAG = "MediaBridge"
    private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    private const val MAX_SEND_RETRIES = 2
    private val main: Handler by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Handler(Looper.getMainLooper())
    }

    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var volumeReceiverRegistered = false
    private var controllers: List<MediaController> = emptyList()
    private var active: MediaController? = null
    private var lastSent: ByteArray? = null
    private var pendingPayload: ByteArray? = null
    private var retryCount = 0

    private val _nowPlaying = MutableStateFlow(NowPlayingState())
    val nowPlaying: StateFlow<NowPlayingState> = _nowPlaying.asStateFlow()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        onSessionsChanged(list.orEmpty())
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_VOLUME_CHANGED) return
            updateNowPlayingSnapshot()
            main.removeCallbacks(pushRunnable)
            main.postDelayed(pushRunnable, 150)
        }
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = onControllerChanged()
        override fun onMetadataChanged(metadata: MediaMetadata?) = onControllerChanged()
        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = onControllerChanged()
        override fun onSessionDestroyed() = refreshSync()
    }

    private val pushRunnable = Runnable { pushNow(force = false) }
    private val retryRunnable = Runnable { pushNow(force = true) }

    /** Safe to call repeatedly; (re)attaches when notification access has been granted. */
    fun start(context: Context) = main.post {
        startSync(context.applicationContext)
    }

    private fun startSync(ctx: Context) {
        appContext = ctx
        if (!volumeReceiverRegistered) {
            runCatching {
                val filter = IntentFilter(ACTION_VOLUME_CHANGED)
                // System broadcast: must be exported to receive volume updates on API 33+.
                ContextCompat.registerReceiver(ctx, volumeReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                volumeReceiverRegistered = true
            }
        }
        val granted = WatchNotificationListener.isAccessGranted(ctx)
        if (!granted) {
            controllers.forEach { runCatching { it.unregisterCallback(callback) } }
            controllers = emptyList()
            active = null
            updateNowPlayingSnapshot()
            return
        }
        WatchNotificationListener.ensureBound(ctx)
        val manager = ctx.getSystemService(MediaSessionManager::class.java) ?: run {
            updateNowPlayingSnapshot()
            return
        }
        val component = WatchNotificationListener.component(ctx)
        try {
            if (sessionManager == null) {
                manager.addOnActiveSessionsChangedListener(sessionsListener, component, main)
                sessionManager = manager
            }
            onSessionsChanged(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.i(TAG, "Notification listener not yet bound for media sessions; retrying")
            updateNowPlayingSnapshot()
            main.removeCallbacks(retryStartRunnable)
            main.postDelayed(retryStartRunnable, 600)
        }
    }

    private val retryStartRunnable = Runnable {
        appContext?.let { startSync(it) }
    }

    private fun refreshSync() {
        val ctx = appContext ?: return
        if (!WatchNotificationListener.isAccessGranted(ctx)) {
            updateNowPlayingSnapshot()
            return
        }
        val manager = sessionManager ?: ctx.getSystemService(MediaSessionManager::class.java) ?: return
        sessionManager = manager
        val component = WatchNotificationListener.component(ctx)
        runCatching {
            onSessionsChanged(manager.getActiveSessions(component))
        }.onFailure {
            updateNowPlayingSnapshot()
        }
    }

    private fun onSessionsChanged(list: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = list
        list.forEach { it.registerCallback(callback, main) }
        onControllerChanged()
    }

    private fun onControllerChanged() {
        active = pickActiveController(controllers)
        updateNowPlayingSnapshot()
        main.removeCallbacks(pushRunnable)
        main.postDelayed(pushRunnable, 200)
    }

    private fun pickActiveController(list: List<MediaController>): MediaController? {
        return list.firstOrNull { isPlayingState(it.playbackState?.state) }
            ?: list.firstOrNull {
                val s = it.playbackState?.state
                (s == PlaybackState.STATE_PAUSED || s == PlaybackState.STATE_STOPPED) &&
                    extractTrack(it.metadata).isNotBlank()
            }
            ?: list.firstOrNull {
                val s = it.playbackState?.state
                s == PlaybackState.STATE_PAUSED || s == PlaybackState.STATE_STOPPED
            }
            ?: list.firstOrNull { it.metadata != null }
    }

    private fun isPlayingState(state: Int?): Boolean = when (state) {
        PlaybackState.STATE_PLAYING,
        PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_FAST_FORWARDING,
        PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_SKIPPING_TO_NEXT,
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> true
        else -> false
    }

    private fun toPlayState(state: Int?): WatchCommands.PlayState = when {
        state == null || state == PlaybackState.STATE_NONE || state == PlaybackState.STATE_ERROR ->
            WatchCommands.PlayState.NONE
        isPlayingState(state) -> WatchCommands.PlayState.PLAYING
        else -> WatchCommands.PlayState.PAUSED
    }

    internal fun extractTrack(meta: MediaMetadata?): String {
        if (meta == null) return ""
        return (meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
            ?.trim()
            .orEmpty()
    }

    internal fun extractArtist(meta: MediaMetadata?): String {
        if (meta == null) return ""
        return (meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_AUTHOR)
            ?: meta.getString(MediaMetadata.METADATA_KEY_WRITER)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM))
            ?.trim()
            .orEmpty()
    }

    private fun buildSnapshot(): NowPlayingState {
        val ctx = appContext
        val audio = ctx?.getSystemService(AudioManager::class.java)
        val vol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val maxVol = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
        val c = active
        val meta = c?.metadata
        val track = extractTrack(meta)
        val artist = extractArtist(meta)
        val state = toPlayState(c?.playbackState?.state)
        val granted = ctx != null && WatchNotificationListener.isAccessGranted(ctx)
        return NowPlayingState(
            playState = state,
            track = track,
            artist = artist,
            packageName = c?.packageName,
            volume = vol,
            maxVolume = maxVol,
            hasNotificationAccess = granted
        )
    }

    private fun updateNowPlayingSnapshot(): NowPlayingState {
        val snapshot = buildSnapshot()
        _nowPlaying.value = snapshot
        return snapshot
    }

    /** Refreshes active sessions and pushes the current track (used after the watch reconnects). */
    fun pushCurrent(context: Context) = main.post {
        startSync(context.applicationContext)
        retryCount = 0
        pushNow(force = true)
    }

    /** Refreshes phone UI media state without forcing a BLE push when nothing changed. */
    fun refreshUi(context: Context) = main.post {
        startSync(context.applicationContext)
    }

    private fun pushNow(force: Boolean) {
        val ctx = appContext ?: return
        val snapshot = updateNowPlayingSnapshot()
        if (ctx.getSystemService(AudioManager::class.java) == null) return
        val payload = WatchCommands.musicInfo(
            state = snapshot.playState,
            volume = snapshot.volume,
            maxVolume = snapshot.maxVolume,
            track = snapshot.track,
            artist = snapshot.artist
        )
        if (!force && lastSent?.contentEquals(payload) == true) return
        pendingPayload = payload
        main.removeCallbacks(retryRunnable)
        WatchFeatureController.getInstance(ctx).sendMusicInfo(payload) { ok ->
            main.post {
                if (ok) {
                    if (pendingPayload?.contentEquals(payload) == true) {
                        lastSent = payload
                        retryCount = 0
                    }
                } else {
                    if (lastSent?.contentEquals(payload) == true) {
                        lastSent = null
                    }
                    if (pendingPayload?.contentEquals(payload) == true && retryCount < MAX_SEND_RETRIES) {
                        retryCount++
                        main.removeCallbacks(retryRunnable)
                        main.postDelayed(retryRunnable, 2_000)
                    }
                }
            }
        }
    }

    fun playPause(context: Context) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        refreshSync()
        val playing = isPlayingState((active ?: pickActiveController(controllers))?.playbackState?.state)
        dispatchControl(ctx, if (playing) WatchCommands.MusicButton.PAUSE else WatchCommands.MusicButton.PLAY)
    }

    fun skipNext(context: Context) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        refreshSync()
        dispatchControl(ctx, WatchCommands.MusicButton.NEXT)
    }

    fun skipPrevious(context: Context) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        refreshSync()
        dispatchControl(ctx, WatchCommands.MusicButton.PREVIOUS)
    }

    fun adjustVolume(context: Context, raise: Boolean) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        dispatchControl(ctx, if (raise) WatchCommands.MusicButton.VOLUME_UP else WatchCommands.MusicButton.VOLUME_DOWN)
    }

    fun onWatchButton(context: Context, code: Int) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        refreshSync()
        val normalized = normalizeButtonCode(code)
        Log.i(TAG, "Watch music button 0x%04X -> 0x%04X (controller=%s)".format(code, normalized, active?.packageName))
        dispatchControl(ctx, normalized)
    }

    private fun dispatchControl(ctx: Context, normalizedCode: Int) {
        val audio = ctx.getSystemService(AudioManager::class.java)
        val controller = active ?: pickActiveController(controllers)
        val controls = controller?.transportControls
        when (normalizedCode) {
            WatchCommands.MusicButton.PLAY ->
                controls?.play() ?: audio?.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            WatchCommands.MusicButton.PAUSE ->
                controls?.pause() ?: audio?.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            WatchCommands.MusicButton.NEXT ->
                controls?.skipToNext() ?: audio?.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            WatchCommands.MusicButton.PREVIOUS ->
                controls?.skipToPrevious() ?: audio?.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            WatchCommands.MusicButton.VOLUME_UP ->
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            WatchCommands.MusicButton.VOLUME_DOWN ->
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            else -> Log.w(TAG, "Unknown music button 0x%04X".format(normalizedCode))
        }
        main.removeCallbacks(pushRunnable)
        main.postDelayed(pushRunnable, 250)
    }

    internal fun normalizeButtonCode(code: Int): Int = when (code) {
        0x0100 -> WatchCommands.MusicButton.PAUSE
        0x0200 -> WatchCommands.MusicButton.PREVIOUS
        0x0201 -> WatchCommands.MusicButton.NEXT
        0x0300 -> WatchCommands.MusicButton.VOLUME_DOWN
        0x0301 -> WatchCommands.MusicButton.VOLUME_UP
        else -> code
    }

    private fun AudioManager.dispatchMediaKey(keyCode: Int) {
        dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
}
