package com.cmfwatch.companion.features

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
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
        WatchFeatureController.getInstance(applicationContext).start()
        MediaBridge.start(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val context = applicationContext
        if (sbn.packageName == packageName) return
        val store = WatchSettingsStore.getInstance(context)
        val prefs = store.notifications.value
        if (!prefs.enabled) return

        val n = sbn.notification ?: return
        val isCall = n.category == Notification.CATEGORY_CALL
        if (isCall && !prefs.calls) return
        if (!isCall) {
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

        val icon = WatchCommands.iconFor(sbn.packageName, isCall, defaultSmsPackage(context))
        WatchFeatureController.getInstance(context)
            .sendNotification(icon, sbn.postTime / 1000, title, body)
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

    companion object {
        fun isAccessGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, WatchNotificationListener::class.java)
    }
}
