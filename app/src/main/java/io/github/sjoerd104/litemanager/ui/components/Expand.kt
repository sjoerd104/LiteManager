package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically

/**
 * Quick open and close for sections that unfold inside a list item. The default springs have a
 * long tail, which made closing a tall section look slow.
 */
object Expand {
    private const val MS = 240

    val enter: EnterTransition =
        expandVertically(tween(MS, easing = FastOutSlowInEasing), expandFrom = androidx.compose.ui.Alignment.Top) +
            fadeIn(tween(MS / 2, delayMillis = MS / 4))

    val exit: ExitTransition =
        shrinkVertically(tween(MS, easing = FastOutSlowInEasing), shrinkTowards = androidx.compose.ui.Alignment.Top) +
            fadeOut(tween(MS / 2))
}
