package com.cmfwatch.companion.ble

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.cmfwatch.companion.R
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Encodes a user photo + clock layout/position/tint into Watch Pro 2's verified custom photo
 * dial `.bin` container (`6C 8D C4 A5` magic, 466x466 full + 270x270 thumb RGB565-LE LZ4) and
 * builds the 28-byte `0x9063` INIT_2 header.
 */
object PhotoWatchfaceEncoder {

    /** Watchface ID reserved for Watch Pro 2 custom photo dials (`0xFFFFFFFF`). */
    const val PHOTO_WATCHFACE_ID: Int = -1

    const val FULL_WIDTH = 466
    const val THUMB_WIDTH = 270

    private val MAGIC_BYTES = byteArrayOf(0x6C, 0x8D.toByte(), 0xC4.toByte(), 0xA5.toByte())
    private val TAG_FULL = byteArrayOf(0x04, 0x48, 0x47, 0x3A)
    private val TAG_THUMB = byteArrayOf(0x04, 0x38, 0xC4.toByte(), 0x21)

    enum class ClockStyle(val styleId: Int, val labelRes: Int) {
        CLASSIC(0, R.string.photo_style_classic),
        MINIMAL(1, R.string.photo_style_minimal),
        CORNER(2, R.string.photo_style_corner),
        SPLIT(3, R.string.photo_style_split),
        COMPACT(4, R.string.photo_style_compact)
    }

    enum class ClockPlacement(val posX: Int, val posY: Int, val labelRes: Int) {
        TOP(56, 77, R.string.photo_pos_top),
        CENTER(56, 172, R.string.photo_pos_center),
        BOTTOM(56, 272, R.string.photo_pos_bottom)
    }

    data class EncodedPhotoDial(
        val binBytes: ByteArray,
        val previewBitmap: Bitmap
    )

    /** Converts a 32-bit ARGB color to 16-bit big-endian/numeric RGB565 value (`0..0xFFFF`). */
    fun color565(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return ((r and 0xF8) shl 8) or ((g and 0xFC) shl 3) or (b ushr 3)
    }

    /**
     * Converts top-down row-major [argbPixels] (`width * height`) into RGB565 little-endian bytes.
     * When [circleMask] is true, pixels outside the inscribed circle are zeroed to black (`0x0000`).
     */
    fun rgb565LeBytes(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        circleMask: Boolean = true
    ): ByteArray {
        require(argbPixels.size >= width * height) { "pixel buffer too small: ${argbPixels.size} < ${width * height}" }
        val out = ByteArray(width * height * 2)
        val cx = width / 2.0
        val cy = height / 2.0
        val rSq = cx * cx
        var o = 0
        for (y in 0 until height) {
            val dy = y + 0.5 - cy
            val dySq = dy * dy
            val rowOff = y * width
            for (x in 0 until width) {
                val inside = if (!circleMask) {
                    true
                } else {
                    val dx = x + 0.5 - cx
                    dx * dx + dySq <= rSq
                }
                if (inside) {
                    val c = color565(argbPixels[rowOff + x])
                    out[o++] = (c and 0xFF).toByte()
                    out[o++] = ((c ushr 8) and 0xFF).toByte()
                } else {
                    out[o++] = 0
                    out[o++] = 0
                }
            }
        }
        return out
    }

    /**
     * Assembles the Watch Pro 2 photo dial binary from already LZ4-compressed `466x466` and
     * `270x270` RGB565-LE blocks.
     */
    fun buildPhotoDialBinFromCompressed(full466Lz4: ByteArray, thumb270Lz4: ByteArray): ByteArray {
        val lenFullBlock = 8 + full466Lz4.size
        val out = ByteArrayOutputStream(20 + lenFullBlock + 8 + thumb270Lz4.size + 4)
        val intBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        fun writeLeInt(v: Int) {
            intBuf.clear()
            intBuf.putInt(v)
            out.write(intBuf.array())
        }

        out.write(MAGIC_BYTES)
        writeLeInt(18) // 0x12 00 00 00
        out.write(ByteArray(8))
        writeLeInt(lenFullBlock)

        out.write(TAG_FULL)
        writeLeInt(full466Lz4.size)
        out.write(full466Lz4)

        out.write(TAG_THUMB)
        writeLeInt(thumb270Lz4.size)
        out.write(thumb270Lz4)

        out.write(MAGIC_BYTES) // EOF trailer
        return out.toByteArray()
    }

    /**
     * Builds the exact 28-byte `0x9063` INIT_2 payload expected by Watch Pro 2 firmware:
     * `01 | size(u32 BE) | FFFFFFFF | 01 01 01 | styleId(u16 BE) | posX(u16 BE) | posY(u16 BE) | color565(u16 BE) | FF*8`.
     */
    fun buildPhotoInit2(
        binSize: Int,
        styleId: Int,
        posX: Int,
        posY: Int,
        color565: Int
    ): ByteArray {
        val clampedStyle = styleId.coerceIn(0, 4)
        val clampedX = posX.coerceIn(0, FULL_WIDTH)
        val clampedY = posY.coerceIn(0, FULL_WIDTH)
        return ByteBuffer.allocate(28).order(ByteOrder.BIG_ENDIAN).apply {
            put(0x01)
            putInt(binSize)
            putInt(-1) // 0xFFFFFFFF custom photo dial ID
            put(0x01)
            put(0x01)
            put(0x01)
            putShort(clampedStyle.toShort())
            putShort(clampedX.toShort())
            putShort(clampedY.toShort())
            putShort((color565 and 0xFFFF).toShort())
            repeat(8) { put(0xFF.toByte()) }
        }.array()
    }

    /** Center-crops and scales [source] to `466x466` + `270x270`, then compresses into a photo dial `.bin`. */
    fun encodeBitmapForWatchPro2(source: Bitmap): EncodedPhotoDial {
        val fullBmp = renderSquareBitmap(source, FULL_WIDTH)
        val thumbBmp = Bitmap.createScaledBitmap(fullBmp, THUMB_WIDTH, THUMB_WIDTH, true)

        val fullPixels = IntArray(FULL_WIDTH * FULL_WIDTH)
        fullBmp.getPixels(fullPixels, 0, FULL_WIDTH, 0, 0, FULL_WIDTH, FULL_WIDTH)
        val fullRaw = rgb565LeBytes(fullPixels, FULL_WIDTH, FULL_WIDTH, circleMask = true)
        val fullLz4 = WatchfaceFit.lz4Compress(fullRaw)

        val thumbPixels = IntArray(THUMB_WIDTH * THUMB_WIDTH)
        thumbBmp.getPixels(thumbPixels, 0, THUMB_WIDTH, 0, 0, THUMB_WIDTH, THUMB_WIDTH)
        val thumbRaw = rgb565LeBytes(thumbPixels, THUMB_WIDTH, THUMB_WIDTH, circleMask = true)
        val thumbLz4 = WatchfaceFit.lz4Compress(thumbRaw)

        if (thumbBmp !== fullBmp) thumbBmp.recycle()
        return EncodedPhotoDial(
            binBytes = buildPhotoDialBinFromCompressed(fullLz4, thumbLz4),
            previewBitmap = fullBmp
        )
    }

    /** Produces a square bitmap center-cropped from [source] with an opaque black backdrop. */
    fun renderSquareBitmap(source: Bitmap, targetSize: Int): Bitmap {
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        val side = minOf(source.width, source.height).coerceAtLeast(1)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        val srcRect = Rect(left, top, left + side, top + side)
        val dstRect = Rect(0, 0, targetSize, targetSize)
        canvas.drawBitmap(source, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
