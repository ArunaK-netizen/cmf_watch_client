package com.cmfwatch.companion.features

/**
 * Pure filtering policy for deciding whether a phone notification should be forwarded to the watch.
 * Keeps rule evaluation independent of [android.service.notification.NotificationListenerService]
 * so every rule can be verified with unit tests.
 */
object NotificationFilterPolicy {

    fun matchesMutedKeyword(title: String, body: String, keywords: Set<String>): Boolean {
        if (keywords.isEmpty()) return false
        val titleLower = title.lowercase()
        val bodyLower = body.lowercase()
        return keywords.any { raw ->
            val needle = raw.trim().lowercase()
            needle.isNotEmpty() && (titleLower.contains(needle) || bodyLower.contains(needle))
        }
    }

    fun isCooldownActive(lastForwardedMs: Long?, nowMs: Long, cooldownSec: Int): Boolean {
        if (cooldownSec <= 0 || lastForwardedMs == null) return false
        val elapsedMs = nowMs - lastForwardedMs
        return elapsedMs in 0L until (cooldownSec * 1_000L)
    }

    fun shouldForward(
        prefs: NotificationPrefs,
        packageName: String,
        title: String,
        body: String,
        isCall: Boolean,
        isSilentOrLowImportance: Boolean,
        phoneInUse: Boolean,
        lastForwardedMs: Long?,
        nowMs: Long
    ): Boolean {
        if (!prefs.enabled) return false

        if (isCall) {
            return prefs.calls
        }

        if (packageName in prefs.mutedPackages) return false
        if (prefs.skipSilent && isSilentOrLowImportance) return false
        if (prefs.skipWhenPhoneInUse && phoneInUse) return false
        if (matchesMutedKeyword(title, body, prefs.mutedKeywords)) return false
        if (isCooldownActive(lastForwardedMs, nowMs, prefs.burstCooldownSec)) return false
        return true
    }

    /** Keeps the Incoming Calls toggle and phone/dialer packages in [NotificationPrefs.mutedPackages] in sync. */
    fun setIncomingCalls(
        prefs: NotificationPrefs,
        callsEnabled: Boolean,
        dialerPackages: Set<String>
    ): NotificationPrefs = prefs.copy(
        calls = callsEnabled,
        enabled = if (callsEnabled) true else prefs.enabled,
        mutedPackages = if (callsEnabled) prefs.mutedPackages - dialerPackages else prefs.mutedPackages + dialerPackages
    )

    /** Keeps the Navigation Alerts toggle and navigation packages in [NotificationPrefs.mutedPackages] in sync. */
    fun setNavigationForwarding(
        prefs: NotificationPrefs,
        navEnabled: Boolean,
        navPackages: Set<String>
    ): NotificationPrefs = prefs.copy(
        navigationForwarding = navEnabled,
        enabled = if (navEnabled) true else prefs.enabled,
        mutedPackages = if (navEnabled) prefs.mutedPackages - navPackages else prefs.mutedPackages + navPackages
    )

    /** Updates one app's mute state and mirrors dialer/navigation toggles back onto [NotificationPrefs]. */
    fun setPackageAllowed(
        prefs: NotificationPrefs,
        packageName: String,
        allowed: Boolean,
        dialerPackages: Set<String>,
        navPackages: Set<String> = emptySet(),
        knownPackages: Set<String> = emptySet()
    ): NotificationPrefs {
        val nextMuted = if (allowed) prefs.mutedPackages - packageName else prefs.mutedPackages + packageName
        val isDialer = packageName in dialerPackages
        val isNav = packageName in navPackages
        if (!isDialer && !isNav) {
            return prefs.copy(mutedPackages = nextMuted)
        }
        val nextCalls = if (isDialer) {
            if (allowed) true
            else ((knownPackages intersect dialerPackages).ifEmpty { setOf(packageName) }).any { it !in nextMuted }
        } else {
            prefs.calls
        }
        val nextNav = if (isNav) {
            if (allowed) true
            else ((knownPackages intersect navPackages).ifEmpty { setOf(packageName) }).any { it !in nextMuted }
        } else {
            prefs.navigationForwarding
        }
        return prefs.copy(
            mutedPackages = nextMuted,
            calls = nextCalls,
            navigationForwarding = nextNav,
            enabled = if (allowed) true else prefs.enabled
        )
    }

    /** Allows or mutes all apps, updating [NotificationPrefs.calls] and [NotificationPrefs.navigationForwarding]. */
    fun setAllPackagesAllowed(
        prefs: NotificationPrefs,
        allowed: Boolean,
        knownPackages: Set<String>,
        dialerPackages: Set<String>,
        navPackages: Set<String> = emptySet()
    ): NotificationPrefs = if (allowed) {
        prefs.copy(mutedPackages = emptySet(), calls = true, navigationForwarding = true)
    } else {
        prefs.copy(mutedPackages = knownPackages + dialerPackages + navPackages, calls = false, navigationForwarding = false)
    }

    private val BIDI_AND_CONTROL_REGEX = Regex("""[\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]""")

    private fun cleanCallerText(raw: String): String =
        BIDI_AND_CONTROL_REGEX.replace(raw, "")
            .replace("%2B", "+", ignoreCase = true)
            .trim()
            .replace(Regex("""\s+"""), " ")

    /**
     * Checks whether an incoming call's displayed title/body/extras match any configured DND
     * exception contact by phone digits (last 7-10 digits) or normalized contact name.
     */
    fun matchesDndBypassContact(
        title: String,
        body: String,
        extraHints: List<String>,
        contacts: List<WatchContact>
    ): Boolean {
        if (contacts.isEmpty()) return false
        val allHints = buildList {
            if (title.isNotBlank()) add(cleanCallerText(title))
            if (body.isNotBlank()) add(cleanCallerText(body))
            extraHints.forEach { h ->
                val cleaned = cleanCallerText(h)
                if (cleaned.isNotEmpty()) add(cleaned)
            }
        }
        val hintDigitRuns = allHints.flatMap { hint ->
            Regex("""\+?[\d\s\-().]{7,}""").findAll(hint)
                .map { it.value.filter(Char::isDigit) }
                .filter { it.length >= 7 }
                .toList()
        }
        val hintSegments = allHints.flatMap { hint ->
            hint.split('·', ',', '|', '-', ':')
                .map { cleanCallerText(it) }
                .filter { it.isNotEmpty() }
        } + allHints

        return contacts.any { c ->
            val contactDigits = c.number.filter(Char::isDigit)
            val digitMatched = if (contactDigits.length >= 7) {
                val tail = contactDigits.takeLast(minOf(10, contactDigits.length))
                hintDigitRuns.any { run ->
                    val runTail = run.takeLast(minOf(10, run.length))
                    run == contactDigits || runTail == tail
                }
            } else {
                false
            }
            val contactName = cleanCallerText(c.name)
            val nameMatched = contactName.length >= 2 && hintSegments.any { seg ->
                seg.equals(contactName, ignoreCase = true)
            }
            digitMatched || nameMatched
        }
    }
}
