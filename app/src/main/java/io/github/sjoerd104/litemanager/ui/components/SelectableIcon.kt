package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * App icon that flips to a check tile of the same size when [selected]. The tile replaces
 * the icon instead of sitting on top, so no icon corners peek out behind it.
 */
@Composable
fun SelectableIcon(selected: Boolean, size: Dp = 44.dp, icon: @Composable () -> Unit) {
    AnimatedContent(
        selected,
        transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
        contentAlignment = Alignment.Center,
        label = "selectIcon",
    ) { isSelected ->
        if (isSelected) {
            Surface(shape = RoundedCornerShape(size * 0.3f), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        } else {
            Box(Modifier.size(size)) { icon() }
        }
    }
}
