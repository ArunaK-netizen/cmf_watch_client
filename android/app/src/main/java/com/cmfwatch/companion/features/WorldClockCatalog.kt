package com.cmfwatch.companion.features

import com.cmfwatch.companion.ble.WatchCommands
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Verified 125-city World Clock table for CMF Watch Pro 2 (`1.0.0.73`).
 *
 * The watch firmware (`0x906F` / `0x9083`) stores city names and base standard UTC offsets
 * (`standardOffsetSec`) internally indexed by numeric ID `1..125`, and receives dynamic DST
 * windows via `0x9083` (`WORLD_CLOCK_DST`).
 */
data class WorldClockCity(
    val id: Int,
    val name: String,
    val zoneId: String,
    val standardOffsetSec: Int
)

object WorldClockCatalog {

    val ALL: List<WorldClockCity> = listOf(
        WorldClockCity(1, "Abu Dhabi", "Asia/Dubai", 14400),
        WorldClockCity(2, "Adelaide", "Australia/Adelaide", 34200),
        WorldClockCity(3, "Algiers", "Africa/Algiers", 3600),
        WorldClockCity(4, "Edmonton", "America/Edmonton", -25200),
        WorldClockCity(5, "Alma-Ata", "Asia/Almaty", 18000),
        WorldClockCity(6, "Alaska", "America/Anchorage", -32400),
        WorldClockCity(7, "Amsterdam", "Europe/Amsterdam", 3600),
        WorldClockCity(8, "Ankara", "Europe/Istanbul", 10800),
        WorldClockCity(9, "Amman", "Asia/Amman", 10800),
        WorldClockCity(10, "Antananarivo", "Indian/Antananarivo", 10800),
        WorldClockCity(11, "Auckland", "Pacific/Auckland", 43200),
        WorldClockCity(12, "Oslo", "Europe/Oslo", 3600),
        WorldClockCity(13, "Baghdad", "Asia/Baghdad", 10800),
        WorldClockCity(14, "Paris", "Europe/Paris", 3600),
        WorldClockCity(15, "Brasilia", "America/Sao_Paulo", -10800),
        WorldClockCity(16, "Beijing", "Asia/Shanghai", 28800),
        WorldClockCity(17, "Beirut", "Asia/Beirut", 7200),
        WorldClockCity(18, "Berlin", "Europe/Berlin", 3600),
        WorldClockCity(19, "Budapest", "Europe/Budapest", 3600),
        WorldClockCity(20, "Bucharest", "Europe/Bucharest", 7200),
        WorldClockCity(21, "Prague", "Europe/Prague", 3600),
        WorldClockCity(22, "Brisbane", "Australia/Brisbane", 36000),
        WorldClockCity(23, "Brussels", "Europe/Brussels", 3600),
        WorldClockCity(24, "Buenos Aires", "America/Argentina/Buenos_Aires", -10800),
        WorldClockCity(25, "Chita", "Asia/Chita", 32400),
        WorldClockCity(26, "Darwin", "Australia/Darwin", 34200),
        WorldClockCity(27, "Dhaka", "Asia/Dhaka", 21600),
        WorldClockCity(28, "Tehran", "Asia/Tehran", 12600),
        WorldClockCity(29, "Dubai", "Asia/Dubai", 14400),
        WorldClockCity(30, "Tokyo", "Asia/Tokyo", 32400),
        WorldClockCity(31, "Dublin", "Europe/Dublin", 0),
        WorldClockCity(32, "Toronto", "America/Toronto", -18000),
        WorldClockCity(33, "Frankfurt", "Europe/Berlin", 3600),
        WorldClockCity(34, "Phoenix", "America/Phoenix", -25200),
        WorldClockCity(35, "Vladivostok", "Asia/Vladivostok", 36000),
        WorldClockCity(36, "Copenhagen", "Europe/Copenhagen", 3600),
        WorldClockCity(37, "Harare", "Africa/Harare", 7200),
        WorldClockCity(38, "Havana", "America/Havana", -18000),
        WorldClockCity(39, "Helsinki", "Europe/Helsinki", 7200),
        WorldClockCity(40, "Hanoi", "Asia/Ho_Chi_Minh", 25200),
        WorldClockCity(41, "Warsaw", "Europe/Warsaw", 3600),
        WorldClockCity(42, "Washington", "America/New_York", -18000),
        WorldClockCity(43, "Wellington", "Pacific/Auckland", 43200),
        WorldClockCity(44, "Kathmandu", "Asia/Kathmandu", 20700),
        WorldClockCity(45, "Caracas", "America/Caracas", -14400),
        WorldClockCity(46, "Kaliningrad", "Europe/Kaliningrad", 7200),
        WorldClockCity(47, "Kiev", "Europe/Kyiv", 7200),
        WorldClockCity(48, "Kuala Lumpur", "Asia/Kuala_Lumpur", 28800),
        WorldClockCity(49, "Phnom Penh", "Asia/Phnom_Penh", 25200),
        WorldClockCity(50, "Kingston", "America/Jamaica", -18000),
        WorldClockCity(51, "San Francisco", "America/Los_Angeles", -28800),
        WorldClockCity(52, "Kabul", "Asia/Kabul", 16200),
        WorldClockCity(53, "Cairo", "Africa/Cairo", 7200),
        WorldClockCity(54, "Cape Town", "Africa/Johannesburg", 7200),
        WorldClockCity(55, "Karachi", "Asia/Karachi", 18000),
        WorldClockCity(56, "Kamchatka", "Asia/Kamchatka", 43200),
        WorldClockCity(57, "Casablanca", "Africa/Casablanca", 0),
        WorldClockCity(58, "Khartoum", "Africa/Khartoum", 7200),
        WorldClockCity(59, "Kuwait", "Asia/Kuwait", 10800),
        WorldClockCity(60, "La Paz", "America/La_Paz", -14400),
        WorldClockCity(61, "Lagos", "Africa/Lagos", 3600),
        WorldClockCity(62, "Reykjavík", "Atlantic/Reykjavik", 0),
        WorldClockCity(63, "Lima", "America/Lima", -18000),
        WorldClockCity(64, "Lisbon", "Europe/Lisbon", 0),
        WorldClockCity(65, "Riyadh", "Asia/Riyadh", 10800),
        WorldClockCity(66, "Rio de Janeiro", "America/Sao_Paulo", -10800),
        WorldClockCity(67, "London", "Europe/London", 0),
        WorldClockCity(68, "Rome", "Europe/Rome", 3600),
        WorldClockCity(69, "Los Angeles", "America/Los_Angeles", -28800),
        WorldClockCity(70, "Madrid", "Europe/Madrid", 3600),
        WorldClockCity(71, "Magadan", "Asia/Magadan", 39600),
        WorldClockCity(72, "Managua", "America/Managua", -21600),
        WorldClockCity(73, "Bangkok", "Asia/Bangkok", 25200),
        WorldClockCity(74, "Manila", "Asia/Manila", 28800),
        WorldClockCity(75, "Muscat", "Asia/Muscat", 14400),
        WorldClockCity(76, "Montevideo", "America/Montevideo", -10800),
        WorldClockCity(77, "Mumbai", "Asia/Kolkata", 19800),
        WorldClockCity(78, "Monterrey", "America/Monterrey", -28800),
        WorldClockCity(79, "Minsk", "Europe/Minsk", 10800),
        WorldClockCity(80, "Moscow", "Europe/Moscow", 10800),
        WorldClockCity(81, "Mexico City", "America/Mexico_City", -21600),
        WorldClockCity(82, "Nassau", "America/Nassau", -18000),
        WorldClockCity(83, "Nairobi", "Africa/Nairobi", 10800),
        WorldClockCity(84, "New York", "America/New_York", -18000),
        WorldClockCity(85, "Pyongyang", "Asia/Pyongyang", 32400),
        WorldClockCity(86, "Perth", "Australia/Perth", 28800),
        WorldClockCity(87, "Praia", "Atlantic/Cape_Verde", -3600),
        WorldClockCity(88, "Geneva", "Europe/Zurich", 3600),
        WorldClockCity(89, "Zagreb", "Europe/Zagreb", 3600),
        WorldClockCity(90, "Samara", "Europe/Samara", 14400),
        WorldClockCity(91, "Saint Petersburg", "Europe/Moscow", 10800),
        WorldClockCity(92, "Christmas Island (Kiritimati)", "Indian/Christmas", 25200),
        WorldClockCity(93, "Santiago", "America/Santiago", -14400),
        WorldClockCity(94, "San Juan", "America/Puerto_Rico", -14400),
        WorldClockCity(95, "San Salvador", "America/El_Salvador", -21600),
        WorldClockCity(96, "Seoul", "Asia/Seoul", 32400),
        WorldClockCity(97, "Stockholm", "Europe/Stockholm", 3600),
        WorldClockCity(98, "Sofia", "Europe/Sofia", 7200),
        WorldClockCity(99, "Suva", "Pacific/Fiji", 43200),
        WorldClockCity(100, "Taipei", "Asia/Taipei", 28800),
        WorldClockCity(101, "Tallinn", "Europe/Tallinn", 7200),
        WorldClockCity(102, "Honolulu", "Pacific/Honolulu", -36000),
        WorldClockCity(103, "Tegucigalpa", "America/Tegucigalpa", -21600),
        WorldClockCity(104, "Guatemala", "America/Guatemala", -21600),
        WorldClockCity(105, "Vienna", "Europe/Vienna", 3600),
        WorldClockCity(106, "Windhoek", "Africa/Windhoek", 7200),
        WorldClockCity(107, "Vancouver", "America/Vancouver", -28800),
        WorldClockCity(108, "Winnipeg", "America/Winnipeg", -21600),
        WorldClockCity(109, "Hong Kong", "Asia/Hong_Kong", 28800),
        WorldClockCity(110, "New Delhi", "Asia/Kolkata", 19800),
        WorldClockCity(111, "Sydney", "Australia/Sydney", 36000),
        WorldClockCity(112, "Singapore", "Asia/Singapore", 28800),
        WorldClockCity(113, "Novosibirsk", "Asia/Novosibirsk", 25200),
        WorldClockCity(114, "Addis Ababa", "Africa/Addis_Ababa", 10800),
        WorldClockCity(115, "Athens", "Europe/Athens", 7200),
        WorldClockCity(116, "Aden", "Asia/Aden", 10800),
        WorldClockCity(117, "Jakarta", "Asia/Jakarta", 25200),
        WorldClockCity(118, "Yangon", "Asia/Yangon", 23400),
        WorldClockCity(119, "Asunción", "America/Asuncion", -14400),
        WorldClockCity(120, "Atlanta", "America/New_York", -18000),
        WorldClockCity(121, "Jerusalem", "Asia/Jerusalem", 7200),
        WorldClockCity(122, "Irkutsk", "Asia/Irkutsk", 28800),
        WorldClockCity(123, "Islamabad", "Asia/Karachi", 18000),
        WorldClockCity(124, "Istanbul", "Europe/Istanbul", 10800),
        WorldClockCity(125, "Chicago", "America/Chicago", -21600),
    )

    private val BY_ID: Map<Int, WorldClockCity> = ALL.associateBy { it.id }

    private val POPULAR_IDS = listOf(67, 84, 30, 29, 110, 112, 111, 14, 18, 109)

    fun byId(id: Int): WorldClockCity? = BY_ID[id]

    fun popularCities(): List<WorldClockCity> = POPULAR_IDS.mapNotNull(::byId)

    fun search(query: String): List<WorldClockCity> {
        val q = query.trim().lowercase()
        val sorted = ALL.sortedBy { it.name }
        if (q.isEmpty()) return sorted
        return sorted.filter {
            it.name.lowercase().contains(q) || it.zoneId.lowercase().contains(q)
        }
    }

    /** Computes current/next DST correction (`0x9083`) so the watch shows exact local wall time. */
    fun computeDstSpec(city: WorldClockCity, now: Instant = Instant.now()): WatchCommands.WorldClockDstSpec {
        val zone = runCatching { ZoneId.of(city.zoneId) }.getOrNull()
            ?: return WatchCommands.WorldClockDstSpec(city.id)
        val rules = zone.rules
        val currentOffsetSec = rules.getOffset(now).totalSeconds
        val currentDelta = currentOffsetSec - city.standardOffsetSec

        val prev = rules.previousTransition(now)
        val next = rules.nextTransition(now)
        return when {
            currentDelta != 0 -> {
                val startSec = prev?.instant?.epochSecond ?: (now.epochSecond - 86_400L)
                val endSec = next?.instant?.epochSecond ?: (now.epochSecond + 180L * 86_400L)
                WatchCommands.WorldClockDstSpec(city.id, currentDelta, startSec, endSec)
            }
            next != null -> {
                val dstOffsetAfter = next.offsetAfter.totalSeconds - city.standardOffsetSec
                if (dstOffsetAfter != 0) {
                    val afterNext = rules.nextTransition(next.instant.plusSeconds(1))
                    val endSec = afterNext?.instant?.epochSecond ?: (next.instant.epochSecond + 180L * 86_400L)
                    WatchCommands.WorldClockDstSpec(city.id, dstOffsetAfter, next.instant.epochSecond, endSec)
                } else {
                    WatchCommands.WorldClockDstSpec(city.id)
                }
            }
            else -> WatchCommands.WorldClockDstSpec(city.id)
        }
    }

    fun formatLocalTime(city: WorldClockCity, is24Hour: Boolean, now: Instant = Instant.now()): String {
        val zone = runCatching { ZoneId.of(city.zoneId) }.getOrDefault(ZoneOffset.UTC)
        val zdt = ZonedDateTime.ofInstant(now, zone)
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        return zdt.format(DateTimeFormatter.ofPattern(pattern))
    }

    fun formatRelativeOffset(city: WorldClockCity, now: Instant = Instant.now()): String {
        val cityZone = runCatching { ZoneId.of(city.zoneId) }.getOrDefault(ZoneOffset.UTC)
        val localOffset = ZoneId.systemDefault().rules.getOffset(now).totalSeconds
        val cityOffset = cityZone.rules.getOffset(now).totalSeconds
        val diffMin = (cityOffset - localOffset) / 60
        if (diffMin == 0) return "Same time"
        val sign = if (diffMin > 0) "+" else "-"
        val absMin = abs(diffMin)
        val h = absMin / 60
        val m = absMin % 60
        val hrsStr = if (m == 0) "$h h" else "$h h $m m"
        val dayNote = when {
            ZonedDateTime.ofInstant(now, cityZone).toLocalDate().isAfter(ZonedDateTime.ofInstant(now, ZoneId.systemDefault()).toLocalDate()) -> " · Tomorrow"
            ZonedDateTime.ofInstant(now, cityZone).toLocalDate().isBefore(ZonedDateTime.ofInstant(now, ZoneId.systemDefault()).toLocalDate()) -> " · Yesterday"
            else -> ""
        }
        return "$sign$hrsStr$dayNote"
    }
}
