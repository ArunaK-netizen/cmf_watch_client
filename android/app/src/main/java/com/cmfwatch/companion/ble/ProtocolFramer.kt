package com.cmfwatch.companion.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil

/**
 * 0xF5 Binary Protocol Framer matching Python Source of Truth (frame.py).
 * Header Layout (11 Bytes):
 * [0xF5] [PayloadLen: u16_be] [Cmd1: u16_be] [ChunkCount: u16_be] [ChunkIndex: u16_be] [Cmd2: u16_be]
 */
data class CmfFrame(
    val cmd1: Int,
    val cmd2: Int,
    val chunkCount: Int,
    val chunkIndex: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as CmfFrame
        if (cmd1 != other.cmd1) return false
        if (cmd2 != other.cmd2) return false
        if (chunkCount != other.chunkCount) return false
        if (chunkIndex != other.chunkIndex) return false
        return payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = cmd1
        result = 31 * result + cmd2
        result = 31 * result + chunkCount
        result = 31 * result + chunkIndex
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

object ProtocolFramer {

    const val PAYLOAD_HEADER: Byte = 0xF5.toByte()

    /** Largest frame the watch accepts, header included. */
    const val MAX_FRAME = 180
    const val PLAIN_PIECE = 160
    const val ENCRYPTED_PIECE = 155

    /**
     * Construct framed BLE write packets (one or more chunks) for command (cmd1, cmd2).
     */
    fun buildFrames(
        cmd1: Int,
        cmd2: Int,
        payload: ByteArray,
        sessionKey: ByteArray? = null,
        mtu: Int = 247,
        chunkPrefix: Byte? = null
    ): List<ByteArray> {
        // ATT payload per write is MTU - 3 (20 bytes at the default MTU of 23). The watch also
        // caps a frame at 180 bytes whatever the MTU, so pieces never exceed that: 160 payload
        // bytes (+CRC) for plaintext and 155 (+CRC, padded to 160) for encrypted frames, as
        // verified on hardware by the FMC project (cmf-watch-utils protocol/ble.md §4.1).
        val maxWrite = minOf(MAX_FRAME, maxOf(20, mtu - 3))
        val headerLen = 11

        val isPlaintext = sessionKey == null

        val maxChunkPayload = if (isPlaintext) {
            minOf(PLAIN_PIECE, maxOf(1, maxWrite - headerLen - 4))
        } else {
            // At least one AES block per chunk; at tiny MTUs Android falls back to a long
            // (prepared) write for the oversize frame.
            val maxEncryptedBlock = maxOf(16, ((maxWrite - headerLen) / 16) * 16)
            minOf(ENCRYPTED_PIECE, maxOf(1, maxEncryptedBlock - 4 - 1))
        }
        val effectivePiece = if (chunkPrefix != null) maxOf(1, maxChunkPayload - 1) else maxChunkPayload

        val numChunks = if (payload.isNotEmpty()) {
            ceil(payload.size.toDouble() / effectivePiece).toInt()
        } else {
            1
        }

        val frames = mutableListOf<ByteArray>()

        if (payload.isEmpty() && chunkPrefix == null) {
            val header = ByteBuffer.allocate(11).order(ByteOrder.BIG_ENDIAN)
            header.put(PAYLOAD_HEADER)
            header.putShort(0.toShort())
            header.putShort(cmd1.toShort())
            header.putShort(1.toShort())
            header.putShort(1.toShort())
            header.putShort(cmd2.toShort())
            frames.add(header.array())
            return frames
        }

        for (i in 0 until numChunks) {
            val start = i * effectivePiece
            val end = minOf(start + effectivePiece, payload.size)
            val slice = if (payload.isEmpty()) ByteArray(0) else payload.copyOfRange(start, end)
            val chunkSlice = if (chunkPrefix != null) byteArrayOf(chunkPrefix) + slice else slice
            val crcBytes = CryptoEngine.calculateCrc32Bytes(chunkSlice)

            val rawBody = chunkSlice + crcBytes

            val chunkBody = if (isPlaintext) {
                rawBody
            } else {
                CryptoEngine.encryptAes128Cbc(rawBody, sessionKey!!)
            }

            val header = ByteBuffer.allocate(11 + chunkBody.size).order(ByteOrder.BIG_ENDIAN)
            header.put(PAYLOAD_HEADER)
            header.putShort(chunkBody.size.toShort())
            header.putShort(cmd1.toShort())
            header.putShort(numChunks.toShort())
            header.putShort((i + 1).toShort()) // 1-based index
            header.putShort(cmd2.toShort())
            header.put(chunkBody)

            frames.add(header.array())
        }

        return frames
    }
}

/**
 * Reassembles notifications into complete protocol messages.
 *
 * - A single frame may arrive split over several notifications when it is larger than the
 *   negotiated MTU; bytes are accumulated until the length in the header is satisfied.
 * - Multi-chunk messages must arrive in order (1..N). An out-of-sequence chunk discards the
 *   partial message, matching the Python reference and Gadgetbridge behaviour.
 * - Not thread-safe by itself; callers serialise access (GATT callbacks run on one binder thread).
 */
class FrameAssembler {
    private class ChunkBuffer(var expected: Int = 1, val data: java.io.ByteArrayOutputStream = java.io.ByteArrayOutputStream())

    private val buffers = mutableMapOf<Pair<Int, Int>, ChunkBuffer>()
    private val pending = java.io.ByteArrayOutputStream()

    fun reset() {
        buffers.clear()
        pending.reset()
    }

    /**
     * Process one notification. Returns ((cmd1, cmd2), payload) once a complete message is
     * available, or null while waiting for more data / when a frame is invalid.
     */
    fun processRawNotification(
        rawBytes: ByteArray,
        sessionKey: ByteArray? = null
    ): Pair<Pair<Int, Int>, ByteArray>? {
        val bytes = if (pending.size() > 0) {
            pending.write(rawBytes)
            pending.toByteArray()
        } else rawBytes

        if (bytes.isEmpty() || bytes[0] != ProtocolFramer.PAYLOAD_HEADER) {
            pending.reset()
            return null
        }
        if (bytes.size < HEADER_LEN) {
            if (pending.size() == 0) pending.write(bytes)
            return null
        }

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.get()
        val payloadLen = buffer.short.toInt() and 0xFFFF
        val cmd1 = buffer.short.toInt() and 0xFFFF
        val chunkCount = buffer.short.toInt() and 0xFFFF
        val chunkIndex = buffer.short.toInt() and 0xFFFF
        val cmd2 = buffer.short.toInt() and 0xFFFF

        val isPlaintext = sessionKey == null || isPlaintextOpcode(cmd1, cmd2)
        val available = bytes.size - HEADER_LEN

        // Plaintext notifications omit the CRC although the length field counts it, so a
        // short plaintext frame is complete; an encrypted one must wait for all its bytes.
        if (!isPlaintext && available < payloadLen) {
            if (pending.size() == 0) pending.write(bytes)
            return null
        }
        pending.reset()

        val bodyLen = if (isPlaintext) minOf(payloadLen, available) else payloadLen
        val raw = bytes.copyOfRange(HEADER_LEN, HEADER_LEN + bodyLen)

        val payload = when {
            payloadLen == 0 -> ByteArray(0)
            isPlaintext -> raw
            else -> decryptAndVerify(raw, sessionKey!!) ?: run {
                buffers.remove(cmd1 to cmd2)
                return null
            }
        }

        val key = cmd1 to cmd2
        if (chunkCount <= 1) return key to payload

        var buf = buffers[key]
        if (chunkIndex == 1 || buf == null) {
            if (chunkIndex != 1) return null // middle of a message we never saw the start of
            buf = ChunkBuffer()
            buffers[key] = buf
        } else if (chunkIndex != buf.expected) {
            buffers.remove(key)
            return null
        }

        buf.data.write(payload)
        buf.expected = chunkIndex + 1
        if (chunkIndex >= chunkCount) {
            buffers.remove(key)
            return key to buf.data.toByteArray()
        }
        return null
    }

    private fun decryptAndVerify(cipherText: ByteArray, key: ByteArray): ByteArray? {
        if (cipherText.isEmpty() || cipherText.size % 16 != 0) return null
        val decrypted = try {
            CryptoEngine.decryptAes128Cbc(cipherText, key)
        } catch (_: Exception) {
            return null
        }
        if (decrypted.size < 4) return null
        val body = decrypted.copyOfRange(0, decrypted.size - 4)
        val crc = decrypted.copyOfRange(decrypted.size - 4, decrypted.size)
        return if (CryptoEngine.verifyCrc32(body, crc)) body else null
    }

    private fun isPlaintextOpcode(cmd1: Int, cmd2: Int): Boolean =
        cmd1 == 0xFFFF && cmd2 == 0x0048

    private companion object {
        const val HEADER_LEN = 11
    }
}
