package com.cmfwatch.companion.ble

/**
 * Checks on a Watch Pro 2 watch-face `.bin` before it is sent, and the id it is installed under.
 * Layout facts from the FMC project's verified format notes (fmc docs/cmf-protocol.md).
 */
object WatchfaceFile {

    /** The face's name if [data] looks like a Watch Pro 2 face, otherwise null. */
    fun nameOf(data: ByteArray): String? {
        if (data.size < 64) return null
        // 01 00 00 0x magic at offset 4
        val magicOk = data[4].toInt() == 1 && data[5].toInt() == 0 && data[6].toInt() == 0 &&
            (data[7].toInt() == 0 || data[7].toInt() == 2)
        if (!magicOk) return null
        val name = cString(data, 8) ?: return null
        // The same name is repeated in a 28-byte trailer; a mismatch means a truncated file.
        val trailer = cString(data, data.size - 28) ?: return null
        return name.takeIf { it.isNotEmpty() && it == trailer }
    }

    /**
     * Positive id above the factory faces' ids (273…280), stable for a given name, so installing
     * the same face again is recognised. The watch reads ids as signed: negatives are refused.
     */
    fun dialId(seed: String): Int {
        var h = 0x811c9dc5.toInt()
        for (ch in seed) { // UTF-16 code units, like the FMC site, so ids match theirs
            h = h xor ch.code
            h *= 0x01000193
        }
        val unsigned = h.toLong() and 0xFFFFFFFFL
        return (10_000 + unsigned % (0x7FFFFFFFL - 10_000)).toInt()
    }

    private fun cString(data: ByteArray, offset: Int): String? {
        if (offset < 0 || offset >= data.size) return null
        var end = offset
        while (end < data.size && data[end].toInt() != 0) end++
        if (end >= data.size) return null
        return String(data, offset, end - offset, Charsets.UTF_8)
    }
}
