package com.cmfwatch.companion.coach

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

enum class CalendarCategory(val id: String) {
    CARDIO("cardio"),
    STRENGTH("strength"),
    RECOVERY("recovery"),
    REST("rest"),
    SLEEP("sleep");

    companion object {
        fun fromId(id: String?): CalendarCategory =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: CARDIO
    }
}

data class CoachCalendarEvent(
    val id: String = UUID.randomUUID().toString(),
    val date: String, // YYYY-MM-DD
    val startTime: String = "07:30", // HH:mm
    val durationMinutes: Int = 35,
    val title: String,
    val category: CalendarCategory = CalendarCategory.CARDIO,
    val targetZone: String = "Zone 2",
    val notes: String = "",
    val workoutTypeName: String? = null,
    val completed: Boolean = false,
    val createdByAi: Boolean = true
)

sealed interface CalendarOp {
    data class Upsert(
        val id: String? = null,
        val date: String,
        val startTime: String = "07:30",
        val durationMinutes: Int = 35,
        val title: String,
        val category: CalendarCategory = CalendarCategory.CARDIO,
        val targetZone: String = "Zone 2",
        val notes: String = "",
        val workoutTypeName: String? = null
    ) : CalendarOp

    data class Move(
        val fromDate: String,
        val toDate: String,
        val titleMatch: String? = null,
        val newStartTime: String? = null
    ) : CalendarOp

    data class Delete(
        val date: String,
        val titleMatch: String? = null
    ) : CalendarOp

    data class ClearRange(
        val startDate: String,
        val endDate: String
    ) : CalendarOp
}

data class CalendarOpBatch(
    val summary: String,
    val ops: List<CalendarOp>
)

/**
 * Pure calendar state reducer so AI calendar edits and manual edits can be thoroughly unit-tested.
 */
object CoachCalendarReducer {

    fun applyBatch(
        existing: List<CoachCalendarEvent>,
        batch: CalendarOpBatch
    ): List<CoachCalendarEvent> {
        var current = existing.toMutableList()
        batch.ops.forEach { op ->
            current = applySingle(current, op).toMutableList()
        }
        return current.sortedWith(compareBy<CoachCalendarEvent> { it.date }.thenBy { it.startTime }.thenBy { it.title })
    }

    private fun applySingle(
        events: List<CoachCalendarEvent>,
        op: CalendarOp
    ): List<CoachCalendarEvent> = when (op) {
        is CalendarOp.ClearRange -> events.filterNot { ev ->
            !ev.completed && ev.date >= op.startDate && ev.date <= op.endDate
        }
        is CalendarOp.Delete -> events.filterNot { ev ->
            ev.date == op.date &&
                (op.titleMatch.isNullOrBlank() || ev.title.contains(op.titleMatch, ignoreCase = true))
        }
        is CalendarOp.Move -> events.map { ev ->
            val matches = ev.date == op.fromDate &&
                (op.titleMatch.isNullOrBlank() || ev.title.contains(op.titleMatch, ignoreCase = true))
            if (matches) {
                ev.copy(date = op.toDate, startTime = op.newStartTime ?: ev.startTime)
            } else ev
        }
        is CalendarOp.Upsert -> {
            val idx = events.indexOfFirst { ev ->
                (!op.id.isNullOrBlank() && ev.id == op.id) ||
                    (ev.date == op.date && ev.title.equals(op.title, ignoreCase = true))
            }
            val nextEvent = CoachCalendarEvent(
                id = if (idx >= 0) events[idx].id else (op.id?.ifBlank { null } ?: UUID.randomUUID().toString()),
                date = op.date,
                startTime = op.startTime.ifBlank { "07:30" },
                durationMinutes = op.durationMinutes.coerceIn(5, 300),
                title = op.title.trim().ifBlank { "Workout" },
                category = op.category,
                targetZone = op.targetZone.ifBlank { "Zone 2" },
                notes = op.notes.trim(),
                workoutTypeName = op.workoutTypeName ?: if (idx >= 0) events[idx].workoutTypeName else null,
                completed = if (idx >= 0) events[idx].completed else false,
                createdByAi = true
            )
            if (idx >= 0) {
                events.toMutableList().apply { set(idx, nextEvent) }
            } else {
                events + nextEvent
            }
        }
    }
}

data class CoachChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<AiChatMessage> = emptyList()
)

/**
 * Local persistence for Google-Calendar-style AI & user-editable workout plans, plus multi-thread chat history.
 */
class CoachCalendarStore private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _events = MutableStateFlow(loadEvents())
    val events: StateFlow<List<CoachCalendarEvent>> = _events.asStateFlow()

    private val _sessions = MutableStateFlow(loadSessions())
    val sessions: StateFlow<List<CoachChatSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow(
        prefs.getString(KEY_ACTIVE_SESSION_ID, null)?.takeIf { id -> _sessions.value.any { it.id == id } }
            ?: _sessions.value.firstOrNull()?.id
            ?: UUID.randomUUID().toString()
    )
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _messages = MutableStateFlow(messagesFor(_activeSessionId.value))
    val messages: StateFlow<List<AiChatMessage>> = _messages.asStateFlow()

    @Synchronized
    fun applyAiOperations(batch: CalendarOpBatch) {
        val next = CoachCalendarReducer.applyBatch(_events.value, batch)
        _events.value = next
        persistEvents(next)
    }

    @Synchronized
    fun upsertManualEvent(event: CoachCalendarEvent) {
        val list = _events.value.toMutableList()
        val idx = list.indexOfFirst { it.id == event.id }
        if (idx >= 0) list[idx] = event else list += event
        val sorted = list.sortedWith(compareBy<CoachCalendarEvent> { it.date }.thenBy { it.startTime })
        _events.value = sorted
        persistEvents(sorted)
    }

    @Synchronized
    fun toggleCompleted(eventId: String) {
        val next = _events.value.map {
            if (it.id == eventId) it.copy(completed = !it.completed) else it
        }
        _events.value = next
        persistEvents(next)
    }

    @Synchronized
    fun deleteEvent(eventId: String) {
        val next = _events.value.filterNot { it.id == eventId }
        _events.value = next
        persistEvents(next)
    }

    @Synchronized
    fun clearAllEvents() {
        _events.value = emptyList()
        persistEvents(emptyList())
    }

    @Synchronized
    fun startNewChat() {
        val newId = UUID.randomUUID().toString()
        _activeSessionId.value = newId
        prefs.edit().putString(KEY_ACTIVE_SESSION_ID, newId).apply()
        _messages.value = emptyList()
    }

    @Synchronized
    fun selectSession(sessionId: String) {
        if (_sessions.value.none { it.id == sessionId }) return
        _activeSessionId.value = sessionId
        prefs.edit().putString(KEY_ACTIVE_SESSION_ID, sessionId).apply()
        _messages.value = messagesFor(sessionId)
    }

    @Synchronized
    fun deleteSession(sessionId: String) {
        val updated = _sessions.value.filterNot { it.id == sessionId }
        _sessions.value = updated
        persistSessions(updated)
        if (_activeSessionId.value == sessionId) {
            val nextId = updated.firstOrNull()?.id ?: UUID.randomUUID().toString()
            _activeSessionId.value = nextId
            prefs.edit().putString(KEY_ACTIVE_SESSION_ID, nextId).apply()
            _messages.value = messagesFor(nextId)
        }
    }

    @Synchronized
    fun appendMessage(msg: AiChatMessage) {
        val curId = _activeSessionId.value
        val curMessages = (_messages.value + msg).takeLast(60)
        _messages.value = curMessages

        val title = curMessages.firstOrNull { it.role == AiChatRole.USER }?.text
            ?.replace('\n', ' ')
            ?.trim()
            ?.take(48)
            ?.ifBlank { "Chat" }
            ?: "Chat"

        val nowMs = System.currentTimeMillis()
        val others = _sessions.value.filterNot { it.id == curId }
        val updatedSession = CoachChatSession(
            id = curId,
            title = title,
            updatedAtMs = nowMs,
            messages = curMessages
        )
        val nextSessions = (listOf(updatedSession) + others).take(25)
        _sessions.value = nextSessions
        prefs.edit().putString(KEY_ACTIVE_SESSION_ID, curId).apply()
        persistSessions(nextSessions)
    }

    @Synchronized
    fun clearChat() {
        startNewChat()
    }

    private fun messagesFor(sessionId: String): List<AiChatMessage> =
        _sessions.value.firstOrNull { it.id == sessionId }?.messages.orEmpty()

    fun upcomingEventsSummary(fromDate: LocalDate = LocalDate.now()): List<CoachCalendarEvent> {
        val fromStr = fromDate.minusDays(2).toString()
        val toStr = fromDate.plusDays(21).toString()
        return _events.value.filter { it.date >= fromStr && it.date <= toStr }
    }

    private fun loadEvents(): List<CoachCalendarEvent> {
        val raw = prefs.getString(KEY_EVENTS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val date = o.optString("date", "")
                val title = o.optString("title", "")
                if (date.isBlank() || title.isBlank()) null else CoachCalendarEvent(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    date = date,
                    startTime = o.optString("startTime", "07:30"),
                    durationMinutes = o.optInt("durationMinutes", 35),
                    title = title,
                    category = CalendarCategory.fromId(o.optString("category", "cardio")),
                    targetZone = o.optString("targetZone", "Zone 2"),
                    notes = o.optString("notes", ""),
                    workoutTypeName = o.optString("workoutType", "").ifBlank { null },
                    completed = o.optBoolean("completed", false),
                    createdByAi = o.optBoolean("createdByAi", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistEvents(list: List<CoachCalendarEvent>) {
        val arr = JSONArray()
        list.forEach { ev ->
            arr.put(
                JSONObject()
                    .put("id", ev.id)
                    .put("date", ev.date)
                    .put("startTime", ev.startTime)
                    .put("durationMinutes", ev.durationMinutes)
                    .put("title", ev.title)
                    .put("category", ev.category.id)
                    .put("targetZone", ev.targetZone)
                    .put("notes", ev.notes)
                    .apply { ev.workoutTypeName?.let { put("workoutType", it) } }
                    .put("completed", ev.completed)
                    .put("createdByAi", ev.createdByAi)
            )
        }
        prefs.edit().putString(KEY_EVENTS_JSON, arr.toString()).apply()
    }

    private fun loadSessions(): List<CoachChatSession> {
        val rawSessions = prefs.getString(KEY_SESSIONS_JSON, null)
        if (!rawSessions.isNullOrBlank()) {
            return runCatching {
                val arr = JSONArray(rawSessions)
                (0 until arr.length()).mapNotNull { i ->
                    val s = arr.optJSONObject(i) ?: return@mapNotNull null
                    val msgs = parseMessagesArray(s.optJSONArray("messages"))
                    if (msgs.isEmpty()) null else CoachChatSession(
                        id = s.optString("id", UUID.randomUUID().toString()),
                        title = s.optString("title", "Chat"),
                        updatedAtMs = s.optLong("updatedAtMs", System.currentTimeMillis()),
                        messages = msgs
                    )
                }
            }.getOrDefault(emptyList())
        }
        // Migrate legacy single-chat storage if present
        val legacy = prefs.getString(KEY_CHAT_JSON, null) ?: return emptyList()
        val migrated = runCatching { parseMessagesArray(JSONArray(legacy)) }.getOrDefault(emptyList())
        if (migrated.isEmpty()) return emptyList()
        val firstTitle = migrated.firstOrNull { it.role == AiChatRole.USER }?.text?.take(48)?.ifBlank { "Chat" } ?: "Chat"
        return listOf(CoachChatSession(title = firstTitle, messages = migrated))
    }

    private fun parseMessagesArray(arr: JSONArray?): List<AiChatMessage> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text", "")
            if (text.isBlank()) null else AiChatMessage(
                role = if (o.optString("role") == "USER") AiChatRole.USER else AiChatRole.ASSISTANT,
                text = text,
                calendarActionSummary = o.optString("calendarSummary", "").ifBlank { null }
            )
        }
    }

    private fun persistSessions(list: List<CoachChatSession>) {
        val arr = JSONArray()
        list.forEach { s ->
            val msgArr = JSONArray()
            s.messages.forEach { m ->
                msgArr.put(
                    JSONObject()
                        .put("role", m.role.name)
                        .put("text", m.text)
                        .apply { m.calendarActionSummary?.let { put("calendarSummary", it) } }
                )
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title)
                    .put("updatedAtMs", s.updatedAtMs)
                    .put("messages", msgArr)
            )
        }
        prefs.edit().putString(KEY_SESSIONS_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "cmf_coach_calendar_v1"
        private const val KEY_EVENTS_JSON = "events_v1"
        private const val KEY_CHAT_JSON = "chat_v1"
        private const val KEY_SESSIONS_JSON = "sessions_v1"
        private const val KEY_ACTIVE_SESSION_ID = "active_session_v1"

        @Volatile
        private var instance: CoachCalendarStore? = null

        fun getInstance(context: Context): CoachCalendarStore =
            instance ?: synchronized(this) {
                instance ?: CoachCalendarStore(context.applicationContext).also { instance = it }
            }
    }
}
