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

    /**
     * Minimal valid Watch Pro 2 `.bin` payload used as filler when deleting a watch face (`newId = 0`).
     * Passing a valid header and matching trailer avoids sending all-zero garbage if the watch inspects it.
     */
    fun deleteFiller(size: Int = 4096): ByteArray {
        require(size >= 64)
        return ByteArray(size).also { b ->
            b[4] = 1
            val tag = "delete".toByteArray(Charsets.UTF_8)
            tag.copyInto(b, 8)
            tag.copyInto(b, size - 28)
        }
    }

    private fun cString(data: ByteArray, offset: Int): String? {
        if (offset < 0 || offset >= data.size) return null
        var end = offset
        while (end < data.size && data[end].toInt() != 0) end++
        if (end >= data.size) return null
        return String(data, offset, end - offset, Charsets.UTF_8)
    }
}

/**
 * Parser and reconciliation helpers for `0xFFFF / 0xA055` watch-face inventory notifications.
 *
 * Payload layout (little-endian):
 * - `[0]` status, `[1]` active index, `[2]` total dials on the watch (including side-loaded), `[3]` capacity
 * - `[4..]` u32 LE dial IDs (`0xFFFFFFFF` / `0` are group separators / empty)
 */
object WatchfaceInventory {

    data class Parsed(
        val totalCount: Int,
        val capacity: Int,
        val ids: List<Int>
    )

    fun parse(payload: ByteArray): Parsed? {
        if (payload.size < 4) return null
        val totalCount = payload[2].toInt() and 0xFF
        val capacity = payload[3].toInt() and 0xFF
        val buffer = java.nio.ByteBuffer.wrap(payload).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buffer.position(4)
        val ids = mutableListOf<Int>()
        while (buffer.remaining() >= 4) {
            val id = buffer.int
            if (id != -1 && id != 0) ids += id
        }
        return Parsed(totalCount = totalCount, capacity = capacity, ids = ids)
    }

    /**
     * Trims locally tracked side-loaded IDs to match the watch's own `totalCount`.
     *
     * Since `0xA055` omits side-loaded dials from `ids` but still counts them in `totalCount`,
     * `(totalCount - reportedIds.size)` is the exact number of side-loaded dials currently on
     * the watch. Any extra entries in [appendedIds] are stale (removed on watch or lost on reset).
     */
    fun reconcileAppended(
        reportedIds: List<Int>,
        totalCount: Int,
        appendedIds: List<Int>
    ): List<Int> {
        val sideLoadedSlots = (totalCount - reportedIds.size).coerceAtLeast(0)
        val notReported = appendedIds.filter { it !in reportedIds }
        return if (sideLoadedSlots == 0) emptyList() else notReported.takeLast(sideLoadedSlots)
    }
}
