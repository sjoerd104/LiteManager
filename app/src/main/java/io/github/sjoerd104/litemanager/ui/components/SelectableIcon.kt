package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * App icon that turns into a check tile of the same size when [selected]. The tile replaces
 * the icon instead of sitting on top, so no icon corners peek out behind it.
 *
 * Kept cheap on purpose (one float animation, no AnimatedContent): it's in every list row,
 * and heavy rows make scrolling stutter.
 */
@Composable
fun SelectableIcon(selected: Boolean, size: Dp = 44.dp, icon: @Composable () -> Unit) {
    val t by animateFloatAsState(if (selected) 1f else 0f, label = "selectIcon")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (t < 1f) {
            Box(Modifier.graphicsLayer { alpha = 1f - t; scaleX = 1f - 0.2f * t; scaleY = 1f - 0.2f * t }) { icon() }
        }
        if (t > 0f) {
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer { alpha = t; scaleX = 0.8f + 0.2f * t; scaleY = 0.8f + 0.2f * t }
                    .clip(RoundedCornerShape(size * 0.3f))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
