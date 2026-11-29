package com.cmfwatch.companion

import com.cmfwatch.companion.ble.TelemetryDecoders
import com.cmfwatch.companion.ble.WatchCommands
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchCommandsTest {

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun notificationLayout() {
        val p = WatchCommands.notification(WatchCommands.Icon.WHATSAPP, 0x6B0C34F4, "Ann", "Hi")
        assertEquals("08" + "00" + "6b0c34f4" + "03" + hex("Ann".toByteArray()) + hex("Hi".toByteArray()), hex(p))
    }

    @Test
    fun notificationTruncatesOnCharacterBoundary() {
        val title = "ééééééééééé" // 11 x 2 bytes = 22 bytes > 20
        val p = WatchCommands.notification(0, 0, title, "")
        assertEquals(20, p[6].toInt())
        assertEquals("éééééééééé", String(p.copyOfRange(7, 27), Charsets.UTF_8))
    }

    @Test
    fun truncateNeverSplitsMultibyte() {
        val s = "a€" // 1 + 3 bytes
        assertArrayEquals("a".toByteArray(), WatchCommands.truncateUtf8(s, 3))
        assertArrayEquals(s.toByteArray(), WatchCommands.truncateUtf8(s, 4))
    }

    @Test
    fun musicInfoIsFixedSize() {
        val p = WatchCommands.musicInfo(WatchCommands.PlayState.PLAYING, 7, 15, "Song", "Band")
        assertEquals(131, p.size)
        assertEquals(2, p[0].toInt())
        assertEquals(7, p[1].toInt())
        assertEquals(15, p[2].toInt())
        assertEquals("Song", String(p.copyOfRange(3, 7)))
        assertEquals(0, p[7].toInt())
        assertEquals("Band", String(p.copyOfRange(67, 71)))
    }

    @Test
    fun alarmsLayout() {
        val p = WatchCommands.alarms(
            listOf(
                WatchCommands.AlarmSpec(7, 30, true, WatchCommands.Days.WEEKDAYS),
                WatchCommands.AlarmSpec(9, 0, false, 0)
            )
        )
        assertEquals(80, p.size)
        assertEquals("00006978" + "00" + "01" + "1f" + "ff", hex(p.copyOfRange(0, 8))) // 7:30 = 27000 s
        assertEquals("00007e90" + "01" + "00" + "00" + "ff", hex(p.copyOfRange(40, 48))) // 9:00 = 32400 s
        assertEquals(0, WatchCommands.alarms(emptyList()).size)
    }

    @Test
    fun goalsLayout() {
        assertEquals("0000" + "2710" + "0000" + "1f40" + "028a", hex(WatchCommands.goals(10_000, 8_000, 650)))
    }

    @Test
    fun heartAlerts() {
        assertEquals("00", hex(WatchCommands.heartAlerts(0, 0, 0, 0)))
        assertEquals("01" + "28" + "78" + "ff" + "00" + "00000000", hex(WatchCommands.heartAlerts(40, 120, 0, 0)))
    }

    @Test
    fun reminderLayout() {
        assertEquals("01" + "003c" + "00000000" + "00000000", hex(WatchCommands.reminder(true, 60, null, null)))
        // Quiet hours 12:00–14:00
        assertEquals("01" + "005a" + "0000a8c0" + "0000c4e0", hex(WatchCommands.reminder(true, 90, 720, 840)))
        // Disabled reminders never carry quiet hours
        assertEquals("00" + "003c" + "00000000" + "00000000", hex(WatchCommands.reminder(false, 60, 720, 840)))
    }

    @Test
    fun simpleSettings() {
        assertEquals("0101", hex(WatchCommands.monitoring(WatchCommands.Monitor.HEART_RATE, true)))
        assertEquals("0200", hex(WatchCommands.monitoring(WatchCommands.Monitor.SPO2, false)))
        assertEquals("0401", hex(WatchCommands.monitoring(WatchCommands.Monitor.STRESS, true)))
        assertEquals("00", hex(WatchCommands.timeFormat(is24Hour = true)))
        assertEquals("01", hex(WatchCommands.timeFormat(is24Hour = false)))
        assertEquals("0100", hex(WatchCommands.units(metric = true)))
        assertEquals("0101", hex(WatchCommands.units(metric = false)))
    }

    @Test
    fun iconMapping() {
        assertEquals(WatchCommands.Icon.WHATSAPP, WatchCommands.iconFor("com.whatsapp"))
        assertEquals(WatchCommands.Icon.PHONE, WatchCommands.iconFor("com.whatsapp", isCall = true))
        assertEquals(WatchCommands.Icon.SMS, WatchCommands.iconFor("org.example.sms", defaultSmsPackage = "org.example.sms"))
        assertEquals(WatchCommands.Icon.GENERIC, WatchCommands.iconFor("org.example.unknown"))
    }

    @Test
    fun contactsLayout() {
        val p = WatchCommands.contacts(listOf("Mom" to "+91 98765-43210"))
        assertEquals(57, p.size)
        assertEquals("Mom", String(p.copyOfRange(0, 3)))
        assertEquals(0, p[3].toInt())
        assertEquals("+919876543210", String(p.copyOfRange(32, 45)))
        assertEquals(0, p[45].toInt())
    }

    @Test
    fun sportsLayout() {
        assertArrayEquals(byteArrayOf(3, 2, 3, 11), WatchCommands.sports(listOf(2, 3, 2, 11)))
        assertEquals(WatchCommands.MAX_SPORTS + 1, WatchCommands.sports((1..60).toList()).size)
    }

    @Test
    fun firmwareVersion() {
        assertEquals("1.2.7", TelemetryDecoders.decodeFirmwareVersion(byteArrayOf(1, 2, 7)))
        assertEquals("V1.0.3", TelemetryDecoders.decodeFirmwareVersion("V1.0.3".toByteArray()))
        assertEquals(null, TelemetryDecoders.decodeFirmwareVersion(ByteArray(0)))
    }
}
