package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class BarItem(val title: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

/** Height of the floating bar itself, used for list clearance. */
val FloatingBarHeight = 64.dp

/**
 * Floating pill navigation (KernelPilot style). The selected item grows into
 * an icon + label chip with a spring; the others stay icon-only.
 */
@Composable
fun FloatingBar(items: List<BarItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(FloatingBarHeight),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { i, item -> BarButton(item, i == selected) { onSelect(i) } }
        }
    }
}

@Composable
private fun BarButton(item: BarItem, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.secondaryContainer else cs.surfaceContainerHigh, label = "barBg")
    val fg by animateColorAsState(if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant, label = "barFg")
    val padding by animateDpAsState(
        if (selected) 18.dp else 14.dp,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "barPad",
    )
    Surface(
        color = bg,
        contentColor = fg,
        shape = CircleShape,
        modifier = Modifier
            .height(48.dp)
            .clip(CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab),
    ) {
        Row(Modifier.padding(horizontal = padding), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (selected) item.selectedIcon else item.icon, contentDescription = item.title, modifier = Modifier.size(24.dp))
            AnimatedVisibility(
                visible = selected,
                enter = expandHorizontally(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkHorizontally(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                Row {
                    Spacer(Modifier.width(8.dp))
                    Text(item.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}
