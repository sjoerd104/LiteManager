package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * Wraps a screen so it stops catching touches as soon as it starts to leave.
 *
 * During a back animation the screen that leaves stays on top until the whole animation is
 * over (that's how Navigation 3 stacks screens), so a tap on the list underneath landed on the
 * invisible details screen and had to be repeated. While leaving, the screen is shown as a
 * still picture of its last frame and its live content is left unplaced: still composed (so
 * nothing is lost if a predictive back gesture is cancelled), but not hit-tested.
 */
@Composable
fun PassThroughWhenLeaving(content: @Composable () -> Unit) {
    val transition = LocalNavAnimatedContentScope.current.transition
    val layer = rememberGraphicsLayer()
    Layout(
        content = content,
        modifier = Modifier.drawWithContent {
            if (transition.targetState != EnterExitState.PostExit) {
                layer.record { this@drawWithContent.drawContent() }
            }
            drawLayer(layer)
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        val leaving = transition.targetState == EnterExitState.PostExit
        layout(width, height) {
            if (!leaving) placeables.forEach { it.place(0, 0) }
        }
    }
}
