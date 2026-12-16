package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp

/** One snackbar host for the whole app, so messages survive screen changes. */
val LocalSnackbar = compositionLocalOf { SnackbarHostState() }

/**
 * Shows [message] right away: a message still on screen is closed first, instead of the new
 * one waiting until the old one times out (tapping Extract twice, clearing the cache again, …).
 */
suspend fun SnackbarHostState.showNow(
    message: String,
    actionLabel: String? = null,
    withDismissAction: Boolean = false,
    duration: SnackbarDuration = if (actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Indefinite,
): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, actionLabel, withDismissAction, duration)
}

/**
 * Screen with a large title that collapses on scroll (no coloured app bar),
 * matching the calm KernelPilot look.
 */
@Composable
fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Icon for [onBack]; e.g. a close icon when it ends a selection instead of going back. */
    backIcon: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
    /**
     * Keep the top bar the same colour when the list scrolls under it. Used with a sticky
     * search box, which would otherwise sit on a differently coloured strip.
     */
    flatBar: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val snackbar = LocalSnackbar.current
    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(backIcon, contentDescription = "Back")
                        }
                    }
                },
                actions = actions,
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = if (flatBar) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        snackbarHost = {
            // Keep messages above the floating bar (Scaffold already clears the system nav bar).
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val lift = (LocalBottomBarClearance.current - navBottom).coerceAtLeast(0.dp)
            SnackbarHost(snackbar, Modifier.padding(bottom = lift))
        },
        content = content,
    )
}
