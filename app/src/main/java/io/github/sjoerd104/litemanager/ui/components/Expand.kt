package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize

/**
 * Open and close for a section that unfolds inside a list item. Both directions start moving
 * at full speed on the tap (Material's emphasized decelerate curve), so it feels immediate.
 * Closing only clips the content as it shrinks, so the card never sits there empty.
 */
object Expand {
    private val Decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    val enter: EnterTransition =
        expandVertically(tween(300, easing = Decelerate), expandFrom = Alignment.Top) +
            fadeIn(tween(150, easing = LinearEasing))

    /** For a tile whose content arrives later: grows into place once, with the same feel. */
    val sizeSpec = tween<IntSize>(300, easing = Decelerate)

    val exit: ExitTransition =
        shrinkVertically(tween(220, easing = Decelerate), shrinkTowards = Alignment.Top)
}

/**
 * Animates size changes of a tile whose content loads after it first shows (a placeholder line,
 * then the real rows). Give the list item its own contentType, so its slot is never reused for
 * a different item; otherwise the tile would animate from that item's size while scrolling.
 */
fun Modifier.growWhenLoaded(): Modifier = animateContentSize(Expand.sizeSpec)
