package com.cmfwatch.companion.ble

import com.cmfwatch.companion.domain.algorithms.PairingQr
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.SleepStage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

class BleUnitTest {

    private val now: Instant = Instant.ofEpochSecond(1_764_000_000) // fixed clock for determinism
    private val key = ByteArray(16) { (it * 7 + 3).toByte() }

    private fun le(size: Int): ByteBuffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    // ---------------------------------------------------------------- crypto

    @Test
    fun crc32IsLittleEndian() {
        val crc = CryptoEngine.calculateCrc32Bytes("123456789".toByteArray())
        assertArrayEquals(byteArrayOf(0x26, 0x39, 0xF4.toByte(), 0xCB.toByte()), crc)
    }

    @Test
    fun keyDerivationsAre16Bytes() {
        assertEquals(16, CryptoEngine.deriveSessionKey(ByteArray(16) { 1 }, key).size)
        assertEquals(16, CryptoEngine.deriveAuthKey(ByteArray(16), ByteArray(16), ByteArray(16)).size)
    }

    // ---------------------------------------------------------------- framing

    @Test
    fun framesNeverExceedNegotiatedMtu() {
        val payload = ByteArray(1000) { it.toByte() }
        for (mtu in listOf(23, 64, 185, 247, 517)) {
            val maxWrite = maxOf(20, mtu - 3)
            ProtocolFramer.buildFrames(0xFFFF, 0x9064, payload, null, mtu).forEach {
                assertTrue("plaintext frame ${it.size} > $maxWrite at MTU $mtu", it.size <= maxWrite)
            }
            if (mtu >= 64) {
                ProtocolFramer.buildFrames(0x0056, 0x0001, payload, key, mtu).forEach {
                    assertTrue("encrypted frame ${it.size} > $maxWrite at MTU $mtu", it.size <= maxWrite)
                }
            }
        }
    }

    @Test
    fun encryptedMultiChunkRoundTrip() {
        val payload = ByteArray(700) { (it % 251).toByte() }
        val frames = ProtocolFramer.buildFrames(0x0056, 0x0001, payload, key, mtu = 185)
        assertTrue(frames.size > 1)
        val assembler = FrameAssembler()
        var result: Pair<Pair<Int, Int>, ByteArray>? = null
        frames.forEach { result = assembler.processRawNotification(it, key) ?: result }
        assertNotNull(result)
        assertEquals(0x0056 to 0x0001, result!!.first)
        assertArrayEquals(payload, result!!.second)
    }

    @Test
    fun outOfOrderChunkDiscardsPartialMessage() {
        val frames = ProtocolFramer.buildFrames(0x0056, 0x0001, ByteArray(700) { 1 }, key, mtu = 185)
        assertTrue(frames.size >= 3)
        val assembler = FrameAssembler()
        assertNull(assembler.processRawNotification(frames[0], key))
        assertNull(assembler.processRawNotification(frames[2], key)) // skipped chunk 2
        // The rest of the stream must not complete into a corrupted message.
        var completed: Pair<Pair<Int, Int>, ByteArray>? = null
        frames.drop(3).forEach { completed = assembler.processRawNotification(it, key) ?: completed }
        assertNull(completed)
    }

    @Test
    fun frameSplitAcrossNotificationsIsReassembled() {
        val payload = ByteArray(60) { it.toByte() }
        val frame = ProtocolFramer.buildFrames(0x0058, 0x0001, payload, key, mtu = 247).single()
        val assembler = FrameAssembler()
        assertNull(assembler.processRawNotification(frame.copyOfRange(0, 20), key))
        val result = assembler.processRawNotification(frame.copyOfRange(20, frame.size), key)
        assertArrayEquals(payload, result!!.second)
    }

    @Test
    fun corruptedCiphertextIsRejected() {
        val frame = ProtocolFramer.buildFrames(0x005C, 0x0001, byteArrayOf(80, 0), key).single()
        frame[frame.size - 1] = (frame[frame.size - 1].toInt() xor 0xFF).toByte()
        assertNull(FrameAssembler().processRawNotification(frame, key))
    }

    // ---------------------------------------------------------------- telemetry

    @Test
    fun batteryRejectsImpossibleLevel() {
        assertEquals(86, TelemetryDecoders.decodeBattery(byteArrayOf(86, 1))!!.level)
        assertTrue(TelemetryDecoders.decodeBattery(byteArrayOf(86, 1))!!.isCharging)
        assertNull(TelemetryDecoders.decodeBattery(byteArrayOf(200.toByte(), 0)))
    }

    @Test
    fun heartRateBatchIsSortedAndNewestWins() {
        val b = le(24).putInt(1_700_002_000).putInt(68).putInt(1_700_000_000).putInt(86).putInt(1_700_001_000).putInt(72)
        val batch = TelemetryDecoders.decodeHeartRateBatch(b.array(), now = now)
        assertEquals(listOf(86, 72, 68), batch.map { it.bpm })
        assertEquals(68, TelemetryDecoders.decodeHeartRate(b.array(), now = now)!!.bpm)
    }

    @Test
    fun shortPayloadsNeverBecomeFabricatedReadings() {
        // 0xA5 is the protocol's generic ack byte; it used to decode as a fake 165 BPM.
        assertTrue(TelemetryDecoders.decodeHeartRateBatch(byteArrayOf(0xA5.toByte()), now = now).isEmpty())
        assertTrue(TelemetryDecoders.decodeHeartRateBatch(byteArrayOf(75), now = now).isEmpty())
        assertTrue(TelemetryDecoders.decodeSpO2Batch(byteArrayOf(0x60, 0x01), now = now).isEmpty())
    }

    @Test
    fun recordsWithGarbageTimestampsAreDropped() {
        val b = le(16).putInt(12345).putInt(70).putInt((now.epochSecond + 30L * 86400).toInt()).putInt(70)
        assertTrue(TelemetryDecoders.decodeHeartRateBatch(b.array(), now = now).isEmpty())
    }

    @Test
    fun restingHeartRate5ByteRecords() {
        val b = le(10).putInt(1_700_000_000).put(62).putInt(1_700_001_000).put(59)
        assertEquals(listOf(62, 59), TelemetryDecoders.decodeRestingHeartRateBatch(b.array(), now = now).map { it.bpm })
    }

    private fun activityPayload(vararg recs: IntArray): ByteArray {
        val b = le(32 * recs.size)
        recs.forEach { r ->
            b.putInt(r[0]).putInt(r[1]).putInt(r[2]).putInt(r[3])
            val stand = if (r.size > 4) r[4] else 0
            b.putInt(stand)
            b.put(ByteArray(12))
        }
        return b.array()
    }

    @Test
    fun activityDistanceInMetresAndGramCalories() {
        // Spec units: 1,000 steps ≈ 760 m, ≈ 40 kcal (40,000 cal).
        val p = activityPayload(intArrayOf(1_700_000_000, 1000, 760, 40_000))
        val i = TelemetryDecoders.decodeStepIntervalBatch(p, now = now).single()
        assertEquals(760f, i.distanceMeters, 0.01f)
        assertEquals(40f, i.caloriesKcal, 0.01f)
    }

    @Test
    fun activityDistanceInMillimetresAndCentiKcalIsDetected() {
        // Alternate interpretation: 760,000 mm and 4,000 centi-kcal for the same walk.
        val p = activityPayload(intArrayOf(1_700_000_000, 1000, 760_000, 4_000))
        val i = TelemetryDecoders.decodeStepIntervalBatch(p, now = now).single()
        assertEquals(760f, i.distanceMeters, 0.01f)
        assertEquals(40f, i.caloriesKcal, 0.01f)
    }

    @Test
    fun activityWholeKcalAndStandHoursMatchWatchPro2HardwareCapture() {
        // Real hardware capture from Watch Pro 2 (`0x0056`): steps=441, dist=288, cal=31, tail[0..3]=2.
        val p = activityPayload(intArrayOf(1_700_000_000, 441, 288, 31, 2))
        val decoded = TelemetryDecoders.decodeStepIntervalBatch(p, now = now).single()
        assertEquals(441, decoded.steps)
        assertEquals(288f, decoded.distanceMeters, 0.01f)
        assertEquals(31f, decoded.caloriesKcal, 0.01f)
        assertEquals(2, decoded.standHours)

        // Very early morning stationary burn (`cal=9`, `steps=5`, `stand=1`).
        val morning = activityPayload(intArrayOf(1_700_000_500, 5, 3, 9, 1))
        val dm = TelemetryDecoders.decodeStepIntervalBatch(morning, now = now).single()
        assertEquals(9f, dm.caloriesKcal, 0.01f)
        assertEquals(1, dm.standHours)
    }

    @Test
    fun sleepSessionDecodesSecondDurations() {
        val b = le(18 + 16)
            .putInt(1_700_000_000).putInt(1_700_028_800) // 8 h window
            .putShort(5400).putShort(14400).putShort(5400).putShort(3600).putShort(0)
            .putInt(1_700_000_000).putShort(5400).putShort(1) // 90 min deep
            .putInt(1_700_005_400).putShort(1800).putShort(4) // 30 min awake
        val s = TelemetryDecoders.decodeSleepData(b.array(), now = now)!!
        assertEquals((5400 + 14400 + 5400) / 60, s.totalSleepMinutes)
        assertEquals(SleepStage.DEEP, s.epochs[0].stage)
        assertEquals(90, s.epochs[0].durationMinutes)
        assertEquals(SleepStage.AWAKE, s.epochs[1].stage)
        assertEquals(30, s.epochs[1].durationMinutes)
    }

    @Test
    fun sleepWithInvertedWindowIsRejected() {
        val b = le(18).putInt(1_700_028_800).putInt(1_700_000_000).putShort(100).putShort(100).putShort(100).putShort(0).putShort(0)
        assertNull(TelemetryDecoders.decodeSleepData(b.array(), now = now))
    }

    private fun workoutRecord(start: Int, duration: Int, sport: Int, dist: Int = 0, kcal: Int = 0, avg: Int = 0, max: Int = 0, end: Int = start + duration): ByteArray {
        val b = le(32)
        b.putInt(start).putShort(duration.toShort()).put(sport.toByte()).put(0)
        b.putInt(dist).putInt(kcal).put(avg.toByte()).put(max.toByte()).putShort(0)
        b.position(26)
        b.putInt(end).put(0).put(0)
        return b.array()
    }

    @Test
    fun workoutSportCodesFollowWatchTable() {
        val run = TelemetryDecoders.decodeWorkoutSummary(workoutRecord(1_700_000_000, 1800, 0x02, 5000, 320, 145, 165), now = now)!!
        assertEquals("Outdoor Run", run.type)
        assertEquals(0x02, run.sportCode)
        assertEquals(1800, run.durationSeconds)
        assertEquals(5.0f, run.distanceKm, 0.001f)
        assertEquals(320, run.caloriesKcal)
        assertEquals(145, run.avgHr)
        assertEquals(165, run.maxHr)
        assertEquals(360, run.avgPaceSec)

        val cricket = TelemetryDecoders.decodeWorkoutSummary(workoutRecord(1_700_000_000, 144, 0x0B, dist = 0, kcal = 3, avg = 75, max = 83), now = now)!!
        assertEquals("Cricket", cricket.type)
        assertEquals(0, cricket.avgPaceSec)
        assertEquals(0f, cricket.distanceKm, 0f)
        assertEquals(CmfSport.UNKNOWN.displayName, TelemetryDecoders.decodeWorkoutSummary(workoutRecord(1_700_000_000, 600, 0xEE), now = now)!!.type)
    }

    @Test
    fun watchPro254ByteFreeTrainingCaptureDecodesHrAndCalories() {
        // Real Watch Pro 2 54-byte WORKOUT_SUMMARY (0x0057) packet captured on 2026-12-03:
        // start=1796280106 (2A 0F 11 6B), dur=95s (5F 00), sport=0x10 (Free Training), avgHr=89 (59), cal=5 (05 00 00 00), end=1796280201 (89 0F 11 6B)
        val hex = "2A 0F 11 6B 5F 00 10 59 05 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 89 0F 11 6B 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00"
        val payload = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        val decoded = TelemetryDecoders.decodeWorkoutSummary(payload, now = Instant.ofEpochSecond(1_796_280_500L))!!

        assertEquals("Free Training", decoded.type)
        assertEquals(95, decoded.durationSeconds)
        assertEquals(5, decoded.caloriesKcal)
        assertEquals(89, decoded.avgHr)
        assertEquals(0f, decoded.distanceKm, 0f)
        assertEquals(0, decoded.avgPaceSec)

        // Fallback HR window enrichment fills maxHr (100 bpm) from workout HR samples when summary leaves maxHr=0.
        val hrWindow = listOf(
            com.cmfwatch.companion.domain.models.HeartRateSample(Instant.ofEpochSecond(1_796_280_120L), 88, "0x00E0"),
            com.cmfwatch.companion.domain.models.HeartRateSample(Instant.ofEpochSecond(1_796_280_160L), 100, "0x00E0")
        )
        val resolved = com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics.resolveHr(decoded, hrWindow)
        assertEquals(89, resolved.avgHr)
        assertEquals(100, resolved.maxHr)
        assertEquals(0, decoded.watchTrainingLoad)
        assertEquals(0, decoded.watchWarmupMinutes)
    }

    @Test
    fun watchPro254ByteSoccerCaptureDecodesTrainingLoadAndWarmup() {
        // Real Watch Pro 2 54-byte WORKOUT_SUMMARY (0x0057) packet captured on 2026-12-03:
        // start=0x6B114562, dur=749s (ED 02), sport=0x07 (Soccer), avgHr=95 (5F), cal=51 (33),
        // end=0x6B11484F, Training Load at offset 32..33 = 1 (01 00), Warmup min at offset 40..41 = 4 (04 00).
        val hex = "62 45 11 6B ED 02 07 5F 33 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 " +
            "4F 48 11 6B 00 00 01 00 00 00 00 00 00 00 04 00 00 00 00 00 00 00 00 00 00 00 00 00"
        val payload = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        val decoded = TelemetryDecoders.decodeWorkoutSummary(payload, now = Instant.ofEpochSecond(1_796_295_000L))!!

        assertEquals("Football", decoded.type)
        assertEquals(749, decoded.durationSeconds)
        assertEquals(51, decoded.caloriesKcal)
        assertEquals(95, decoded.avgHr)
        assertEquals(0f, decoded.distanceKm, 0f)
        assertEquals(1, decoded.watchTrainingLoad)
        assertEquals(4, decoded.watchWarmupMinutes)
        assertEquals(listOf(4, 0, 0, 0, 0), decoded.watchHrZoneMinutes)
        assertEquals(0, decoded.watchRecoveryMinutes)
    }

    @Test
    fun watchPro254ByteOutdoorCyclingDecodesDistanceCaloriesAvgSpeedAndRecovery() {
        val startEpoch = 1_796_460_240 // 2026-12-05
        val durationSec = 3005         // 50:05
        val b = le(54)
            .putInt(startEpoch)        // 0..3 start
            .putShort(durationSec.toShort()) // 4..5 duration
            .put(5.toByte())           // 6 sportCode = Outdoor Cycling
            .put(86.toByte())          // 7 avgHr
            .putShort(138.toShort())   // 8..9 calories (138 kcal)
            .putInt(37_510)            // 10..13 avgSpeed = 37.51 km/h (0.001 km/h units)
            .putInt(23_880)            // 14..17 distance = 23.88 km
            .putInt(0)                 // 18..21
            .putInt(0)                 // 22..25
            .putInt(startEpoch + durationSec) // 26..29 end
            .put(1.toByte())           // 30 hasGps
            .put(0.toByte())           // 31
            .putShort(0.toShort())     // 32..33 TL = 0
            .putShort(0.toShort())     // 34..35 aerobic * 100
            .putShort(0.toShort())     // 36..37 anaerobic * 100
            .putShort(0.toShort())     // 38..39 recoveryMinutes = 0 -> 0.0h
            .putShort(0.toShort())     // 40..41 zone 0 Warmup
            .putShort(0.toShort())     // 42..43 zone 1 FatBurn
            .putShort(0.toShort())     // 44..45 zone 2 Aerobic
            .putShort(0.toShort())     // 46..47 zone 3 Anaerobic
            .putShort(0.toShort())     // 48..49 zone 4 Limit
            .putInt(8000)              // 50..53 goal
        val decoded = TelemetryDecoders.decodeWorkoutSummary(
            b.array(),
            now = Instant.ofEpochSecond((startEpoch + durationSec + 600).toLong())
        )!!

        assertEquals("Outdoor Cycling", decoded.type)
        assertEquals(3005, decoded.durationSeconds)
        assertEquals(23.88f, decoded.distanceKm, 0.001f)
        assertEquals(138, decoded.caloriesKcal)
        assertEquals(86, decoded.avgHr)
        assertEquals(37.51f, decoded.watchAvgSpeedKmh!!, 0.001f)
        assertEquals(95, decoded.avgPaceSec) // 1'35"/km
        assertEquals(true, decoded.hasGps)
        assertEquals(0, decoded.watchTrainingLoad)
        assertEquals(0, decoded.watchRecoveryMinutes)
        assertEquals(listOf(0, 0, 0, 0, 0), decoded.watchHrZoneMinutes)
    }

    @Test
    fun watchPro254ByteOutdoorRunDecodesStepsDistancePaceTeAndAllFiveZones() {
        val startEpoch = 1_796_460_000
        val durationSec = 1800
        val b = le(54)
            .putInt(startEpoch)
            .putShort(durationSec.toShort())
            .put(2.toByte())           // Outdoor Run
            .put(148.toByte())         // avgHr
            .putShort(310.toShort())   // kcal
            .putInt(4250)              // 10..13 steps
            .putInt(5100)              // 14..17 distanceMeters
            .putInt(352)               // 18..21 avgPace = 5:52 /km
            .putInt(0)                 // 22..25
            .putInt(startEpoch + durationSec)
            .put(1.toByte())           // hasGps
            .put(0.toByte())
            .putShort(64.toShort())    // TL
            .putShort(320.toShort())   // Aerobic TE = 3.2
            .putShort(140.toShort())   // Anaerobic TE = 1.4
            .putShort(720.toShort())   // Recovery = 12.0h
            .putShort(3.toShort())     // Warmup
            .putShort(7.toShort())     // Fat Burn
            .putShort(12.toShort())    // Aerobic
            .putShort(6.toShort())     // Anaerobic
            .putShort(2.toShort())     // Limit
            .putInt(8000)
        val decoded = TelemetryDecoders.decodeWorkoutSummary(
            b.array(),
            now = Instant.ofEpochSecond((startEpoch + durationSec + 600).toLong())
        )!!

        assertEquals("Outdoor Run", decoded.type)
        assertEquals(5.1f, decoded.distanceKm, 0.001f)
        assertEquals(310, decoded.caloriesKcal)
        assertEquals(4250, decoded.watchSteps)
        assertEquals(352, decoded.avgPaceSec)
        assertEquals(64, decoded.watchTrainingLoad)
        assertEquals(3.2f, decoded.watchAerobicEffect!!, 0.01f)
        assertEquals(1.4f, decoded.watchAnaerobicEffect!!, 0.01f)
        assertEquals(720, decoded.watchRecoveryMinutes)
        assertEquals(listOf(3, 7, 12, 6, 2), decoded.watchHrZoneMinutes)
    }

    @Test
    fun workoutSummaryV3DecodesOutdoorCyclingWithExtArray() {
        val startEpoch = 1_796_460_000
        val dur = 3005
        val b = le(51)
            .putInt(startEpoch)        // 0..3 start
            .putInt(startEpoch + dur)  // 4..7 end
            .putInt(dur)               // 8..11 durationSeconds
            .put(5.toByte())           // 12 sportCode = Outdoor Cycling
            .put(86.toByte())          // 13 avgHr
            .putShort(138.toShort())   // 14..15 calories
            .put(1.toByte())           // 16 hasGps
            .put(0.toByte())           // 17 flag
            .putShort(12.toShort())    // 18..19 TL
            .putShort(210.toShort())   // 20..21 aerobic 2.1
            .putShort(50.toShort())    // 22..23 anaerobic 0.5
            .putShort(180.toShort())   // 24..25 recovery 3.0h
            .putShort(1.toShort())     // 26..27 z0
            .putShort(2.toShort())     // 28..29 z1
            .putShort(3.toShort())     // 30..31 z2
            .putShort(0.toShort())     // 32..33 z3
            .putShort(0.toShort())     // 34..35 z4
            .putInt(8000)              // 36..39 goal
            .putShort(0.toShort())     // 40..41
            .put(2.toByte())           // 42 extCount = 2
            .putInt(37_510)            // 43..46 ext[0] = avgSpeed 37.51 km/h
            .putInt(23_880)            // 47..50 ext[1] = distance 23.88 km
        val decoded = TelemetryDecoders.decodeWorkoutSummary(
            b.array(),
            isV3 = true,
            now = Instant.ofEpochSecond((startEpoch + dur + 600).toLong())
        )!!

        assertEquals("Outdoor Cycling", decoded.type)
        assertEquals(23.88f, decoded.distanceKm, 0.001f)
        assertEquals(138, decoded.caloriesKcal)
        assertEquals(37.51f, decoded.watchAvgSpeedKmh!!, 0.001f)
        assertEquals(95, decoded.avgPaceSec)
        assertEquals(12, decoded.watchTrainingLoad)
        assertEquals(2.1f, decoded.watchAerobicEffect!!, 0.01f)
        assertEquals(0.5f, decoded.watchAnaerobicEffect!!, 0.01f)
        assertEquals(180, decoded.watchRecoveryMinutes)
        assertEquals(listOf(1, 2, 3, 0, 0), decoded.watchHrZoneMinutes)
    }

    @Test
    fun implausibleWorkoutMetricsAreDroppedNotShown() {
        // 10 minutes can't cover 400 km or burn 90,000 kcal; HR 20 isn't real.
        val w = TelemetryDecoders.decodeWorkoutSummary(workoutRecord(1_700_000_000, 600, 0x02, 400_000, 90_000, 20, 25), now = now)!!
        assertEquals(0f, w.distanceKm, 0f)
        assertEquals(0, w.caloriesKcal)
        assertEquals(0, w.avgHr)
        assertEquals(0, w.maxHr)
    }

    @Test
    fun workoutBatchOfTwoRecords() {
        val p = workoutRecord(1_700_005_000, 2700, 0x0B) + workoutRecord(1_700_000_000, 600, 0x02)
        val batch = TelemetryDecoders.decodeWorkoutSummaryBatch(p, now = now)
        assertEquals(listOf("Outdoor Run", "Cricket"), batch.map { it.type })
    }

    @Test
    fun zeroDurationRecordIsAStartMarkerOnlyWhenRecent() {
        val fresh = workoutRecord((now.epochSecond - 600).toInt(), 0, 0x0B, end = 0)
        val marker = TelemetryDecoders.decodeWorkoutStartMarker(fresh, now = now)
        assertNotNull(marker)
        assertEquals(CmfSport.CRICKET, marker!!.sport)
        assertTrue(TelemetryDecoders.decodeWorkoutSummaryBatch(fresh, now = now).isEmpty())

        val stale = workoutRecord((now.epochSecond - 3 * 86400).toInt(), 0, 0x0B, end = 0)
        assertNull(TelemetryDecoders.decodeWorkoutStartMarker(stale, now = now))
        val finished = workoutRecord((now.epochSecond - 600).toInt(), 300, 0x0B)
        assertNull(TelemetryDecoders.decodeWorkoutStartMarker(finished, now = now))
    }

    @Test
    fun workoutGpsDecodes12ByteRecordsWithLongitudeFirstAndDropsInvalidPoints() {
        val validTs = 1_763_999_000
        val b = le(24)
            .putInt(validTs)
            .putInt(775_945_627)  // 77.5945627 deg lon
            .putInt(129_715_987)  // 12.9715987 deg lat
            .putInt(validTs + 5)
            .putInt(0)            // zero lon+lat rejected
            .putInt(0)
        val points = TelemetryDecoders.decodeWorkoutGpsBatch(b.array(), now = now)
        assertEquals(1, points.size)
        assertEquals(12.9715987, points.single().latitude, 1e-6)
        assertEquals(77.5945627, points.single().longitude, 1e-6)
    }

    // ---------------------------------------------------------------- pairing QR

    @Test
    fun pairingQrExtractsMacFromCommonFormats() {
        assertEquals("3C:B0:ED:3F:BA:70", PairingQr.extractMac("3C:B0:ED:3F:BA:70"))
        assertEquals("3C:B0:ED:3F:BA:70", PairingQr.extractMac("https://example.invalid/pair?mac=3cb0ed3fba70&n=CMF"))
        assertEquals("3C:B0:ED:3F:BA:70", PairingQr.extractMac("CMF Watch Pro 2|3C-B0-ED-3F-BA-70|v1"))
        assertEquals("3C:B0:ED:3F:BA:70", PairingQr.extractMac("addr%3D3C%3AB0%3AED%3A3F%3ABA%3A70"))
        assertEquals("C7:01:02:03:04:05", PairingQr.extractMac("ble:C7:01:02:03:04:05")) // random static address
    }

    @Test
    fun pairingQrRejectsTextWithoutAnAddress() {
        assertNull(PairingQr.extractMac("https://nothing.tech/download"))
        assertNull(PairingQr.extractMac("00:00:00:00:00:00"))
        assertNull(PairingQr.extractMac("serial 1234567890123456")) // 16 hex digits, not 12
        assertFalse(PairingQr.extractMac("") != null)
    }

    @Test
    fun sportLinkageDataDecodesHardwareFramesForHrCaloriesStepsAndDistance() {
        fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        val walk = TelemetryDecoders.decodeSportLinkageData(hex("450000000000110000000a0000000000000000"))
        assertNotNull(walk)
        assertEquals(69, walk!!.hr)
        assertEquals(0, walk.caloriesKcal)
        assertEquals(17, walk.steps)
        assertEquals(10, walk.distanceMeters)

        val cricket = TelemetryDecoders.decodeSportLinkageData(hex("5d000200000000000000000000000000000000"))
        assertNotNull(cricket)
        assertEquals(93, cricket!!.hr)
        assertEquals(2, cricket.caloriesKcal)
        assertEquals(0, cricket.steps)
        assertEquals(0, cricket.distanceMeters)

        val preLock = TelemetryDecoders.decodeSportLinkageData(hex("0000000000000f000000000000000000000000"))
        assertNotNull(preLock)
        assertNull(preLock!!.hr)
        assertEquals(15, preLock.steps)
    }

    @Test
    fun treadmillDoesNotTrackDistanceSpeedOrPace() {
        assertFalse(CmfSport.TREADMILL.tracksDistance)

        val treadmill = TelemetryDecoders.decodeWorkoutSummary(
            workoutRecord(1_700_000_000, 1200, CmfSport.TREADMILL.id, dist = 3500, kcal = 180, avg = 138, max = 160),
            now = now
        )!!
        assertEquals("Treadmill", treadmill.type)
        assertEquals(1200, treadmill.durationSeconds)
        assertEquals(180, treadmill.caloriesKcal)
        assertEquals(0f, treadmill.distanceKm, 0f)
        assertEquals(0, treadmill.avgPaceSec)
        assertNull(treadmill.watchAvgSpeedKmh)

        val dirtyLegacy = com.cmfwatch.companion.storage.SavedWorkout(
            type = "Treadmill",
            startTime = Instant.ofEpochSecond(1_700_000_000L),
            durationMinutes = 20,
            distanceKm = 2.4f,
            caloriesKcal = 180,
            avgHr = 138,
            maxHr = 160,
            avgPaceSec = 500,
            durationSeconds = 1200,
            sportCode = CmfSport.TREADMILL.id,
            watchAvgSpeedKmh = 7.2f
        )
        val repaired = com.cmfwatch.companion.storage.repairLegacyWorkout(dirtyLegacy)
        assertEquals(0f, repaired.distanceKm, 0f)
        assertEquals(0, repaired.avgPaceSec)
        assertNull(repaired.watchAvgSpeedKmh)
        assertEquals(180, repaired.caloriesKcal)
    }
}
