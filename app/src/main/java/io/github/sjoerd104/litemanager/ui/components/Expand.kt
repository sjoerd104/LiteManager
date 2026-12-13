package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.Alignment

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

    val exit: ExitTransition =
        shrinkVertically(tween(220, easing = Decelerate), shrinkTowards = Alignment.Top)
}
