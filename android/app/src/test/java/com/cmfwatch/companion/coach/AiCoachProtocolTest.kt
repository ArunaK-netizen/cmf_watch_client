package com.cmfwatch.companion.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoachProtocolTest {

    @Test
    fun resolvesEndpointsCleanlyAcrossProviders() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiCoachProtocol.resolveEndpointUrl(AiProvider.OPENAI, "https://api.openai.com/v1/", "gpt-4o-mini")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            AiCoachProtocol.resolveEndpointUrl(AiProvider.OPENROUTER, "https://openrouter.ai/api/v1/chat/completions", "meta-llama/llama-3.3-70b-instruct")
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            AiCoachProtocol.resolveEndpointUrl(AiProvider.GEMINI, "", "gemini-2.5-flash")
        )
        assertEquals(
            "https://api.anthropic.com/v1/messages",
            AiCoachProtocol.resolveEndpointUrl(AiProvider.ANTHROPIC, "https://api.anthropic.com/v1", "claude-3-5-haiku-latest")
        )
        assertEquals(
            "http://127.0.0.1:11434/v1/chat/completions",
            AiCoachProtocol.resolveEndpointUrl(AiProvider.OLLAMA, "http://127.0.0.1:11434/v1", "llama3.2")
        )
    }

    @Test
    fun buildsPayloadsAndHeadersPerWireFormat() {
        val geminiHeaders = AiCoachProtocol.buildRequestHeaders(AiProvider.GEMINI, "AIza123")
        assertEquals("AIza123", geminiHeaders["x-goog-api-key"])

        val claudeHeaders = AiCoachProtocol.buildRequestHeaders(AiProvider.ANTHROPIC, "sk-ant-1")
        assertEquals("sk-ant-1", claudeHeaders["x-api-key"])
        assertEquals("2023-06-01", claudeHeaders["anthropic-version"])

        val claudeBody = AiCoachProtocol.buildChatPayload(
            AiProvider.ANTHROPIC,
            "claude-3-5-haiku-latest",
            "sys",
            listOf(AiChatMessage(AiChatRole.USER, "hello"))
        )
        assertTrue(claudeBody.contains("\"system\":\"sys\""))

        val geminiBody = AiCoachProtocol.buildChatPayload(
            AiProvider.GEMINI,
            "gemini-2.5-flash",
            "sys",
            listOf(AiChatMessage(AiChatRole.USER, "hello")),
            jsonMode = true
        )
        assertTrue(geminiBody.contains("responseMimeType"))
    }

    @Test
    fun extractsTextAndParsesFencedPlanJsonAcrossFormats() {
        val openAiJson = """{"choices":[{"message":{"content":"Hi from OpenAI"}}]}"""
        assertEquals("Hi from OpenAI", AiCoachProtocol.extractText(WireFormat.OPENAI_CHAT, openAiJson).getOrThrow())

        val geminiJson = """{"candidates":[{"content":{"parts":[{"text":"Hi from Gemini"}]}}]}"""
        assertEquals("Hi from Gemini", AiCoachProtocol.extractText(WireFormat.GEMINI, geminiJson).getOrThrow())

        val anthropicJson = """{"content":[{"type":"text","text":"Hi from Claude"}]}"""
        assertEquals("Hi from Claude", AiCoachProtocol.extractText(WireFormat.ANTHROPIC, anthropicJson).getOrThrow())

        val fencedPlan = """
            ```json
            {
              "readiness_summary": "Ready for steady aerobic work.",
              "weekly_focus": "Aerobic Base",
              "recovery_advice": "Keep easy days truly easy.",
              "sleep_recommendation": "Aim for 8h.",
              "nutrition_hydration_tip": "Drink water.",
              "days": [
                {"day": "Mon", "workout": "Easy Run", "duration_min": 35, "intensity": "Moderate", "target_zone": "Zone 2", "notes": "Relaxed pace", "is_rest": false}
              ]
            }
            ```
        """.trimIndent()
        val parsed = AiCoachProtocol.parseStructuredPlan(fencedPlan)
        assertNull(parsed.rawFallback)
        assertEquals("Aerobic Base", parsed.weeklyFocus)
        assertEquals(1, parsed.days.size)
        assertEquals(35, parsed.days[0].durationMinutes)
    }

    @Test
    fun degradesGracefullyWhenModelReturnsPlainTextPlan() {
        val plain = AiCoachProtocol.parseStructuredPlan("Do 30 min jogging today and rest tomorrow.")
        assertEquals("Do 30 min jogging today and rest tomorrow.", plain.rawFallback)
        assertTrue(plain.days.isEmpty())
    }

    @Test
    fun parsesCalendarOpsAndAppliesReducerBatchSafely() {
        val replyWithOps = """
            I rescheduled Thursday's tempo run to Friday morning and added a recovery walk.
            <calendar_ops>
            {
              "summary": "Moved Tempo Run & added Recovery Walk",
              "ops": [
                {"action": "move", "from_date": "2026-12-10", "to_date": "2026-12-11", "title": "Tempo", "start_time": "07:00"},
                {"action": "upsert", "date": "2026-12-12", "start_time": "17:30", "duration_min": 25, "title": "Recovery Walk", "category": "recovery", "target_zone": "Zone 1", "notes": "Easy flush"}
              ]
            }
            </calendar_ops>
        """.trimIndent()

        val parsed = AiCoachProtocol.parseCoachReply(replyWithOps)
        assertEquals(
            "I rescheduled Thursday's tempo run to Friday morning and added a recovery walk.",
            parsed.visibleText
        )
        val batch = parsed.calendarBatch
        assertTrue(batch != null && batch.ops.size == 2)

        val existing = listOf(
            CoachCalendarEvent(
                id = "ev-done",
                date = "2026-12-09",
                startTime = "07:00",
                durationMinutes = 30,
                title = "Completed Run",
                completed = true
            ),
            CoachCalendarEvent(
                id = "ev-tempo",
                date = "2026-12-10",
                startTime = "18:00",
                durationMinutes = 40,
                title = "Tempo Run",
                category = CalendarCategory.CARDIO
            )
        )

        val updated = CoachCalendarReducer.applyBatch(existing, batch!!)
        assertEquals(3, updated.size)
        val movedTempo = updated.first { it.id == "ev-tempo" }
        assertEquals("2026-12-11", movedTempo.date)
        assertEquals("07:00", movedTempo.startTime)
        assertTrue(updated.any { it.date == "2026-12-12" && it.category == CalendarCategory.RECOVERY })

        // Verify clear_range preserves completed workouts
        val cleared = CoachCalendarReducer.applyBatch(
            updated,
            CalendarOpBatch(
                summary = "Clear week",
                ops = listOf(CalendarOp.ClearRange("2026-12-09", "2026-12-13"))
            )
        )
        assertEquals(1, cleared.size)
        assertEquals("ev-done", cleared[0].id)
    }
}
