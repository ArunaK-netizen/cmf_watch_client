package com.cmfwatch.companion.ui.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.coach.AiCoachClient
import com.cmfwatch.companion.coach.AiCoachStore
import com.cmfwatch.companion.coach.AiConnectionResult
import com.cmfwatch.companion.coach.AiProvider
import com.cmfwatch.companion.coach.CoachCalendarStore
import com.cmfwatch.companion.coach.WireFormat
import com.cmfwatch.companion.domain.algorithms.CoachGoal
import com.cmfwatch.companion.domain.algorithms.HealthCoachEngine
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.storage.AppLocaleManager
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfOptionPickerPopup
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfSectionLabel
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.launch

/**
 * One-time BYOK AI Provider, Model, Goal, and privacy preview settings, kept off the clean Chat UI.
 */
@Composable
fun AiCoachSettingsScreen(
    summary: DashboardSummary,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AiCoachStore.getInstance(context) }
    val calendarStore = remember { CoachCalendarStore.getInstance(context) }
    val config by store.config.collectAsState()
    val events by calendarStore.events.collectAsState()
    val goalVersion by UserGoalStore.version.collectAsState()
    val userGoals = remember(context, goalVersion) { UserGoalStore(context).getGoals() }

    val langTag = remember(context) {
        val appLang = AppLocaleManager.currentLanguage(context)
        if (appLang.tag.isNotEmpty()) appLang.tag else context.resources.configuration.locales.get(0)?.language ?: "en"
    }

    val previewJson = remember(summary, userGoals, config.coachGoal, config.daysPerWeek, langTag, events) {
        val readiness = HealthCoachEngine.analyze(summary, userGoals, config.coachGoal, config.daysPerWeek)
        HealthCoachEngine.buildAnonymizedContextJson(
            summary = summary,
            goals = userGoals,
            report = readiness,
            coachGoal = config.coachGoal,
            daysPerWeek = config.daysPerWeek,
            languageTag = langTag,
            calendarEvents = events
        )
    }

    var endpointDraft by remember(config.provider, config.baseUrl) { mutableStateOf(config.effectiveBaseUrl()) }
    var modelDraft by remember(config.provider, config.model) { mutableStateOf(config.effectiveModel()) }
    var apiKeyDraft by remember(config.provider) { mutableStateOf(store.getApiKey(config.provider)) }
    var showKey by remember { mutableStateOf(false) }

    var showProviderPicker by remember { mutableStateOf(false) }
    var showGoalPicker by remember { mutableStateOf(false) }
    var showDaysPicker by remember { mutableStateOf(false) }
    var showDataPreview by remember { mutableStateOf(false) }
    var testingConn by remember { mutableStateOf(false) }
    var connResult by remember { mutableStateOf<AiConnectionResult?>(null) }

    fun persistDrafts() {
        store.updateSettings(
            provider = config.provider,
            baseUrl = endpointDraft,
            model = modelDraft
        )
        store.setApiKey(config.provider, apiKeyDraft)
    }

    CmfDetailScaffold(
        title = stringResource(R.string.coach_settings_title),
        eyebrow = backLabel,
        backLabel = backLabel,
        onBack = {
            persistDrafts()
            onBack()
        },
        modifier = modifier,
        titleTrailing = {
            CmfStatusPill(
                text = stringResource(R.string.badge_beta),
                container = CmfPrimaryContainer.copy(alpha = 0.14f),
                content = CmfPrimary
            )
        }
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                SettingChoiceRow(
                    title = stringResource(R.string.coach_goal_label),
                    value = coachGoalName(context, config.coachGoal),
                    onClick = { showGoalPicker = true }
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.45f)))
                SettingChoiceRow(
                    title = stringResource(R.string.coach_days_week_label),
                    value = stringResource(R.string.coach_days_week_val, config.daysPerWeek),
                    onClick = { showDaysPicker = true }
                )
            }
        }

        item { CmfSectionLabel(stringResource(R.string.coach_byok_section)) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { showProviderPicker = true }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(CmfPrimaryContainer.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Cloud, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.coach_provider_label), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                        Text(providerName(context, config.provider), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CmfOnSurface)
                    }
                    Text(stringResource(R.string.common_edit), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfPrimary)
                }

                if (config.provider != AiProvider.OFFLINE) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.4f)))

                    if (config.provider.wireFormat == WireFormat.OPENAI_CHAT || config.provider == AiProvider.CUSTOM || config.provider == AiProvider.OLLAMA) {
                        LabeledInput(
                            label = stringResource(R.string.coach_endpoint_label),
                            value = endpointDraft,
                            placeholder = config.provider.defaultBaseUrl.ifEmpty { "https://api.example.com/v1" },
                            onValueChange = {
                                endpointDraft = it
                                store.updateSettings(provider = config.provider, baseUrl = it, model = modelDraft)
                                connResult = null
                            }
                        )
                    }

                    LabeledInput(
                        label = stringResource(R.string.coach_model_label),
                        value = modelDraft,
                        placeholder = config.provider.defaultModel.ifEmpty { "model-id" },
                        onValueChange = {
                            modelDraft = it
                            store.updateSettings(provider = config.provider, baseUrl = endpointDraft, model = it)
                            connResult = null
                        }
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.coach_api_key_label), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CmfSurfaceLow)
                                .border(1.dp, CmfOutlineVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Key, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                if (apiKeyDraft.isEmpty()) {
                                    Text(stringResource(R.string.coach_api_key_hint), fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                                }
                                BasicTextField(
                                    value = apiKeyDraft,
                                    onValueChange = {
                                        apiKeyDraft = it
                                        store.setApiKey(config.provider, it)
                                        connResult = null
                                    },
                                    singleLine = true,
                                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    cursorBrush = SolidColor(CmfPrimary),
                                    textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            IconButton(onClick = { showKey = !showKey }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = null,
                                    tint = CmfOnSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (apiKeyDraft.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Outlined.Lock, null, tint = CmfTertiary, modifier = Modifier.size(12.dp))
                                Text(stringResource(R.string.coach_api_key_saved), fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfTertiary)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CmfPillShape)
                                .background(CmfSurfaceLow)
                                .clickable(enabled = !testingConn) {
                                    persistDrafts()
                                    testingConn = true
                                    connResult = null
                                    scope.launch {
                                        connResult = AiCoachClient.testConnection(
                                            config = store.config.value,
                                            apiKey = store.getApiKey(store.config.value.provider)
                                        )
                                        testingConn = false
                                    }
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(if (testingConn) R.string.coach_testing else R.string.coach_test_connection),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = CmfOnSurface
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CmfPillShape)
                                .background(CmfSurfaceLow)
                                .clickable { showDataPreview = true }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.coach_preview_data),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = CmfPrimary
                            )
                        }
                    }

                    connResult?.let { res ->
                        Text(
                            text = if (res.ok) "OK (${res.latencyMs} ms): ${res.detail}" else res.detail,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (res.ok) CmfTertiary else CmfError
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CmfSurfaceLow).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.HealthAndSafety, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.coach_disclaimer), fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 15.sp, color = CmfOnSurfaceVariant)
            }
        }
    }

    if (showProviderPicker) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.coach_provider_label),
            subtitle = stringResource(R.string.coach_byok_section),
            icon = Icons.Outlined.Cloud,
            iconTint = CmfPrimary,
            options = AiProvider.entries,
            selected = config.provider,
            label = { provider -> providerName(context, provider) },
            onConfirm = { picked ->
                showProviderPicker = false
                store.updateSettings(provider = picked)
                endpointDraft = picked.defaultBaseUrl
                modelDraft = store.config.value.effectiveModel()
                apiKeyDraft = store.getApiKey(picked)
                connResult = null
            },
            onDismiss = { showProviderPicker = false }
        )
    }

    if (showGoalPicker) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.coach_goal_label),
            subtitle = stringResource(R.string.coach_eyebrow),
            icon = Icons.Outlined.FitnessCenter,
            iconTint = CmfPrimary,
            options = CoachGoal.entries,
            selected = config.coachGoal,
            label = { g -> coachGoalName(context, g) },
            onConfirm = { picked ->
                showGoalPicker = false
                store.updateSettings(coachGoal = picked)
            },
            onDismiss = { showGoalPicker = false }
        )
    }

    if (showDaysPicker) {
        CmfOptionPickerPopup(
            title = stringResource(R.string.coach_days_week_label),
            subtitle = stringResource(R.string.coach_eyebrow),
            icon = Icons.Outlined.FitnessCenter,
            iconTint = CmfPrimary,
            options = listOf(2, 3, 4, 5, 6),
            selected = config.daysPerWeek,
            label = { d -> context.getString(R.string.coach_days_week_val, d) },
            onConfirm = { picked ->
                showDaysPicker = false
                store.updateSettings(daysPerWeek = picked)
            },
            onDismiss = { showDaysPicker = false }
        )
    }

    if (showDataPreview) {
        CmfPopupDialog(
            title = stringResource(R.string.coach_preview_title),
            subtitle = stringResource(R.string.coach_preview_sub),
            icon = Icons.Outlined.Lock,
            iconTint = CmfTertiary,
            onDismissRequest = { showDataPreview = false },
            footer = {
                CmfDialogActions(confirmText = stringResource(R.string.common_close), onConfirm = { showDataPreview = false })
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CmfSurfaceLow)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(previewJson, fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 15.sp, color = CmfOnSurface)
            }
        }
    }
}

@Composable
private fun SettingChoiceRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
        Text(value, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfPrimary)
    }
}

@Composable
private fun LabeledInput(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CmfSurfaceLow)
                .border(1.dp, CmfOutlineVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) {
                Text(placeholder, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
            }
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

fun providerName(context: Context, provider: AiProvider): String {
    val res = when (provider) {
        AiProvider.OFFLINE -> R.string.coach_provider_offline
        AiProvider.OPENROUTER -> R.string.coach_provider_openrouter
        AiProvider.OPENAI -> R.string.coach_provider_openai
        AiProvider.GEMINI -> R.string.coach_provider_gemini
        AiProvider.ANTHROPIC -> R.string.coach_provider_anthropic
        AiProvider.GROQ -> R.string.coach_provider_groq
        AiProvider.DEEPSEEK -> R.string.coach_provider_deepseek
        AiProvider.OLLAMA -> R.string.coach_provider_ollama
        AiProvider.CUSTOM -> R.string.coach_provider_custom
    }
    return context.getString(res)
}

private fun coachGoalName(context: Context, goal: CoachGoal): String {
    val res = when (goal) {
        CoachGoal.GENERAL_FITNESS -> R.string.coach_goal_general
        CoachGoal.ENDURANCE_5K -> R.string.coach_goal_endurance
        CoachGoal.FAT_LOSS -> R.string.coach_goal_fat_loss
        CoachGoal.STRENGTH_MUSCLE -> R.string.coach_goal_strength
        CoachGoal.RECOVERY_SLEEP -> R.string.coach_goal_sleep
    }
    return context.getString(res)
}
