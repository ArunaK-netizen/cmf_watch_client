package com.cmfwatch.companion.domain.algorithms

import java.net.URLDecoder

/**
 * Parses the QR code a CMF watch shows on its screen while waiting to pair with a new phone.
 *
 * The exact payload format isn't documented, so parsing is deliberately tolerant: the QR is
 * expected to contain the watch's Bluetooth address, either as `AA:BB:CC:DD:EE:FF` /
 * `AA-BB-...` or as 12 bare hex digits (e.g. in a URL query parameter). URL-encoding is undone
 * first. All-zero / all-FF placeholders are rejected.
 */
object PairingQr {

    private val SEPARATED = Regex("""(?i)(?<![0-9a-f])([0-9a-f]{2}([:\-])(?:[0-9a-f]{2}\2){4}[0-9a-f]{2})(?![0-9a-f])""")
    private val BARE = Regex("""(?i)(?<![0-9a-f])([0-9a-f]{12})(?![0-9a-f])""")
    private val MAC_KEYS = Regex("""(?i)(?:mac|addr|address|bt|ble)[=:]\s*([0-9a-f:\-]{12,17})""")

    fun extractMac(raw: String): String? {
        val text = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).trim()

        val candidates = sequence {
            MAC_KEYS.findAll(text).forEach { yield(it.groupValues[1]) }
            SEPARATED.findAll(text).forEach { yield(it.groupValues[1]) }
            BARE.findAll(text).forEach { yield(it.groupValues[1]) }
        }
        return candidates.mapNotNull(::normalize).firstOrNull()
    }

    /** "aabbccddeeff" / "aa-bb-.." → "AA:BB:CC:DD:EE:FF"; null if not a usable device address. */
    internal fun normalize(candidate: String): String? {
        val hex = candidate.replace(":", "").replace("-", "").uppercase()
        if (hex.length != 12 || hex.any { it !in "0123456789ABCDEF" }) return null
        if (hex == "000000000000" || hex == "FFFFFFFFFFFF") return null
        // No multicast-bit check: BLE random static addresses legitimately have odd first octets.
        return hex.chunked(2).joinToString(":")
    }
}
