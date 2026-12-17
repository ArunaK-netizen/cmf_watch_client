package com.cmfwatch.companion.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import com.cmfwatch.companion.ui.theme.LocalCmfPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val CmfCardShape = RoundedCornerShape(32.dp)
val CmfPillShape = RoundedCornerShape(50)
val CmfSoftShadow = Color(0x3D000000)
val CmfCardAmbientShadow = Color(0x24000000)
val CmfCardBorder: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.cardBorder

@Composable
fun Modifier.cmfCard(
    radius: Dp = 32.dp,
    elevation: Dp = 10.dp
): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = CmfCardAmbientShadow,
            spotColor = CmfSoftShadow
        )
        .clip(shape)
        .background(CmfSurfaceLowest)
        .border(0.75.dp, CmfCardBorder, shape)
}

@Composable
fun CmfPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String = LocalDate.now()
        .format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
        .uppercase(Locale.getDefault()),
    badge: String? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column {
            Text(
                text = eyebrow,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.66.sp,
                color = CmfOnSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    letterSpacing = (-0.56).sp,
                    color = CmfOnSurface
                )
                if (badge != null) {
                    CmfStatusPill(
                        text = badge,
                        container = CmfPrimaryContainer.copy(alpha = 0.14f),
                        content = CmfPrimary
                    )
                }
            }
        }
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

@Composable
fun CmfSectionTitle(
    title: String,
    action: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = CmfOnSurface
        )
        if (action != null) {
            Text(
                text = action,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CmfPrimary
            )
        }
    }
}

@Composable
fun CmfStatusPill(
    text: String,
    container: Color,
    content: Color = CmfOnSurfaceVariant
) {
    Box(
        modifier = Modifier
            .clip(CmfPillShape)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.66.sp,
            color = content
        )
    }
}

fun DeviceConnectionState.isCmfConnected(): Boolean =
    this == DeviceConnectionState.CONNECTED ||
        this == DeviceConnectionState.CONNECTED_PAIRED ||
        this == DeviceConnectionState.SYNCING ||
        this == DeviceConnectionState.SUBSCRIBING ||
        this == DeviceConnectionState.AUTHENTICATING ||
        this == DeviceConnectionState.DISCOVERING_SERVICES ||
        this == DeviceConnectionState.BONDING

@Composable
fun CmfPulseDot(color: Color, size: Dp = 6.dp) {
    val transition = rememberInfiniteTransition(label = "pulseDot")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { this.alpha = alpha }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun CmfAppHeader(
    connected: Boolean,
    battery: Int?,
    onAvatarClick: () -> Unit,
    deviceName: String? = null,
    accountInitials: String? = null
) {
    val modelBadge = remember(deviceName) {
        WatchModelFormatter.formatBadge(deviceName)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                ambientColor = Color(0x08000000),
                spotColor = Color(0x08000000)
            )
            .background(CmfSurfaceLowest.copy(alpha = 0.82f))
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CMF",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = CmfOnSurface
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(CmfPillShape)
                    .background(CmfSurfaceContainer)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = modelBadge,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.4.sp,
                    color = CmfOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Row(
                modifier = Modifier
                    .clip(CmfPillShape)
                    .background(CmfSurfaceLow)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CmfPulseDot(color = if (connected) CmfTertiaryContainer else CmfOnSurfaceVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.width(6.dp))
                val status = buildString {
                    append(stringResource(if (connected) R.string.status_connected else R.string.status_offline))
                    if (battery != null) append(" · $battery%")
                }
                Text(
                    text = status,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        val accountDesc = stringResource(R.string.account_title)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onAvatarClick)
                .semantics {
                    contentDescription = accountDesc
                    role = Role.Button
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(34.dp).shadow(2.dp, CircleShape).clip(CircleShape)
                    .background(if (!accountInitials.isNullOrBlank()) CmfPrimaryContainer else CmfSurfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                if (!accountInitials.isNullOrBlank()) {
                    Text(
                        text = accountInitials,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = CmfOnSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
