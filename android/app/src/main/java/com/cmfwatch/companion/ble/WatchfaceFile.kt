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
     * Checks that a Watch Pro 2 `.bin` has no Watch 3 Pro graphics formats (A8/ETC2) or
     * unsupported procedural widgets (`0x82` type > 3), which boot-loop a Watch Pro 2.
     * Returns null when safe/compatible, or a user-facing reason if unsafe.
     */
    /**
     * Checks that a `.bin` file is structurally sound and compatible with the Watch Pro 2
     * before flashing (matching `fmctools/companion` + `fmctools/fmc` `compat.ts`).
     */
    fun checkPro2Compat(data: ByteArray): String? = WatchfaceFit.checkPro2Compat(data)

    /**
     * Minimal valid Watch Pro 2 `.bin` container used as filler when deleting a watch face (`newId = 0`).
     * Includes a valid header, empty `0x20`/`0x21` scene TLV, raw CRC32, and matching 36-byte footer.
     */
    fun deleteFiller(size: Int = 4096): ByteArray {
        require(size >= 80)
        return ByteArray(size).also { b ->
            b[4] = 1
            "delete".toByteArray(Charsets.UTF_8).copyInto(b, 8)
            putU32Le(b, 0x18, (size - 36).toLong())
            putU32Le(b, 0x1C, 0L)
            putU32Le(b, 0x20, 0L)
            // Empty scene TLV: root 0x20 (len 3) -> main 0x21 (len 0)
            b[36] = 0x20
            b[37] = 0x03
            b[38] = 0x00
            b[39] = 0x21
            b[40] = 0x00
            b[41] = 0x00
            val crcTree = rawCrc32(b, 4, size - 36)
            putU32Le(b, 0x00, crcTree)
            b.copyInto(b, destinationOffset = size - 36, startIndex = 0, endIndex = 36)
        }
    }

    private fun u16le(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32le(data: ByteArray, offset: Int): Long =
        (data[offset].toLong() and 0xFF) or
            ((data[offset + 1].toLong() and 0xFF) shl 8) or
            ((data[offset + 2].toLong() and 0xFF) shl 16) or
            ((data[offset + 3].toLong() and 0xFF) shl 24)

    private fun putU32Le(data: ByteArray, offset: Int, value: Long) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun rawCrc32(data: ByteArray, from: Int, to: Int): Long {
        var crc = 0L
        for (i in from until to) {
            crc = crc xor (data[i].toLong() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1L) != 0L) (crc ushr 1) xor 0xEDB88320L else crc ushr 1
            }
        }
        return crc and 0xFFFFFFFFL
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
        val activeIndex: Int,
        val totalCount: Int,
        val capacity: Int,
        val ids: List<Int>,
        val rawIds: List<Int> = ids
    )

    fun parse(payload: ByteArray): Parsed? {
        if (payload.size < 4) return null
        val activeIndex = payload[1].toInt() and 0xFF
        val totalCount = payload[2].toInt() and 0xFF
        val capacity = payload[3].toInt() and 0xFF
        val buffer = java.nio.ByteBuffer.wrap(payload).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buffer.position(4)
        val rawIds = mutableListOf<Int>()
        val ids = mutableListOf<Int>()
        while (buffer.remaining() >= 4) {
            val id = buffer.int
            rawIds += id
            if (id != -1 && id != 0) ids += id
        }
        return Parsed(
            activeIndex = activeIndex,
            totalCount = totalCount,
            capacity = capacity,
            ids = ids,
            rawIds = rawIds
        )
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
