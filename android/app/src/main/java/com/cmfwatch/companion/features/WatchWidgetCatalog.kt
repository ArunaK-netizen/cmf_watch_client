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

    /** Clean curated widget picker options (all IDs verified in `app_073.bin` `wgt_reg`). */
    val options: List<WatchWidgetOption> = listOf(
        // Wide cards (2 slots)
        WatchWidgetOption(93, "Activity rings (Wide)", "Fitness", 2),
        WatchWidgetOption(94, "Active score (Wide)", "Fitness", 2),
        WatchWidgetOption(1, "Steps (Wide)", "Fitness", 2),
        WatchWidgetOption(7, "Calories (Wide)", "Fitness", 2),
        WatchWidgetOption(19, "Active minutes (Wide)", "Fitness", 2),
        WatchWidgetOption(13, "Stand hours (Wide)", "Fitness", 2),
        WatchWidgetOption(25, "Heart rate (Wide)", "Health", 2),
        WatchWidgetOption(43, "Sleep (Wide)", "Health", 2),
        WatchWidgetOption(31, "SpO₂ (Wide)", "Health", 2),
        WatchWidgetOption(37, "Stress (Wide)", "Health", 2),
        WatchWidgetOption(96, "Women's health (Wide)", "Health", 2),
        WatchWidgetOption(97, "4-day weather forecast (Wide)", "Daily", 2),
        WatchWidgetOption(49, "Weather (Wide)", "Daily", 2),
        WatchWidgetOption(92, "Music player (Wide)", "Daily", 2),
        WatchWidgetOption(54, "Timer (Wide)", "Tools", 2),
        WatchWidgetOption(87, "Quick workout (Wide)", "Workout", 2, supportsSportParam = true),
        WatchWidgetOption(72, "Call recents (Wide)", "Phone", 2),
        WatchWidgetOption(77, "Contacts (Wide)", "Phone", 2),
        WatchWidgetOption(82, "Dial pad (Wide)", "Phone", 2),
        // Compact tiles (1 slot)
        WatchWidgetOption(3, "Steps", "Fitness", 1),
        WatchWidgetOption(9, "Calories", "Fitness", 1),
        WatchWidgetOption(21, "Active minutes", "Fitness", 1),
        WatchWidgetOption(15, "Stand hours", "Fitness", 1),
        WatchWidgetOption(27, "Heart rate", "Health", 1),
        WatchWidgetOption(45, "Sleep", "Health", 1),
        WatchWidgetOption(33, "SpO₂", "Health", 1),
        WatchWidgetOption(39, "Stress", "Health", 1),
        WatchWidgetOption(51, "Weather", "Daily", 1),
        WatchWidgetOption(69, "Battery", "Tools", 1),
        WatchWidgetOption(56, "Timer", "Tools", 1),
        WatchWidgetOption(65, "Stopwatch", "Tools", 1),
        WatchWidgetOption(60, "Breathing", "Tools", 1),
        WatchWidgetOption(89, "Quick workout", "Workout", 1, supportsSportParam = true),
        WatchWidgetOption(74, "Call recents", "Phone", 1),
        WatchWidgetOption(79, "Contacts", "Phone", 1),
        WatchWidgetOption(84, "Dial pad", "Phone", 1)
    )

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
