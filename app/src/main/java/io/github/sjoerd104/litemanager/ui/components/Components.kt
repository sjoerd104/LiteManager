package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.Crossfade
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Extra bottom space every scrolling screen adds so content clears the floating bar. */
val LocalBottomBarClearance = compositionLocalOf { 0.dp }

// ---------------------------------------------------------------------------
// Grouped tiles: items in one group share a card look; corners are round only
// at the top of the first and the bottom of the last item, with small gaps.
// ---------------------------------------------------------------------------

private val Outer = 22.dp
private val Inner = 6.dp

fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) Outer else Inner
    val bottom = if (index == count - 1) Outer else Inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** Small accent-coloured heading above a group. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One tile in a group. Pass [onClick] to make it tappable. */
@Composable
fun GroupTile(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = groupShape(index, count)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = if (index == count - 1) 0.dp else 2.dp),
        shape = shape,
        color = color,
    ) {
        Column(
            Modifier
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            content = content,
        )
    }
}

/** A standalone card (a group of one). */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) = GroupTile(0, 1, modifier, onClick, color, content)

/** Row with optional icon, title, subtitle and trailing content. */
@Composable
fun TileRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** Label on the left, value on the right, KernelPilot style. */
@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.58f))
    }
}

/** A soft pulsing bar that stands in for a value that is still being read. */
@Composable
fun Placeholder(modifier: Modifier = Modifier, width: Dp = 88.dp) {
    val pulse = rememberInfiniteTransition(label = "placeholder")
    val alpha by pulse.animateFloat(
        initialValue = 0.07f,
        targetValue = 0.16f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "placeholderAlpha",
    )
    Box(
        modifier.padding(vertical = 3.dp).width(width).height(14.dp)
            .clip(RoundedCornerShape(7.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)),
    )
}

/**
 * [InfoRow] whose value may still be loading: a placeholder of about one line's height until
 * [value] arrives, then the value fades in where the placeholder was, so the tile keeps its size.
 */
@Composable
fun LoadingInfoRow(label: String, value: String?, modifier: Modifier = Modifier, placeholderWidth: Dp = 88.dp) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
        )
        Crossfade(value, animationSpec = tween(220), modifier = Modifier.weight(0.58f), label = "infoValue") { v ->
            if (v == null) Placeholder(width = placeholderWidth) else Text(v, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A switch inside a tile, with title and subtitle. */
@Composable
fun SwitchTileRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false,
    /** A change is being applied: a small spinner turns in the switch's knob. */
    working: Boolean = false,
    onChange: (Boolean) -> Unit,
) {
    // While [loading], the switch keeps its place but stays hidden, then fades in showing the
    // real state (instead of showing "off" and flipping).
    val alpha by animateFloatAsState(if (loading) 0f else 1f, tween(220), label = "switchAlpha")
    TileRow(title, subtitle = subtitle, icon = icon) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled && !loading,
            modifier = Modifier.graphicsLayer { this.alpha = alpha },
            thumbContent = workingThumb(working),
        )
    }
}

/** Knob content for a [Switch] whose change is being applied: a small spinner, else nothing. */
fun workingThumb(working: Boolean): (@Composable () -> Unit)? =
    if (!working) null else {
        { CircularProgressIndicator(Modifier.size(SwitchDefaults.IconSize), strokeWidth = 2.dp) }
    }

enum class BadgeTone { Neutral, Accent, Warning, Danger, Good }

/** Small rounded tag like App Manager's (System, Frozen, Running, ...). */
@Composable
fun Badge(text: String, tone: BadgeTone = BadgeTone.Neutral, onClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    // Green and amber have no Material role, so they get their own shades; light mode needs
    // darker text than dark mode to stay readable.
    val light = cs.surface.luminance() > 0.5f
    val (bg, fg) = when (tone) {
        BadgeTone.Neutral -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        BadgeTone.Accent -> cs.primaryContainer to cs.onPrimaryContainer
        BadgeTone.Warning -> if (light) Color(0xFFFFE9B8) to Color(0xFF6B4500) else Color(0x33FFB300) to Color(0xFFFFC14D)
        BadgeTone.Danger -> cs.errorContainer to cs.onErrorContainer
        BadgeTone.Good -> if (light) Color(0xFFCDEFD6) to Color(0xFF0F5223) else Color(0x3347C26A) to Color(0xFF7FD99A)
    }
    // No colour animation: badges are in every list row and rarely change.
    val animatedBg = bg
    val label: @Composable () -> Unit = {
        Text(
            text,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
    if (onClick != null) {
        // Without this, Material makes a clickable surface at least 48 dp tall, which pushed
        // the badge down and out of line with the others.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Surface(onClick = onClick, color = animatedBg, shape = RoundedCornerShape(6.dp), content = label)
        }
    } else {
        Surface(color = animatedBg, shape = RoundedCornerShape(6.dp), content = label)
    }
}

@Composable
fun BadgeRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

/** Round tonal button with a label under it (App Manager's action row). */
@Composable
fun RoundAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    /** Shows a ring instead of the icon while working: 0..1, or below 0 when the amount isn't known. */
    progress: Float? = null,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.width(72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled && progress == null,
            shape = CircleShape,
            color = if (danger) cs.errorContainer else cs.secondaryContainer,
            contentColor = if (danger) cs.onErrorContainer else cs.onSecondaryContainer,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    progress == null -> Icon(icon, contentDescription = label)
                    progress < 0f -> CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp, color = LocalContentColor.current)
                    else -> CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 3.dp,
                        color = LocalContentColor.current,
                        trackColor = LocalContentColor.current.copy(alpha = 0.2f),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.38f),
        )
    }
}

/** Bottom padding for lists: the floating bar plus a little air. */
@Composable
fun listPadding(top: Dp = 0.dp): PaddingValues =
    PaddingValues(top = top, bottom = LocalBottomBarClearance.current + 24.dp)
