package com.cmfwatch.companion.features

import android.app.Notification
import android.app.NotificationManager
import android.app.Person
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
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import com.cmfwatch.companion.ble.BleDiagnosticsLog
import com.cmfwatch.companion.ble.WatchCommands
import java.time.LocalTime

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
    /** (package + title) → epoch ms of last forwarded non-call notification for burst cooldown. */
    private val lastForwardedAtMs = LinkedHashMap<String, Long>()
    /** key → last call diagnostic signature so repeated call updates don't spam diagnostics. */
    private val callDiagSeen = LinkedHashMap<String, String>()
    private var navGateState = NavGateState()

    private fun recordCallDiagnosticOnce(key: String, signature: String, message: String) {
        if (callDiagSeen[key] == signature) return
        callDiagSeen[key] = signature
        while (callDiagSeen.size > 100) callDiagSeen.remove(callDiagSeen.keys.first())
        BleDiagnosticsLog.recordInfo(message)
    }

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
        val n = sbn.notification ?: return
        val callType = n.extras?.takeIf { it.containsKey("android.callType") }?.getInt("android.callType", -1) ?: -1
        val template = n.extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isCall = isCallNotification(n.category, template, callType)

        if (!prefs.enabled) {
            if (isCall) {
                recordCallDiagnosticOnce(
                    sbn.key,
                    "disabled",
                    "Call skip (${sbn.packageName}): notifications disabled"
                )
            }
            return
        }

        val isNavCandidate = !isCall &&
            prefs.navigationForwarding &&
            NavigationAlertForwarder.isSupportedPackage(sbn.packageName) &&
            (n.flags and Notification.FLAG_GROUP_SUMMARY == 0)

        if (isNavCandidate && handleNavigationNotification(context, sbn, n, prefs)) {
            return
        }

        if (isCall) {
            val audioMode = getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL
            val incoming = isIncomingCall(n, audioMode)
            if (!prefs.calls) {
                recordCallDiagnosticOnce(
                    sbn.key,
                    "calls_off",
                    "Call skip (${sbn.packageName}): incoming calls toggle off"
                )
                WatchFeatureController.getInstance(context).endDndBypassCall(sbn.key)
                return
            }
            if (!incoming) {
                val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0
                val fsi = n.fullScreenIntent != null
                val chrono = n.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
                recordCallDiagnosticOnce(
                    sbn.key,
                    "filtered:$callType:$audioMode:$ongoing:$fsi:$chrono",
                    "Call skip (${sbn.packageName}): cat=${n.category} tpl=${template.substringAfterLast('.')} " +
                        "callType=$callType audio=$audioMode ongoing=$ongoing fsi=$fsi chrono=$chrono"
                )
                WatchFeatureController.getInstance(context).endDndBypassCall(sbn.key)
                return
            }
        } else {
            val isCallPackage = sbn.packageName in CALL_DIAG_PACKAGES
            if (!sbn.isClearable ||
                (n.flags and Notification.FLAG_ONGOING_EVENT != 0) ||
                (n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) ||
                (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) ||
                (n.flags and Notification.FLAG_LOCAL_ONLY != 0) ||
                n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS ||
                n.category == Notification.CATEGORY_SERVICE || n.category == Notification.CATEGORY_SYSTEM ||
                template.contains("MediaStyle")
            ) {
                if (isCallPackage) {
                    recordCallDiagnosticOnce(
                        sbn.key,
                        "non_call:${n.category}:${n.flags}:$template",
                        "Call-pkg skip (${sbn.packageName}): cat=${n.category} tpl=${template.substringAfterLast('.')} " +
                            "clearable=${sbn.isClearable} ongoing=${n.flags and Notification.FLAG_ONGOING_EVENT != 0} " +
                            "fgs=${n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0}"
                    )
                }
                return
            }
        }

        store.markSeen(sbn.packageName)

        val content = extract(n, isCall) ?: return
        val rawCallText = content.second
        val title = if (isCall) {
            val (callPersonName, callPersonUri) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val p = n.extras?.getParcelableCompat<Person>("android.callPerson")
                p?.name?.toString() to p?.uri
            } else {
                null to null
            }
            resolveCallTitle(
                extraTitle = content.first,
                callPersonName = callPersonName,
                callPersonUri = callPersonUri,
                fallbackLabel = appLabel(sbn.packageName)
            )
        } else {
            content.first.ifBlank { appLabel(sbn.packageName) }
        }
        val body = if (isCall) "Incoming call" else content.second
        if (title.isBlank() && body.isBlank()) {
            if (isCall) {
                recordCallDiagnosticOnce(sbn.key, "blank", "Call skip (${sbn.packageName}): empty title/body")
            }
            return
        }

        val nowMs = System.currentTimeMillis()
        val throttleKey = "${sbn.packageName}\u0000$title"
        val isSilent = isSilentOrLowImportance(sbn, n)
        if (!NotificationFilterPolicy.shouldForward(
                prefs = prefs,
                packageName = sbn.packageName,
                title = title,
                body = body,
                isCall = isCall,
                isSilentOrLowImportance = isSilent,
                phoneInUse = phoneInUse(),
                lastForwardedMs = lastForwardedAtMs[throttleKey],
                nowMs = nowMs
            )
        ) {
            return
        }

        val controller = WatchFeatureController.getInstance(context)
        val dndActive = isCall && controller.isWatchDndActive()
        val hash = (title + "\u0000" + body + "\u0000" + rawCallText).hashCode()
        if (sent[sbn.key] == hash) return
        // A call notification is re-posted every second or so while ringing; send it once.
        // During DND, allow an updated post with the resolved caller name/number if the earlier post didn't bypass.
        if (isCall && sent.containsKey(sbn.key) && !dndActive) return

        val timestampSec = sbn.postTime / 1000L
        val icon = WatchCommands.iconFor(sbn.packageName, isCall, defaultSmsPackage(context))

        if (dndActive) {
            val bypassContacts = store.settings.value.dndBypassContacts
            val callerHints = extractCallerHints(n, rawCallText)
            val matched = NotificationFilterPolicy.matchesDndBypassContact(title, rawCallText, callerHints, bypassContacts)
            if (matched) {
                sent[sbn.key] = hash
                while (sent.size > 200) sent.remove(sent.keys.first())
                BleDiagnosticsLog.recordInfo("DND bypass call -> $title")
                controller.forwardDndBypassCall(sbn.key, icon, timestampSec, title, body)
            } else {
                // Record hash so exact duplicate re-posts don't spam diagnostics, while updated caller posts re-evaluate.
                sent[sbn.key] = hash
                while (sent.size > 200) sent.remove(sent.keys.first())
                BleDiagnosticsLog.recordInfo(
                    "DND call skipped (${sbn.packageName}): hints=${callerHints.size} exceptions=${bypassContacts.size}"
                )
            }
            return
        }

        sent[sbn.key] = hash
        while (sent.size > 200) sent.remove(sent.keys.first())
        if (!isCall) {
            lastForwardedAtMs[throttleKey] = nowMs
            while (lastForwardedAtMs.size > 150) lastForwardedAtMs.remove(lastForwardedAtMs.keys.first())
        }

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

        if (isCall) {
            recordCallDiagnosticOnce(
                sbn.key,
                "sent:$callType",
                "Call alert -> ${sbn.packageName} (cat=${n.category} callType=$callType)"
            )
        }
        controller.sendNotification(icon, timestampSec, title, body, replyable = replyAction != null)
    }

    private fun extractCallerHints(n: Notification, rawCallText: String): List<String> {
        val e = n.extras ?: return listOfNotNull(rawCallText.takeIf { it.isNotBlank() }, n.tickerText?.toString())
        val hints = mutableListOf<String>()
        if (rawCallText.isNotBlank()) hints.add(rawCallText)
        e.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.let(hints::add)
        e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.let(hints::add)
        e.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.let(hints::add)
        e.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.let(hints::add)
        e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.let(hints::add)
        n.tickerText?.toString()?.let(hints::add)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            e.getParcelableCompat<Person>("android.callPerson")?.let { person ->
                person.name?.toString()?.let(hints::add)
                person.uri?.let(hints::add)
            }
            e.getParcelableArrayCompat(Notification.EXTRA_PEOPLE_LIST)?.forEach { p ->
                val person = p as? Person ?: return@forEach
                person.name?.toString()?.let(hints::add)
                person.uri?.let(hints::add)
            }
        }
        return hints
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> Bundle.getParcelableCompat(key: String): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) getParcelable(key, T::class.java)
        else getParcelable(key)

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
        callDiagSeen.remove(sbn.key)
        WatchFeatureController.getInstance(applicationContext).endDndBypassCall(sbn.key)
        if (NavigationAlertForwarder.isSupportedPackage(sbn.packageName)) {
            val flags = sbn.notification?.flags ?: 0
            val cat = sbn.notification?.category
            if ((flags and Notification.FLAG_ONGOING_EVENT != 0) || cat == Notification.CATEGORY_NAVIGATION) {
                navGateState = NavGateState()
            }
        }
    }

    private fun handleNavigationNotification(
        context: Context,
        sbn: StatusBarNotification,
        n: Notification,
        prefs: NotificationPrefs
    ): Boolean {
        val e = n.extras
        val template = e?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isProgressTemplate = template.contains("ProgressStyle", ignoreCase = true)
        val isNavCategory = n.category == Notification.CATEGORY_NAVIGATION ||
            n.category == Notification.CATEGORY_TRANSPORT ||
            sbn.isOngoing ||
            (n.flags and Notification.FLAG_ONGOING_EVENT != 0) ||
            !sbn.isClearable ||
            isProgressTemplate
        if (!isNavCategory) return false

        val pageExtras = Notification.WearableExtender(n).pages.firstOrNull()?.extras
        val carExtras = e?.getBundle("android.car.EXTENSIONS")
        val shortCritical = e?.getCharSequence("android.shortCriticalText")?.toString()
        val rawTitle = listOf(
            e?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            e?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString(),
            pageExtras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            carExtras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        ).firstOrNull { !it.isNullOrBlank() }.orEmpty()
        val rawBig = e?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val rawLines = e?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString(" · ") { it.toString() }
        val rawText = listOf(
            rawBig,
            e?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            rawLines,
            shortCritical,
            pageExtras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            pageExtras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            carExtras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            n.tickerText?.toString()
        ).firstOrNull { !it.isNullOrBlank() }.orEmpty()
        val rawSub = listOf(
            e?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            e?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
            e?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString(),
            shortCritical?.takeIf { it != rawText },
            pageExtras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        ).firstOrNull { !it.isNullOrBlank() }.orEmpty()

        val rvLines = if (rawTitle.isBlank() || rawText.isBlank()) {
            extractRemoteViewsTexts(context, sbn.packageName, n)
        } else {
            emptyList()
        }

        val step = NavigationAlertForwarder.parseNotification(
            packageName = sbn.packageName,
            title = rawTitle,
            text = rawText,
            subText = rawSub,
            isNavigationCategory = n.category == Notification.CATEGORY_NAVIGATION || isProgressTemplate,
            remoteViewLines = rvLines
        )
        if (step == null) {
            BleDiagnosticsLog.recordInfo(
                "Nav skip (${sbn.packageName}): empty/ignored; cat=${n.category} tpl=${template.substringAfterLast('.')} rv=${rvLines.size}"
            )
            return false
        }

        val nowMs = System.currentTimeMillis()
        // Active navigation stays active even while the screen is on (car mount / handlebars / live check).
        if (!NotificationFilterPolicy.shouldForward(
                prefs = prefs.copy(burstCooldownSec = 0),
                packageName = sbn.packageName,
                title = step.title,
                body = step.body,
                isCall = false,
                isSilentOrLowImportance = false,
                phoneInUse = false,
                lastForwardedMs = null,
                nowMs = nowMs
            )
        ) {
            BleDiagnosticsLog.recordInfo("Nav skip (${sbn.packageName}): muted app or muted keyword")
            return true
        }

        val decision = NavigationAlertForwarder.evaluateMilestoneGate(step, navGateState, nowMs)
        if (!decision.shouldForward) return true
        navGateState = decision.nextState

        BleDiagnosticsLog.recordInfo("Nav prompt -> ${sbn.packageName} (${step.distanceMeters ?: -1}m)")
        WatchFeatureController.getInstance(context).sendNotification(
            icon = WatchCommands.Icon.GENERIC,
            epochSeconds = sbn.postTime / 1000L,
            title = step.title,
            body = step.body,
            replyable = false
        )
        return true
    }

    @Suppress("DEPRECATION")
    private fun extractRemoteViewsTexts(context: Context, pkg: String, n: Notification): List<String> {
        val views = listOfNotNull(n.bigContentView, n.contentView, n.headsUpContentView)
        if (views.isEmpty()) return emptyList()
        val remoteCtx = runCatching {
            context.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull() ?: return emptyList()
        val collected = LinkedHashSet<String>()
        for (rv in views) {
            runCatching {
                val root = FrameLayout(remoteCtx)
                val inflated = rv.apply(remoteCtx, root)
                collectVisibleTextViews(inflated, collected)
            }
        }
        return collected.toList()
    }

    private fun collectVisibleTextViews(view: View, out: MutableSet<String>) {
        if (view.visibility != View.VISIBLE) return
        if (view is TextView && view !is Button) {
            val txt = view.text?.toString()?.trim().orEmpty()
            if (txt.isNotEmpty()) out.add(txt)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectVisibleTextViews(view.getChildAt(i), out)
            }
        }
    }

    /** (title, body) taken from the richest fields the notification offers. */
    private fun extract(n: Notification, allowEmptyExtras: Boolean = false): Pair<String, String>? {
        val e = n.extras ?: return if (allowEmptyExtras) "" to "" else null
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

    private fun isSilentOrLowImportance(sbn: StatusBarNotification, n: Notification): Boolean {
        val ranking = Ranking()
        val hasRanking = currentRanking?.getRanking(sbn.key, ranking) == true
        if (hasRanking) {
            if (ranking.importance <= NotificationManager.IMPORTANCE_LOW) return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ranking.channel?.importance?.let { it <= NotificationManager.IMPORTANCE_LOW } == true) {
                return true
            }
        }
        @Suppress("DEPRECATION")
        return n.priority < Notification.PRIORITY_DEFAULT
    }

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

        private val CALL_DIAG_PACKAGES = setOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.incallui",
            "com.android.phone",
            "com.android.server.telecom",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.oneplus.dialer",
            "com.coloros.dialer",
            "com.nothing.dialer"
        )

        /** Recognizes call notifications across CallStyle, category, and Android callType extras. */
        internal fun isCallNotification(category: String?, template: String?, callType: Int): Boolean =
            category == Notification.CATEGORY_CALL ||
                template?.contains("CallStyle", ignoreCase = true) == true ||
                callType == CALL_TYPE_INCOMING ||
                callType == CALL_TYPE_ONGOING ||
                callType == CALL_TYPE_SCREENING

        /** Picks caller display name/number from EXTRA_TITLE or CallStyle android.callPerson fallback. */
        internal fun resolveCallTitle(
            extraTitle: String?,
            callPersonName: String?,
            callPersonUri: String?,
            fallbackLabel: String
        ): String {
            val direct = extraTitle?.trim().orEmpty()
            if (direct.isNotEmpty()) return direct
            val personName = callPersonName?.trim().orEmpty()
            if (personName.isNotEmpty()) return personName
            val uriNumber = callPersonUri?.trim()
                ?.removePrefix("tel:")
                ?.replace("%2B", "+", ignoreCase = true)
                ?.trim()
                .orEmpty()
            if (uriNumber.isNotEmpty()) return uriNumber
            return fallbackLabel
        }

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
