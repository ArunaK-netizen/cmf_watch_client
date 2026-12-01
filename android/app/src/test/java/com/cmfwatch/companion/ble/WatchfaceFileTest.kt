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
}
