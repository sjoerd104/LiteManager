package io.github.sjoerd104.litemanager.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.unit.dp

/** Filled, pill-shaped search box with an animated clear button. */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(min = 52.dp),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            AnimatedVisibility(query.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cs.surfaceContainerHigh,
            unfocusedContainerColor = cs.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
    )
}

/**
 * Search box for a LazyColumn's stickyHeader: on the screen background, with a short fade
 * below it so rows scrolling underneath don't end in a hard edge.
 */
@Composable
fun StickySearch(query: String, onQueryChange: (String) -> Unit, placeholder: String) {
    val bg = MaterialTheme.colorScheme.surface
    Column(Modifier.fillMaxWidth().then(StayPutElement)) {
        Box(Modifier.fillMaxWidth().background(bg)) { SearchField(query, onQueryChange, placeholder) }
        Box(Modifier.fillMaxWidth().height(10.dp).background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f)))))
    }
}

/**
 * Keeps the list still when the search box in its sticky header gets focus or text. Compose asks
 * the list to scroll a focused field into view, but counts the sticky header as covering the
 * list's top. The box is in that header, so the list scrolled all the way up, and what was left of
 * the scroll pulled out the refresh icon, which then stayed. The header is always in view, so the
 * request stops here.
 */
private object StayPutElement : ModifierNodeElement<StayPutNode>() {
    override fun create() = StayPutNode()
    override fun update(node: StayPutNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "stayPut"
    }
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}

private class StayPutNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) = Unit
}

/** Case-insensitive match on any of the given texts. Blank query matches everything. */
fun matchesQuery(query: String, vararg texts: String?): Boolean {
    val q = query.trim()
    return q.isEmpty() || texts.any { it != null && it.contains(q, ignoreCase = true) }
}
