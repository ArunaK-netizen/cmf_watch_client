package com.cmfwatch.companion

import com.cmfwatch.companion.ble.CryptoEngine
import com.cmfwatch.companion.ble.ProtocolFramer
import com.cmfwatch.companion.ble.TelemetryDecoders
import com.cmfwatch.companion.ble.WatchCommands
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.features.TimeFormatMode
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun musicButtonCodesNormalizeLittleAndBigEndian() {
        assertEquals(WatchCommands.MusicButton.PLAY, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0101))
        assertEquals(WatchCommands.MusicButton.PAUSE, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0001))
        assertEquals(WatchCommands.MusicButton.PAUSE, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0100))
        assertEquals(WatchCommands.MusicButton.PREVIOUS, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0002))
        assertEquals(WatchCommands.MusicButton.PREVIOUS, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0200))
        assertEquals(WatchCommands.MusicButton.NEXT, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0102))
        assertEquals(WatchCommands.MusicButton.NEXT, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0201))
        assertEquals(WatchCommands.MusicButton.VOLUME_DOWN, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0003))
        assertEquals(WatchCommands.MusicButton.VOLUME_DOWN, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0300))
        assertEquals(WatchCommands.MusicButton.VOLUME_UP, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0103))
        assertEquals(WatchCommands.MusicButton.VOLUME_UP, com.cmfwatch.companion.features.MediaBridge.normalizeButtonCode(0x0301))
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
        assertEquals(0xFFFF to 0x9066, WatchCommands.CALL_REMINDER)
        assertEquals("0101", hex(WatchCommands.callReminder(enabled = true)))
        assertEquals("0100", hex(WatchCommands.callReminder(enabled = false)))
        assertEquals(TimeFormatMode.SYSTEM, TimeFormatMode.fromCode(0))
        assertEquals(TimeFormatMode.HOUR_24, TimeFormatMode.fromCode(1))
        assertEquals(TimeFormatMode.HOUR_12, TimeFormatMode.fromCode(2))
        assertEquals(TimeFormatMode.SYSTEM, TimeFormatMode.fromCode(99))
        val evening = Instant.parse("2026-12-17T21:05:00Z")
        assertEquals("21:05", AppTimeFormat.formatHm(is24Hour = true, instant = evening, zone = ZoneOffset.UTC))
        assertEquals("9:05 PM", AppTimeFormat.formatHm(is24Hour = false, instant = evening, zone = ZoneOffset.UTC))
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

        assertEquals(WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED, WatchCommands.LinkageAction.classifyReply(0x80))
        assertEquals(WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED, WatchCommands.LinkageAction.classifyReply(0x85))
        assertEquals(WatchCommands.LinkageReplyKind.IDLE_OR_STOPPED, WatchCommands.LinkageAction.classifyReply(WatchCommands.LinkageAction.STOP))
        assertEquals(WatchCommands.LinkageReplyKind.PREPARED, WatchCommands.LinkageAction.classifyReply(0x81))
        assertEquals(WatchCommands.LinkageReplyKind.PREPARED, WatchCommands.LinkageAction.classifyReply(WatchCommands.LinkageAction.PREPARE))
        assertEquals(WatchCommands.LinkageReplyKind.RUNNING, WatchCommands.LinkageAction.classifyReply(0x82))
        assertEquals(WatchCommands.LinkageReplyKind.RUNNING, WatchCommands.LinkageAction.classifyReply(0x84))
        assertEquals(WatchCommands.LinkageReplyKind.PAUSED, WatchCommands.LinkageAction.classifyReply(0x83))
        assertEquals(WatchCommands.LinkageReplyKind.OTHER, WatchCommands.LinkageAction.classifyReply(0x00))
    }

    @Test
    fun dndSportDetectionSleepTargetAndMotionTargetsEncodeExpectedLayouts() {
        assertEquals(0x0099 to 0x0001, WatchCommands.DO_NOT_DISTURB)
        assertEquals("01", hex(WatchCommands.doNotDisturb(true)))
        assertEquals("00", hex(WatchCommands.doNotDisturb(false)))

        assertEquals(0xFFFF to 0x907A, WatchCommands.SPORT_DETECTION)
        assertEquals("0101", hex(WatchCommands.sportDetection(true)))
        assertEquals("0100", hex(WatchCommands.sportDetection(false)))

        assertEquals(0xFFFF to 0x9074, WatchCommands.SLEEP_TARGET)
        assertEquals("01e001", hex(WatchCommands.sleepTarget(480))) // 480 = 0x01E0 LE
        assertEquals("01f000", hex(WatchCommands.sleepTarget(120))) // clamped >= 240
        assertEquals("01a005", hex(WatchCommands.sleepTarget(2000))) // clamped <= 1440

        val mt = WatchCommands.motionTargets(
            steps = 10_000,
            distanceMeters = 8_000,
            calories = 650,
            sleepMinutes = 480,
            exerciseMinutes = 45,
            standHours = 12
        )
        assertEquals(27, mt.size)
        assertEquals(
            "00002710" + "00001f40" + "0000028a" + "000001e0" + "0000002d" + "0c" + "010101010101",
            hex(mt)
        )
    }

    @Test
    fun quickReplyCommandsDecodeAndChunkPrefixing() {
        assertEquals(0xFFFF to 0x9073, WatchCommands.QUICK_REPLY_SYNC)
        assertEquals(0xFFFF to 0x906E, WatchCommands.QUICK_REPLY_RESULT)
        assertEquals("00", hex(WatchCommands.quickReplyResult(true)))
        assertEquals("01", hex(WatchCommands.quickReplyResult(false)))

        // Replyable notification sets bit 1 (0x02) on msg_flag byte
        val replyNotif = WatchCommands.notification(WatchCommands.Icon.WHATSAPP, 0x6B0C34F4, "Ann", "Hi", replyable = true)
        assertEquals("08" + "02" + "6b0c34f4" + "03" + hex("Ann".toByteArray()) + hex("Hi".toByteArray()), hex(replyNotif))

        val encoded = WatchCommands.quickReplies(listOf("On my way.", "Busy", ""))
        // [0x01][count=2][id=1][len=10 LE]["On my way."][id=2][len=4 LE]["Busy"]
        assertEquals(
            "0102" + "010a00" + hex("On my way.".toByteArray()) + "020400" + hex("Busy".toByteArray()),
            hex(encoded)
        )

        // Decode watch -> phone quick reply (0xA06E)
        val tsHex = "69248100"
        val senderBytes = "Alice".toByteArray()
        val msgBytes = "On my way.".toByteArray()
        val rawReq = byteArrayOf(0x01, 0x08, 0x00, 0x69, 0x24, 0x81.toByte(), 0x00, senderBytes.size.toByte()) +
            senderBytes + msgBytes
        val decoded = TelemetryDecoders.decodeQuickReply(rawReq)
        assertNotNull(decoded)
        assertEquals(8, decoded!!.msgType)
        assertEquals(0x69248100L, decoded.timestampSec)
        assertEquals("Alice", decoded.sender)
        assertEquals("On my way.", decoded.message)

        // Multi-chunk 0x9073 frames each carry 0x01 prefix after decryption
        val key = ByteArray(16) { (it + 1).toByte() }
        val longBody = WatchCommands.quickReplies(List(8) { "Quick preset reply number $it for hardware test!" })
        val frames = ProtocolFramer.buildFrames(
            cmd1 = 0xFFFF,
            cmd2 = 0x9073,
            payload = longBody.copyOfRange(1, longBody.size),
            sessionKey = key,
            mtu = 247,
            chunkPrefix = 0x01
        )
        assertEquals(true, frames.size > 1)
        frames.forEachIndexed { idx, frame ->
            val cipherLen = ((frame[1].toInt() and 0xFF) shl 8) or (frame[2].toInt() and 0xFF)
            val decrypted = CryptoEngine.decryptAes128Cbc(frame.copyOfRange(11, 11 + cipherLen), key)
            assertEquals("chunk $idx missing 0x01 prefix", 0x01, decrypted[0].toInt() and 0xFF)
        }
    }

    @Test
    fun vitalityAndQuickCardsEncodeAndDecodeRealWatchLayouts() {
        assertEquals(0xFFFF to 0x9079, WatchCommands.VITALITY_GET)
        assertEquals(0xFFFF to 0x9070, WatchCommands.VITALITY_SW_SET)
        assertEquals(0xFFFF to 0x906D, WatchCommands.QUICK_CARDS)
        assertEquals("00", hex(WatchCommands.vitalityGet()))
        assertEquals("0101", hex(WatchCommands.vitalitySwitch(true)))
        assertEquals("00", hex(WatchCommands.quickCardsGet()))

        // Real 0xA079 payload (27 bytes): [0x01][dayTs u32 LE][todayMilli=18000][low=4000][mid=8000][high=6000][lowM=10][midM=12][highM=8]
        val dayTs = 1_764_892_800L // 2025-12-05T00:00:00Z
        val rawVitality = java.nio.ByteBuffer.allocate(27).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put(0x01.toByte())
            .putInt(dayTs.toInt())
            .putInt(18_000)
            .putInt(4_000)
            .putInt(8_000)
            .putInt(6_000)
            .putShort(10)
            .putShort(12)
            .putShort(8)
            .array()
        val decodedV = TelemetryDecoders.decodeVitality(
            rawVitality,
            now = java.time.Instant.ofEpochSecond(dayTs + 3600),
            zoneId = java.time.ZoneOffset.UTC
        )
        assertNotNull(decodedV)
        assertEquals(18, decodedV!!.totalScore)
        assertEquals(4, decodedV.lowScore)
        assertEquals(8, decodedV.moderateScore)
        assertEquals(6, decodedV.highScore)
        assertEquals(10, decodedV.lowMinutes)
        assertEquals(12, decodedV.moderateMinutes)
        assertEquals(8, decodedV.highMinutes)

        // Real 0xA06D GET reply captured in protocol docs:
        // 01 00 04  01 02 5d00 6100  01 03 1900 2e00 2300  01 03 5c00 0400 5a02  01 03 4800 5100 5300
        val realQuickCards = byteArrayOf(
            0x01, 0x00, 0x04,
            0x01, 0x02, 0x5d, 0x00, 0x61, 0x00,
            0x01, 0x03, 0x19, 0x00, 0x2e, 0x00, 0x23, 0x00,
            0x01, 0x03, 0x5c, 0x00, 0x04, 0x00, 0x5a, 0x02,
            0x01, 0x03, 0x48, 0x00, 0x51, 0x00, 0x53, 0x00
        )
        val decodedCards = TelemetryDecoders.decodeQuickCards(realQuickCards) as TelemetryDecoders.DecodedQuickCards.Config
        assertEquals(false, decodedCards.config.cycleScrolling)
        assertEquals(4, decodedCards.config.cards.size)

        // Round-trip via quickCardsSet preserves all valid cards & drops invalid ID 64 or >4 slots
        val unsafeConfig = com.cmfwatch.companion.features.WatchWidgetConfig(
            cycleScrolling = true,
            cards = listOf(
                com.cmfwatch.companion.features.WatchWidgetCard.Composite(
                    listOf(
                        com.cmfwatch.companion.features.WatchWidgetItem(93), // 2 slots
                        com.cmfwatch.companion.features.WatchWidgetItem(64), // invalid NULL slot -> dropped
                        com.cmfwatch.companion.features.WatchWidgetItem(27), // 1 slot (total 3)
                        com.cmfwatch.companion.features.WatchWidgetItem(97)  // 2 slots -> exceeds 4, dropped
                    )
                )
            )
        )
        val encodedSet = WatchCommands.quickCardsSet(unsafeConfig)
        // [0x01][cycle=0x01][count=1][0x01][itemCnt=2][93,0][27,0]
        assertEquals("01010101025d001b00", hex(encodedSet))
    }
}
