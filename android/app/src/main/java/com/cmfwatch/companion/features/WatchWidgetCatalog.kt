package com.cmfwatch.companion.features

import com.cmfwatch.companion.domain.models.CmfSport

data class WatchWidgetItem(
    val widgetId: Int,
    val paramId: Int = 0
)

sealed interface WatchWidgetCard {
    data class Composite(val items: List<WatchWidgetItem>) : WatchWidgetCard
    data class FullView(val viewId: Int) : WatchWidgetCard
}

data class WatchWidgetConfig(
    val cycleScrolling: Boolean = false,
    val cards: List<WatchWidgetCard> = emptyList()
)

data class WatchWidgetOption(
    val widgetId: Int,
    val title: String,
    val family: String,
    val sizeSlots: Int,
    val supportsSportParam: Boolean = false
)

/**
 * Verified Watch Pro 2 firmware `1.0.0.73` widget registry (`wgt_reg` `0x101EFC88`, ids `1..98`,
 * excluding NULL entry `64`). Every card on the watch holds either a full-width app view
 * (`type=2`) or up to 4 slots of composite widgets (`type=1`: wide = 2 slots, compact = 1 slot).
 */
object WatchWidgetCatalog {

    const val MAX_CARDS = 7
    const val SLOTS_PER_CARD = 4

    /** Widget IDs verified to exist in Watch Pro 2 `wgt_reg` (`1..98`, excluding `64 = NULL`). */
    val VALID_WIDGET_IDS: Set<Int> = ((1..98).toSet() - 64)

    /** Wide widgets (`sizeClass = 3`, 2 slots of 4 on a screen). */
    val WIDE_WIDGET_IDS: Set<Int> = setOf(
        1, 7, 13, 19, 25, 31, 37, 43, 49, 54, 72, 77, 82, 87, 92, 93, 94, 95, 96, 97, 98
    )

    fun slotCost(widgetId: Int): Int = if (widgetId in WIDE_WIDGET_IDS) 2 else 1

    fun slotsUsed(items: List<WatchWidgetItem>): Int = items.sumOf { slotCost(it.widgetId) }

    fun isSportWidget(widgetId: Int): Boolean = widgetId in 87..91

    fun widgetAssetFile(widgetId: Int): String? = when (widgetId) {
        in 1..6 -> "steps$widgetId.png"
        in 7..12 -> "calories${widgetId - 6}.png"
        in 13..18 -> "stands${widgetId - 12}.png"
        in 19..24 -> "exercise${widgetId - 18}.png"
        in 25..30 -> "heartRate${widgetId - 24}.png"
        in 31..36 -> "bloodOxy${widgetId - 30}.png"
        in 37..42 -> "stress${widgetId - 36}.png"
        in 43..48 -> "sleep${widgetId - 42}.png"
        in 49..53 -> "weather${widgetId - 48}.png"
        in 54..58 -> "timer${widgetId - 53}.png"
        in 59..62 -> "breathing${widgetId - 58}.png"
        63 -> "stopWatch1.png"
        65 -> "stopWatch3.png"
        66 -> "stopWatch4.png"
        67 -> "stopWatch5.png"
        in 68..71 -> "battery${widgetId - 67}.png"
        in 72..76 -> "recent${widgetId - 71}.png"
        in 77..81 -> "contacts${widgetId - 76}.png"
        in 82..86 -> "dial${widgetId - 81}.png"
        in 87..91 -> "sport${widgetId - 86}.png"
        92 -> "concierto1.png"
        93 -> "goal1.png"
        94 -> "activeScore1.png"
        95 -> "cycle1.png"
        96 -> "cycle2.png"
        97, 98 -> "weather6.png"
        else -> null
    }

    fun styleLabel(widgetId: Int): String = when (widgetId) {
        1, 7, 13, 19, 25, 31, 37, 43, 49, 54, 72, 77, 82, 87, 92, 93, 94, 95, 96, 97, 98 -> "Wide"
        2, 8, 14, 20, 26, 32, 38, 44, 50, 55, 59, 63, 68, 73, 78, 83, 88 -> "Circle"
        3, 9, 15, 21, 27, 33, 39, 45, 51, 56, 60, 65, 69, 74, 79, 84, 89 -> "Tile"
        4, 10, 16, 22, 28, 34, 40, 46 -> "Chart tile"
        5, 11, 17, 23, 29, 35, 41, 47, 52, 57, 61, 66, 70, 75, 80, 85, 90 -> "Orange circle"
        6, 12, 18, 24, 30, 36, 42, 48, 53, 58, 62, 67, 71, 76, 81, 86, 91 -> "Orange tile"
        else -> if (widgetId in WIDE_WIDGET_IDS) "Wide" else "Compact"
    }

    fun familyName(widgetId: Int): String = when (widgetId) {
        in 1..6 -> "Steps"
        in 7..12 -> "Calories"
        in 13..18 -> "Stand"
        in 19..24 -> "Active minutes"
        in 25..30 -> "Heart rate"
        in 31..36 -> "SpO₂"
        in 37..42 -> "Stress"
        in 43..48 -> "Sleep"
        97, 98 -> "4-day weather"
        in 49..53 -> "Weather"
        in 54..58 -> "Timer"
        in 59..62 -> "Breathing"
        63, in 65..67 -> "Stopwatch"
        in 68..71 -> "Battery"
        in 72..76 -> "Call recents"
        in 77..81 -> "Contacts"
        in 82..86 -> "Dial pad"
        in 87..91 -> "Quick workout"
        92 -> "Music"
        93 -> "Activity rings"
        94 -> "Active score"
        95, 96 -> "Women's health"
        else -> "Widget #$widgetId"
    }

    fun describeItem(item: WatchWidgetItem): String {
        val base = familyName(item.widgetId)
        val sportSuffix = if (isSportWidget(item.widgetId) && item.paramId > 0) {
            val sport = CmfSport.fromId(item.paramId)
            if (sport != CmfSport.UNKNOWN) " · ${sport.displayName}" else " · Sport #${item.paramId}"
        } else {
            ""
        }
        return "$base$sportSuffix"
    }

    fun describeCard(card: WatchWidgetCard): String = when (card) {
        is WatchWidgetCard.FullView -> "App screen #${card.viewId}"
        is WatchWidgetCard.Composite -> card.items.joinToString(" · ") { describeItem(it) }.ifBlank { "Empty card" }
    }

    private fun categoryForWidget(widgetId: Int): String = when (widgetId) {
        in 1..24, 93, 94 -> "Fitness"
        in 25..48, 95, 96 -> "Health"
        in 49..53, 92, 97, 98 -> "Daily"
        in 54..71 -> "Tools"
        in 72..86 -> "Phone"
        in 87..91 -> "Workout"
        else -> "Other"
    }

    private fun buildOption(widgetId: Int): WatchWidgetOption {
        val style = styleLabel(widgetId)
        return WatchWidgetOption(
            widgetId = widgetId,
            title = "${familyName(widgetId)} · $style",
            family = categoryForWidget(widgetId),
            sizeSlots = slotCost(widgetId),
            supportsSportParam = isSportWidget(widgetId)
        )
    }

    /** Clean curated widget picker options including all Watch Pro 2 visual styles (verified against `app_073.bin` + Nothing X assets). */
    val options: List<WatchWidgetOption> = (
        listOf(93, 94, 97, 92, 95) +
            (1..6).toList() +
            (7..12).toList() +
            (19..24).toList() +
            (13..18).toList() +
            (25..30).toList() +
            (43..48).toList() +
            (31..36).toList() +
            (37..42).toList() +
            (49..53).toList() +
            (68..71).toList() +
            (54..58).toList() +
            listOf(63, 65, 66, 67) +
            (59..62).toList() +
            (87..91).toList() +
            (72..76).toList() +
            (77..81).toList() +
            (82..86).toList()
        ).map(::buildOption)

    val STARTER_CONFIG = WatchWidgetConfig(
        cycleScrolling = false,
        cards = listOf(
            WatchWidgetCard.Composite(listOf(WatchWidgetItem(93), WatchWidgetItem(97))),
            WatchWidgetCard.Composite(listOf(WatchWidgetItem(25), WatchWidgetItem(46), WatchWidgetItem(35))),
            WatchWidgetCard.Composite(listOf(WatchWidgetItem(92), WatchWidgetItem(4), WatchWidgetItem(90, CmfSport.OUTDOOR_RUN.id))),
            WatchWidgetCard.Composite(listOf(WatchWidgetItem(72), WatchWidgetItem(81), WatchWidgetItem(83)))
        )
    )
}
