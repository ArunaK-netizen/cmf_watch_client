package com.cmfwatch.companion.ble

import com.cmfwatch.companion.features.WatchWidgetCard
import com.cmfwatch.companion.features.WatchWidgetCatalog
import com.cmfwatch.companion.features.WatchWidgetConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Opcodes and payload builders for phone → watch commands.
 *
 * Every layout here matches the byte formats documented by Gadgetbridge's CMF Watch Pro support
 * (protocol facts only; this is an independent implementation). All multi-byte fields are
 * big-endian. Commands whose payload is unknown are deliberately absent.
 */
object WatchCommands {

    val NOTIFICATION = 0x0065 to 0x0001
    val MUSIC_INFO = 0xFFFF to 0x905C
    val ALARMS = 0x0063 to 0x0001
    val GOALS = 0x005E to 0x0001
    val MONITORING = 0x009B to 0x0001
    val HEART_ALERTS = 0xFFFF to 0x9059
    val WRIST_RAISE = 0x0062 to 0x0001
    val TIME_FORMAT = 0x005F to 0x0001
    val DO_NOT_DISTURB = 0x0099 to 0x0001
    val CALL_REMINDER = 0xFFFF to 0x9066
    val UNIT_LENGTH = 0xFFFF to 0x9067
    val UNIT_TEMPERATURE = 0xFFFF to 0x9068
    val SLEEP_TARGET = 0xFFFF to 0x9074
    val SPORT_DETECTION = 0xFFFF to 0x907A
    val STANDING_REMINDER = 0x0060 to 0x0001
    val WATER_REMINDER = 0x0061 to 0x0001
    val CONTACTS = 0x00D5 to 0x0001
    val SPORTS = 0x00DC to 0x0001
    val WEATHER = 0xFFFF to 0x906B
    val WORLD_CLOCK = 0xFFFF to 0x906F
    val WORLD_CLOCK_DST = 0xFFFF to 0x9083
    val FEMALE_CYCLE = 0xFFFF to 0x9071
    val TASK_REMINDER = 0xFFFF to 0x9072
    val QUICK_REPLY_SYNC = 0xFFFF to 0x9073
    val QUICK_REPLY_RESULT = 0xFFFF to 0x906E
    val QUICK_CARDS = 0xFFFF to 0x906D
    val VITALITY_SW_SET = 0xFFFF to 0x9070
    val VITALITY_GET = 0xFFFF to 0x9079
    val GPS_PUSH = 0xFFFF to 0x906A
    val SPORT_LINKAGE_SET = 0xFFFF to 0x9076
    val SPORT_LINKAGE_GPS = 0xFFFF to 0x9077
    val SPORT_LINKAGE_DATA_GET = 0xFFFF to 0x9078

    // --------------------------------------------------------------------------------------
    // Notifications
    // --------------------------------------------------------------------------------------

    /** Icon codes the watch knows; anything else shows a generic bell. */
    object Icon {
        const val SMS = 0
        const val WHATSAPP = 8
        const val SNAPCHAT = 9
        const val WHATSAPP_BUSINESS = 10
        const val PHONE = 11
        const val TELEGRAM = 12
        const val MESSENGER = 13
        const val IMO = 14
        const val CALLAPP = 15
        const val FACEBOOK = 17
        const val INSTAGRAM = 18
        const val TIKTOK = 19
        const val LINE = 20
        const val DISCORD = 21
        const val GOOGLE_VOICE = 22
        const val GMAIL = 27
        const val OUTLOOK = 29
        const val GENERIC = 255
    }

    private val ICONS_BY_PACKAGE = mapOf(
        "com.whatsapp" to Icon.WHATSAPP,
        "com.whatsapp.w4b" to Icon.WHATSAPP_BUSINESS,
        "com.snapchat.android" to Icon.SNAPCHAT,
        "com.truecaller" to Icon.PHONE,
        "org.telegram.messenger" to Icon.TELEGRAM,
        "org.telegram.messenger.web" to Icon.TELEGRAM,
        "org.thunderdog.challegram" to Icon.TELEGRAM,
        "com.facebook.orca" to Icon.MESSENGER,
        "com.facebook.mlite" to Icon.MESSENGER,
        "com.imo.android.imoim" to Icon.IMO,
        "com.callapp.contacts" to Icon.CALLAPP,
        "com.facebook.katana" to Icon.FACEBOOK,
        "com.facebook.lite" to Icon.FACEBOOK,
        "com.instagram.android" to Icon.INSTAGRAM,
        "com.zhiliaoapp.musically" to Icon.TIKTOK,
        "com.ss.android.ugc.trill" to Icon.TIKTOK,
        "jp.naver.line.android" to Icon.LINE,
        "com.discord" to Icon.DISCORD,
        "com.google.android.apps.googlevoice" to Icon.GOOGLE_VOICE,
        "com.google.android.gm" to Icon.GMAIL,
        "com.microsoft.office.outlook" to Icon.OUTLOOK,
        "com.google.android.apps.messaging" to Icon.SMS,
        "com.samsung.android.messaging" to Icon.SMS,
        "com.android.mms" to Icon.SMS,
        "com.nothing.messaging" to Icon.SMS,
        "com.google.android.dialer" to Icon.PHONE,
        "com.android.dialer" to Icon.PHONE,
        "com.android.incallui" to Icon.PHONE,
        "com.samsung.android.dialer" to Icon.PHONE,
        "com.samsung.android.incallui" to Icon.PHONE,
        "com.android.server.telecom" to Icon.PHONE
    )

    fun iconFor(packageName: String, isCall: Boolean = false, defaultSmsPackage: String? = null): Int = when {
        isCall -> Icon.PHONE
        packageName == defaultSmsPackage -> Icon.SMS
        else -> ICONS_BY_PACKAGE[packageName] ?: Icon.GENERIC
    }

    const val NOTIFICATION_TITLE_MAX_BYTES = 20
    const val NOTIFICATION_BODY_MAX_BYTES = 128

    /**
     * `[icon u8][msg_flag u8][time u32][title length u8][title][body]`.
     * Bit 1 (`0x02`) of `msg_flag` enables Quick Reply on the watch (`app_073.bin` `0x10070e1a`).
     */
    fun notification(
        icon: Int,
        epochSeconds: Long,
        title: String,
        body: String,
        replyable: Boolean = false
    ): ByteArray {
        val t = truncateUtf8(title.trim(), NOTIFICATION_TITLE_MAX_BYTES)
        val b = truncateUtf8(body.trim(), NOTIFICATION_BODY_MAX_BYTES)
        return ByteBuffer.allocate(7 + t.size + b.size).order(ByteOrder.BIG_ENDIAN)
            .put(icon.toByte())
            .put(if (replyable) 0x02 else 0x00)
            .putInt(epochSeconds.toInt())
            .put(t.size.toByte())
            .put(t)
            .put(b)
            .array()
    }

    // --------------------------------------------------------------------------------------
    // Quick Replies (0xFFFF / 0x9073 sync, 0xFFFF / 0x906E phone->watch send status)
    // --------------------------------------------------------------------------------------

    const val MAX_QUICK_REPLIES = 10
    const val MAX_QUICK_REPLY_BYTES = 120

    /**
     * Verified against Watch Pro 2 fw 1.0.0.73 (`0x100cf718`):
     * `[0x01, count(<=10), { id(u8, 1..count), len(u16 LE), utf8 }...]`.
     */
    fun quickReplies(replies: List<String>): ByteArray {
        val clean = replies.mapNotNull { text ->
            val trimmed = text.trim()
            if (trimmed.isEmpty()) null else truncateUtf8(trimmed, MAX_QUICK_REPLY_BYTES)
        }.take(MAX_QUICK_REPLIES)
        val totalSize = 2 + clean.sumOf { 3 + it.size }
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0x01.toByte())
        buf.put(clean.size.toByte())
        clean.forEachIndexed { idx, bytes ->
            buf.put((idx + 1).toByte())
            buf.putShort(bytes.size.toShort())
            buf.put(bytes)
        }
        return buf.array()
    }

    /** Phone → watch result for a watch-triggered quick reply (`0xFFFF / 0x906E`): `0x00` = sent, `0x01` = failed. */
    fun quickReplyResult(success: Boolean): ByteArray = byteArrayOf(if (success) 0x00 else 0x01)

    // --------------------------------------------------------------------------------------
    // Music
    // --------------------------------------------------------------------------------------

    enum class PlayState(val code: Int) { NONE(0), PAUSED(1), PLAYING(2) }

    /** Watch → phone button codes (0xFFFF 0xA05D). */
    object MusicButton {
        const val PAUSE = 0x0001
        const val PLAY = 0x0101
        const val PREVIOUS = 0x0002
        const val NEXT = 0x0102
        const val VOLUME_DOWN = 0x0003
        const val VOLUME_UP = 0x0103
    }

    /** [state u8][volume u8][max volume u8][track: 64 bytes, zero padded][artist: 64 bytes] */
    fun musicInfo(state: PlayState, volume: Int, maxVolume: Int, track: String?, artist: String?): ByteArray {
        val t = truncateUtf8(track.orEmpty(), 63)
        val a = truncateUtf8(artist.orEmpty(), 63)
        return ByteBuffer.allocate(131)
            .put(state.code.toByte())
            .put(volume.coerceIn(0, 255).toByte())
            .put(maxVolume.coerceIn(0, 255).toByte())
            .put(t).put(ByteArray(64 - t.size))
            .put(a).put(ByteArray(64 - a.size))
            .array()
    }

    // --------------------------------------------------------------------------------------
    // Alarms
    // --------------------------------------------------------------------------------------

    /** Repeat-day bits; 0 means "once". */
    object Days {
        const val MON = 1
        const val TUE = 2
        const val WED = 4
        const val THU = 8
        const val FRI = 16
        const val SAT = 32
        const val SUN = 64
        const val WEEKDAYS = MON or TUE or WED or THU or FRI
        const val EVERY_DAY = WEEKDAYS or SAT or SUN
    }

    data class AlarmSpec(val hour: Int, val minute: Int, val enabled: Boolean, val repeatDays: Int)

    const val MAX_ALARMS = 5

    /**
     * 40 bytes per alarm: [seconds of day u32][index u8][enabled u8][repeat u8][0xFF][24 x 0][label 8 bytes].
     * The full list replaces whatever alarms the watch has.
     */
    fun alarms(list: List<AlarmSpec>): ByteArray {
        val buf = ByteBuffer.allocate(40 * list.size).order(ByteOrder.BIG_ENDIAN)
        list.forEachIndexed { i, a ->
            buf.putInt(a.hour.coerceIn(0, 23) * 3600 + a.minute.coerceIn(0, 59) * 60)
            buf.put(i.toByte())
            buf.put(if (a.enabled) 1 else 0)
            buf.put((a.repeatDays and Days.EVERY_DAY).toByte())
            buf.put(0xFF.toByte())
            buf.put(ByteArray(24))
            buf.put(ByteArray(8)) // labels are not shown on the watch
        }
        return buf.array()
    }

    // --------------------------------------------------------------------------------------
    // Settings
    // --------------------------------------------------------------------------------------

    /** [0][0][steps u16][0][0][distance metres u16][calories kcal u16] */
    fun goals(steps: Int, distanceMeters: Int, calories: Int): ByteArray =
        ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN)
            .put(0).put(0)
            .putShort(steps.coerceIn(1, 65_535).toShort())
            .put(0).put(0)
            .putShort(distanceMeters.coerceIn(1, 65_535).toShort())
            .putShort(calories.coerceIn(1, 65_535).toShort())
            .array()

    /**
     * Full Watch Pro 2 `motion_target_ability` payload (`0x005E to 0x0001`, verified in fw 1.0.0.73
     * `0x100ce544`):
     * `steps(u32 BE 2000..30000) | distance_m(u32 BE 1000..99000) | calories(u32 BE 100..5000) |
     *  sleepMinutes(u32 BE 360..720) | exerciseMinutes(u32 BE 30..90) | standHours(u8 6..16) | 6 x enableFlags(u8)`.
     */
    fun motionTargets(
        steps: Int,
        distanceMeters: Int,
        calories: Int,
        sleepMinutes: Int = 480,
        exerciseMinutes: Int = 45,
        standHours: Int = 12
    ): ByteArray = ByteBuffer.allocate(27).order(ByteOrder.BIG_ENDIAN)
        .putInt(steps.coerceIn(2_000, 30_000))
        .putInt(distanceMeters.coerceIn(1_000, 99_000))
        .putInt(calories.coerceIn(100, 5_000))
        .putInt(sleepMinutes.coerceIn(360, 720))
        .putInt(exerciseMinutes.coerceIn(30, 90))
        .put(standHours.coerceIn(6, 16).toByte())
        .put(1).put(1).put(1).put(1).put(1).put(1)
        .array()

    /**
     * Sleep duration target (`0xFFFF / 0x9074`, verified in fw 1.0.0.73 `0x100cfa8c`):
     * `[0x01, minutes u16 LE]` with firmware range 240..1440 min (4h..24h).
     */
    fun sleepTarget(minutes: Int): ByteArray {
        val m = minutes.coerceIn(240, 1440)
        return byteArrayOf(0x01, (m and 0xFF).toByte(), ((m ushr 8) and 0xFF).toByte())
    }

    /** Do Not Disturb master switch (`0x0099 to 0x0001`, verified in fw 1.0.0.73 `0x100d4f02`): `[0x01/0x00]`. */
    fun doNotDisturb(enabled: Boolean): ByteArray = byteArrayOf(if (enabled) 1 else 0)

    /** Watch Bluetooth HFP incoming call alert switch (`0xFFFF / 0x9066`): `[0x01, 0x01/0x00]`. */
    fun callReminder(enabled: Boolean): ByteArray = byteArrayOf(0x01, if (enabled) 0x01 else 0x00)

    /** Automatic workout detection toggle (`0xFFFF / 0x907A`, verified in fw 1.0.0.73 `0x100ce3fc`): `[0x01, 0x01/0x00]`. */
    fun sportDetection(enabled: Boolean): ByteArray = byteArrayOf(0x01, if (enabled) 1 else 0)

    enum class Monitor(val code: Int) { HEART_RATE(1), SPO2(2), STRESS(4) }

    fun monitoring(type: Monitor, enabled: Boolean): ByteArray = byteArrayOf(type.code.toByte(), if (enabled) 1 else 0)

    /**
     * Heart-rate / SpO₂ alerts. Thresholds of 0 mean "off". All off sends a single 0x00.
     */
    fun heartAlerts(lowBpm: Int, highBpm: Int, activeHighBpm: Int, lowSpo2: Int): ByteArray {
        if (lowBpm == 0 && highBpm == 0 && activeHighBpm == 0 && lowSpo2 == 0) return byteArrayOf(0)
        return byteArrayOf(
            1,
            lowBpm.coerceIn(0, 255).toByte(),
            (if (highBpm != 0) highBpm.coerceIn(0, 255) else 255).toByte(),
            (if (activeHighBpm != 0) activeHighBpm.coerceIn(0, 255) else 255).toByte(),
            lowSpo2.coerceIn(0, 100).toByte(),
            0, 0, 0, 0
        )
    }

    fun wristRaise(enabled: Boolean): ByteArray = byteArrayOf(if (enabled) 1 else 0)

    fun timeFormat(is24Hour: Boolean): ByteArray = byteArrayOf(if (is24Hour) 0 else 1)

    fun units(metric: Boolean): ByteArray = byteArrayOf(1, if (metric) 0 else 1)

    /**
     * Move / water reminders: [enabled u8][interval minutes u16][quiet start s-of-day u32][quiet end u32].
     * Quiet hours of 0/0 mean none.
     */
    fun reminder(enabled: Boolean, intervalMinutes: Int, quietStartMinutes: Int?, quietEndMinutes: Int?): ByteArray {
        val quiet = enabled && quietStartMinutes != null && quietEndMinutes != null
        return ByteBuffer.allocate(11).order(ByteOrder.BIG_ENDIAN)
            .put(if (enabled) 1 else 0)
            .putShort(intervalMinutes.coerceIn(30, 180).toShort())
            .putInt(if (quiet) quietStartMinutes!! * 60 else 0)
            .putInt(if (quiet) quietEndMinutes!! * 60 else 0)
            .array()
    }

    // --------------------------------------------------------------------------------------
    // Contacts and workout list
    // --------------------------------------------------------------------------------------

    const val MAX_CONTACTS = 10

    /** 57 bytes per contact: [name 32 bytes, zero padded][number 25 bytes, zero padded]. Replaces the list. */
    fun contacts(list: List<Pair<String, String>>): ByteArray {
        val buf = ByteBuffer.allocate(57 * list.size)
        list.forEach { (name, number) ->
            val n = truncateUtf8(name.trim(), 32)
            val digits = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
            val num = truncateUtf8(digits, 25)
            buf.put(n).put(ByteArray(32 - n.size))
            buf.put(num).put(ByteArray(25 - num.size))
        }
        return buf.array()
    }

    const val MAX_SPORTS = 36

    /** [count u8][sport code u8 ...] — the workouts shown on the watch, in this order. */
    fun sports(codes: List<Int>): ByteArray {
        val list = codes.distinct().take(MAX_SPORTS)
        return ByteArray(list.size + 1).also { b ->
            b[0] = list.size.toByte()
            list.forEachIndexed { i, c -> b[i + 1] = c.toByte() }
        }
    }

    // --------------------------------------------------------------------------------------
    // Weather (0xFFFF / 0x906B)
    // --------------------------------------------------------------------------------------

    /** Weather condition codes understood by the Watch Pro 2 UI. */
    object WeatherCondition {
        const val NONE = 0
        const val SUNNY = 1
        const val CLOUDY = 2
        const val OVERCAST = 3
        const val RAIN = 4
        const val SNOW = 5
        const val FOG = 6
        const val THUNDER = 9
        const val SLEET = 14
        const val HOT = 19
        const val COLD = 20
        const val WINDY = 21
        const val NIGHT_CLEAR = 22
        const val NIGHT_CLOUDY = 24
        const val PARTLY_CLOUDY = 26
    }

    data class WeatherDay(
        val conditionCode: Int,
        val tempC: Int,
        val maxTempC: Int,
        val minTempC: Int,
        val humidity: Int = 0,
        val aqi: Int = 0,
        val uvIndex: Int = 0,
        val windSpeed: Int = 0,
        val sunriseEpochSec: Long = 0,
        val sunsetEpochSec: Long = 0
    )

    data class WeatherHour(
        val tempC: Int,
        val conditionCode: Int
    )

    /** Maps WMO weather interpretation codes (used by Open-Meteo) to Watch Pro 2 icon codes. */
    fun wmoToCmfCondition(wmoCode: Int, isDay: Boolean = true): Int = when (wmoCode) {
        0 -> if (isDay) WeatherCondition.SUNNY else WeatherCondition.NIGHT_CLEAR
        1, 2 -> if (isDay) WeatherCondition.PARTLY_CLOUDY else WeatherCondition.NIGHT_CLOUDY
        3 -> WeatherCondition.OVERCAST
        45, 48 -> WeatherCondition.FOG
        51, 53, 55, 61, 63, 65, 80, 81, 82 -> WeatherCondition.RAIN
        56, 57, 66, 67 -> WeatherCondition.SLEET
        71, 73, 75, 77, 85, 86 -> WeatherCondition.SNOW
        95, 96, 99 -> WeatherCondition.THUNDER
        else -> if (isDay) WeatherCondition.CLOUDY else WeatherCondition.NIGHT_CLOUDY
    }

    /**
     * 199-byte Watch Pro 2 weather packet (`0xFFFF / 0x906B`, verified against Gadgetbridge):
     * - 7 days × 9 bytes (today + 6 forecasts, big-endian AQI; temps encoded as `°C + 100`)
     * - 24 hourly entries × 2 bytes (`°C + 100`, condition)
     * - 32-byte UTF-8 city name (truncated to 30 bytes, zero-padded to 32)
     * - 7 × (sunrise u32 LE, sunset u32 LE) epoch seconds
     */
    fun weather(
        today: WeatherDay,
        forecasts: List<WeatherDay>,
        hourly: List<WeatherHour>,
        location: String
    ): ByteArray {
        fun tempByte(c: Int): Byte = (c.coerceIn(-99, 155) + 100).toByte()
        fun putDay(buf: ByteBuffer, d: WeatherDay, useMaxAsCurrent: Boolean) {
            buf.put(d.conditionCode.coerceIn(0, 255).toByte())
            buf.put(tempByte(if (useMaxAsCurrent) d.maxTempC else d.tempC))
            buf.put(tempByte(d.maxTempC))
            buf.put(tempByte(d.minTempC))
            buf.put(d.humidity.coerceIn(0, 100).toByte())
            buf.putShort(d.aqi.coerceIn(0, 65_535).toShort())
            buf.put(d.uvIndex.coerceIn(0, 255).toByte())
            buf.put(d.windSpeed.coerceIn(0, 255).toByte())
        }

        val buf = ByteBuffer.allocate(199).order(ByteOrder.BIG_ENDIAN)
        putDay(buf, today, useMaxAsCurrent = false)
        for (i in 0 until 6) {
            val f = forecasts.getOrNull(i)
            if (f != null) {
                putDay(buf, f, useMaxAsCurrent = true)
            } else {
                buf.put(0).put(1).put(1).put(1).put(0).putShort(0).put(0).put(0)
            }
        }
        for (i in 0 until 24) {
            val h = hourly.getOrNull(i)
            if (h != null) {
                buf.put(tempByte(h.tempC))
                buf.put(h.conditionCode.coerceIn(0, 255).toByte())
            } else {
                buf.put(tempByte(today.tempC))
                buf.put(today.conditionCode.coerceIn(0, 255).toByte())
            }
        }
        val locBytes = truncateUtf8(location.trim().ifEmpty { "Local" }, 30)
        buf.put(locBytes)
        buf.put(ByteArray(32 - locBytes.size))

        buf.order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(today.sunriseEpochSec.toInt())
        buf.putInt(today.sunsetEpochSec.toInt())
        for (i in 0 until 6) {
            val f = forecasts.getOrNull(i)
            buf.putInt((f?.sunriseEpochSec ?: 0L).toInt())
            buf.putInt((f?.sunsetEpochSec ?: 0L).toInt())
        }
        return buf.array()
    }

    // --------------------------------------------------------------------------------------
    // World clock (0xFFFF / 0x906F) & DST (0xFFFF / 0x9083)
    // --------------------------------------------------------------------------------------

    const val MAX_WORLD_CLOCK_CITIES = 20
    const val MAX_CITY_ID = 125

    /**
     * Verified against Watch Pro 2 fw 1.0.0.73 (`0x100d0494`):
     * `[0x01, count, cityId_0(u16 LE), ...]`, max 20 cities, IDs 1..125.
     */
    fun worldClock(cityIds: List<Int>): ByteArray {
        val ids = cityIds.filter { it in 1..MAX_CITY_ID }.distinct().take(MAX_WORLD_CLOCK_CITIES)
        val buf = ByteBuffer.allocate(2 + ids.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0x01.toByte())
        buf.put(ids.size.toByte())
        ids.forEach { buf.putShort(it.toShort()) }
        return buf.array()
    }

    data class WorldClockDstSpec(
        val cityId: Int,
        val dstOffsetSeconds: Int = 0,
        val dstStartEpochSec: Long = 0L,
        val dstEndEpochSec: Long = 0L
    )

    /**
     * Verified against Watch Pro 2 fw 1.0.0.73 (`0x100d026a`):
     * `[0x01, count, { id(u16 LE), dstShiftSec(i16 LE), startUtc(u32 LE), endUtc(u32 LE) }...]`.
     */
    fun worldClockDst(entries: List<WorldClockDstSpec>): ByteArray {
        val list = entries.filter { it.cityId in 1..MAX_CITY_ID }.take(MAX_WORLD_CLOCK_CITIES)
        val buf = ByteBuffer.allocate(2 + list.size * 12).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0x01.toByte())
        buf.put(list.size.toByte())
        for (e in list) {
            buf.putShort(e.cityId.toShort())
            buf.putShort(e.dstOffsetSeconds.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            val validWindow = e.dstStartEpochSec >= MIN_FW_EPOCH_SEC && e.dstEndEpochSec > e.dstStartEpochSec
            buf.putInt(if (validWindow) e.dstStartEpochSec.toInt() else 0)
            buf.putInt(if (validWindow) e.dstEndEpochSec.toInt() else 0)
        }
        return buf.array()
    }

    // --------------------------------------------------------------------------------------
    // Women's health / cycle tracking (0xFFFF / 0x9071)
    // --------------------------------------------------------------------------------------

    private const val MIN_FW_EPOCH_SEC = 0x386cd300L // Firmware sanity floor (~year 2000)

    data class FemaleCycleSpec(
        val predictionEnabled: Boolean,
        val notificationsEnabled: Boolean = true,
        val periodStartAlert: Boolean = true,
        val periodStartNotifyDaysBefore: Int = 1,
        val ovulationAlert: Boolean = false,
        val ovulationNotifyDaysBefore: Int = 1,
        val fertileWindowAlert: Boolean = false,
        val fertileWindowNotifyDaysBefore: Int = 1,
        val periodLengthDays: Int = 5,
        val cycleLengthDays: Int = 28,
        val cycleStartEpochSec: Long,
        val markStartEpochSec: Long = 0L,
        val markEndEpochSec: Long = 0L
    )

    /**
     * 23-byte packet verified against Watch Pro 2 fw 1.0.0.73 (`0x100cfd20`):
     * `01 | pred | notify | cycleSw | cycleBefore | ovuSw | ovuBefore | fertileSw | fertileBefore |
     *  periodDays(2..15) | cycleDays(15..90) | cycleStart(u32 BE) | markStart(u32 BE) | markEnd(u32 BE)`.
     */
    fun femaleCycle(spec: FemaleCycleSpec): ByteArray {
        val startSec = spec.cycleStartEpochSec.coerceAtLeast(MIN_FW_EPOCH_SEC + 1L)
        // Firmware requires BOTH markStart and markEnd to be > 0x386cd300, or BOTH == 0.
        val hasMarkPair = spec.markStartEpochSec > MIN_FW_EPOCH_SEC && spec.markEndEpochSec > MIN_FW_EPOCH_SEC
        val markStart = if (hasMarkPair) spec.markStartEpochSec else 0L
        val markEnd = if (hasMarkPair) spec.markEndEpochSec else 0L

        val buf = ByteBuffer.allocate(23).order(ByteOrder.BIG_ENDIAN)
        buf.put(0x01.toByte())
        buf.put((if (spec.predictionEnabled) 1 else 0).toByte())
        buf.put((if (spec.notificationsEnabled) 1 else 0).toByte())
        buf.put((if (spec.periodStartAlert) 1 else 0).toByte())
        buf.put(spec.periodStartNotifyDaysBefore.coerceIn(0, 14).toByte())
        buf.put((if (spec.ovulationAlert) 1 else 0).toByte())
        buf.put(spec.ovulationNotifyDaysBefore.coerceIn(0, 14).toByte())
        buf.put((if (spec.fertileWindowAlert) 1 else 0).toByte())
        buf.put(spec.fertileWindowNotifyDaysBefore.coerceIn(0, 14).toByte())
        buf.put(spec.periodLengthDays.coerceIn(2, 15).toByte())
        buf.put(spec.cycleLengthDays.coerceIn(15, 90).toByte())
        buf.putInt(startSec.toInt())
        buf.putInt(markStart.toInt())
        buf.putInt(markEnd.toInt())
        return buf.array()
    }

    // --------------------------------------------------------------------------------------
    // Task / event reminders (0xFFFF / 0x9072)
    // --------------------------------------------------------------------------------------

    const val MAX_TASK_REMINDERS = 40
    const val MAX_TASK_REMINDER_BYTES = 150

    /** Repeat modes matched against Watch Pro 2 `tbb` table at `0x100e7db4`. */
    object ReminderRepeat {
        const val ONCE = 0
        const val DAILY = 1
        const val WEEKLY = 2
        const val MONTHLY = 3
        const val YEARLY = 4
        const val CUSTOM_WEEKDAYS = 5
    }

    data class TaskReminderSpec(
        val id: Int,
        val enabled: Boolean = true,
        val remindEpochSec: Long,
        val completed: Boolean = false,
        val repeatDaysMask: Int = 0,
        val repeatMode: Int = ReminderRepeat.ONCE,
        val title: String
    )

    /**
     * Verified against Watch Pro 2 fw 1.0.0.73 (`0x100cf3ac`):
     * `[0x01, count(<=40), { id(1), enabled(1), timestamp(u32 BE), completed(1), daysMask(1),
     *   mode(1), contentLen(1), utf8(<=150) }...]`.
     */
    fun taskReminders(reminders: List<TaskReminderSpec>): ByteArray {
        val list = reminders.take(MAX_TASK_REMINDERS)
        val encoded = list.map { r ->
            r to truncateUtf8(r.title.trim().ifEmpty { "Reminder" }, MAX_TASK_REMINDER_BYTES)
        }
        val totalSize = 2 + encoded.sumOf { (_, textBytes) -> 10 + textBytes.size }
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN)
        buf.put(0x01.toByte())
        buf.put(encoded.size.toByte())
        for ((index, pair) in encoded.withIndex()) {
            val (r, textBytes) = pair
            val safeId = if (r.id in 1..255) r.id else (index + 1)
            buf.put(safeId.toByte())
            buf.put((if (r.enabled) 1 else 0).toByte())
            buf.putInt(r.remindEpochSec.toInt())
            buf.put((if (r.completed) 1 else 0).toByte())
            buf.put((r.repeatDaysMask and 0x7F).toByte())
            buf.put(r.repeatMode.coerceIn(0, 5).toByte())
            buf.put(textBytes.size.toByte())
            buf.put(textBytes)
        }
        return buf.array()
    }

    // --------------------------------------------------------------------------------------
    // Connected GPS Push (0xFFFF / 0x906A & 0xFFFF / 0x9077)
    // Layout prefix: epoch_s u32 BE || lon_1e7 i32 BE || lat_1e7 i32 BE
    // --------------------------------------------------------------------------------------

    private fun allocateCoordBuffer(size: Int, epochSeconds: Long, longitude: Double, latitude: Double): ByteBuffer =
        ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
            .putInt((epochSeconds and 0xFFFFFFFFL).toInt())
            .putInt(Math.round(longitude * 1e7).toInt())
            .putInt(Math.round(latitude * 1e7).toInt())

    fun gpsPush(epochSeconds: Long, longitude: Double, latitude: Double): ByteArray =
        allocateCoordBuffer(16, epochSeconds, longitude, latitude)
            .putInt(0)
            .array()

    fun sportLinkageGps(
        epochSeconds: Long,
        longitude: Double,
        latitude: Double,
        speedCmPerSec: Int = 0,
        altitudeMeters: Int = 0,
        bearingDeg: Int = 0
    ): ByteArray =
        allocateCoordBuffer(24, epochSeconds, longitude, latitude)
            .putInt(speedCmPerSec)
            .putInt(altitudeMeters)
            .putInt(bearingDeg)
            .array()

    // --------------------------------------------------------------------------------------
    // Phone-triggered Workout Linkage (0xFFFF / 0x9076)
    // --------------------------------------------------------------------------------------

    enum class LinkageReplyKind {
        IDLE_OR_STOPPED,
        PREPARED,
        RUNNING,
        PAUSED,
        OTHER
    }

    object LinkageAction {
        const val PREPARE = 1
        const val START = 2
        const val PAUSE = 3
        const val RESUME = 4
        const val STOP = 5

        fun classifyReply(action: Int): LinkageReplyKind {
            val base = action and 0x7F
            return when {
                action == 0x80 || base == STOP -> LinkageReplyKind.IDLE_OR_STOPPED
                base == PREPARE -> LinkageReplyKind.PREPARED
                base == START || base == RESUME -> LinkageReplyKind.RUNNING
                base == PAUSE -> LinkageReplyKind.PAUSED
                else -> LinkageReplyKind.OTHER
            }
        }
    }

    /** Queries the active movement-linkage state (`[0x00]`). */
    fun sportLinkageQuery(): ByteArray = byteArrayOf(0x00)

    /** Queries the watch's live workout metrics (`0xFFFF / 0x9078`, replies with `0xA078`). */
    fun sportLinkageDataQuery(): ByteArray = byteArrayOf(0x00)

    /**
     * Controls a linked workout on the watch: `[initiator, sportCode, action]`.
     * `initiator = 1` for phone-initiated actions; `2` when acknowledging watch events.
     */
    fun sportLinkageControl(sportCode: Int, action: Int, initiator: Int = 1): ByteArray = byteArrayOf(
        initiator.coerceIn(0, 255).toByte(),
        sportCode.coerceIn(0, 255).toByte(),
        action.coerceIn(0, 255).toByte()
    )

    /** Queries watch Vitality / Active Score (`0xFFFF / 0x9079`, replies with `0xA079`). */
    fun vitalityGet(): ByteArray = byteArrayOf(0x00)

    /** Enables or disables Vitality tracking on the watch (`0xFFFF / 0x9070`). */
    fun vitalitySwitch(enabled: Boolean): ByteArray = byteArrayOf(0x01, if (enabled) 1 else 0)

    // --------------------------------------------------------------------------------------
    // Watch Widgets / Quick Cards (0xFFFF / 0x906D, verified in fw 1.0.0.73 0x100d0594)
    // --------------------------------------------------------------------------------------

    /** Queries the current watch widget cards and loop-scrolling setting (`[0x00]`). */
    fun quickCardsGet(): ByteArray = byteArrayOf(0x00)

    /**
     * Replaces the watch's widget cards (`[0x01, cycleScrolling(0/1), count(<=8), cards...]`).
     * Filters out invalid widget IDs and enforces the firmware 4-slot-per-card cap so the watch
     * never clears all screens due to a malformed layout.
     */
    fun quickCardsSet(config: WatchWidgetConfig): ByteArray {
        val validCards = config.cards.take(WatchWidgetCatalog.MAX_CARDS).mapNotNull { card ->
            when (card) {
                is WatchWidgetCard.FullView ->
                    card.takeIf { it.viewId in 1..0xFFFF }
                is WatchWidgetCard.Composite -> {
                    val kept = mutableListOf<com.cmfwatch.companion.features.WatchWidgetItem>()
                    var slots = 0
                    for (item in card.items) {
                        if (item.widgetId !in WatchWidgetCatalog.VALID_WIDGET_IDS) continue
                        val cost = WatchWidgetCatalog.slotCost(item.widgetId)
                        if (slots + cost > WatchWidgetCatalog.SLOTS_PER_CARD || kept.size >= 4) continue
                        slots += cost
                        kept += item
                    }
                    if (kept.isEmpty()) null else WatchWidgetCard.Composite(kept)
                }
            }
        }
        val size = 3 + validCards.sumOf { card ->
            when (card) {
                is WatchWidgetCard.FullView -> 3
                is WatchWidgetCard.Composite -> 2 + card.items.size * 2
            }
        }
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0x01)
        buf.put(if (config.cycleScrolling) 0x01 else 0x00)
        buf.put(validCards.size.toByte())
        for (card in validCards) {
            when (card) {
                is WatchWidgetCard.FullView -> {
                    buf.put(0x02)
                    buf.putShort(card.viewId.toShort())
                }
                is WatchWidgetCard.Composite -> {
                    buf.put(0x01)
                    buf.put(card.items.size.toByte())
                    for (item in card.items) {
                        buf.put(item.widgetId.toByte())
                        buf.put(item.paramId.coerceIn(0, 255).toByte())
                    }
                }
            }
        }
        return buf.array()
    }

    // --------------------------------------------------------------------------------------

    /** UTF-8 bytes of [text], cut to at most [maxBytes] without splitting a character. */
    fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return bytes
        var end = maxBytes
        // Step back over continuation bytes (10xxxxxx) so the cut lands on a character boundary.
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
        return bytes.copyOf(end)
    }
}
