package com.cmfwatch.companion.coach

import com.cmfwatch.companion.domain.algorithms.PlannedWorkoutDay
import java.util.Locale

enum class WireFormat {
    NONE,
    OPENAI_CHAT,
    GEMINI,
    ANTHROPIC
}

enum class AiProvider(
    val id: String,
    val wireFormat: WireFormat,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val requiresApiKey: Boolean
) {
    OFFLINE("offline", WireFormat.NONE, "", "", false),
    OPENROUTER("openrouter", WireFormat.OPENAI_CHAT, "https://openrouter.ai/api/v1", "google/gemini-2.5-flash", true),
    OPENAI("openai", WireFormat.OPENAI_CHAT, "https://api.openai.com/v1", "gpt-4o-mini", true),
    GEMINI("gemini", WireFormat.GEMINI, "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", true),
    ANTHROPIC("anthropic", WireFormat.ANTHROPIC, "https://api.anthropic.com/v1", "claude-3-5-haiku-latest", true),
    GROQ("groq", WireFormat.OPENAI_CHAT, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", true),
    DEEPSEEK("deepseek", WireFormat.OPENAI_CHAT, "https://api.deepseek.com", "deepseek-chat", true),
    OLLAMA("ollama", WireFormat.OPENAI_CHAT, "http://127.0.0.1:11434/v1", "llama3.2", false),
    CUSTOM("custom", WireFormat.OPENAI_CHAT, "https://api.openai.com/v1", "", false);

    companion object {
        fun fromId(id: String?): AiProvider = entries.firstOrNull { it.id == id } ?: OFFLINE
    }
}

enum class AiChatRole { USER, ASSISTANT }

data class AiChatMessage(
    val role: AiChatRole,
    val text: String,
    val calendarActionSummary: String? = null
)

data class ParsedCoachReply(
    val visibleText: String,
    val calendarBatch: CalendarOpBatch? = null
)

data class StructuredAiPlan(
    val readinessSummary: String,
    val recoveryAdvice: String,
    val sleepRecommendation: String,
    val nutritionHydrationTip: String,
    val weeklyFocus: String,
    val days: List<PlannedWorkoutDay>,
    val rawFallback: String? = null
)

/**
 * Pure request builder and response parser supporting OpenAI-compatible endpoints
 * (OpenAI, OpenRouter, Groq, DeepSeek, Ollama, LM Studio, vLLM, Custom), Google Gemini,
 * and Anthropic Claude.
 */
object AiCoachProtocol {

    fun resolveEndpointUrl(provider: AiProvider, rawBaseUrl: String, model: String): String {
        val base = rawBaseUrl.trim().ifEmpty { provider.defaultBaseUrl }.trimEnd('/')
        return when (provider.wireFormat) {
            WireFormat.NONE -> ""
            WireFormat.OPENAI_CHAT -> when {
                base.endsWith("/chat/completions", ignoreCase = true) -> base
                else -> "$base/chat/completions"
            }
            WireFormat.GEMINI -> {
                val cleanModel = model.trim().ifEmpty { provider.defaultModel }.removePrefix("models/")
                when {
                    base.contains(":generateContent", ignoreCase = true) -> base
                    base.endsWith("/models", ignoreCase = true) -> "$base/$cleanModel:generateContent"
                    else -> "$base/models/$cleanModel:generateContent"
                }
            }
            WireFormat.ANTHROPIC -> when {
                base.endsWith("/messages", ignoreCase = true) -> base
                else -> "$base/messages"
            }
        }
    }

    fun buildRequestHeaders(provider: AiProvider, apiKey: String): Map<String, String> {
        val key = apiKey.trim()
        val headers = linkedMapOf("Content-Type" to "application/json")
        when (provider.wireFormat) {
            WireFormat.NONE -> Unit
            WireFormat.OPENAI_CHAT -> {
                if (key.isNotEmpty()) headers["Authorization"] = "Bearer $key"
                if (provider == AiProvider.OPENROUTER) {
                    headers["X-Title"] = "CMF Companion Health Coach"
                }
            }
            WireFormat.GEMINI -> {
                if (key.isNotEmpty()) headers["x-goog-api-key"] = key
            }
            WireFormat.ANTHROPIC -> {
                if (key.isNotEmpty()) headers["x-api-key"] = key
                headers["anthropic-version"] = "2023-06-01"
            }
        }
        return headers
    }

    fun buildChatPayload(
        provider: AiProvider,
        model: String,
        systemPrompt: String,
        messages: List<AiChatMessage>,
        jsonMode: Boolean = false,
        maxTokens: Int = 1400
    ): String {
        val chosenModel = model.trim().ifEmpty { provider.defaultModel }
        val body: Map<String, Any?> = when (provider.wireFormat) {
            WireFormat.NONE -> emptyMap()
            WireFormat.OPENAI_CHAT -> {
                val msgList = buildList {
                    add(mapOf("role" to "system", "content" to systemPrompt))
                    messages.forEach { m ->
                        add(
                            mapOf(
                                "role" to if (m.role == AiChatRole.USER) "user" else "assistant",
                                "content" to m.text
                            )
                        )
                    }
                }
                linkedMapOf<String, Any?>(
                    "model" to chosenModel,
                    "messages" to msgList,
                    "temperature" to 0.4,
                    "max_tokens" to maxTokens
                ).apply {
                    if (jsonMode && (provider == AiProvider.OPENAI || provider == AiProvider.GROQ || provider == AiProvider.DEEPSEEK || provider == AiProvider.OPENROUTER)) {
                        put("response_format", mapOf("type" to "json_object"))
                    }
                }
            }
            WireFormat.GEMINI -> {
                val contents = messages.map { m ->
                    mapOf(
                        "role" to if (m.role == AiChatRole.USER) "user" else "model",
                        "parts" to listOf(mapOf("text" to m.text))
                    )
                }
                val genConfig = linkedMapOf<String, Any?>(
                    "temperature" to 0.4,
                    "maxOutputTokens" to maxTokens
                ).apply {
                    if (jsonMode) put("responseMimeType", "application/json")
                }
                linkedMapOf(
                    "system_instruction" to mapOf("parts" to listOf(mapOf("text" to systemPrompt))),
                    "contents" to contents,
                    "generationConfig" to genConfig
                )
            }
            WireFormat.ANTHROPIC -> {
                val msgList = messages.map { m ->
                    mapOf(
                        "role" to if (m.role == AiChatRole.USER) "user" else "assistant",
                        "content" to m.text
                    )
                }
                linkedMapOf(
                    "model" to chosenModel,
                    "system" to systemPrompt,
                    "messages" to msgList,
                    "temperature" to 0.4,
                    "max_tokens" to maxTokens
                )
            }
        }
        return SimpleJson.stringify(body)
    }

    @Suppress("UNCHECKED_CAST")
    fun extractText(wireFormat: WireFormat, responseBody: String): Result<String> = runCatching {
        val root = SimpleJson.parseObject(responseBody)
        when (wireFormat) {
            WireFormat.NONE -> error("Offline mode")
            WireFormat.OPENAI_CHAT -> {
                val choices = root["choices"] as? List<*>
                if (choices.isNullOrEmpty()) {
                    val errMsg = ((root["error"] as? Map<*, *>)?.get("message") as? String).orEmpty()
                    error(errMsg.ifBlank { "Empty AI response" })
                }
                val firstChoice = choices[0] as? Map<*, *> ?: error("Invalid choice format")
                val message = firstChoice["message"] as? Map<*, *> ?: error("Missing message object in response")
                val text = when (val raw = message["content"]) {
                    is String -> raw
                    is List<*> -> raw.mapNotNull { (it as? Map<*, *>)?.get("text") as? String }.joinToString("")
                    null -> ""
                    else -> raw.toString()
                }.trim()
                text.ifBlank { error("AI returned blank text") }
            }
            WireFormat.GEMINI -> {
                val candidates = root["candidates"] as? List<*>
                if (candidates.isNullOrEmpty()) {
                    val errMsg = ((root["error"] as? Map<*, *>)?.get("message") as? String).orEmpty()
                    error(errMsg.ifBlank { "Empty Gemini response" })
                }
                val firstCandidate = candidates[0] as? Map<*, *>
                val content = firstCandidate?.get("content") as? Map<*, *>
                val parts = content?.get("parts") as? List<*>
                val text = parts.orEmpty()
                    .mapNotNull { (it as? Map<*, *>)?.get("text") as? String }
                    .joinToString("")
                    .trim()
                text.ifBlank { error("Gemini returned blank text") }
            }
            WireFormat.ANTHROPIC -> {
                val content = root["content"] as? List<*>
                if (content.isNullOrEmpty()) {
                    val errMsg = ((root["error"] as? Map<*, *>)?.get("message") as? String).orEmpty()
                    error(errMsg.ifBlank { "Empty Anthropic response" })
                }
                val text = content
                    .mapNotNull { block ->
                        val map = block as? Map<*, *> ?: return@mapNotNull null
                        val type = map["type"] as? String
                        if (type == null || type == "text") map["text"] as? String else null
                    }
                    .joinToString("")
                    .trim()
                text.ifBlank { error("Claude returned blank text") }
            }
        }
    }

    fun parseStructuredPlan(rawText: String): StructuredAiPlan {
        val cleaned = stripMarkdownCodeFences(rawText)
        val jsonCandidate = extractOutermostJsonObject(cleaned) ?: return fallbackPlan(rawText)
        return runCatching {
            val obj = SimpleJson.parseObject(jsonCandidate)
            val daysArr = (obj["days"] as? List<*>).orEmpty()
            val days = daysArr.mapIndexedNotNull { i, item ->
                val d = item as? Map<*, *> ?: return@mapIndexedNotNull null
                val durNum = (d["duration_min"] as? Number)?.toInt() ?: 30
                PlannedWorkoutDay(
                    dayIndex = i,
                    dayLabel = (d["day"] as? String)?.ifBlank { null } ?: "Day ${i + 1}",
                    workoutTitle = (d["workout"] as? String)?.ifBlank { null } ?: "Session",
                    durationMinutes = durNum.coerceIn(5, 240),
                    intensity = (d["intensity"] as? String)?.ifBlank { null } ?: "Moderate",
                    targetZone = (d["target_zone"] as? String)?.ifBlank { null } ?: "Zone 2",
                    notes = (d["notes"] as? String).orEmpty(),
                    isRestDay = (d["is_rest"] as? Boolean) ?: false
                )
            }
            val readiness = (obj["readiness_summary"] as? String).orEmpty().trim()
            val recovery = (obj["recovery_advice"] as? String).orEmpty().trim()
            val sleep = (obj["sleep_recommendation"] as? String).orEmpty().trim()
            val nutrition = (obj["nutrition_hydration_tip"] as? String).orEmpty().trim()
            val weeklyFocus = (obj["weekly_focus"] as? String).orEmpty().trim()
            if (readiness.isBlank() && days.isEmpty()) {
                fallbackPlan(rawText)
            } else {
                StructuredAiPlan(
                    readinessSummary = readiness,
                    recoveryAdvice = recovery,
                    sleepRecommendation = sleep,
                    nutritionHydrationTip = nutrition,
                    weeklyFocus = weeklyFocus,
                    days = days,
                    rawFallback = null
                )
            }
        }.getOrElse { fallbackPlan(rawText) }
    }

    fun extractHttpErrorMessage(code: Int, rawErrorBody: String?): String {
        val parsedMsg = rawErrorBody?.let { body ->
            runCatching {
                val obj = SimpleJson.parseObject(body)
                ((obj["error"] as? Map<*, *>)?.get("message") as? String)?.ifBlank { null }
                    ?: (obj["message"] as? String)?.ifBlank { null }
            }.getOrNull()
        }
        return when {
            !parsedMsg.isNullOrBlank() -> "HTTP $code: $parsedMsg"
            code == 401 || code == 403 -> "HTTP $code: Invalid or unauthorized API key"
            code == 404 -> "HTTP 404: Endpoint or model not found"
            code == 429 -> "HTTP 429: Rate limit or quota exceeded"
            else -> "HTTP $code: Request failed"
        }
    }

    fun buildCoachSystemPrompt(contextJson: String, languageTag: String): String {
        val langName = if (languageTag.lowercase(Locale.ROOT).startsWith("fr")) "French" else "English"
        return """
            You are CMF Companion Coach, an evidence-based fitness, sleep, and recovery coach.
            Analyze ONLY the anonymized smartwatch telemetry provided below. Never invent missing metrics.
            Respond strictly in $langName. Keep guidance clear, concise, actionable, and non-medical
            (do not diagnose heart disease; remind the user to consult a clinician for symptoms).

            CALENDAR EDITING TOOL:
            The user has a visual workout Calendar in this app. Whenever the user asks to create, schedule,
            plan, move, reschedule, swap, adjust, or remove workouts or rest days, explain your changes cleanly
            in prose and append a single XML-wrapped JSON block at the very end of your reply in this exact format:
            <calendar_ops>
            {
              "summary": "Short 1-line summary of calendar edits",
              "ops": [
                {"action": "clear_range", "start_date": "YYYY-MM-DD", "end_date": "YYYY-MM-DD"},
                {"action": "upsert", "date": "YYYY-MM-DD", "start_time": "07:30", "duration_min": 40, "title": "Easy Run", "category": "cardio", "workout_type": "OUTDOOR_RUN", "target_zone": "Zone 2", "notes": "Conversational pace"},
                {"action": "move", "from_date": "YYYY-MM-DD", "to_date": "YYYY-MM-DD", "title": "Easy Run", "start_time": "18:00"},
                {"action": "delete", "date": "YYYY-MM-DD", "title": "Easy Run"}
              ]
            }
            </calendar_ops>
            Categories: cardio, strength, recovery, rest, sleep.
            Optional workout_type values: OUTDOOR_RUN, INDOOR_RUN, TREADMILL, OUTDOOR_WALK, INDOOR_WALK, OUTDOOR_CYCLE, INDOOR_CYCLE, STRENGTH_TRAINING, FREE_TRAINING, HIIT, CORE_TRAINING, YOGA, PILATES, FLEXIBILITY, HIKING, ROWER, BOXING, NONE.
            Only include <calendar_ops> when creating or modifying calendar events. Never put <calendar_ops> for pure Q&A.

            USER_TELEMETRY_AND_CALENDAR_JSON:
            $contextJson
        """.trimIndent()
    }

    fun parseCoachReply(rawReply: String): ParsedCoachReply {
        val startTag = "<calendar_ops>"
        val endTag = "</calendar_ops>"
        val startIdx = rawReply.indexOf(startTag, ignoreCase = true)
        if (startIdx < 0) {
            return ParsedCoachReply(visibleText = rawReply.trim(), calendarBatch = null)
        }
        val endIdx = rawReply.indexOf(endTag, startIdx + startTag.length, ignoreCase = true)
        val jsonSection = if (endIdx > startIdx) {
            rawReply.substring(startIdx + startTag.length, endIdx)
        } else {
            rawReply.substring(startIdx + startTag.length)
        }
        val visible = buildString {
            append(rawReply.substring(0, startIdx).trim())
            if (endIdx > startIdx) {
                val tail = rawReply.substring(endIdx + endTag.length).trim()
                if (tail.isNotEmpty()) {
                    if (isNotEmpty()) append("\n\n")
                    append(tail)
                }
            }
        }.trim()

        val batch = parseCalendarOpBatch(jsonSection)
        val fallbackVisible = visible.ifBlank { batch?.summary ?: rawReply.trim() }
        return ParsedCoachReply(visibleText = fallbackVisible, calendarBatch = batch)
    }

    private fun parseCalendarOpBatch(rawJsonBlock: String): CalendarOpBatch? {
        val candidate = extractOutermostJsonObject(stripMarkdownCodeFences(rawJsonBlock)) ?: return null
        return runCatching {
            val root = SimpleJson.parseObject(candidate)
            val summary = (root["summary"] as? String).orEmpty().trim()
            val opsRaw = (root["ops"] as? List<*>).orEmpty()
            val ops = opsRaw.mapNotNull { item ->
                val m = item as? Map<*, *> ?: return@mapNotNull null
                when ((m["action"] as? String)?.trim()?.lowercase(Locale.ROOT)) {
                    "clear_range" -> {
                        val s = (m["start_date"] as? String).orEmpty().trim()
                        val e = (m["end_date"] as? String).orEmpty().trim()
                        if (s.isNotBlank() && e.isNotBlank()) CalendarOp.ClearRange(s, e) else null
                    }
                    "upsert" -> {
                        val d = (m["date"] as? String).orEmpty().trim()
                        val title = (m["title"] as? String).orEmpty().trim()
                        if (d.isBlank() || title.isBlank()) null else CalendarOp.Upsert(
                            id = m["id"] as? String,
                            date = d,
                            startTime = (m["start_time"] as? String)?.ifBlank { null } ?: "07:30",
                            durationMinutes = (m["duration_min"] as? Number)?.toInt() ?: 35,
                            title = title,
                            category = CalendarCategory.fromId(m["category"] as? String),
                            targetZone = (m["target_zone"] as? String)?.ifBlank { null } ?: "Zone 2",
                            notes = (m["notes"] as? String).orEmpty(),
                            workoutTypeName = (m["workout_type"] as? String)?.ifBlank { null }
                        )
                    }
                    "move" -> {
                        val from = (m["from_date"] as? String).orEmpty().trim()
                        val to = (m["to_date"] as? String).orEmpty().trim()
                        if (from.isBlank() || to.isBlank()) null else CalendarOp.Move(
                            fromDate = from,
                            toDate = to,
                            titleMatch = m["title"] as? String,
                            newStartTime = m["start_time"] as? String
                        )
                    }
                    "delete" -> {
                        val d = (m["date"] as? String).orEmpty().trim()
                        if (d.isBlank()) null else CalendarOp.Delete(
                            date = d,
                            titleMatch = m["title"] as? String
                        )
                    }
                    else -> null
                }
            }
            if (ops.isEmpty()) null else CalendarOpBatch(
                summary = summary.ifBlank { "Updated ${ops.size} calendar item(s)" },
                ops = ops
            )
        }.getOrNull()
    }

    fun buildPlanUserPrompt(languageTag: String): String {
        val langHint = if (languageTag.lowercase(Locale.ROOT).startsWith("fr")) "French" else "English"
        return """
            Analyze my recent sleep, heart rate, training load, and workouts, and create a personalized 7-day plan tailored to my coach_goal and target_workouts_per_week.
            Reply ONLY with valid JSON (no markdown, all text values in $langHint) matching this exact schema:
            {
              "readiness_summary": "2-3 concise sentences explaining today's readiness and trends",
              "weekly_focus": "Short title of this week's training theme",
              "recovery_advice": "Actionable pacing/recovery guidance based on current load and resting HR",
              "sleep_recommendation": "Actionable sleep duration/bedtime consistency tip",
              "nutrition_hydration_tip": "Practical fueling and hydration tip",
              "days": [
                {
                  "day": "Today / Day 1",
                  "workout": "Workout title or Rest & Recovery",
                  "duration_min": 35,
                  "intensity": "Easy / Moderate / High / Light",
                  "target_zone": "Zone 2",
                  "notes": "Specific actionable guidance",
                  "is_rest": false
                }
              ]
            }
        """.trimIndent()
    }

    private fun stripMarkdownCodeFences(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val withoutStart = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
        val endFence = withoutStart.lastIndexOf("```")
        return if (endFence >= 0) withoutStart.substring(0, endFence).trim() else withoutStart.trim()
    }

    private fun extractOutermostJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }

    private fun fallbackPlan(rawText: String) = StructuredAiPlan(
        readinessSummary = "",
        recoveryAdvice = "",
        sleepRecommendation = "",
        nutritionHydrationTip = "",
        weeklyFocus = "",
        days = emptyList(),
        rawFallback = rawText.trim()
    )
}
