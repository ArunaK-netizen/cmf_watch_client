package com.cmfwatch.companion.features

import com.cmfwatch.companion.ble.WatchCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

data class WeatherLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val subtitle: String = "",
    val autoDetected: Boolean = false
)

data class WeatherStatus(
    val locationName: String,
    val tempC: Int,
    val maxTempC: Int,
    val minTempC: Int,
    val conditionLabel: String,
    val updatedAtMs: Long,
    val error: String? = null
)

data class WeatherSnapshot(
    val status: WeatherStatus,
    val payload: ByteArray
)

/**
 * Fetches live 7-day + 24-hour weather and sunrise/sunset data from Open-Meteo (no API key)
 * and encodes it into the Watch Pro 2 `0xFFFF / 0x906B` payload.
 */
object WeatherSync {

    private const val USER_AGENT = "CMF-Companion-Android"
    private const val TIMEOUT_MS = 10_000

    suspend fun searchCities(query: String): List<WeatherLocation> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(q, "UTF-8")}&count=8&language=en&format=json"
        val json = JSONObject(get(url))
        val results = json.optJSONArray("results") ?: return@withContext emptyList()
        (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").ifBlank { return@mapNotNull null }
            val lat = o.optDouble("latitude", Double.NaN)
            val lon = o.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return@mapNotNull null
            val subtitle = listOfNotNull(
                o.optString("admin1").ifBlank { null },
                o.optString("country").ifBlank { null }
            ).joinToString(", ")
            WeatherLocation(name = name, latitude = lat, longitude = lon, subtitle = subtitle, autoDetected = false)
        }
    }

    suspend fun detectCityByIp(): WeatherLocation? = withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(get("https://ipwho.is/"))
            if (!o.optBoolean("success", true)) return@runCatching null
            val city = o.optString("city").ifBlank { return@runCatching null }
            val lat = o.optDouble("latitude", Double.NaN)
            val lon = o.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return@runCatching null
            val sub = listOfNotNull(
                o.optString("region").ifBlank { null },
                o.optString("country").ifBlank { null }
            ).joinToString(", ")
            WeatherLocation(city, lat, lon, sub, autoDetected = true)
        }.getOrNull() ?: runCatching {
            val o = JSONObject(get("https://ipapi.co/json/"))
            val city = o.optString("city").ifBlank { return@runCatching null }
            val lat = o.optDouble("latitude", Double.NaN)
            val lon = o.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return@runCatching null
            val sub = listOfNotNull(
                o.optString("region").ifBlank { null },
                o.optString("country_name").ifBlank { null }
            ).joinToString(", ")
            WeatherLocation(city, lat, lon, sub, autoDetected = true)
        }.getOrNull()
    }

    suspend fun fetch(location: WeatherLocation): WeatherSnapshot = coroutineScope {
        val forecastUrl = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${location.latitude}&longitude=${location.longitude}" +
            "&current=temperature_2m,relative_humidity_2m,is_day,weather_code,wind_speed_10m" +
            "&hourly=temperature_2m,relative_humidity_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max" +
            "&timeformat=unixtime&timezone=auto&forecast_days=7"
        val aqiUrl = "https://air-quality-api.open-meteo.com/v1/air-quality" +
            "?latitude=${location.latitude}&longitude=${location.longitude}&current=us_aqi"

        val forecastDeferred = async(Dispatchers.IO) { JSONObject(get(forecastUrl)) }
        val aqiDeferred = async(Dispatchers.IO) {
            runCatching {
                JSONObject(get(aqiUrl)).optJSONObject("current")?.optDouble("us_aqi")?.roundToInt() ?: 0
            }.getOrDefault(0)
        }

        val root = forecastDeferred.await()
        val aqi = aqiDeferred.await()
        parseForecast(root, aqi, location.name)
    }

    internal fun parseForecast(root: JSONObject, aqi: Int, locationName: String, nowSec: Long = System.currentTimeMillis() / 1000): WeatherSnapshot {
        val cur = root.optJSONObject("current") ?: throw IOException("Missing current weather")
        val curTemp = cur.optDouble("temperature_2m", 20.0).roundToInt()
        val curHum = cur.optInt("relative_humidity_2m", 50)
        val curIsDay = cur.optInt("is_day", 1) == 1
        val curWmo = cur.optInt("weather_code", 0)
        val curWind = cur.optDouble("wind_speed_10m", 0.0).roundToInt()
        val curCond = WatchCommands.wmoToCmfCondition(curWmo, isDay = curIsDay)

        val hourlyObj = root.optJSONObject("hourly")
        val hTimes = hourlyObj?.optJSONArray("time")
        val hTemps = hourlyObj?.optJSONArray("temperature_2m")
        val hHum = hourlyObj?.optJSONArray("relative_humidity_2m")
        val hCodes = hourlyObj?.optJSONArray("weather_code")
        val hIsDay = hourlyObj?.optJSONArray("is_day")

        val hourlyList = mutableListOf<WatchCommands.WeatherHour>()
        val dayHumidity = HashMap<Long, MutableList<Int>>()
        if (hTimes != null && hTemps != null && hCodes != null) {
            val startHour = (nowSec / 3600L) * 3600L
            for (i in 0 until hTimes.length()) {
                val ts = hTimes.optLong(i, 0L)
                val hum = hHum?.optInt(i, -1) ?: -1
                if (ts > 0 && hum in 0..100) {
                    val dayStart = ts - (ts % 86_400L)
                    dayHumidity.getOrPut(dayStart) { mutableListOf() }.add(hum)
                }
                if (ts >= startHour && hourlyList.size < 24) {
                    val ht = hTemps.optDouble(i, curTemp.toDouble()).roundToInt()
                    val hd = (hIsDay?.optInt(i, 1) ?: 1) == 1
                    val hc = WatchCommands.wmoToCmfCondition(hCodes.optInt(i, curWmo), isDay = hd)
                    hourlyList += WatchCommands.WeatherHour(tempC = ht, conditionCode = hc)
                }
            }
        }

        val dailyObj = root.optJSONObject("daily")
        val dTimes = dailyObj?.optJSONArray("time")
        val dCodes = dailyObj?.optJSONArray("weather_code")
        val dMax = dailyObj?.optJSONArray("temperature_2m_max")
        val dMin = dailyObj?.optJSONArray("temperature_2m_min")
        val dSunrise = dailyObj?.optJSONArray("sunrise")
        val dSunset = dailyObj?.optJSONArray("sunset")
        val dUv = dailyObj?.optJSONArray("uv_index_max")

        fun buildDay(i: Int, fallback: WatchCommands.WeatherDay?): WatchCommands.WeatherDay? {
            if (dTimes == null || i >= dTimes.length()) return fallback
            val dayTime = dTimes.optLong(i, 0L)
            val wmo = dCodes?.optInt(i, curWmo) ?: curWmo
            val maxT = dMax?.optDouble(i, curTemp.toDouble())?.roundToInt() ?: curTemp
            val minT = dMin?.optDouble(i, curTemp.toDouble())?.roundToInt() ?: curTemp
            val sr = dSunrise?.optLong(i, 0L) ?: 0L
            val ss = dSunset?.optLong(i, 0L) ?: 0L
            val uv = dUv?.optDouble(i, 0.0)?.roundToInt() ?: 0
            val avgHum = dayHumidity[dayTime - (dayTime % 86_400L)]
                ?.takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: curHum
            return WatchCommands.WeatherDay(
                conditionCode = if (i == 0) curCond else WatchCommands.wmoToCmfCondition(wmo, isDay = true),
                tempC = if (i == 0) curTemp else maxT,
                maxTempC = maxT,
                minTempC = minT,
                humidity = if (i == 0) curHum else avgHum,
                aqi = if (i == 0) aqi else 0,
                uvIndex = uv,
                windSpeed = if (i == 0) curWind else 0,
                sunriseEpochSec = sr,
                sunsetEpochSec = ss
            )
        }

        val today = buildDay(
            0,
            WatchCommands.WeatherDay(
                conditionCode = curCond,
                tempC = curTemp,
                maxTempC = curTemp,
                minTempC = curTemp,
                humidity = curHum,
                aqi = aqi,
                windSpeed = curWind
            )
        )!!
        val forecasts = (1..6).mapNotNull { i -> buildDay(i, null) }
        return buildSnapshot(locationName, curWmo, today, forecasts, hourlyList)
    }

    internal fun buildSnapshot(
        locationName: String,
        currentWmoCode: Int,
        today: WatchCommands.WeatherDay,
        forecasts: List<WatchCommands.WeatherDay>,
        hourly: List<WatchCommands.WeatherHour>
    ): WeatherSnapshot {
        val payload = WatchCommands.weather(today, forecasts, hourly, locationName)
        return WeatherSnapshot(
            status = WeatherStatus(
                locationName = locationName,
                tempC = today.tempC,
                maxTempC = today.maxTempC,
                minTempC = today.minTempC,
                conditionLabel = wmoLabel(currentWmoCode),
                updatedAtMs = System.currentTimeMillis()
            ),
            payload = payload
        )
    }

    fun wmoLabel(wmoCode: Int): String = when (wmoCode) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        56, 57, 66, 67 -> "Freezing rain"
        61, 63, 65 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Cloudy"
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = TIMEOUT_MS
        c.readTimeout = TIMEOUT_MS
        c.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
