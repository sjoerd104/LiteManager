package io.github.sjoerd104.litemanager.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.AppSettings
import io.github.sjoerd104.litemanager.data.ThemeMode

/** Accent colour used when dynamic colour is off: a light tone for dark mode, a dark tone for light mode. */
data class Accent(val name: String, val onDark: Color, val onLight: Color)

val Accents = listOf(
    Accent("Blue", Color(0xFF9FC5FF), Color(0xFF2A5EA8)),
    Accent("Teal", Color(0xFF7FDBCA), Color(0xFF006B5E)),
    Accent("Green", Color(0xFFA6D88A), Color(0xFF3B6A1F)),
    Accent("Lime", Color(0xFFD5E37A), Color(0xFF5B6300)),
    Accent("Amber", Color(0xFFFFC870), Color(0xFF7D5700)),
    Accent("Orange", Color(0xFFFFB68F), Color(0xFF9A4515)),
    Accent("Red", Color(0xFFFFB3AE), Color(0xFFAA2E2A)),
    Accent("Pink", Color(0xFFFFAFD3), Color(0xFF9A2F67)),
    Accent("Purple", Color(0xFFD6BBFF), Color(0xFF6A43A8)),
    Accent("Grey", Color(0xFFC7C7CC), Color(0xFF55575C)),
)

private fun accentScheme(accent: Accent, dark: Boolean): ColorScheme {
    return if (dark) {
        val base = darkColorScheme()
        val p = accent.onDark
        base.copy(
            primary = p,
            onPrimary = lerp(p, Color.Black, 0.75f),
            primaryContainer = lerp(p, Color(0xFF1B1B1F), 0.65f),
            onPrimaryContainer = lerp(p, Color.White, 0.6f),
            secondary = lerp(p, Color(0xFFC4C6CF), 0.5f),
            secondaryContainer = lerp(p, Color(0xFF2A2B30), 0.75f),
            onSecondaryContainer = lerp(p, Color.White, 0.7f),
            tertiary = lerp(p, Color(0xFFE0BBFF), 0.35f),
            surfaceTint = p,
        )
    } else {
        val base = lightColorScheme()
        val p = accent.onLight
        base.copy(
            primary = p,
            onPrimary = Color.White,
            primaryContainer = lerp(p, Color.White, 0.8f),
            onPrimaryContainer = lerp(p, Color.Black, 0.55f),
            secondary = lerp(p, Color(0xFF5B5E66), 0.5f),
            secondaryContainer = lerp(p, Color.White, 0.85f),
            onSecondaryContainer = lerp(p, Color.Black, 0.6f),
            tertiary = lerp(p, Color(0xFF7D5260), 0.4f),
            surfaceTint = p,
        )
    }
}

/** Pure black backgrounds with slightly lifted cards, for OLED screens. */
private fun ColorScheme.amoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0D),
    surfaceContainer = Color(0xFF111114),
    surfaceContainerHigh = Color(0xFF17171B),
    surfaceContainerHighest = Color(0xFF1E1E23),
    surfaceBright = Color(0xFF232328),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun LiteManagerTheme(settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (settings.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    var colors = when {
        settings.dynamicColor && dark -> dynamicDarkColorScheme(context)
        settings.dynamicColor -> dynamicLightColorScheme(context)
        else -> accentScheme(Accents.getOrElse(settings.accent) { Accents[0] }, dark)
    }
    if (dark && settings.amoled) colors = colors.amoled()

    // Status and navigation bar icons follow LiteManager's theme, not the system's: with
    // "Light" picked while the phone is dark, they'd otherwise be white on white.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colors,
        shapes = AppShapes,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
