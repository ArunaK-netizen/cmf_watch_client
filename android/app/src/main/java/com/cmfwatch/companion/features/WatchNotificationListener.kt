package com.cmfwatch.companion.features

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.cmfwatch.companion.ble.WatchCommands

/**
 * Forwards phone notifications (and incoming calls) to the watch.
 *
 * Filtering keeps the watch quiet and useful: no ongoing/foreground-service notifications, no
 * group summaries, no media players, no duplicates when an app re-posts the same content, and
 * nothing from apps the user muted. Message text never leaves the phone except to the watch.
 */
class WatchNotificationListener : NotificationListenerService() {

    /** key → content hash of what was last sent, so updates that change nothing aren't resent. */
    private val sent = LinkedHashMap<String, Int>()

    override fun onListenerConnected() {
        isListenerConnected = true
        WatchFeatureController.getInstance(applicationContext).start()
        MediaBridge.start(applicationContext)
        MediaBridge.pushCurrent(applicationContext)
    }

    override fun onListenerDisconnected() {
        isListenerConnected = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val context = applicationContext
        if (sbn.packageName == packageName) return
        val store = WatchSettingsStore.getInstance(context)
        if (store.settings.value.dndSchedule.enabled) {
            WatchFeatureController.getInstance(context).syncScheduledDndIfNeeded()
        }
        val prefs = store.notifications.value
        if (!prefs.enabled) return

        val n = sbn.notification ?: return
        val isCall = n.category == Notification.CATEGORY_CALL
        if (isCall) {
            val audioMode = getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL
            if (!prefs.calls || !isIncomingCall(n, audioMode)) return
        } else {
            if (!sbn.isClearable) return
            if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
            if (n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            if (n.flags and Notification.FLAG_LOCAL_ONLY != 0) return
            if (n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS ||
                n.category == Notification.CATEGORY_SERVICE || n.category == Notification.CATEGORY_SYSTEM
            ) return
            if (n.extras?.getString(Notification.EXTRA_TEMPLATE)?.contains("MediaStyle") == true) return
        }

        store.markSeen(sbn.packageName)
        if (sbn.packageName in prefs.mutedPackages) return
        if (!isCall && prefs.skipWhenPhoneInUse && phoneInUse()) return

        val content = extract(n) ?: return
        val title = content.first.ifBlank { appLabel(sbn.packageName) }
        val body = if (isCall) "Incoming call" else content.second
        if (title.isBlank() && body.isBlank()) return

        val hash = (title + "\u0000" + body).hashCode()
        if (sent[sbn.key] == hash) return
        // A call notification is re-posted every second or so while ringing; send it once.
        if (isCall && sent.containsKey(sbn.key)) return
        sent[sbn.key] = hash
        while (sent.size > 200) sent.remove(sent.keys.first())

        val timestampSec = sbn.postTime / 1000L
        val replyAction = findReplyAction(n)
        if (replyAction != null) {
            recordPendingReply(
                PendingReply(
                    key = sbn.key,
                    timestampSec = timestampSec,
                    title = title,
                    action = replyAction.first,
                    remoteInput = replyAction.second
                )
            )
        }

        val icon = WatchCommands.iconFor(sbn.packageName, isCall, defaultSmsPackage(context))
        WatchFeatureController.getInstance(context)
            .sendNotification(icon, timestampSec, title, body, replyable = replyAction != null)
    }

    private fun findReplyAction(n: Notification): Pair<Notification.Action, RemoteInput>? {
        val candidates = buildList {
            n.actions?.let { addAll(it) }
            addAll(Notification.WearableExtender(n).actions)
        }
        for (action in candidates) {
            if (action.actionIntent == null) continue
            val inputs = action.remoteInputs ?: continue
            val textInput = inputs.firstOrNull { !it.isDataOnly } ?: inputs.firstOrNull()
            if (textInput != null) return action to textInput
        }
        return null
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Forget it so the same conversation can notify again after being cleared.
        sent.remove(sbn.key)
    }

    /** (title, body) taken from the richest fields the notification offers. */
    private fun extract(n: Notification): Pair<String, String>? {
        val e = n.extras ?: return null
        val conversation = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

        // MessagingStyle: use the newest message and its sender.
        val messages = e.getParcelableArrayCompat(Notification.EXTRA_MESSAGES)
        if (!messages.isNullOrEmpty()) {
            val latest = messages.last() as? android.os.Bundle
            val text = latest?.getCharSequence("text")?.toString()
            val sender = latest?.getCharSequence("sender")?.toString()
            if (!text.isNullOrBlank()) {
                val t = when {
                    conversation != null && sender != null -> "$sender · $conversation"
                    sender != null -> sender
                    else -> conversation ?: title
                }
                return t to text
            }
        }

        val big = e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val lines = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()?.toString()
        val body = listOf(big, text, lines).firstOrNull { !it.isNullOrBlank() }.orEmpty()
        return (conversation ?: title) to body
    }

    @Suppress("DEPRECATION")
    private fun android.os.Bundle.getParcelableArrayCompat(key: String): Array<out android.os.Parcelable>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) getParcelableArray(key, android.os.Parcelable::class.java)
        else getParcelableArray(key)

    private fun appLabel(pkg: String): String = runCatching {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("")

    /** Screen on and unlocked: the user is looking at the phone already. */
    private fun phoneInUse(): Boolean {
        val power = getSystemService(android.os.PowerManager::class.java)
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        return power?.isInteractive == true && keyguard?.isKeyguardLocked == false
    }

    private fun defaultSmsPackage(context: Context): String? = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()

    private fun isIncomingCall(n: Notification, audioMode: Int): Boolean {
        val extras = n.extras
        val callType = if (extras != null && extras.containsKey("android.callType")) {
            extras.getInt("android.callType", -1)
        } else {
            -1
        }
        val usesChronometer = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        val text = listOfNotNull(
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        ).joinToString(" ")
        val actionTitles = buildList {
            n.actions?.forEach { it.title?.toString()?.let(::add) }
            Notification.WearableExtender(n).actions.forEach { it.title?.toString()?.let(::add) }
        }
        return shouldForwardCallNotification(
            callType = callType,
            usesChronometer = usesChronometer,
            hasFullScreenIntent = n.fullScreenIntent != null,
            isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0,
            audioMode = audioMode,
            text = text,
            actionTitles = actionTitles
        )
    }

    companion object {
        private const val TAG = "WatchNotifListener"
        private const val MAX_PENDING_REPLIES = 40
        private const val CALL_TYPE_INCOMING = 1
        private const val CALL_TYPE_ONGOING = 2
        private const val CALL_TYPE_SCREENING = 3

        /**
         * Distinguishes genuine incoming ringing calls from outgoing dialing or active calls that
         * Android also posts with [Notification.CATEGORY_CALL].
         */
        internal fun shouldForwardCallNotification(
            callType: Int,
            usesChronometer: Boolean,
            hasFullScreenIntent: Boolean,
            isOngoing: Boolean,
            audioMode: Int,
            text: String,
            actionTitles: List<String>
        ): Boolean {
            if (callType == CALL_TYPE_ONGOING) return false
            if (callType == CALL_TYPE_INCOMING || callType == CALL_TYPE_SCREENING) return true

            if (usesChronometer) return false

            val lowerActions = actionTitles.map { it.trim().lowercase() }
            val hasAnswerAction = lowerActions.any { title ->
                title.contains("answer") || title.contains("accept") || title.contains("pick up")
            }
            if (hasAnswerAction) return true

            val hasEndOrMuteAction = lowerActions.any { title ->
                title.contains("hang up") || title.contains("end call") || title.contains("mute") ||
                    title.contains("speaker") || title.contains("hold")
            }
            if (hasEndOrMuteAction) return false

            val lowerText = text.lowercase()
            val looksOutgoingOrActive = listOf(
                "dialing", "dialling", "calling", "outgoing", "ongoing", "in call", "on hold", "reconnecting"
            ).any { it in lowerText }
            if (looksOutgoingOrActive) return false

            if (!hasFullScreenIntent && isOngoing &&
                (audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION)
            ) {
                return false
            }

            if (audioMode == AudioManager.MODE_RINGTONE || hasFullScreenIntent) return true
            if (audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION) {
                return false
            }
            return true
        }

        private data class PendingReply(
            val key: String,
            val timestampSec: Long,
            val title: String,
            val action: Notification.Action,
            val remoteInput: RemoteInput
        )

        private val pendingReplies = ArrayDeque<PendingReply>()

        private fun recordPendingReply(entry: PendingReply) {
            synchronized(pendingReplies) {
                pendingReplies.removeAll { it.key == entry.key }
                pendingReplies.addLast(entry)
                while (pendingReplies.size > MAX_PENDING_REPLIES) {
                    pendingReplies.removeFirst()
                }
            }
        }

        /**
         * Dispatches a quick-reply [message] chosen on the watch back through the originating Android
         * notification's [RemoteInput] reply action.
         */
        fun dispatchQuickReply(context: Context, timestampSec: Long, sender: String, message: String): Boolean {
            val match = synchronized(pendingReplies) {
                pendingReplies.lastOrNull { it.timestampSec == timestampSec }
                    ?: pendingReplies.lastOrNull {
                        sender.isNotBlank() && (
                            it.title.equals(sender, ignoreCase = true) ||
                                it.title.startsWith(sender, ignoreCase = true) ||
                                sender.startsWith(it.title, ignoreCase = true)
                            )
                    }
            } ?: return false

            return runCatching {
                val results = Bundle().apply {
                    putCharSequence(match.remoteInput.resultKey, message)
                }
                val fillIn = Intent()
                RemoteInput.addResultsToIntent(arrayOf(match.remoteInput), fillIn, results)
                match.action.actionIntent.send(context, 0, fillIn)
                true
            }.onFailure { e ->
                Log.w(TAG, "Quick reply dispatch failed: ${e.message}")
            }.getOrDefault(false)
        }

        @Volatile
        var isListenerConnected: Boolean = false
            private set

        fun ensureBound(context: Context) {
            if (isListenerConnected || !isAccessGranted(context)) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { requestRebind(component(context)) }
            }
        }

        fun isAccessGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, WatchNotificationListener::class.java)
    }
}
