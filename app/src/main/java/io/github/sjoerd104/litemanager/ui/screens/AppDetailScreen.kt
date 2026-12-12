package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.ui.AppIcon
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import kotlinx.coroutines.launch

enum class DetailTab(val title: String) {
    Overview("Overview"),
    Permissions("Permissions"),
    AppOps("App ops"),
    Components("Components"),
}

/** App Manager-style details: header, tabs, and swipeable pages. */
@Composable
fun AppDetailScreen(vm: AppsViewModel, packageName: String, onBack: () -> Unit) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val app = apps.find { it.packageName == packageName }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    val tabs = if (app?.isInstalled == true) DetailTab.entries else listOf(DetailTab.Overview)
    val pager = rememberPagerState { tabs.size }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (app == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This app is no longer installed.")
            }
            return@Scaffold
        }
        Column(Modifier.padding(padding).fillMaxSize()) {
            Header(
                vm,
                app,
                isBlocked = app.packageName in blocked,
                isRunning = running.any { it.packageName == app.packageName },
            )
            if (tabs.size > 1) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = pager.currentPage,
                    edgePadding = 16.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    divider = {},
                ) {
                    tabs.forEachIndexed { i, tab ->
                        Tab(
                            selected = pager.currentPage == i,
                            onClick = { scope.launch { pager.animateScrollToPage(i) } },
                            text = { Text(tab.title, fontWeight = if (pager.currentPage == i) FontWeight.SemiBold else FontWeight.Normal) },
                        )
                    }
                }
            }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                when (tabs[page]) {
                    DetailTab.Overview -> OverviewPage(vm, app)
                    DetailTab.Permissions -> PermissionsPage(app.packageName)
                    DetailTab.AppOps -> AppOpsPage(app.packageName)
                    DetailTab.Components -> ComponentsPage(app.packageName)
                }
            }
        }
    }
}

@Composable
private fun Header(vm: AppsViewModel, app: AppInfo, isBlocked: Boolean, isRunning: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(vm.repository, app.packageName, 64.dp)
        Column(Modifier.weight(1f)) {
            Text(
                app.label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SelectionContainer {
                Text(app.packageName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BadgeRow(Modifier.padding(top = 6.dp)) {
                Badge(app.versionName.ifEmpty { "?" }, BadgeTone.Neutral)
                Badge(if (app.isSystem) "System" else "User", if (app.isSystem) BadgeTone.Neutral else BadgeTone.Accent)
                if (app.isUpdatedSystem) Badge("Updated")
                if (app.isFrozen) Badge("Frozen", BadgeTone.Warning)
                if (!app.isInstalled) Badge("Uninstalled", BadgeTone.Danger)
                if (isBlocked) Badge("Blocked", BadgeTone.Accent)
                if (isRunning) Badge("Running", BadgeTone.Good)
            }
        }
    }
}
