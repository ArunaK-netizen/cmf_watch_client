package com.cmfwatch.companion.coach

import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.ui.coach.MarkdownBlock
import com.cmfwatch.companion.ui.coach.parseMarkdownBlocks
import com.cmfwatch.companion.ui.coach.parseMarkdownInline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class CoachWorkoutMatcherTest {

    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-12-11T16:00:00Z")

    @Test
    fun infersLinkedSportFromTitleCategoryOrExplicitField() {
        val explicit = CoachCalendarEvent(
            date = "2026-12-11",
            title = "Morning Sweat",
            workoutTypeName = CmfSport.INDOOR_CYCLE.name
        )
        assertEquals(CmfSport.INDOOR_CYCLE, CoachWorkoutMatcher.resolveSport(explicit))

        val inferredRun = CoachCalendarEvent(
            date = "2026-12-11",
            title = "Easy Tempo Run",
            category = CalendarCategory.CARDIO
        )
        assertEquals(CmfSport.OUTDOOR_RUN, CoachWorkoutMatcher.resolveSport(inferredRun))

        val inferredStrength = CoachCalendarEvent(
            date = "2026-12-11",
            title = "Upper Body Strength",
            category = CalendarCategory.STRENGTH
        )
        assertEquals(CmfSport.STRENGTH_TRAINING, CoachWorkoutMatcher.resolveSport(inferredStrength))

        val rest = CoachCalendarEvent(
            date = "2026-12-11",
            title = "Rest Day",
            category = CalendarCategory.REST
        )
        assertNull(CoachWorkoutMatcher.resolveSport(rest))
    }

    @Test
    fun evaluatesTimingAndDurationAndStrikesCompletedOneToOne() {
        val ev1 = CoachCalendarEvent(
            id = "e1",
            date = "2026-12-11",
            startTime = "07:30",
            durationMinutes = 35,
            title = "Easy Run",
            category = CalendarCategory.CARDIO
        )
        val ev2 = CoachCalendarEvent(
            id = "e2",
            date = "2026-12-11",
            startTime = "17:00",
            durationMinutes = 40,
            title = "Evening Yoga",
            category = CalendarCategory.RECOVERY
        )
        val evPartial = CoachCalendarEvent(
            id = "e3",
            date = "2026-12-10",
            startTime = "07:30",
            durationMinutes = 45,
            title = "Outdoor Cycling",
            category = CalendarCategory.CARDIO
        )
        val evMissed = CoachCalendarEvent(
            id = "e4",
            date = "2026-12-09",
            startTime = "07:30",
            durationMinutes = 30,
            title = "HIIT Circuit",
            category = CalendarCategory.STRENGTH
        )

        val runDone = SavedWorkout(
            type = "Outdoor Run",
            sportCode = CmfSport.OUTDOOR_RUN.id,
            startTime = Instant.parse("2026-12-11T07:45:00Z"),
            durationMinutes = 34,
            durationSeconds = 2040,
            distanceKm = 5.1f,
            caloriesKcal = 340
        )
        val shortRide = SavedWorkout(
            type = "Outdoor Cycling",
            sportCode = CmfSport.OUTDOOR_CYCLE.id,
            startTime = Instant.parse("2026-12-10T08:00:00Z"),
            durationMinutes = 12,
            durationSeconds = 720,
            distanceKm = 3.2f,
            caloriesKcal = 110
        )

        val evals = CoachWorkoutMatcher.evaluateEvents(
            events = listOf(ev1, ev2, evPartial, evMissed),
            workouts = listOf(runDone, shortRide),
            now = now,
            zone = zone
        )

        // Morning run verified on time and struck off; 18:00 Yoga must NOT consume the morning run
        val r1 = evals["e1"]!!
        assertEquals(CalendarEventStatus.COMPLETED_VERIFIED, r1.status)
        assertTrue(r1.isStruckOff)
        assertTrue(r1.onTime)
        assertEquals("07:45", r1.matchedTimeHhMm)

        val r2 = evals["e2"]!!
        assertEquals(CalendarEventStatus.DUE_NOW, r2.status)
        assertFalse(r2.isStruckOff)
        assertNull(r2.matchedWorkout)

        // Short ride (12m vs 45m goal) flagged partial, not struck off
        val r3 = evals["e3"]!!
        assertEquals(CalendarEventStatus.PARTIAL, r3.status)
        assertFalse(r3.isStruckOff)
        assertNotNull(r3.matchedWorkout)

        // Yesterday with no workout marked missed
        assertEquals(CalendarEventStatus.MISSED, evals["e4"]!!.status)
    }

    @Test
    fun parsesMarkdownHeadingsBulletsAndInlineBoldCleanly() {
        val sample = """
            ### Readiness Check
            Your **Recovery Score** is solid at `82/100`.
            - Do a *light* 30m run
            1. Hydrate well
            ---
        """.trimIndent()
        val blocks = parseMarkdownBlocks(sample)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertEquals("Readiness Check", (blocks[0] as MarkdownBlock.Heading).text)
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks[2] is MarkdownBlock.Bullet)
        assertTrue(blocks[3] is MarkdownBlock.Numbered)
        assertTrue(blocks[4] is MarkdownBlock.Divider)

        val inline = parseMarkdownInline("Hello **World** and *italic* and `code`")
        assertFalse(inline.text.contains("**"))
        assertFalse(inline.text.contains("`"))
        assertTrue(inline.text.contains("Hello World and italic and  code "))
    }
}
