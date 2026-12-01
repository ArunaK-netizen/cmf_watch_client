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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.cmfwatch.companion.ble.WatchCommands

/**
 * Mirrors the phone's current media session to the watch's music screen and executes the
 * watch's music buttons. Needs notification access (that is what lets an app see other apps'
 * media sessions); without it, media playback state stays idle though volume/media keys still work.
 */
object MediaBridge {

    private const val TAG = "MediaBridge"
    private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    private val main = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var volumeReceiverRegistered = false
    private var controllers: List<MediaController> = emptyList()
    private var active: MediaController? = null
    private var lastSent: ByteArray? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        onSessionsChanged(list.orEmpty())
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_VOLUME_CHANGED) return
            main.removeCallbacks(pushRunnable)
            main.postDelayed(pushRunnable, 150)
        }
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = onControllerChanged()
        override fun onMetadataChanged(metadata: MediaMetadata?) = onControllerChanged()
        override fun onSessionDestroyed() = refresh()
    }

    private val pushRunnable = Runnable { pushNow(force = false) }

    /** Safe to call repeatedly; (re)attaches when notification access has been granted. */
    fun start(context: Context) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        if (!volumeReceiverRegistered) {
            runCatching {
                val filter = IntentFilter(ACTION_VOLUME_CHANGED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ctx.registerReceiver(volumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    ctx.registerReceiver(volumeReceiver, filter)
                }
                volumeReceiverRegistered = true
            }
        }
        if (!WatchNotificationListener.isAccessGranted(ctx)) return@post
        val manager = ctx.getSystemService(MediaSessionManager::class.java) ?: return@post
        val component = ComponentName(ctx, WatchNotificationListener::class.java)
        try {
            if (sessionManager == null) {
                manager.addOnActiveSessionsChangedListener(sessionsListener, component, main)
                sessionManager = manager
            }
            onSessionsChanged(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.i(TAG, "No notification access yet")
        }
    }

    private fun refresh() {
        val ctx = appContext ?: return
        val manager = sessionManager ?: return
        runCatching { onSessionsChanged(manager.getActiveSessions(ComponentName(ctx, WatchNotificationListener::class.java))) }
    }

    private fun onSessionsChanged(list: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = list
        list.forEach { it.registerCallback(callback, main) }
        onControllerChanged()
    }

    private fun onControllerChanged() {
        active = pickActiveController(controllers)
        main.removeCallbacks(pushRunnable)
        main.postDelayed(pushRunnable, 300)
    }

    private fun pickActiveController(list: List<MediaController>): MediaController? {
        return list.firstOrNull {
            val s = it.playbackState?.state
            s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
        } ?: list.firstOrNull {
            val s = it.playbackState?.state
            s == PlaybackState.STATE_PAUSED || s == PlaybackState.STATE_STOPPED
        } ?: list.firstOrNull { it.metadata != null }
    }

    /** Sends the current track (used after the watch reconnects). */
    fun pushCurrent(context: Context) = main.post {
        appContext = appContext ?: context.applicationContext
        pushNow(force = true)
    }

    private fun pushNow(force: Boolean) {
        val ctx = appContext ?: return
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val c = active
        val state = when (c?.playbackState?.state) {
            null, PlaybackState.STATE_NONE -> WatchCommands.PlayState.NONE
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING -> WatchCommands.PlayState.PLAYING
            else -> WatchCommands.PlayState.PAUSED
        }
        val meta = c?.metadata
        val payload = WatchCommands.musicInfo(
            state = state,
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            track = meta?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        )
        if (!force && lastSent?.contentEquals(payload) == true) return
        lastSent = payload
        WatchFeatureController.getInstance(ctx).sendMusicInfo(payload)
    }

    fun onWatchButton(context: Context, code: Int) = main.post {
        val ctx = context.applicationContext
        appContext = ctx
        val audio = ctx.getSystemService(AudioManager::class.java)
        val controller = active ?: pickActiveController(controllers)
        val controls = controller?.transportControls
        val normalized = normalizeButtonCode(code)
        Log.i(TAG, "Watch music button 0x%04X -> 0x%04X (controller=%s)".format(code, normalized, controller?.packageName))
        when (normalized) {
            WatchCommands.MusicButton.PLAY ->
                controls?.play() ?: audio?.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
            WatchCommands.MusicButton.PAUSE ->
                controls?.pause() ?: audio?.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
            WatchCommands.MusicButton.NEXT ->
                controls?.skipToNext() ?: audio?.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
            WatchCommands.MusicButton.PREVIOUS ->
                controls?.skipToPrevious() ?: audio?.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            WatchCommands.MusicButton.VOLUME_UP ->
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            WatchCommands.MusicButton.VOLUME_DOWN ->
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            else -> Log.w(TAG, "Unknown music button 0x%04X".format(code))
        }
        // Volume changes don't fire a session callback; report the new level.
        main.removeCallbacks(pushRunnable)
        main.postDelayed(pushRunnable, 300)
    }

    private fun normalizeButtonCode(code: Int): Int = when (code) {
        0x0100 -> WatchCommands.MusicButton.PAUSE
        0x0200 -> WatchCommands.MusicButton.PREVIOUS
        0x0201 -> WatchCommands.MusicButton.NEXT
        0x0300 -> WatchCommands.MusicButton.VOLUME_DOWN
        0x0301 -> WatchCommands.MusicButton.VOLUME_UP
        else -> code
    }

    private fun AudioManager.dispatchMediaKey(keyCode: Int) {
        dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode))
        dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode))
    }
}
