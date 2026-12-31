package com.cmfwatch.companion.features

import android.content.Context
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Shared unit-conversion and formatting helpers supporting independent distance (km/m vs mi/ft)
 * and temperature (°C vs °F) preferences matching the watch's separate `0x9067`/`0x9068` settings.
 */
object AppUnits {

    const val KM_TO_MILES = 0.621371f
    const val METERS_TO_FEET = 3.28084f

    fun isDistanceMetric(context: Context): Boolean =
        WatchSettingsStore.getInstance(context).settings.value.effectiveDistanceMetric()

    fun isTemperatureMetric(context: Context): Boolean =
        WatchSettingsStore.getInstance(context).settings.value.effectiveTemperatureMetric()

    fun kmToMiles(km: Float): Float = km * KM_TO_MILES

    fun milesToKm(miles: Float): Float = miles / KM_TO_MILES

    fun kmhToMph(kmh: Float): Float = kmh * KM_TO_MILES

    fun celsiusToFahrenheit(celsius: Int): Int = (celsius * 9f / 5f + 32f).roundToInt()

    fun distanceUnitLabel(distanceMetric: Boolean): String = if (distanceMetric) "km" else "mi"

    fun speedUnitLabel(distanceMetric: Boolean): String = if (distanceMetric) "km/h" else "mph"

    fun paceUnitLabel(distanceMetric: Boolean): String = if (distanceMetric) "/km" else "/mi"

    fun tempUnitLabel(tempMetric: Boolean): String = if (tempMetric) "°C" else "°F"

    fun displayDistanceValue(km: Float, distanceMetric: Boolean): Float =
        if (distanceMetric) km else kmToMiles(km)

    fun formatDistanceNumber(km: Float, distanceMetric: Boolean, decimals: Int = 2): String =
        String.format(Locale.US, "%.${decimals}f", displayDistanceValue(km, distanceMetric))

    fun formatDistance(km: Float, distanceMetric: Boolean, decimals: Int = 2): String =
        "${formatDistanceNumber(km, distanceMetric, decimals)} ${distanceUnitLabel(distanceMetric)}"

    fun formatShortDistanceMeters(meters: Int, distanceMetric: Boolean): Pair<String, String> =
        if (distanceMetric) {
            if (meters >= 1000) String.format(Locale.US, "%.2f", meters / 1000f) to "km"
            else meters.toString() to "m"
        } else {
            val miles = meters / 1609.344f
            if (miles >= 0.1f) String.format(Locale.US, "%.2f", miles) to "mi"
            else (meters * METERS_TO_FEET).roundToInt().toString() to "ft"
        }

    fun formatSpeed(kmh: Double, distanceMetric: Boolean, decimals: Int = 2): String {
        val value = if (distanceMetric) kmh else kmh * KM_TO_MILES
        return String.format(Locale.US, "%.${decimals}f %s", value, speedUnitLabel(distanceMetric))
    }

    fun paceSeconds(secondsPerKm: Double, distanceMetric: Boolean): Int {
        val raw = if (distanceMetric) secondsPerKm else secondsPerKm / KM_TO_MILES
        return raw.roundToInt().coerceAtLeast(0)
    }

    fun formatPace(secondsPerKm: Double, distanceMetric: Boolean): String {
        val secs = paceSeconds(secondsPerKm, distanceMetric)
        return String.format(Locale.US, "%d:%02d %s", secs / 60, secs % 60, paceUnitLabel(distanceMetric))
    }

    fun formatPaceCompact(secondsPerKm: Double, distanceMetric: Boolean): String {
        val secs = paceSeconds(secondsPerKm, distanceMetric)
        return String.format(Locale.US, "%d'%02d\"%s", secs / 60, secs % 60, paceUnitLabel(distanceMetric))
    }

    fun displayTemp(celsius: Int, tempMetric: Boolean): Int =
        if (tempMetric) celsius else celsiusToFahrenheit(celsius)

    fun formatTemp(celsius: Int, tempMetric: Boolean, includeUnit: Boolean = true): String {
        val value = displayTemp(celsius, tempMetric)
        return if (includeUnit) "$value${tempUnitLabel(tempMetric)}" else "$value°"
    }
}
