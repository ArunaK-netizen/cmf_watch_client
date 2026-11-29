package com.cmfwatch.companion.ble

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
    val UNIT_LENGTH = 0xFFFF to 0x9067
    val UNIT_TEMPERATURE = 0xFFFF to 0x9068
    val STANDING_REMINDER = 0x0060 to 0x0001
    val WATER_REMINDER = 0x0061 to 0x0001
    val CONTACTS = 0x00D5 to 0x0001
    val SPORTS = 0x00DC to 0x0001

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
        "com.samsung.android.dialer" to Icon.PHONE,
        "com.android.server.telecom" to Icon.PHONE
    )

    fun iconFor(packageName: String, isCall: Boolean = false, defaultSmsPackage: String? = null): Int = when {
        isCall -> Icon.PHONE
        packageName == defaultSmsPackage -> Icon.SMS
        else -> ICONS_BY_PACKAGE[packageName] ?: Icon.GENERIC
    }

    const val NOTIFICATION_TITLE_MAX_BYTES = 20
    const val NOTIFICATION_BODY_MAX_BYTES = 128

    /** [icon u8][0x00][time u32][title length u8][title][body] */
    fun notification(icon: Int, epochSeconds: Long, title: String, body: String): ByteArray {
        val t = truncateUtf8(title.trim(), NOTIFICATION_TITLE_MAX_BYTES)
        val b = truncateUtf8(body.trim(), NOTIFICATION_BODY_MAX_BYTES)
        return ByteBuffer.allocate(7 + t.size + b.size).order(ByteOrder.BIG_ENDIAN)
            .put(icon.toByte())
            .put(0)
            .putInt(epochSeconds.toInt())
            .put(t.size.toByte())
            .put(t)
            .put(b)
            .array()
    }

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
