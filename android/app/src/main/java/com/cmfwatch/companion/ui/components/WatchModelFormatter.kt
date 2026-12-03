package com.cmfwatch.companion.ui.components

/**
 * Formats a paired Bluetooth device name for the compact app header pill so the brand word
 * "CMF" is never duplicated and excessively long names stay readable alongside the status pill.
 */
object WatchModelFormatter {

    private val brandPrefixRegex = Regex(
        """^(?:cmf\s+by\s+nothing|nothing\s+cmf|cmf|nothing)\s+""",
        RegexOption.IGNORE_CASE
    )
    private val trailingIdSuffixRegex = Regex("""\s*(?:\([0-9A-Za-z:-]{2,17}\)|\[[0-9A-Za-z:-]{2,17}\]|_[0-9A-Fa-f]{4,})$""")

    fun formatBadge(deviceName: String?, maxLength: Int = 15): String {
        val raw = deviceName?.trim().orEmpty()
        if (raw.isEmpty()) return "WATCH"

        var model = raw
            .replace(trailingIdSuffixRegex, "")
            .replace(brandPrefixRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (model.equals("CMF", ignoreCase = true) || model.isEmpty()) {
            return "Watch"
        }

        if (model.length <= maxLength) return model

        val compact = model
            .replace(Regex("""\bSmart\s*Watch\b""", RegexOption.IGNORE_CASE), "Watch")
            .replace(Regex("""\bEdition\b""", RegexOption.IGNORE_CASE), "Ed.")
            .replace(Regex("""\bLimited\b""", RegexOption.IGNORE_CASE), "Ltd")
            .replace(Regex("""\bSeries\b""", RegexOption.IGNORE_CASE), "Ser.")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (compact.length <= maxLength) return compact

        // Preserve any trailing model number/tier (e.g. "2", "3 Pro") while trimming middle words.
        val tokens = compact.split(' ')
        if (tokens.size >= 3) {
            val head = tokens.first().take(7)
            val tail = tokens.last()
            val joined = "$head $tail"
            if (joined.length <= maxLength) return joined
        }

        return compact.take((maxLength - 1).coerceAtLeast(1)).trimEnd() + "…"
    }
}
