package com.cmfwatch.companion.ui.export

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.storage.SavedWorkout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Locale

class WorkoutFileExporterTest {

    @Test
    fun buildsValidGpxWithLocaleIndependentDecimalsHrExtensionAndEscaping() {
        val prevLocale = Locale.getDefault()
        try {
            // Even in French locale, GPX coordinates must stay dot-separated.
            Locale.setDefault(Locale.FRANCE)
            val t0 = Instant.parse("2026-12-21T07:00:00Z")
            val workout = SavedWorkout(
                type = "Run & Sprint <AM>",
                sportCode = 0x02,
                startTime = t0,
                durationMinutes = 20,
                durationSeconds = 1200,
                distanceKm = 3.5f,
                caloriesKcal = 240,
                hasGps = true
            )
            val gps = listOf(
                WorkoutGpsPoint(t0, 12.971600, 77.594600),
                WorkoutGpsPoint(t0.plusSeconds(15), 12.972100, 77.595100)
            )
            val hr = listOf(
                HeartRateSample(t0.plusSeconds(5), 152, "0x00E0")
            )

            val xml = WorkoutFileExporter.buildGpxXml(workout, gps, hr)

            assertTrue(xml.contains("<name>Run &amp; Sprint &lt;AM&gt;</name>"))
            assertTrue(xml.contains("lat=\"12.971600\" lon=\"77.594600\""))
            assertFalse(xml.contains("12,971600"))
            assertTrue(xml.contains("<gpxtpx:hr>152</gpxtpx:hr>"))
            assertTrue(xml.contains("<type>running</type>"))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun buildsValidTcxForBothGpsAndIndoorHrOnlyWorkouts() {
        val t0 = Instant.parse("2026-12-21T08:00:00Z")
        val cycling = SavedWorkout(
            type = "Outdoor Cycling",
            sportCode = 0x05,
            startTime = t0,
            durationMinutes = 45,
            durationSeconds = 2700,
            distanceKm = 18.4f,
            caloriesKcal = 490,
            avgHr = 144,
            maxHr = 171
        )
        val gps = listOf(
            WorkoutGpsPoint(t0, 12.9000, 77.6000),
            WorkoutGpsPoint(t0.plusSeconds(10), 12.9010, 77.6010)
        )
        val gpsTcx = WorkoutFileExporter.buildTcxXml(cycling, gps, emptyList())
        assertTrue(gpsTcx.contains("<Activity Sport=\"Biking\">"))
        assertTrue(gpsTcx.contains("<DistanceMeters>18400.0</DistanceMeters>"))
        assertTrue(gpsTcx.contains("<LatitudeDegrees>12.900000</LatitudeDegrees>"))

        val indoor = SavedWorkout(
            type = "Treadmill",
            sportCode = 0x26,
            startTime = t0,
            durationMinutes = 30,
            durationSeconds = 1800,
            distanceKm = 4.2f,
            caloriesKcal = 310
        )
        val hrOnly = listOf(
            HeartRateSample(t0.plusSeconds(60), 138, "0x00E0"),
            HeartRateSample(t0.plusSeconds(120), 146, "0x00E0")
        )
        val indoorTcx = WorkoutFileExporter.buildTcxXml(indoor, emptyList(), hrOnly)
        assertTrue(indoorTcx.contains("<Activity Sport=\"Running\">"))
        // Treadmill does not fabricate distance
        assertTrue(indoorTcx.contains("<DistanceMeters>0.0</DistanceMeters>"))
        assertTrue(indoorTcx.contains("<HeartRateBpm><Value>146</Value></HeartRateBpm>"))
        assertFalse(indoorTcx.contains("<Position>"))
    }
}
