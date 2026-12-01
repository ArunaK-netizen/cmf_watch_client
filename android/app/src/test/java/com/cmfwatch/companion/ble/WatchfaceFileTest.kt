package com.cmfwatch.companion.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchfaceFileTest {

    private val key = ByteArray(16) { (it * 7).toByte() }

    @Test
    fun framesRespectWatchFrameLimitAtAnyMtu() {
        val payload = ByteArray(3072) { it.toByte() } // one watch-face chunk request
        for (mtu in listOf(185, 247, 517)) {
            val plain = ProtocolFramer.buildFrames(0xFFFF, 0x9064, payload, null, mtu)
            plain.forEach { assertTrue("plaintext frame ${it.size} at MTU $mtu", it.size <= ProtocolFramer.MAX_FRAME) }
            // 160 payload bytes + 4 CRC + 11 header per full piece
            assertEquals(11 + 160 + 4, plain.first().size)
            assertEquals((3072 + 159) / 160, plain.size)

            ProtocolFramer.buildFrames(0x0063, 0x0001, ByteArray(400), key, mtu).forEach {
                assertTrue("encrypted frame ${it.size} at MTU $mtu", it.size <= ProtocolFramer.MAX_FRAME)
            }
        }
    }

    @Test
    fun dialIdMatchesFmc() {
        // Values computed with FMC's own dialId() (fnv1a over UTF-16 code units).
        assertEquals(1005353014, WatchfaceFile.dialId("Mech HUD Amber"))
        assertEquals(1206374485, WatchfaceFile.dialId("ATOM MAX 2 V1 UPADTED"))
        assertEquals(1825030405, WatchfaceFile.dialId("é✓"))
        assertTrue(WatchfaceFile.dialId("") >= 10_000)
    }

    private fun face(name: String, trailerName: String = name, magic7: Int = 0): ByteArray {
        val body = ByteArray(200)
        body[4] = 1; body[7] = magic7.toByte()
        name.toByteArray().copyInto(body, 8)
        val trailer = ByteArray(28)
        trailerName.toByteArray().copyInto(trailer, 0)
        return body + trailer
    }

    @Test
    fun validatesFaceFiles() {
        assertEquals("Neon", WatchfaceFile.nameOf(face("Neon")))
        assertEquals("Neon", WatchfaceFile.nameOf(face("Neon", magic7 = 2)))
        assertNull(WatchfaceFile.nameOf(face("Neon", trailerName = "Other"))) // truncated/corrupt
        assertNull(WatchfaceFile.nameOf(face("Neon", magic7 = 5)))
        assertNull(WatchfaceFile.nameOf(ByteArray(10)))
        assertNull(WatchfaceFile.nameOf("PK\u0003\u0004 a zip, not a face".toByteArray() + ByteArray(100)))
    }

    @Test
    fun deleteFillerIsValidFaceContainer() {
        val filler = WatchfaceFile.deleteFiller()
        assertEquals(4096, filler.size)
        assertEquals("delete", WatchfaceFile.nameOf(filler))
        assertEquals(0x20, filler[36].toInt() and 0xFF)
        assertTrue(filler.copyOfRange(0, 36).contentEquals(filler.copyOfRange(filler.size - 36, filler.size)))
    }

    @Test
    fun checksPro2CompatibilityAndOptimizesOpaqueCf5() {
        fun buildValidFace(
            cf: Int = 4,
            w: Int = 10,
            h: Int = 10,
            widgetType: Int? = null,
            includeAodWithoutPreview: Boolean = false
        ): ByteArray {
            val rawPixels = when (cf) {
                5 -> ByteArray(w * h * 3) { idx -> if (idx % 3 == 2) 0xFF.toByte() else 0x11 }
                else -> ByteArray(w * h * 2) { 0x11 }
            }
            val lz4 = WatchfaceFit.lz4Compress(rawPixels)
            val mainChildren = mutableListOf<WatchfaceFit.FaceNode>()
            if (widgetType != null) {
                // 0x82 widget -> 0x5C proc subnode (exact compat.ts layout)
                mainChildren += WatchfaceFit.FaceNode(0x82).apply {
                    subs = listOf(
                        WatchfaceFit.FaceNode(0x5C).apply {
                            hex = byteArrayOf((widgetType and 0xFF).toByte(), ((widgetType ushr 8) and 0xFF).toByte())
                        }
                    )
                }
            }
            val screens = mutableListOf(
                WatchfaceFit.FaceNode(0x21).apply { subs = mainChildren }
            )
            if (includeAodWithoutPreview) {
                screens += WatchfaceFit.FaceNode(0x22).apply { subs = emptyList() }
            }
            val nameRaw = ByteArray(16).also { "TestFace".toByteArray().copyInto(it) }
            val res = mutableListOf(WatchfaceFit.FaceResource(cf, w, h, lz4))
            return WatchfaceFit.buildBin(WatchfaceFit.FaceBin(nameRaw, screens, res))
        }

        // Opaque cf=5 converts to cf=4 cleanly and passes Pro 2 checks.
        val opaqueCf5 = buildValidFace(cf = 5, w = 8, h = 8, widgetType = 2)
        val prep = WatchfaceFit.prepareForPro2(opaqueCf5)
        assertTrue(prep is WatchfaceFit.Result.Ready)
        val ready = prep as WatchfaceFit.Result.Ready
        assertEquals(1, ready.convertedOpaqueCount)
        assertEquals(4, WatchfaceFit.parseBin(ready.bin).resources.first().cf)
        assertNull(WatchfaceFile.checkPro2Compat(ready.bin))

        // Reject Watch 3 Pro widgets, AOD missing preview, oversized images, and Watch 3 Pro pixel formats.
        assertTrue(WatchfaceFile.checkPro2Compat(buildValidFace(widgetType = 6))!!.contains("type 6"))
        assertTrue(WatchfaceFile.checkPro2Compat(buildValidFace(includeAodWithoutPreview = true))!!.contains("preview"))
        assertTrue(WatchfaceFile.checkPro2Compat(buildValidFace(w = 600, h = 600))!!.contains("580px"))
        assertTrue(WatchfaceFile.checkPro2Compat(buildValidFace(cf = 28))!!.contains("format 28"))
        assertTrue(WatchfaceFile.checkPro2Compat(buildValidFace(cf = 14))!!.contains("format 14"))
    }

    @Test
    fun parsesAndReconcilesA055Inventory() {
        // Real payload observed on Watch Pro 2: header 01 03 06 07 + 6 stock IDs.
        val payload = java.nio.ByteBuffer.allocate(28).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put(0x01).put(0x03).put(0x06).put(0x07)
            .putInt(292).putInt(328).putInt(330).putInt(284).putInt(277).putInt(280)
            .array()
        val parsed = WatchfaceInventory.parse(payload)!!
        assertEquals(3, parsed.activeIndex)
        assertEquals(6, parsed.totalCount)
        assertEquals(7, parsed.capacity)
        assertEquals(listOf(292, 328, 330, 284, 277, 280), parsed.ids)

        // When the watch reverted to 6 stock faces, stale locally tracked FMC IDs must be pruned.
        assertEquals(
            emptyList<Int>(),
            WatchfaceInventory.reconcileAppended(parsed.ids, parsed.totalCount, listOf(1005353014))
        )

        // With 5 stock faces and totalCount == 6, 1 side-loaded slot exists; keep only the newest.
        assertEquals(
            listOf(22222),
            WatchfaceInventory.reconcileAppended(listOf(292, 328, 330, 284, 277), 6, listOf(11111, 22222))
        )
    }
}
