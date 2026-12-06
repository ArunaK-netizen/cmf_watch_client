package com.cmfwatch.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily

/** Same spacing every page uses, so main tabs and detail pages line up exactly. */
object CmfLayout {
    val pagePadding = 20.dp
    val itemSpacing = 16.dp
}

/**
 * Top bar for pages opened from a tab. It has the same height, background and shadow as
 * [CmfAppHeader], with a round back button where the main header shows the profile button,
 * so moving into a detail page keeps the frame of the screen.
 */
@Composable
fun CmfDetailHeader(backLabel: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 2.dp, ambientColor = Color(0x08000000), spotColor = Color(0x08000000))
            .background(CmfSurfaceLowest.copy(alpha = 0.82f))
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = CmfLayout.pagePadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(CmfPillShape)
                .clickable(onClick = onBack)
                .semantics { role = Role.Button }
                .padding(end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(CmfSurfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to $backLabel", tint = CmfOnSurface, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(backLabel, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/**
 * Layout for every detail page: [CmfDetailHeader], then the same eyebrow + 28 sp title and
 * card spacing as the main tabs.
 */
@Composable
fun CmfDetailScaffold(
    title: String,
    eyebrow: String,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    headerTrailing: (@Composable () -> Unit)? = null,
    titleTrailing: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    Column(modifier.fillMaxSize().background(CmfBackground)) {
        CmfDetailHeader(backLabel, onBack, headerTrailing)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // Room for the bottom navigation bar, as on the main tabs.
            contentPadding = PaddingValues(start = CmfLayout.pagePadding, end = CmfLayout.pagePadding, top = 8.dp, bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(CmfLayout.itemSpacing)
        ) {
            item(key = "__title") {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = eyebrow.uppercase(),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.66.sp,
                            color = CmfOnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = title,
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            letterSpacing = (-0.56).sp,
                            color = CmfOnSurface
                        )
                    }
                    titleTrailing?.invoke()
                }
            }
            content()
        }
    }
}

/** The pill segmented control used on Vitals, shared so every page switches ranges the same way. */
@Composable
fun <T> CmfSegmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CmfPillShape)
            .background(CmfSurfaceLow)
            .padding(4.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CmfPillShape)
                    .then(
                        if (isSelected) Modifier
                            .shadow(2.dp, CmfPillShape, ambientColor = CmfSoftShadow, spotColor = CmfSoftShadow)
                            .background(CmfSurfaceLowest)
                        else Modifier
                    )
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(option) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    fontFamily = InterFontFamily,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (isSelected) CmfOnSurface else CmfOnSurfaceVariant
                )
            }
        }
    }
}

/** Section label in the same style as "Vitals Glance" on the main tabs. */
@Composable
fun CmfSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontFamily = HeadlineFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        color = CmfOnSurface,
        modifier = modifier.padding(start = 4.dp, top = 4.dp)
    )
}
