package com.cmfwatch.companion.ui.coach

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.coach.AiChatMessage
import com.cmfwatch.companion.coach.AiChatRole
import com.cmfwatch.companion.coach.AiCoachClient
import com.cmfwatch.companion.coach.AiCoachStore
import com.cmfwatch.companion.coach.AiProvider
import com.cmfwatch.companion.coach.CalendarCategory
import com.cmfwatch.companion.coach.CalendarEventEvaluation
import com.cmfwatch.companion.coach.CalendarEventStatus
import com.cmfwatch.companion.coach.CoachCalendarEvent
import com.cmfwatch.companion.coach.CoachCalendarStore
import com.cmfwatch.companion.coach.CoachWorkoutMatcher
import com.cmfwatch.companion.domain.algorithms.HealthCoachEngine
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.storage.AppLocaleManager
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfSegmented
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSecondary
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as TimeTextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private enum class CoachView { CHAT, CALENDAR }
private enum class CalendarLayout { WEEK, MONTH }

@Composable
fun AiCoachScreen(
    summary: DashboardSummary,
    onOpenSettings: () -> Unit,
    onStartWorkout: (CmfSport, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) },
    onOpenLiveWorkout: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiStore = remember { AiCoachStore.getInstance(context) }
    val calStore = remember { CoachCalendarStore.getInstance(context) }
    val config by aiStore.config.collectAsState()
    val events by calStore.events.collectAsState()
    val messages by calStore.messages.collectAsState()
    val sessions by calStore.sessions.collectAsState()
    val activeSessionId by calStore.activeSessionId.collectAsState()
    val goalVersion by UserGoalStore.version.collectAsState()
    val userGoals = remember(context, goalVersion) { UserGoalStore(context).getGoals() }
    val evaluations = remember(events, summary.workoutsAll) {
        CoachWorkoutMatcher.evaluateEvents(events, summary.workoutsAll)
    }

    var activeView by rememberSaveable { mutableStateOf(CoachView.CHAT) }
    var calendarLayout by rememberSaveable { mutableStateOf(CalendarLayout.WEEK) }
    var selectedDateStr by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var visibleMonthStr by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var editingEvent by remember { mutableStateOf<CoachCalendarEvent?>(null) }
    var showHistory by remember { mutableStateOf(false) }

    val selectedDate = remember(selectedDateStr) { LocalDate.parse(selectedDateStr) }
    val visibleMonth = remember(visibleMonthStr) { YearMonth.parse(visibleMonthStr) }

    val langTag = remember(context) {
        val appLang = AppLocaleManager.currentLanguage(context)
        if (appLang.tag.isNotEmpty()) appLang.tag else context.resources.configuration.locales.get(0)?.language ?: "en"
    }

    val readiness = remember(summary, userGoals, config.coachGoal, config.daysPerWeek) {
        HealthCoachEngine.analyze(
            summary = summary,
            goals = userGoals,
            coachGoal = config.coachGoal,
            daysPerWeek = config.daysPerWeek
        )
    }

    var chatInput by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var chatError by remember { mutableStateOf<String?>(null) }

    fun sendUserMessage(text: String, switchToChat: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty() || sending) return
        if (switchToChat) activeView = CoachView.CHAT

        val userMsg = AiChatMessage(AiChatRole.USER, clean)
        calStore.appendMessage(userMsg)
        chatInput = ""
        chatError = null

        val cfg = aiStore.config.value
        if (cfg.provider == AiProvider.OFFLINE) {
            val isPlanReq = clean.contains("plan", true) || clean.contains("calendar", true) ||
                clean.contains("planifie", true) || clean.contains("calendrier", true) ||
                clean.contains("schedule", true)
            if (isPlanReq) {
                val batch = HealthCoachEngine.offlinePlanAsCalendarBatch(
                    plan = readiness.offlinePlan,
                    today = LocalDate.now(),
                    summaryLabel = context.getString(R.string.coach_calendar_view_link).removeSuffix("›").trim()
                )
                calStore.applyAiOperations(batch)
                val summaryLine = buildString {
                    append(context.getString(R.string.coach_readiness_title))
                    append(": ")
                    append(readiness.score?.let { "$it/100" } ?: "--")
                    append(". ")
                    append(context.getString(R.string.coach_plan_offline_title))
                    append(" added to your calendar.")
                }
                calStore.appendMessage(
                    AiChatMessage(
                        role = AiChatRole.ASSISTANT,
                        text = summaryLine,
                        calendarActionSummary = "${batch.ops.count { it is com.cmfwatch.companion.coach.CalendarOp.Upsert }} events scheduled"
                    )
                )
            } else {
                val reply = buildString {
                    append(context.getString(R.string.coach_readiness_title))
                    append(": ")
                    append(readiness.score?.let { "$it/100" } ?: "--")
                    readiness.lastSleepMinutes?.let { append(" · Sleep ${it / 60}h ${it % 60}m") }
                    readiness.restingBaselineBpm?.let { append(" · Resting HR $it bpm") }
                    append("\n\n")
                    append(context.getString(R.string.coach_ask_offline_hint))
                }
                calStore.appendMessage(AiChatMessage(AiChatRole.ASSISTANT, reply))
            }
            return
        }

        sending = true
        val snapshotJson = HealthCoachEngine.buildAnonymizedContextJson(
            summary = summary,
            goals = userGoals,
            report = readiness,
            coachGoal = cfg.coachGoal,
            daysPerWeek = cfg.daysPerWeek,
            languageTag = langTag,
            calendarEvents = calStore.upcomingEventsSummary()
        )
        val historySnapshot = (messages + userMsg).takeLast(12)

        scope.launch {
            val res = AiCoachClient.chat(
                config = cfg,
                apiKey = aiStore.getApiKey(cfg.provider),
                contextJson = snapshotJson,
                languageTag = langTag,
                history = historySnapshot
            )
            sending = false
            res.onSuccess { parsed ->
                val batch = parsed.calendarBatch
                if (batch != null) {
                    calStore.applyAiOperations(batch)
                }
                calStore.appendMessage(
                    AiChatMessage(
                        role = AiChatRole.ASSISTANT,
                        text = parsed.visibleText,
                        calendarActionSummary = batch?.summary
                    )
                )
            }.onFailure { err ->
                chatError = err.message ?: "Request failed"
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
            .statusBarsPadding()
    ) {
        // Minimal ChatGPT-style top header with Chat / Calendar toggle and Settings gear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.nav_coach),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = CmfOnSurface
                )
                CmfStatusPill(
                    text = stringResource(R.string.badge_beta),
                    container = CmfPrimaryContainer.copy(alpha = 0.14f),
                    content = CmfPrimary
                )
            }

            Row(
                modifier = Modifier
                    .clip(CmfPillShape)
                    .background(CmfSurfaceContainer)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                CoachViewPill(
                    label = stringResource(R.string.coach_tab_chat),
                    selected = activeView == CoachView.CHAT,
                    onClick = { activeView = CoachView.CHAT }
                )
                CoachViewPill(
                    label = stringResource(R.string.coach_tab_calendar),
                    selected = activeView == CoachView.CALENDAR,
                    onClick = { activeView = CoachView.CALENDAR }
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeView == CoachView.CHAT) {
                    IconButton(onClick = { showHistory = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.History, stringResource(R.string.coach_history_title), tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    if (messages.isNotEmpty()) {
                        IconButton(onClick = { calStore.startNewChat(); chatError = null }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.EditNote, stringResource(R.string.coach_new_chat), tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                } else if (activeView == CoachView.CALENDAR) {
                    IconButton(
                        onClick = {
                            editingEvent = CoachCalendarEvent(
                                date = selectedDate.toString(),
                                startTime = "07:30",
                                durationMinutes = 35,
                                title = "",
                                category = CalendarCategory.CARDIO,
                                createdByAi = false
                            )
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.Add, stringResource(R.string.coach_calendar_add_event), tint = CmfPrimary, modifier = Modifier.size(22.dp))
                    }
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Tune, stringResource(R.string.coach_settings_title), tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (activeView == CoachView.CHAT) {
            PureCoachChatContent(
                messages = messages,
                chatInput = chatInput,
                onInputChange = { chatInput = it },
                sending = sending,
                chatError = chatError,
                needsKeySetup = config.provider != AiProvider.OFFLINE && config.provider.requiresApiKey && !config.hasApiKey,
                isOfflineMode = config.provider == AiProvider.OFFLINE,
                onSend = { sendUserMessage(chatInput) },
                onQuickPrompt = { sendUserMessage(it) },
                onOpenCalendar = { activeView = CoachView.CALENDAR },
                onOpenSettings = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
        } else {
            WorkoutPlanCalendarContent(
                events = events,
                evaluations = evaluations,
                isWorkoutActive = summary.isWorkoutActive,
                selectedDate = selectedDate,
                visibleMonth = visibleMonth,
                layout = calendarLayout,
                onLayoutChange = { calendarLayout = it },
                onSelectDate = { d ->
                    selectedDateStr = d.toString()
                    visibleMonthStr = YearMonth.from(d).toString()
                },
                onShiftPeriod = { delta ->
                    if (calendarLayout == CalendarLayout.MONTH) {
                        visibleMonthStr = visibleMonth.plusMonths(delta.toLong()).toString()
                    } else {
                        val shifted = selectedDate.plusWeeks(delta.toLong())
                        selectedDateStr = shifted.toString()
                        visibleMonthStr = YearMonth.from(shifted).toString()
                    }
                },
                onJumpToday = {
                    val now = LocalDate.now()
                    selectedDateStr = now.toString()
                    visibleMonthStr = YearMonth.from(now).toString()
                },
                onToggleCompleted = { calStore.toggleCompleted(it) },
                onStartSport = { sport ->
                    onStartWorkout(sport) { ok ->
                        val msg = if (ok) "${sport.displayName} started on the watch"
                        else "The watch didn't confirm ${sport.displayName}. Check the watch and connection."
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        if (ok) onOpenLiveWorkout()
                    }
                },
                onOpenLiveWorkout = onOpenLiveWorkout,
                onEditEvent = { editingEvent = it },
                onAddForDay = {
                    editingEvent = CoachCalendarEvent(
                        date = selectedDate.toString(),
                        startTime = "07:30",
                        durationMinutes = 35,
                        title = "",
                        category = CalendarCategory.CARDIO,
                        workoutTypeName = CmfSport.OUTDOOR_RUN.name,
                        createdByAi = false
                    )
                },
                onAskAiPlan = {
                    sendUserMessage(context.getString(R.string.coach_prompt_plan_week), switchToChat = true)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    editingEvent?.let { ev ->
        CalendarEventEditorDialog(
            initial = ev,
            isNew = events.none { it.id == ev.id },
            onDismiss = { editingEvent = null },
            onSave = { updated ->
                calStore.upsertManualEvent(updated)
                editingEvent = null
            },
            onDelete = {
                calStore.deleteEvent(ev.id)
                editingEvent = null
            }
        )
    }

    if (showHistory) {
        CmfPopupDialog(
            title = stringResource(R.string.coach_history_title),
            subtitle = null,
            icon = Icons.Outlined.History,
            iconTint = CmfPrimary,
            onDismissRequest = { showHistory = false },
            footer = {
                CmfDialogActions(
                    confirmText = stringResource(R.string.coach_new_chat),
                    dismissText = stringResource(R.string.common_close),
                    onDismiss = { showHistory = false },
                    onConfirm = {
                        calStore.startNewChat()
                        chatError = null
                        showHistory = false
                    }
                )
            }
        ) {
            if (sessions.isEmpty()) {
                Text(
                    text = stringResource(R.string.coach_history_empty),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val isActive = session.id == activeSessionId
                        val formattedTime = remember(session.updatedAtMs) {
                            java.time.Instant.ofEpochMilli(session.updatedAtMs)
                                .atZone(java.time.ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("MMM d · HH:mm", Locale.getDefault()))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isActive) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLow)
                                .border(
                                    width = 1.dp,
                                    color = if (isActive) CmfPrimaryContainer.copy(alpha = 0.55f) else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    calStore.selectSession(session.id)
                                    chatError = null
                                    showHistory = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = session.title.ifBlank { stringResource(R.string.coach_new_chat) },
                                    fontFamily = InterFontFamily,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = CmfOnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$formattedTime · ${session.messages.size} msgs",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.sp,
                                    color = CmfOnSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { calStore.deleteSession(session.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = stringResource(R.string.coach_calendar_delete),
                                    tint = CmfOnSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachViewPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = InterFontFamily,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        fontSize = 12.sp,
        color = if (selected) CmfOnSurface else CmfOnSurfaceVariant,
        modifier = Modifier
            .clip(CmfPillShape)
            .background(if (selected) CmfSurfaceLowest else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

@Composable
private fun PureCoachChatContent(
    messages: List<AiChatMessage>,
    chatInput: String,
    onInputChange: (String) -> Unit,
    sending: Boolean,
    chatError: String?,
    needsKeySetup: Boolean,
    isOfflineMode: Boolean,
    onSend: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, sending) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .padding(bottom = 86.dp) // clear floating bottom nav cleanly
    ) {
        if (needsKeySetup || isOfflineMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.coach_setup_banner) + "  ›",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfPrimary,
                    modifier = Modifier
                        .clip(CmfPillShape)
                        .background(CmfPrimaryContainer.copy(alpha = 0.10f))
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(CmfPrimaryContainer.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.AutoAwesome, null, tint = CmfPrimary, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.coach_chat_empty_title),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = CmfOnSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.coach_chat_empty_sub),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = CmfOnSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                val prompts = listOf(
                    stringResource(R.string.coach_prompt_plan_week),
                    stringResource(R.string.coach_prompt_readiness),
                    stringResource(R.string.coach_prompt_sleep),
                    stringResource(R.string.coach_prompt_adjust)
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    prompts.forEach { prompt ->
                        Text(
                            text = prompt,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = CmfOnSurface,
                            modifier = Modifier
                                .clip(CmfPillShape)
                                .background(CmfSurfaceLowest)
                                .border(0.75.dp, CmfOutlineVariant.copy(alpha = 0.55f), CmfPillShape)
                                .clickable { onQuickPrompt(prompt) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(messages) { msg ->
                    if (msg.role == AiChatRole.USER) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 290.dp)
                                    .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                                    .background(CmfPrimaryContainer)
                                    .padding(horizontal = 15.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = msg.text,
                                    fontFamily = InterFontFamily,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = Color.White
                                )
                            }
                        }
                    } else {
                        // Clean ChatGPT-style borderless editorial reply + optional Calendar Action pill
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MarkdownMessageText(
                                markdown = msg.text,
                                modifier = Modifier.fillMaxWidth()
                            )
                            msg.calendarActionSummary?.let { calSummary ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(CmfSurfaceLowest)
                                        .border(0.75.dp, CmfOutlineVariant.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                        .clickable(onClick = onOpenCalendar)
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.EditCalendar, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = calSummary,
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = CmfOnSurface,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Text(
                                        text = stringResource(R.string.coach_calendar_view_link),
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = CmfPrimary
                                    )
                                }
                            }
                        }
                    }
                }
                if (sending) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = CmfPrimary)
                            Text(stringResource(R.string.coach_generating), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                        }
                    }
                }
                chatError?.let { err ->
                    item {
                        Text(err, fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfError)
                    }
                }
            }
        }

        // ChatGPT-style floating pill composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .shadow(8.dp, RoundedCornerShape(28.dp), ambientColor = Color(0x16000000), spotColor = Color(0x16000000))
                .clip(RoundedCornerShape(28.dp))
                .background(CmfSurfaceLowest)
                .border(0.75.dp, CmfOutlineVariant.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f).padding(vertical = 6.dp)) {
                if (chatInput.isEmpty()) {
                    Text(stringResource(R.string.coach_chat_input_hint), fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant)
                }
                BasicTextField(
                    value = chatInput,
                    onValueChange = onInputChange,
                    maxLines = 4,
                    cursorBrush = SolidColor(CmfPrimary),
                    textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurface),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(8.dp))
            val canSend = chatInput.isNotBlank() && !sending
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (canSend) CmfPrimaryContainer else CmfSurfaceHigh)
                    .clickable(enabled = canSend, onClick = onSend),
                contentAlignment = Alignment.Center
            ) {
                if (sending) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = CmfPrimary)
                } else {
                    Icon(
                        Icons.Outlined.ArrowUpward,
                        contentDescription = null,
                        tint = if (canSend) Color.White else CmfOnSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkoutPlanCalendarContent(
    events: List<CoachCalendarEvent>,
    evaluations: Map<String, CalendarEventEvaluation>,
    isWorkoutActive: Boolean,
    selectedDate: LocalDate,
    visibleMonth: YearMonth,
    layout: CalendarLayout,
    onLayoutChange: (CalendarLayout) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onShiftPeriod: (Int) -> Unit,
    onJumpToday: () -> Unit,
    onToggleCompleted: (String) -> Unit,
    onStartSport: (CmfSport) -> Unit,
    onOpenLiveWorkout: () -> Unit,
    onEditEvent: (CoachCalendarEvent) -> Unit,
    onAddForDay: () -> Unit,
    onAskAiPlan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val today = LocalDate.now()
    val locale = Locale.getDefault()
    val eventsByDate = remember(events) { events.groupBy { it.date } }
    val dayEvents = remember(eventsByDate, selectedDate) {
        eventsByDate[selectedDate.toString()].orEmpty().sortedBy { it.startTime }
    }
    val monthHeader = remember(visibleMonth, selectedDate, layout, locale) {
        val ym = if (layout == CalendarLayout.WEEK) YearMonth.from(selectedDate) else visibleMonth
        ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            .replaceFirstChar { it.uppercase(locale) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Google Calendar-style header + Week/Month switcher
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onShiftPeriod(-1) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.ChevronLeft, null, tint = CmfOnSurface)
                    }
                    Text(monthHeader, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = CmfOnSurface)
                    IconButton(onClick = { onShiftPeriod(1) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.ChevronRight, null, tint = CmfOnSurface)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.common_today),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = CmfPrimary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .background(CmfPrimaryContainer.copy(alpha = 0.12f))
                            .clickable(onClick = onJumpToday)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    val weekLbl = stringResource(R.string.coach_calendar_week)
                    val monthLbl = stringResource(R.string.coach_calendar_month)
                    Text(
                        text = if (layout == CalendarLayout.WEEK) monthLbl else weekLbl,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = CmfOnSurface,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .background(CmfSurfaceContainer)
                            .clickable {
                                onLayoutChange(if (layout == CalendarLayout.WEEK) CalendarLayout.MONTH else CalendarLayout.WEEK)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Visual Week Strip or Month Grid with colored event dots
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(Modifier.fillMaxWidth()) {
                    val daysOfWeek = DayOfWeek.entries
                    daysOfWeek.forEach { dow ->
                        Text(
                            text = dow.getDisplayName(TimeTextStyle.NARROW, locale),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = CmfOnSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (layout == CalendarLayout.WEEK) {
                    val weekStart = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0..6).forEach { i ->
                            val d = weekStart.plusDays(i.toLong())
                            CalendarDayCell(
                                date = d,
                                isToday = d == today,
                                isSelected = d == selectedDate,
                                inCurrentMonth = true,
                                events = eventsByDate[d.toString()].orEmpty(),
                                evaluations = evaluations,
                                onClick = { onSelectDate(d) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    val firstOfMonth = visibleMonth.atDay(1)
                    val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0..5).forEach { weekIdx ->
                            val weekFirst = gridStart.plusWeeks(weekIdx.toLong())
                            if (weekIdx < 5 || YearMonth.from(weekFirst) == visibleMonth || YearMonth.from(weekFirst.plusDays(6)) == visibleMonth) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    (0..6).forEach { dow ->
                                        val d = weekFirst.plusDays(dow.toLong())
                                        CalendarDayCell(
                                            date = d,
                                            isToday = d == today,
                                            isSelected = d == selectedDate,
                                            inCurrentMonth = YearMonth.from(d) == visibleMonth,
                                            events = eventsByDate[d.toString()].orEmpty(),
                                            evaluations = evaluations,
                                            onClick = { onSelectDate(d) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selected Day Agenda header
        item {
            val dayStr = selectedDate.format(DateTimeFormatter.ofPattern("EEE, MMM d", locale))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dayStr, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = CmfOnSurface)
                Text(
                    text = "+ " + stringResource(R.string.coach_calendar_add_event),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfPrimary,
                    modifier = Modifier.clip(CmfPillShape).clickable(onClick = onAddForDay).padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (dayEvents.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().cmfCard().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.CalendarMonth, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(30.dp))
                    Text(stringResource(R.string.coach_calendar_empty_day), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                    Text(
                        text = stringResource(R.string.coach_calendar_ask_ai_btn),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .background(CmfPrimaryContainer)
                            .clickable(onClick = onAskAiPlan)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
        } else {
            items(dayEvents, key = { it.id }) { ev ->
                GoogleCalendarEventCard(
                    event = ev,
                    evaluation = evaluations[ev.id],
                    isWorkoutActive = isWorkoutActive,
                    onToggleDone = { onToggleCompleted(ev.id) },
                    onStartSport = onStartSport,
                    onOpenLiveWorkout = onOpenLiveWorkout,
                    onClick = { onEditEvent(ev) }
                )
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    inCurrentMonth: Boolean,
    events: List<CoachCalendarEvent>,
    evaluations: Map<String, CalendarEventEvaluation>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isSelected -> CmfPrimaryContainer
                        isToday -> CmfPrimaryContainer.copy(alpha = 0.14f)
                        else -> Color.Transparent
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                fontFamily = InterFontFamily,
                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                color = when {
                    isSelected -> Color.White
                    isToday -> CmfPrimary
                    inCurrentMonth -> CmfOnSurface
                    else -> CmfOnSurfaceVariant.copy(alpha = 0.4f)
                }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.height(6.dp)) {
            events.take(3).forEach { ev ->
                val done = evaluations[ev.id]?.isStruckOff ?: ev.completed
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(categoryColor(ev.category).copy(alpha = if (done) 0.45f else 1f))
                )
            }
        }
    }
}

@Composable
private fun GoogleCalendarEventCard(
    event: CoachCalendarEvent,
    evaluation: CalendarEventEvaluation?,
    isWorkoutActive: Boolean,
    onToggleDone: () -> Unit,
    onStartSport: (CmfSport) -> Unit,
    onOpenLiveWorkout: () -> Unit,
    onClick: () -> Unit
) {
    val accent = categoryColor(event.category)
    val struckOff = evaluation?.isStruckOff ?: event.completed
    val linkedSport = evaluation?.linkedSport ?: CoachWorkoutMatcher.resolveSport(event)

    val statusInfo: Pair<String, Color>? = when (evaluation?.status) {
        CalendarEventStatus.COMPLETED_VERIFIED -> {
            val text = if (evaluation.onTime) {
                stringResource(
                    R.string.coach_calendar_verified_on_time,
                    evaluation.matchedTimeHhMm ?: event.startTime,
                    evaluation.matchedDurationMin
                )
            } else {
                stringResource(
                    R.string.coach_calendar_verified_shifted,
                    evaluation.matchedTimeHhMm ?: event.startTime,
                    evaluation.matchedDurationMin,
                    event.startTime
                )
            }
            text to CmfTertiaryContainer
        }
        CalendarEventStatus.PARTIAL -> {
            stringResource(
                R.string.coach_calendar_partial_match,
                evaluation.matchedDurationMin,
                event.durationMinutes,
                evaluation.matchedTimeHhMm ?: event.startTime
            ) to CmfPrimary
        }
        CalendarEventStatus.MISSED -> {
            stringResource(R.string.coach_calendar_missed, event.startTime) to CmfError
        }
        CalendarEventStatus.DUE_NOW -> {
            stringResource(R.string.coach_calendar_due_now, event.startTime) to CmfPrimary
        }
        CalendarEventStatus.MANUAL_DONE -> {
            stringResource(R.string.coach_calendar_manual_done) to CmfTertiaryContainer
        }
        CalendarEventStatus.UPCOMING, null -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard(radius = 20.dp)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(52.dp)) {
                Text(
                    text = event.startTime,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (struckOff) CmfOnSurfaceVariant else CmfOnSurface
                )
                Text("${event.durationMinutes}m", fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
            }
            Box(
                Modifier
                    .width(4.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent.copy(alpha = if (struckOff) 0.45f else 1f))
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = event.title,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    textDecoration = if (struckOff) TextDecoration.LineThrough else null,
                    color = if (struckOff) CmfOnSurfaceVariant else CmfOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = event.targetZone,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = accent
                    )
                    if (event.notes.isNotBlank()) {
                        Text(
                            text = "· ${event.notes}",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = CmfOnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                statusInfo?.let { (label, tint) ->
                    Text(
                        text = label,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (struckOff) CmfTertiaryContainer else CmfSurfaceLow)
                    .border(1.5.dp, if (struckOff) CmfTertiaryContainer else CmfOutlineVariant, CircleShape)
                    .clickable(onClick = onToggleDone),
                contentAlignment = Alignment.Center
            ) {
                if (struckOff) {
                    Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }

        if (linkedSport != null && !struckOff) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(CmfPillShape)
                        .background(CmfSurfaceLow)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Outlined.Watch, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(13.dp))
                    Text(
                        text = linkedSport.displayName + if (linkedSport.isGpsEnabled) " · GPS" else "",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CmfPillShape)
                        .background(CmfPrimaryContainer)
                        .clickable {
                            if (isWorkoutActive) onOpenLiveWorkout() else onStartSport(linkedSport)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text(
                        text = if (isWorkoutActive) {
                            stringResource(R.string.coach_calendar_open_live)
                        } else {
                            stringResource(R.string.coach_calendar_start_workout, linkedSport.displayName)
                        },
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEventEditorDialog(
    initial: CoachCalendarEvent,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (CoachCalendarEvent) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var time by remember { mutableStateOf(initial.startTime) }
    var duration by remember { mutableStateOf(initial.durationMinutes.toString()) }
    var notes by remember { mutableStateOf(initial.notes) }
    var category by remember { mutableStateOf(initial.category) }
    var selectedSport by remember { mutableStateOf(CoachWorkoutMatcher.resolveSport(initial)) }
    var showSportPicker by remember { mutableStateOf(false) }

    CmfPopupDialog(
        title = stringResource(if (isNew) R.string.coach_calendar_add_event else R.string.coach_calendar_edit_event),
        subtitle = initial.date,
        icon = Icons.Outlined.CalendarMonth,
        iconTint = categoryColor(category),
        onDismissRequest = onDismiss,
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CmfDialogActions(
                    confirmText = stringResource(R.string.common_save),
                    confirmEnabled = title.trim().isNotEmpty(),
                    dismissText = stringResource(R.string.common_cancel),
                    onDismiss = onDismiss,
                    onConfirm = {
                        onSave(
                            initial.copy(
                                title = title.trim(),
                                startTime = time.trim().ifBlank { "07:30" },
                                durationMinutes = (duration.toIntOrNull() ?: initial.durationMinutes).coerceIn(5, 300),
                                category = category,
                                notes = notes.trim(),
                                workoutTypeName = selectedSport?.name ?: CoachWorkoutMatcher.NONE_SPORT_SENTINEL
                            )
                        )
                    }
                )
                if (!isNew) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Text(
                            text = stringResource(R.string.coach_calendar_delete),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = CmfError,
                            modifier = Modifier.clip(CmfPillShape).clickable(onClick = onDelete).padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogField(stringResource(R.string.coach_calendar_title_label), title, "Easy Run") { title = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogField(stringResource(R.string.coach_calendar_time_label), time, "07:30", Modifier.weight(1f)) { time = it }
                DialogField(stringResource(R.string.coach_calendar_duration_label), duration, "35", Modifier.weight(1f)) { duration = it }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.coach_calendar_sport_label),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CmfSurfaceLow)
                        .border(1.dp, CmfOutlineVariant.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable { showSportPicker = true }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Watch, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                        Text(
                            text = selectedSport?.displayName ?: stringResource(R.string.coach_calendar_no_sport),
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            color = CmfOnSurface
                        )
                    }
                    Text(stringResource(R.string.common_edit), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfPrimary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CalendarCategory.entries.forEach { cat ->
                    val sel = cat == category
                    val c = categoryColor(cat)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CmfPillShape)
                            .background(if (sel) c.copy(alpha = 0.20f) else CmfSurfaceLow)
                            .border(1.dp, if (sel) c else Color.Transparent, CmfPillShape)
                            .clickable {
                                category = cat
                                if (cat == CalendarCategory.REST || cat == CalendarCategory.SLEEP) {
                                    selectedSport = null
                                } else if (selectedSport == null) {
                                    selectedSport = when (cat) {
                                        CalendarCategory.STRENGTH -> CmfSport.STRENGTH_TRAINING
                                        CalendarCategory.RECOVERY -> CmfSport.OUTDOOR_WALK
                                        else -> CmfSport.OUTDOOR_RUN
                                    }
                                }
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                    }
                }
            }
            DialogField(stringResource(R.string.coach_calendar_notes_label), notes, "Zone 2…") { notes = it }
        }
    }

    if (showSportPicker) {
        CmfPopupDialog(
            title = stringResource(R.string.coach_calendar_sport_label),
            subtitle = null,
            icon = Icons.Outlined.Watch,
            iconTint = CmfPrimary,
            onDismissRequest = { showSportPicker = false },
            footer = {
                CmfDialogActions(
                    confirmText = stringResource(R.string.common_close),
                    dismissText = stringResource(R.string.common_cancel),
                    onDismiss = { showSportPicker = false },
                    onConfirm = { showSportPicker = false }
                )
            }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    val noneSel = selectedSport == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (noneSel) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLow)
                            .clickable {
                                selectedSport = null
                                showSportPicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.coach_calendar_no_sport), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface)
                        if (noneSel) Icon(Icons.Outlined.Check, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                    }
                }
                items(CoachWorkoutMatcher.selectableWorkoutSports, key = { it.name }) { sport ->
                    val sel = selectedSport == sport
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLow)
                            .clickable {
                                selectedSport = sport
                                showSportPicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = sport.displayName + if (sport.isGpsEnabled) " · GPS" else "",
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            color = CmfOnSurface
                        )
                        if (sel) Icon(Icons.Outlined.Check, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogField(
    label: String,
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = CmfOnSurfaceVariant)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CmfSurfaceLow)
                .border(1.dp, CmfOutlineVariant.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (value.isEmpty()) Text(placeholder, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(CmfPrimary),
                textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun categoryColor(category: CalendarCategory): Color = when (category) {
    CalendarCategory.CARDIO -> CmfPrimaryContainer
    CalendarCategory.STRENGTH -> CmfSecondary
    CalendarCategory.RECOVERY -> CmfTertiaryContainer
    CalendarCategory.SLEEP -> CmfTertiary
    CalendarCategory.REST -> CmfOnSurfaceVariant
}
