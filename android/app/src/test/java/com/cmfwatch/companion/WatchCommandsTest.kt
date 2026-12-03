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

    @Test
    fun weatherLayoutAndWmoMapping() {
        assertEquals(WatchCommands.WeatherCondition.SUNNY, WatchCommands.wmoToCmfCondition(0, isDay = true))
        assertEquals(WatchCommands.WeatherCondition.NIGHT_CLEAR, WatchCommands.wmoToCmfCondition(0, isDay = false))
        assertEquals(WatchCommands.WeatherCondition.RAIN, WatchCommands.wmoToCmfCondition(61, isDay = true))
        assertEquals(WatchCommands.WeatherCondition.THUNDER, WatchCommands.wmoToCmfCondition(95, isDay = true))

        val payload = WatchCommands.weather(
            today = WatchCommands.WeatherDay(
                conditionCode = 1,
                tempC = 28,
                maxTempC = 31,
                minTempC = 21,
                humidity = 62,
                aqi = 42,
                uvIndex = 6,
                windSpeed = 12,
                sunriseEpochSec = 1_700_000_000L,
                sunsetEpochSec = 1_700_040_000L
            ),
            forecasts = listOf(
                WatchCommands.WeatherDay(conditionCode = 4, tempC = 27, maxTempC = 27, minTempC = 20, humidity = 75)
            ),
            hourly = listOf(
                WatchCommands.WeatherHour(tempC = 29, conditionCode = 26)
            ),
            location = "Bengaluru"
        )
        assertEquals(199, payload.size)
        // Today's 9 bytes: cond=1, temp=128, max=131, min=121, hum=62, aqi=42 (BE 00 2A), uv=6, wind=12
        assertEquals("018083793e002a060c", hex(payload.copyOfRange(0, 9)))
        // Missing forecast day slot uses -99°C sentinel (0x01)
        assertEquals("000101010000000000", hex(payload.copyOfRange(18, 27)))
        // First hourly slot (offset 63) + city name (offset 111..120)
        assertEquals("811a", hex(payload.copyOfRange(63, 65)))
        assertEquals("Bengaluru", String(payload.copyOfRange(111, 120)))
        assertEquals(0, payload[142].toInt())
        // Sunrise/sunset at offset 143 in little-endian
        val sun = java.nio.ByteBuffer.wrap(payload, 143, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(1_700_000_000, sun.int)
        assertEquals(1_700_040_000, sun.int)
    }

    @Test
    fun worldClockAndDstLayout() {
        val list = WatchCommands.worldClock(listOf(67, 110, 999, 67))
        // Deduped valid IDs (67, 110) -> 01 02 + u16 LE (43 00) + u16 LE (6e 00)
        assertEquals("010243006e00", hex(list))

        val empty = WatchCommands.worldClock(emptyList())
        assertEquals("0100", hex(empty))

        val dst = WatchCommands.worldClockDst(
            listOf(
                WatchCommands.WorldClockDstSpec(67, 3600, 1_700_000_000L, 1_710_000_000L)
            )
        )
        assertEquals(14, dst.size)
        val bb = java.nio.ByteBuffer.wrap(dst).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(1, bb.get().toInt())
        assertEquals(1, bb.get().toInt())
        assertEquals(67, bb.short.toInt())
        assertEquals(3600, bb.short.toInt())
        assertEquals(1_700_000_000, bb.int)
        assertEquals(1_710_000_000, bb.int)
    }

    @Test
    fun femaleCycleLayout() {
        // Incomplete mark pair (markEnd == 0) must zero BOTH mark fields per firmware check at 0x100cfdf8
        val partialMark = WatchCommands.femaleCycle(
            WatchCommands.FemaleCycleSpec(
                predictionEnabled = true,
                notificationsEnabled = true,
                periodStartAlert = true,
                periodStartNotifyDaysBefore = 2,
                ovulationAlert = false,
                ovulationNotifyDaysBefore = 1,
                fertileWindowAlert = true,
                fertileWindowNotifyDaysBefore = 3,
                periodLengthDays = 5,
                cycleLengthDays = 28,
                cycleStartEpochSec = 1_750_000_000L,
                markStartEpochSec = 1_750_000_000L,
                markEndEpochSec = 0L
            )
        )
        assertEquals(23, partialMark.size)
        assertEquals("010101010200010103051c", hex(partialMark.copyOfRange(0, 11)))
        val bb = java.nio.ByteBuffer.wrap(partialMark, 11, 12).order(java.nio.ByteOrder.BIG_ENDIAN)
        assertEquals(1_750_000_000, bb.int)
        assertEquals(0, bb.int)
        assertEquals(0, bb.int)
    }

    @Test
    fun taskRemindersLayout() {
        val payload = WatchCommands.taskReminders(
            listOf(
                WatchCommands.TaskReminderSpec(
                    id = 3,
                    enabled = true,
                    remindEpochSec = 1_760_000_000L,
                    completed = false,
                    repeatDaysMask = 0x15,
                    repeatMode = WatchCommands.ReminderRepeat.CUSTOM_WEEKDAYS,
                    title = "Standup"
                )
            )
        )
        assertEquals(2 + 10 + 7, payload.size)
        assertEquals("0101" + "0301" + "%08x".format(1_760_000_000) + "00150507" + hex("Standup".toByteArray()), hex(payload))
        assertEquals("0100", hex(WatchCommands.taskReminders(emptyList())))
    }

    @Test
    fun gpsPushEncodes16ByteBigEndianWithLongitudeFirst() {
        assertEquals(0xFFFF to 0x906A, WatchCommands.GPS_PUSH)
        val p = WatchCommands.gpsPush(epochSeconds = 1_764_000_000L, longitude = 77.5945627, latitude = 12.9715987)
        assertEquals(16, p.size)
        // ts=0x69248100, lon=775945627 (0x2E3FFD9B), lat=129715987 (0x07BB4F13), pad=00000000
        assertEquals("69248100" + "2e3ffd9b" + "07bb4f13" + "00000000", hex(p))
    }

    @Test
    fun sportLinkageCommandsEncodeExpectedLayouts() {
        assertEquals(0xFFFF to 0x9076, WatchCommands.SPORT_LINKAGE_SET)
        assertEquals(0xFFFF to 0x9077, WatchCommands.SPORT_LINKAGE_GPS)
        assertEquals(0xFFFF to 0x9078, WatchCommands.SPORT_LINKAGE_DATA_GET)
        assertEquals("00", hex(WatchCommands.sportLinkageQuery()))
        assertEquals("00", hex(WatchCommands.sportLinkageDataQuery()))
        assertEquals("010102", hex(WatchCommands.sportLinkageControl(1, WatchCommands.LinkageAction.START)))
        assertEquals("010205", hex(WatchCommands.sportLinkageControl(2, WatchCommands.LinkageAction.STOP)))

        val gps = WatchCommands.sportLinkageGps(
            epochSeconds = 1_764_000_000L,
            longitude = 77.5945627,
            latitude = 12.9715987,
            speedCmPerSec = 150,
            altitudeMeters = 920,
            bearingDeg = 180
        )
        assertEquals(24, gps.size)
        assertEquals("69248100" + "2e3ffd9b" + "07bb4f13" + "00000096" + "00000398" + "000000b4", hex(gps))
    }
}
