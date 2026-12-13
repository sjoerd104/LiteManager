package io.github.sjoerd104.litemanager.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/** Screen-to-screen motion, Material "emphasized" curves. */
object Motion {
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    private const val NAV_MS = 340
    /**
     * The screen that leaves is gone after this. It is drawn on top while a back animation
     * runs and catches taps, so it must leave quickly or the screen below feels unresponsive.
     */
    private const val EXIT_MS = 200

    /** Opening a deeper screen: slides in from the right, old one shifts left and fades. */
    fun forward(): ContentTransform =
        (slideInHorizontally(tween(NAV_MS, easing = Emphasized)) { it / 4 } +
            fadeIn(tween(220, delayMillis = 60, easing = EmphasizedDecelerate))) togetherWith
            (slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { -it / 10 } +
                fadeOut(tween(140, easing = EmphasizedAccelerate)))

    /** Going back: the reverse of [forward]. */
    fun back(): ContentTransform =
        (slideInHorizontally(tween(NAV_MS, easing = Emphasized)) { -it / 10 } +
            fadeIn(tween(220, delayMillis = 40, easing = EmphasizedDecelerate))) togetherWith
            (slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { it / 4 } +
                fadeOut(tween(140, easing = EmphasizedAccelerate)))

    /** Switching between top-level tabs: a quick fade with a slight zoom. */
    fun fadeThrough(): ContentTransform =
        (fadeIn(tween(240, delayMillis = 70, easing = EmphasizedDecelerate)) +
            scaleIn(tween(300, delayMillis = 70, easing = Emphasized), initialScale = 0.96f)) togetherWith
            fadeOut(tween(110, easing = EmphasizedAccelerate))

    /** Predictive back follows the finger, so it uses a plain (linear-driven) version of [back]. */
    fun predictiveBack(): ContentTransform =
        (slideInHorizontally { -it / 10 } + fadeIn()) togetherWith
            (scaleOut(targetScale = 0.9f) + fadeOut())
}
