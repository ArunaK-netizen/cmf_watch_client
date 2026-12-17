package com.cmfwatch.companion.ble

import com.cmfwatch.companion.domain.models.DeviceConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

class BleDiagnosticsLogTest {

    @Before
    fun reset() {
        BleDiagnosticsLog.clear()
    }

    @Test
    fun capsRingBufferAndMasksMacAddress() {
        assertEquals("3C:B0:**:**:BA:70", BleDiagnosticsLog.maskMac("3C:B0:ED:3F:BA:70"))
        assertEquals("--", BleDiagnosticsLog.maskMac(null))

        repeat(BleDiagnosticsLog.MAX_ENTRIES + 25) { idx ->
            BleDiagnosticsLog.recordTx(0xFFFF, 0x905C, idx)
        }
        val snap = BleDiagnosticsLog.snapshot.value
        assertEquals(BleDiagnosticsLog.MAX_ENTRIES, snap.entries.size)
        assertEquals(BleDiagnosticsLog.MAX_ENTRIES + 25, snap.txCount)
        assertTrue(snap.entries.first().summary.contains("len=25"))
    }

    @Test
    fun formatsDiagnosticsReportWithoutRawMacExposure() {
        BleDiagnosticsLog.recordState(DeviceConnectionState.CONNECTED_PAIRED)
        BleDiagnosticsLog.recordRx(0xFFFF, 0xA05C, 1)
        BleDiagnosticsLog.recordError("Write timeout")

        val report = BleDiagnosticsLog.formatShareReport(
            appVersion = "1.1.0 (2)",
            androidRelease = "15 (API 35)",
            phoneModel = "Nothing A059",
            deviceName = "CMF Watch Pro 2",
            maskedMac = BleDiagnosticsLog.maskMac("11:22:33:44:55:66"),
            firmware = "1.0.0.73",
            state = DeviceConnectionState.CONNECTED_PAIRED,
            batteryLevel = 80,
            mtu = 247,
            notificationAccessGranted = true,
            notificationListenerBound = true,
            lastSyncedAt = Instant.ofEpochSecond(1_700_000_000L),
            lastWatchfaceError = null
        )

        assertTrue(report.contains("11:22:**:**:55:66"))
        assertFalse(report.contains("33:44"))
        assertTrue(report.contains("Write timeout"))
        assertTrue(report.contains("RX 0xFFFF/0xA05C len=1"))
    }
}
