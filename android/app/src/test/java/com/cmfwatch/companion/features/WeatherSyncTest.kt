package com.cmfwatch.companion.features

import com.cmfwatch.companion.ble.WatchCommands
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherSyncTest {

    @Test
    fun builds199ByteSnapshotAndWmoLabels() {
        val today = WatchCommands.WeatherDay(
            conditionCode = WatchCommands.wmoToCmfCondition(1, isDay = true),
            tempC = 27,
            maxTempC = 30,
            minTempC = 19,
            humidity = 60,
            aqi = 35,
            uvIndex = 7,
            windSpeed = 11,
            sunriseEpochSec = 1_700_021_600L,
            sunsetEpochSec = 1_700_064_800L
        )
        val forecasts = List(6) { idx ->
            WatchCommands.WeatherDay(
                conditionCode = WatchCommands.wmoToCmfCondition(if (idx == 0) 61 else 0, isDay = true),
                tempC = 29,
                maxTempC = 29,
                minTempC = 18,
                humidity = 55
            )
        }
        val hourly = List(24) { h ->
            WatchCommands.WeatherHour(
                tempC = 20 + (h % 8),
                conditionCode = WatchCommands.wmoToCmfCondition(if (h < 12) 0 else 2, isDay = h < 12)
            )
        }

        val snap = WeatherSync.buildSnapshot(
            locationName = "Hyderabad",
            currentWmoCode = 1,
            today = today,
            forecasts = forecasts,
            hourly = hourly
        )
        assertEquals(199, snap.payload.size)
        assertEquals("Hyderabad", snap.status.locationName)
        assertEquals(27, snap.status.tempC)
        assertEquals("Mostly clear", snap.status.conditionLabel)
    }
}
