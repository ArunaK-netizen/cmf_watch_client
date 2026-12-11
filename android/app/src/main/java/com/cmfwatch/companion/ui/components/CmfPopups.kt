package com.cmfwatch.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cmfwatch.companion.R
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

val CmfDialogShape = RoundedCornerShape(28.dp)
private val TileShape = RoundedCornerShape(16.dp)

/**
 * Shared clinical-light modal container replacing stock Material AlertDialogs across the app.
 */
@Composable
fun CmfPopupDialog(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = CmfPrimaryContainer,
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    showCloseButton: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = dismissOnClickOutside,
            dismissOnBackPress = dismissOnClickOutside
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 410.dp)
                .shadow(24.dp, CmfDialogShape, ambientColor = Color(0x28000000), spotColor = Color(0x28000000))
                .clip(CmfDialogShape)
                .background(CmfSurfaceLowest)
                .border(1.dp, CmfOutlineVariant.copy(alpha = 0.35f), CmfDialogShape)
                .padding(22.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(iconTint.copy(alpha = 0.13f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        lineHeight = 23.sp,
                        color = CmfOnSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                }
                if (showCloseButton) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(CmfSurfaceLow)
                            .clickable(onClick = onDismissRequest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close", tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            content()

            if (footer != null) {
                Spacer(Modifier.height(20.dp))
                footer()
            }
        }
    }
}

@Composable
fun CmfDialogActions(
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String = "Cancel",
    onDismiss: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    confirmColor: Color = CmfPrimaryContainer
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CmfPillShape)
                    .background(CmfSurfaceLow)
                    .border(1.dp, CmfOutlineVariant.copy(alpha = 0.45f), CmfPillShape)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = dismissText,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = CmfOnSurface
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(CmfPillShape)
                .background(if (confirmEnabled) confirmColor else CmfSurfaceHigh)
                .clickable(enabled = confirmEnabled, onClick = onConfirm)
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = confirmText,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = if (confirmEnabled) Color.White else CmfOnSurfaceVariant
            )
        }
    }
}

@Composable
fun CmfConfirmPopup(
    title: String,
    body: String,
    icon: ImageVector,
    confirmText: String,
    destructive: Boolean = false,
    warningNote: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = if (destructive) CmfError else CmfPrimaryContainer
    CmfPopupDialog(
        title = title,
        icon = icon,
        iconTint = accent,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = confirmText,
                onConfirm = onConfirm,
                dismissText = "Cancel",
                onDismiss = onDismiss,
                confirmColor = accent
            )
        }
    ) {
        Text(
            text = body,
            fontFamily = InterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = CmfOnSurfaceVariant
        )
        if (!warningNote.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = warningNote,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TileShape)
                    .background(accent.copy(alpha = 0.08f))
                    .padding(12.dp)
            )
        }
    }
}

/**
 * Rich visual selection popup replacing minimal DropdownMenus — shows a live readout banner and
 * tactile selection tiles (grid for threshold/numeric options, sleek radio cards otherwise).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> CmfOptionPickerPopup(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    iconTint: Color = CmfPrimaryContainer,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    helperForOption: ((T) -> String)? = null,
    onConfirm: (T) -> Unit,
    onDismiss: () -> Unit
) {
    var staged by remember(selected, options) { mutableStateOf(selected ?: options.first()) }
    val useChipGrid = options.size >= 4

    CmfPopupDialog(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconTint = iconTint,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = "Apply",
                onConfirm = { onConfirm(staged) },
                dismissText = "Cancel",
                onDismiss = onDismiss
            )
        }
    ) {
        // Highlighted live readout card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TileShape)
                .background(CmfSurfaceLow)
                .border(1.dp, iconTint.copy(alpha = 0.25f), TileShape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label(staged),
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = CmfOnSurface
            )
            helperForOption?.invoke(staged)?.let { hint ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = hint,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = iconTint,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (useChipGrid) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 3
            ) {
                options.forEach { option ->
                    val isSelected = option == staged
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .clip(TileShape)
                            .background(if (isSelected) iconTint else CmfSurfaceLow)
                            .border(
                                1.dp,
                                if (isSelected) iconTint else CmfOutlineVariant.copy(alpha = 0.38f),
                                TileShape
                            )
                            .clickable { staged = option }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label(option),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = if (isSelected) Color.White else CmfOnSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    val isSelected = option == staged
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TileShape)
                            .background(if (isSelected) iconTint.copy(alpha = 0.12f) else CmfSurfaceLow)
                            .border(
                                1.dp,
                                if (isSelected) iconTint else CmfOutlineVariant.copy(alpha = 0.35f),
                                TileShape
                            )
                            .clickable { staged = option }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label(option),
                            fontFamily = InterFontFamily,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 15.sp,
                            color = if (isSelected) iconTint else CmfOnSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(Icons.Outlined.Check, null, tint = iconTint, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CmfTimePickerPopup(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    icon: ImageVector,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = is24Hour
    )
    CmfPopupDialog(
        title = title,
        subtitle = if (is24Hour) "24-hour clock" else "12-hour clock",
        icon = icon,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = "Set time",
                onConfirm = { onConfirm(state.hour, state.minute) },
                dismissText = "Cancel",
                onDismiss = onDismiss
            )
        }
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = CmfSurfaceLow,
                    clockDialSelectedContentColor = Color.White,
                    clockDialUnselectedContentColor = CmfOnSurface,
                    selectorColor = CmfPrimaryContainer,
                    containerColor = CmfSurfaceLowest,
                    periodSelectorBorderColor = CmfOutlineVariant,
                    periodSelectorSelectedContainerColor = CmfPrimaryContainer,
                    periodSelectorSelectedContentColor = Color.White,
                    periodSelectorUnselectedContainerColor = CmfSurfaceLow,
                    periodSelectorUnselectedContentColor = CmfOnSurface,
                    timeSelectorSelectedContainerColor = CmfPrimaryContainer.copy(alpha = 0.16f),
                    timeSelectorUnselectedContainerColor = CmfSurfaceLow,
                    timeSelectorSelectedContentColor = CmfPrimary,
                    timeSelectorUnselectedContentColor = CmfOnSurface
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CmfDatePickerPopup(
    initialDate: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = CmfDialogShape,
        colors = DatePickerDefaults.colors(containerColor = CmfSurfaceLowest),
        confirmButton = {
            Box(
                modifier = Modifier
                    .padding(end = 12.dp, bottom = 8.dp)
                    .clip(CmfPillShape)
                    .background(CmfPrimaryContainer)
                    .clickable {
                        val ms = datePickerState.selectedDateMillis ?: initialMillis
                        val picked = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        onConfirm(picked)
                    }
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(stringResource(R.string.common_select_date), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White)
            }
        },
        dismissButton = {
            Box(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .clip(CmfPillShape)
                    .background(CmfSurfaceLow)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(stringResource(R.string.common_cancel), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
            }
        }
    ) {
        DatePicker(
            state = datePickerState,
            colors = DatePickerDefaults.colors(
                containerColor = CmfSurfaceLowest,
                selectedDayContainerColor = CmfPrimaryContainer,
                selectedDayContentColor = Color.White,
                todayDateBorderColor = CmfPrimaryContainer,
                todayContentColor = CmfPrimary
            )
        )
    }
}
