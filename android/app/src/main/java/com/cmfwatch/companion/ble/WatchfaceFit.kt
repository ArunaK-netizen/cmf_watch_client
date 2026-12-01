package com.cmfwatch.companion.ble

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/**
 * Port of fmctools/companion (`FaceBin.kt`, `Fit.kt`, `Face.kt`) and fmctools/fmc (`compat.ts`):
 * parses and rebuilds Watch Pro 2 `.bin` / `.wfdl` watch-face packages, optimizes opaque ARGB
 * (`cf = 5`) bitmaps to RGB565 (`cf = 4`) to cut RAM pressure, and rejects files known to hang or
 * reboot the Watch Pro 2 firmware.
 */
object WatchfaceFit {

    const val MAX_IMAGE_SIDE = 580
    private const val MAX_FACE_BYTES = 32 shl 20
    private const val HDR = 36

    private const val TAG_STRUCT = 0x01
    private const val TAG_ROOT = 0x20
    private const val TAG_MAIN = 0x21
    private const val TAG_AOD = 0x22
    private const val TAG_PREVIEW = 0x28
    private const val TAG_PROC = 0x5C
    private const val TAG_GROUP = 0x68
    private const val TAG_WIDGET = 0x82

    private const val PRO2_LAST_WIDGET = 3
    private const val PRO3_LAST_WIDGET = 7

    private val LEAF = setOf(0x02, 0x40, 0x48, 0x5A, 0x5B, 0x5F)

    class FaceBinError(message: String) : Exception(message)

    class FaceNode(val tag: Int) {
        var subs: List<FaceNode>? = null
        var text: String? = null
        var hex: ByteArray? = null
        var x: Int? = null
        var y: Int? = null
        var meta: ByteArray? = null
        var tail: ByteArray? = null
        var prefix: ByteArray? = null
        var refType: Int? = null
        var images: List<Int>? = null
        var flag: Int? = null
        var pivotX: Int? = null
        var pivotY: Int? = null
    }

    /** [cf]: 1 JPEG, 4 RGB565, 5 RGB565+alpha, 13/14 alpha masks, 24 BGRA8888, 28 ETC2 RGBA8. */
    class FaceResource(val cf: Int, val w: Int, val h: Int, val data: ByteArray)

    class FaceBin(
        val nameRaw: ByteArray,
        val screens: List<FaceNode>,
        val resources: MutableList<FaceResource>
    )

    data class ProcWidget(val type: Int, val hasImages: Boolean)

    sealed interface Result {
        data class Ready(val bin: ByteArray, val convertedOpaqueCount: Int) : Result
        data class Refused(val reason: String) : Result
    }

    /** Validates and optimizes a watch-face `.bin` for the Watch Pro 2 before upload. */
    fun prepareForPro2(bin: ByteArray): Result {
        val fitted = fitForWatchPro2(bin)
        checkPro2Compat(fitted.first)?.let { reason ->
            return Result.Refused(reason)
        }
        return Result.Ready(fitted.first, fitted.second)
    }

    /** Extracts the main-screen preview thumbnail bitmap from a `.bin` watch-face package, if present. */
    fun extractPreviewBitmap(bin: ByteArray): Bitmap? {
        return try {
            val face = parseBin(bin)
            val main = face.screens.firstOrNull { it.tag == TAG_MAIN } ?: face.screens.firstOrNull() ?: return null
            fun findPreviewResIndex(nodes: List<FaceNode>?): Int? {
                nodes ?: return null
                for (n in nodes) {
                    if (n.tag == TAG_PREVIEW) {
                        n.subs?.firstNotNullOfOrNull { it.images?.firstOrNull() }?.let { return it }
                        n.images?.firstOrNull()?.let { return it }
                    }
                    findPreviewResIndex(n.subs)?.let { return it }
                }
                return null
            }
            val resIdx = findPreviewResIndex(main.subs)
                ?: main.subs?.firstNotNullOfOrNull { it.images?.firstOrNull() }
                ?: return null
            val r = face.resources.getOrNull(resIdx) ?: return null
            when (r.cf) {
                1 -> BitmapFactory.decodeByteArray(r.data, 0, r.data.size)
                4, 5, 24 -> {
                    if (r.w <= 0 || r.h <= 0) return null
                    val rgba = decodePixels(r)
                    val argb = IntArray(r.w * r.h) { i ->
                        val o = i * 4
                        (rgba[o + 3] shl 24) or (rgba[o] shl 16) or (rgba[o + 1] shl 8) or rgba[o + 2]
                    }
                    Bitmap.createBitmap(argb, r.w, r.h, Bitmap.Config.ARGB_8888)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts `cf = 5` images whose pixels are 100% opaque (alpha == 255) into `cf = 4` (RGB565)
     * and rebuilds the `.bin` identically to `Fit.fitForWatch`. Returns `(bin, convertedCount)`.
     */
    fun fitForWatchPro2(bin: ByteArray): Pair<ByteArray, Int> {
        val face = try {
            parseBin(bin)
        } catch (_: Exception) {
            return bin to 0
        }
        var converted = 0
        for ((i, r) in face.resources.withIndex()) {
            if (r.cf != 5) continue
            val px = try {
                decodePixels(r)
            } catch (_: Exception) {
                continue
            }
            if ((3 until px.size step 4).all { px[it] == 255 }) {
                face.resources[i] = encodePixels(px, r.w, r.h, 4)
                converted++
            }
        }
        return if (converted > 0) buildBin(face) to converted else bin to 0
    }

    /** Checks Watch Pro 2 structural, image-size, AOD-preview, pixel-format, and widget limits. */
    fun checkPro2Compat(bin: ByteArray): String? {
        if (bin.size > MAX_FACE_BYTES) {
            return "That watch face is larger than 32 MB."
        }
        if (WatchfaceFile.nameOf(bin) == null) {
            return "This file isn't a valid Watch Pro 2 watch face."
        }
        val face = try {
            parseBin(bin)
        } catch (_: Exception) {
            return "This watch face file couldn't be read cleanly."
        }

        // Verify header CRCs against payload so corrupt downloads never reach the watch.
        val treeLen = bin.le16(0x25)
        val treeEnd = 0x27 + treeLen
        if (treeEnd > bin.size - HDR) {
            return "This watch face has a broken layout header."
        }
        val expectedTreeCrc = bin.le32(0x00)
        val actualTreeCrc = rawCRC32(bin.copyOfRange(4, treeEnd))
        if (expectedTreeCrc != actualTreeCrc) {
            return "This watch face failed its layout checksum check."
        }
        val resSize = bin.le32(0x1C).toInt()
        val resStart = treeEnd
        if (resStart + resSize != bin.size - HDR) {
            return "This watch face has a truncated resource block."
        }
        val expectedResCrc = bin.le32(0x20)
        val actualResCrc = rawCRC32(bin.copyOfRange(resStart, resStart + resSize))
        if (expectedResCrc != actualResCrc) {
            return "This watch face failed its resource checksum check."
        }

        val aod = face.screens.firstOrNull { it.tag == TAG_AOD }
        if (aod != null && aod.subs?.any { it.tag == TAG_PREVIEW } != true) {
            return "This face's Always-On screen has no preview thumbnail, which can crash-loop the watch."
        }

        face.resources.firstOrNull { it.w > MAX_IMAGE_SIDE || it.h > MAX_IMAGE_SIDE }?.let { big ->
            return "This face has a ${big.w}x${big.h} image (limit ${MAX_IMAGE_SIDE}px), which can run the watch out of memory."
        }

        if (face.resources.any { it.cf == 14 }) {
            return "This face uses Watch 3 Pro A8 masks (format 14), which aren't supported on Watch Pro 2."
        }
        if (face.resources.any { it.cf == 28 }) {
            return "This face uses Watch 3 Pro ETC2 textures (format 28), which aren't supported on Watch Pro 2."
        }

        val widgets = try {
            procWidgets(bin)
        } catch (_: Exception) {
            return "This watch face has unreadable widget layers."
        }
        widgets.firstOrNull { it.type > PRO3_LAST_WIDGET }?.let { w ->
            return "This face uses an unknown widget type (${w.type}) that can crash the watch."
        }
        widgets.firstOrNull { !(it.type <= PRO2_LAST_WIDGET || (it.type == 4 && !it.hasImages)) }?.let { w ->
            return "This face was built for Watch 3 Pro (widget type ${w.type}) and isn't safe on Watch Pro 2."
        }

        return null
    }

    /** Reads procedural `0x82`/`0x5C` widgets using the firmware's exact offset rules (`compat.ts`). */
    fun procWidgets(d: ByteArray): List<ProcWidget> {
        val found = mutableListOf<ProcWidget>()

        fun widget(at: Int, len: Int) {
            val body = at + 3
            var i = 0
            while (len > 3 && i < len) {
                val p = body + i
                if (p + 3 > body + len) break
                val n = d.le16(p + 1)
                if (d.u8(p) == TAG_PROC && len - i >= n + 3 && n >= 2) {
                    val hasList = body + 0x16 < d.size
                    val list = if (hasList) d.u8(body + 0x15) else 0
                    val count = if (hasList) d.u8(body + 0x16) else 0
                    val shift = list ushr 5
                    val hasImages = d.u8(body) != TAG_STRUCT ||
                        (count != 0 && (list and 0x0F) != 0 && (shift == 0 || shift == 1 || shift == 3))
                    found += ProcWidget(d.le16(p + 3), hasImages)
                    return
                }
                i += 3 + if ((d.u8(p) and 0x20) != 0) 0 else n
            }
        }

        fun walk(from: Int, end: Int, root: Boolean = false) {
            var at = from
            while (at < end) {
                if (at + 3 > end) throw FaceBinError("truncated tree node")
                val len = d.le16(at + 1)
                val next = at + 3 + len
                if (next > end) throw FaceBinError("node past tree end")
                val tag = d.u8(at)
                if (tag == TAG_WIDGET) {
                    widget(at, len)
                } else if (tag == TAG_GROUP || (root && (tag == TAG_MAIN || tag == TAG_AOD))) {
                    walk(at + 3, next)
                }
                at = next
            }
        }

        if (d.size < 2 * HDR + 3 || d.u8(HDR) != TAG_ROOT) throw FaceBinError("no root tag")
        val end = HDR + 3 + d.le16(HDR + 1)
        if (end > d.size - HDR) throw FaceBinError("tree exceeds body")
        walk(HDR + 3, end, root = true)
        return found
    }

    fun parseBin(d: ByteArray): FaceBin {
        if (d.size < 2 * HDR + 3) throw FaceBinError("file too small")
        if (!(d.u8(4) == 1 && d.u8(5) == 0 && d.u8(6) == 0 && (d.u8(7) == 0 || d.u8(7) == 2))) {
            throw FaceBinError("no magic")
        }
        if (!d.copyOfRange(0, HDR).contentEquals(d.copyOfRange(d.size - HDR, d.size))) {
            throw FaceBinError("footer differs")
        }
        val body = d.copyOfRange(HDR, d.size - HDR)
        if (body.u8(0) != TAG_ROOT) throw FaceBinError("root tag")
        val rootLen = body.le16(1)
        if (3 + rootLen > body.size) throw FaceBinError("tree length")
        val tree = parseTlv(body.copyOfRange(3, 3 + rootLen), 0) ?: throw FaceBinError("tree")
        val res = mutableListOf<FaceResource>()
        val at = mutableMapOf<Int, Int>()
        var off = 3 + rootLen
        while (off < body.size) {
            if (off + 8 > body.size) throw FaceBinError("truncated resource")
            val h = body.u32i(off)
            val size = body.u32i(off + 4)
            if (size < 0 || off + 8 + size > body.size) throw FaceBinError("resource exceeds body")
            at[off + HDR] = res.size
            res += FaceResource(
                cf = h and 0x1F,
                w = (h ushr 10) and 0x7FF,
                h = (h ushr 21) and 0x7FF,
                data = body.copyOfRange(off + 8, off + 8 + size)
            )
            off += 8 + size
        }
        return FaceBin(d.copyOfRange(8, 0x18), tree.map { node(it, res, at) }, res)
    }

    fun buildBin(face: FaceBin): ByteArray {
        val res = face.resources
        val offsets = IntArray(res.size)
        fun tree() = buf { face.screens.forEach { add(nodeBytes(it, res, offsets)) } }
        var off = HDR + 3 + tree().size
        for (i in res.indices) {
            offsets[i] = off
            off += res[i].data.size + 8
        }
        val tb = tree()
        if (tb.size > 0xFFFF) throw FaceBinError("TLV tree exceeds 64K")
        val treeSec = buf { u8(TAG_ROOT).le16(tb.size).add(tb) }
        val out = ByteArrayOutputStream()
        for (r in res) {
            val header = ((r.cf and 0x1F) or ((r.w and 0x7FF) shl 10) or ((r.h and 0x7FF) shl 21)).toLong()
            out.write(buf { le32(header).le32(r.data.size.toLong()) })
            out.write(r.data)
        }
        val rb = out.toByteArray()
        val hdr = ByteArray(HDR)
        hdr[4] = 1
        face.nameRaw.copyInto(hdr, 8, 0, minOf(16, face.nameRaw.size))
        fun put(o: Int, v: Long) = buf { le32(v) }.copyInto(hdr, o)
        put(0x18, (treeSec.size + rb.size + HDR).toLong())
        put(0x1C, rb.size.toLong())
        put(0x20, rawCRC32(rb))
        put(0, rawCRC32(hdr.copyOfRange(4, HDR) + treeSec))
        return hdr + treeSec + rb + hdr
    }

    private class Tlv(val tag: Int, val raw: ByteArray, val children: List<Tlv>?)

    private fun parseTlv(d: ByteArray, depth: Int): List<Tlv>? {
        val nodes = mutableListOf<Tlv>()
        var off = 0
        while (off < d.size) {
            if (off + 3 > d.size) return null
            val n = d.le16(off + 1)
            if (off + 3 + n > d.size) return null
            val v = d.copyOfRange(off + 3, off + 3 + n)
            nodes += Tlv(d.u8(off), v, if (n >= 3 && depth < 12) parseTlv(v, depth + 1) else null)
            off += 3 + n
        }
        return nodes
    }

    private fun parseRefTail(
        v: ByteArray,
        off: Int,
        res: List<FaceResource>,
        at: Map<Int, Int>
    ): Pair<Int, List<Int>>? {
        if (off + 3 > v.size) return null
        val typ = v.u8(off)
        val count = v.le16(off + 1)
        var p = off + 3
        if (p + 4 > v.size) return null
        val ref = v.u32i(p)
        p += 4
        val first = at[ref] ?: return null
        if (typ == 0x01) {
            if (count == 0 || p + 4 * (count - 1) != v.size) return null
            val images = mutableListOf(first)
            for (k in 1 until count) images += at[v.u32i(p + 4 * (k - 1))] ?: return null
            return typ to images
        }
        if ((typ != 0x61 && typ != 0x71) || p + 2 * count != v.size || count == 0) return null
        val images = mutableListOf<Int>()
        var cur = ref
        for (k in 0 until count) {
            val i = at[cur] ?: return null
            images += i
            if (k < count - 1) {
                val blk = res[i].data.size + 8
                if (blk != v.le16(p + 2 * k)) return null
                cur += blk
            }
        }
        return typ to images
    }

    private fun node(n: Tlv, res: List<FaceResource>, at: Map<Int, Int>): FaceNode {
        val j = FaceNode(n.tag)
        val v = n.raw
        if (n.tag == 0x86 && v.size == 64) {
            val e = v.indexOf(0)
            if (e >= 0 && (e until 64).all { v[it].toInt() == 0 }) {
                j.text = String(v, 0, e, Charsets.UTF_8)
                return j
            }
        }
        if (n.tag == TAG_STRUCT && v.size >= 18) {
            j.x = v.le16(0).toShort().toInt()
            j.y = v.le16(2).toShort().toInt()
            j.meta = v.copyOfRange(4, 18)
            val rt = if (v.size >= 25) parseRefTail(v, 18, res, at) else null
            if (rt != null) {
                j.refType = rt.first
                j.images = rt.second
            } else if (v.size > 18) {
                j.tail = v.copyOfRange(18, v.size)
            }
            return j
        }
        if (n.tag == 0x08 && v.size >= 12) {
            parseRefTail(v, 5, res, at)?.let { (t, images) ->
                j.prefix = v.copyOfRange(0, 5)
                j.refType = t
                j.images = images
                return j
            }
        }
        if (n.tag == 0x05 && v.size == 5) {
            j.flag = v.u8(0)
            j.pivotX = v.le16(1)
            j.pivotY = v.le16(3)
            return j
        }
        if (n.children != null && n.tag !in LEAF) {
            j.subs = n.children.map { node(it, res, at) }
            return j
        }
        j.hex = v
        return j
    }

    private fun nodeBytes(j: FaceNode, res: List<FaceResource>, offsets: IntArray): ByteArray {
        val text = j.text
        val images = j.images
        val x = j.x
        val y = j.y
        val px = j.pivotX
        val py = j.pivotY
        val subs = j.subs
        val v = when {
            !text.isNullOrEmpty() -> ByteArray(64).also {
                val t = text.toByteArray()
                t.copyInto(it, 0, 0, minOf(t.size, 63))
            }
            images != null -> buf {
                if (x != null && y != null) le16(x).le16(y).bytes(meta(j))
                else add(j.prefix?.takeIf { it.size == 5 } ?: throw FaceBinError("prefix"))
                add(refTail(j.refType ?: 0, images, res, offsets))
            }
            x != null && y != null && j.tag == TAG_STRUCT -> buf {
                le16(x).le16(y).bytes(meta(j)).add(j.tail ?: ByteArray(0))
            }
            px != null && py != null -> buf { u8(j.flag ?: 0).le16(px).le16(py) }
            subs != null -> buf { subs.forEach { add(nodeBytes(it, res, offsets)) } }
            else -> j.hex ?: ByteArray(0)
        }
        return buf { u8(j.tag).le16(v.size).add(v) }
    }

    private fun meta(j: FaceNode) = j.meta?.takeIf { it.size == 14 } ?: throw FaceBinError("meta")

    private fun refTail(type: Int, images: List<Int>, res: List<FaceResource>, offsets: IntArray): ByteArray {
        images.forEachIndexed { k, i ->
            if (i !in res.indices) throw FaceBinError("resource out of range")
            if (k > 0 && i != images[k - 1] + 1) throw FaceBinError("frames not consecutive")
        }
        return buf {
            u8(type).le16(images.size).le32(offsets[images[0]].toLong())
            if (type == 0x01) {
                images.drop(1).forEach { le32(offsets[it].toLong()) }
            } else {
                if (type != 0x61 && type != 0x71) throw FaceBinError("refType")
                images.forEach { le16(res[it].data.size + 8) }
            }
        }
    }

    // ---- LZ4 raw block codec ----

    fun lz4Decompress(src: ByteArray, outSize: Int): ByteArray {
        val dst = ByteArray(outSize)
        var d = 0
        var i = 0
        fun more(n: Int): Int {
            var m = n
            do {
                if (i >= src.size) throw FaceBinError("lz4: truncated")
                val b = src.u8(i++)
                m += b
            } while (b == 255)
            return m
        }
        while (i < src.size) {
            val token = src.u8(i++)
            var lit = token ushr 4
            if (lit == 15) lit = more(lit)
            if (i + lit > src.size || d + lit > outSize) throw FaceBinError("lz4: literals")
            src.copyInto(dst, d, i, i + lit)
            d += lit
            i += lit
            if (i >= src.size) break
            if (i + 2 > src.size) throw FaceBinError("lz4: truncated")
            val off = src.le16(i)
            i += 2
            var mLen = (token and 15) + 4
            if (token and 15 == 15) mLen = more(mLen)
            if (off == 0 || off > d || d + mLen > outSize) throw FaceBinError("lz4: match")
            val pos = d - off
            for (k in 0 until mLen) dst[d++] = dst[pos + k]
        }
        return if (d == outSize) dst else dst.copyOf(d)
    }

    fun lz4Compress(src: ByteArray): ByteArray {
        val dst = ByteArrayOutputStream()
        fun length(n: Int) {
            var l = n - 15
            while (l >= 255) {
                dst.write(255)
                l -= 255
            }
            dst.write(l)
        }
        fun seq(litStart: Int, litEnd: Int, off: Int, mLen: Int) {
            val lit = litEnd - litStart
            val ml = if (off > 0) mLen - 4 else 0
            var tok = if (lit >= 15) 0xF0 else lit shl 4
            if (off > 0) tok = tok or minOf(ml, 15)
            dst.write(tok)
            if (lit >= 15) length(lit)
            dst.write(src, litStart, lit)
            if (off > 0) {
                dst.write(off and 0xFF)
                dst.write(off ushr 8)
                if (ml >= 15) length(ml)
            }
        }
        val n = src.size
        if (n < 13) {
            seq(0, n, 0, 0)
            return dst.toByteArray()
        }
        fun rd(p: Int) = src.u8(p) or (src.u8(p + 1) shl 8) or (src.u8(p + 2) shl 16) or (src.u8(p + 3) shl 24)
        val table = IntArray(1 shl 14) { -1 }
        var litStart = 0
        var i = 0
        val limit = n - 5
        while (i < n - 12) {
            val h = ((rd(i) * -1640531535) ushr 18) and 0x3FFF
            val cand = table[h]
            table[h] = i
            if (cand >= 0 && i - cand <= 65535 && rd(cand) == rd(i)) {
                var mLen = 4
                while (i + mLen < limit && src[cand + mLen] == src[i + mLen]) mLen++
                seq(litStart, i, i - cand, mLen)
                i += mLen
                litStart = i
                continue
            }
            i++
        }
        seq(litStart, n, 0, 0)
        return dst.toByteArray()
    }

    // ---- Pixel codecs (cf 4 / 5 / 24) ----

    fun decodePixels(r: FaceResource): IntArray {
        val b = when (r.cf) {
            4 -> 2
            5 -> 3
            24 -> 4
            else -> throw FaceBinError("cf ${r.cf} not decoded here")
        }
        val n = r.w * r.h
        val raw = lz4Decompress(r.data, n * b)
        if (raw.size != n * b) throw FaceBinError("cf ${r.cf} ${r.w}x${r.h}: short")
        val px = IntArray(n * 4) { 255 }
        fun rgb565(c: Int, o: Int) {
            px[o] = (c ushr 11) * 255 / 31
            px[o + 1] = ((c ushr 5) and 63) * 255 / 63
            px[o + 2] = (c and 31) * 255 / 31
        }
        for (i in 0 until n) {
            val o = i * 4
            when (r.cf) {
                4 -> rgb565(raw.le16(i * 2), o)
                5 -> {
                    rgb565(raw.le16(i * 3), o)
                    px[o + 3] = raw.u8(i * 3 + 2)
                }
                else -> {
                    px[o] = raw.u8(i * 4 + 2)
                    px[o + 1] = raw.u8(i * 4 + 1)
                    px[o + 2] = raw.u8(i * 4)
                    px[o + 3] = raw.u8(i * 4 + 3)
                }
            }
        }
        return px
    }

    fun encodePixels(px: IntArray, w: Int, h: Int, cf: Int): FaceResource {
        if (w > 2047 || h > 2047) throw FaceBinError("image ${w}x$h does not fit 11-bit fields")
        if (cf != 4) throw FaceBinError("cf $cf not encoded here")
        val raw = ByteArray(w * h * 2)
        for (i in 0 until w * h) {
            val c = ((px[i * 4] ushr 3) shl 11) or ((px[i * 4 + 1] ushr 2) shl 5) or (px[i * 4 + 2] ushr 3)
            raw[i * 2] = c.toByte()
            raw[i * 2 + 1] = (c ushr 8).toByte()
        }
        return FaceResource(cf, w, h, lz4Compress(raw))
    }

    private val crcTable = IntArray(256) { n ->
        (0 until 8).fold(n) { c, _ -> if (c and 1 != 0) (0xEDB88320.toInt() xor (c ushr 1)) else c ushr 1 }
    }

    /** `rawCRC32`: IEEE reflected, init 0, no final inversion. */
    fun rawCRC32(d: ByteArray): Long =
        d.fold(0) { c, b -> crcTable[(c xor b.toInt()) and 0xFF] xor (c ushr 8) }.toLong() and 0xFFFFFFFFL

    private class Buf {
        private val s = ByteArrayOutputStream()
        fun u8(v: Int): Buf { s.write(v and 0xFF); return this }
        fun le16(v: Int): Buf { s.write(v and 0xFF); s.write((v ushr 8) and 0xFF); return this }
        fun le32(v: Long): Buf {
            s.write((v and 0xFF).toInt())
            s.write(((v ushr 8) and 0xFF).toInt())
            s.write(((v ushr 16) and 0xFF).toInt())
            s.write(((v ushr 24) and 0xFF).toInt())
            return this
        }
        fun bytes(b: ByteArray): Buf { s.write(b); return this }
        fun add(b: ByteArray): Buf { s.write(b); return this }
        fun build(): ByteArray = s.toByteArray()
    }

    private inline fun buf(block: Buf.() -> Unit): ByteArray = Buf().apply(block).build()

    private fun ByteArray.u8(o: Int): Int = this[o].toInt() and 0xFF
    private fun ByteArray.le16(o: Int): Int = u8(o) or (u8(o + 1) shl 8)
    private fun ByteArray.le32(o: Int): Long =
        u8(o).toLong() or
            (u8(o + 1).toLong() shl 8) or
            (u8(o + 2).toLong() shl 16) or
            (u8(o + 3).toLong() shl 24)
    private fun ByteArray.u32i(o: Int): Int = le32(o).toInt()
}
