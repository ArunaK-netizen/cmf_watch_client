package com.cmfwatch.companion.features

import java.util.Locale
import kotlin.math.roundToInt

data class ParsedNavStep(
    val packageName: String,
    val title: String,
    val body: String,
    val maneuverKey: String,
    val distanceMeters: Int?
)

data class NavGateState(
    val lastManeuverKey: String? = null,
    val lastMilestoneBucket: Int? = null,
    val lastSentAtMs: Long = 0L
)

data class NavGateDecision(
    val shouldForward: Boolean,
    val nextState: NavGateState
)

/**
 * Parses ongoing notifications from Google Maps, OsmAnd, and Waze into compact turn prompts
 * for the watch's notification channel, and applies milestone hysteresis so countdown ticks
 * (500 m -> 490 m -> 480 m) don't buzz the wrist continuously.
 */
object NavigationAlertForwarder {

    val SUPPORTED_PACKAGES = setOf(
        "com.google.android.apps.maps",
        "net.osmand",
        "net.osmand.plus",
        "net.osmand.dev",
        "com.waze"
    )

    private const val MIN_SAME_MANEUVER_INTERVAL_MS = 12_000L
    private const val MIN_FLICKER_GUARD_MS = 2_000L

    private val DISTANCE_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(kilometers?|kilometres?|km|meters?|metres?|m|miles?|mi|feet|foot|ft|yards?|yd)\b""",
        RegexOption.IGNORE_CASE
    )
    private val IGNORED_NON_NAV_KEYWORDS = listOf(
        "downloading",
        "offline map",
        "updating map",
        "traffic nearby",
        "share your feedback",
        "review this place"
    )
    private val IGNORED_CHROME_LABELS = setOf(
        "exit",
        "exit navigation",
        "mute",
        "unmute",
        "directions",
        "options",
        "recenter",
        "re-center",
        "dismiss",
        "stop",
        "end"
    )

    fun isSupportedPackage(packageName: String): Boolean = packageName in SUPPORTED_PACKAGES

    fun parseNotification(
        packageName: String,
        title: String,
        text: String,
        subText: String = "",
        isNavigationCategory: Boolean = true,
        remoteViewLines: List<String> = emptyList()
    ): ParsedNavStep? {
        if (!isSupportedPackage(packageName)) return null
        val filteredRv = remoteViewLines
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase(Locale.US) !in IGNORED_CHROME_LABELS }
            .distinct()

        var t = title.trim()
        var b = text.trim()
        var s = subText.trim()
        if (t.isEmpty() && b.isEmpty() && filteredRv.isNotEmpty()) {
            val rvDistIdx = filteredRv.indexOfFirst { extractDistance(it) != null }
            if (rvDistIdx >= 0) {
                t = filteredRv[rvDistIdx]
                val remaining = filteredRv.filterIndexed { idx, _ -> idx != rvDistIdx }
                b = remaining.getOrNull(0).orEmpty()
                s = remaining.drop(1).joinToString(" · ")
            } else {
                t = filteredRv.first()
                b = filteredRv.drop(1).take(2).joinToString(" · ")
                s = filteredRv.drop(3).joinToString(" · ")
            }
        } else if (filteredRv.isNotEmpty()) {
            // Maps on Android 15+ sometimes leaves EXTRA_TITLE generic ("Navigation") while placing
            // the actual distance + turn street inside RemoteViews.
            val hasStandardDist = extractDistance(t) != null || extractDistance(b) != null || extractDistance(s) != null
            if (!hasStandardDist) {
                val rvDist = filteredRv.firstOrNull { extractDistance(it) != null }
                val extraRv = filteredRv.filter { line ->
                    !line.equals(t, ignoreCase = true) && !line.equals(b, ignoreCase = true)
                }
                if (rvDist != null && t.isEmpty()) t = rvDist
                if (extraRv.isNotEmpty()) {
                    b = listOf(b, extraRv.joinToString(" · "))
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" · ")
                }
            }
        }
        if (t.isEmpty() && b.isEmpty()) return null

        val combinedLower = "$t $b $s".lowercase(Locale.US)
        if (IGNORED_NON_NAV_KEYWORDS.any { it in combinedLower }) return null

        val distInfo = extractDistance(t) ?: extractDistance(b) ?: extractDistance(s)
        if (!isNavigationCategory && distInfo == null && b.isEmpty()) return null

        val cleanTitleDist = distInfo?.displayLabel
        val watchTitle = if (cleanTitleDist != null) "Nav · $cleanTitleDist" else appTag(packageName)

        // Strip standalone leading distance from title if text already carries road/maneuver details
        val titleWithoutDist = cleanTitleDist?.let { stripDistanceToken(t) } ?: t
        val rawParts = buildList {
            if (titleWithoutDist.isNotBlank()) add(titleWithoutDist)
            if (b.isNotBlank() && !b.equals(titleWithoutDist, ignoreCase = true)) add(b)
            if (s.isNotBlank() && !s.equals(b, ignoreCase = true) && !s.equals(titleWithoutDist, ignoreCase = true)) {
                add(s)
            }
        }
        val watchBody = rawParts.joinToString(" · ").ifBlank { t.ifBlank { b } }
        if (watchBody.isBlank()) return null

        val maneuverKey = normalizeManeuverKey(titleWithoutDist, b)
        return ParsedNavStep(
            packageName = packageName,
            title = watchTitle,
            body = watchBody,
            maneuverKey = maneuverKey,
            distanceMeters = distInfo?.meters
        )
    }

    fun evaluateMilestoneGate(
        step: ParsedNavStep,
        prevState: NavGateState,
        nowMs: Long
    ): NavGateDecision {
        val bucket = distanceBucket(step.distanceMeters)
        val elapsed = nowMs - prevState.lastSentAtMs

        if (prevState.lastManeuverKey == null || step.maneuverKey != prevState.lastManeuverKey) {
            if (prevState.lastManeuverKey != null && elapsed in 0L until MIN_FLICKER_GUARD_MS) {
                return NavGateDecision(shouldForward = false, nextState = prevState)
            }
            return NavGateDecision(
                shouldForward = true,
                nextState = NavGateState(
                    lastManeuverKey = step.maneuverKey,
                    lastMilestoneBucket = bucket,
                    lastSentAtMs = nowMs
                )
            )
        }

        // Same maneuver: only alert when crossing into a tighter proximity threshold and outside cooldown
        val crossedCloserMilestone = bucket != null &&
            (prevState.lastMilestoneBucket == null || bucket < prevState.lastMilestoneBucket)
        if (crossedCloserMilestone && (elapsed < 0L || elapsed >= MIN_SAME_MANEUVER_INTERVAL_MS)) {
            return NavGateDecision(
                shouldForward = true,
                nextState = NavGateState(
                    lastManeuverKey = step.maneuverKey,
                    lastMilestoneBucket = bucket,
                    lastSentAtMs = nowMs
                )
            )
        }

        return NavGateDecision(shouldForward = false, nextState = prevState)
    }

    private fun appTag(packageName: String): String = when {
        packageName.startsWith("net.osmand") -> "OsmAnd"
        packageName == "com.waze" -> "Waze"
        else -> "Maps Nav"
    }

    private data class DistanceParse(val meters: Int, val displayLabel: String)

    private fun extractDistance(input: String): DistanceParse? {
        if (input.isBlank()) return null
        val match = DISTANCE_REGEX.find(input) ?: return null
        val rawNum = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unitRaw = match.groupValues[2].lowercase(Locale.US)
        val meters = when {
            unitRaw.startsWith("km") || unitRaw.startsWith("kilom") -> (rawNum * 1000.0).roundToInt()
            unitRaw == "mi" || unitRaw.startsWith("mile") -> (rawNum * 1609.34).roundToInt()
            unitRaw == "ft" || unitRaw.startsWith("foot") || unitRaw == "feet" -> (rawNum * 0.3048).roundToInt()
            unitRaw == "yd" || unitRaw.startsWith("yard") -> (rawNum * 0.9144).roundToInt()
            else -> rawNum.roundToInt()
        }
        val compactUnit = when {
            unitRaw.startsWith("km") || unitRaw.startsWith("kilom") -> "km"
            unitRaw == "mi" || unitRaw.startsWith("mile") -> "mi"
            unitRaw == "ft" || unitRaw.startsWith("foot") || unitRaw == "feet" -> "ft"
            unitRaw == "yd" || unitRaw.startsWith("yard") -> "yd"
            else -> "m"
        }
        return DistanceParse(meters = meters.coerceAtLeast(0), displayLabel = "${match.groupValues[1]} $compactUnit")
    }

    private fun stripDistanceToken(text: String): String =
        DISTANCE_REGEX.replace(text, "")
            .replace(Regex("""^[\s·\-–|]+|[\s·\-–|]+$"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

    private fun normalizeManeuverKey(titleWithoutDist: String, body: String): String {
        val cleaned = "$titleWithoutDist $body"
            .lowercase(Locale.US)
            .let { DISTANCE_REGEX.replace(it, " ") }
            .replace(Regex("""[^a-z\p{L}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.ifEmpty { "nav" }
    }

    /** Lower bucket = closer to the turn: 0 (<=80m), 1 (<=250m), 2 (<=600m), 3 (>600m). */
    internal fun distanceBucket(meters: Int?): Int? = when {
        meters == null -> null
        meters <= 80 -> 0
        meters <= 250 -> 1
        meters <= 600 -> 2
        else -> 3
    }
}
