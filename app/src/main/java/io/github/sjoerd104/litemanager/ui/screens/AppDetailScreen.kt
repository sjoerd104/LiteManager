package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import io.github.sjoerd104.litemanager.data.BloatInfo
import io.github.sjoerd104.litemanager.data.Debloat
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.runtime.LaunchedEffect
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
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class DetailTab(val title: String) {
    Overview("Overview"),
    Permissions("Permissions"),
    AppOps("App ops"),
    Components("Components"),
}

/** App Manager-style details: header, tabs, and swipeable pages. */
@Composable
fun AppDetailScreen(
    vm: AppsViewModel,
    packageName: String,
    /** The copy to start with (see `picked`). */
    initialUser: Int = 0,
    onBack: () -> Unit,
    onOpenLogs: (user: Int) -> Unit = {},
    /** The app was uninstalled here: close this screen and show the message. */
    onRemoved: (message: String) -> Unit = {},
) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val clones by vm.clones.collectAsStateWithLifecycle()
    // Uninstalling takes the app out of the list before this screen closes: keep showing it as it
    // was until then, instead of "no longer installed".
    val lastSeen = remember(packageName) { arrayOfNulls<AppInfo>(1) }
    val app = apps.find { it.packageName == packageName }?.also { lastSeen[0] = it } ?: lastSeen[0]
    val cloneUsers = clones[packageName].orEmpty().map { it.userId }
    // Which copy the actions, permissions and app ops apply to: 0 = main app, else a clone user.
    var picked by rememberSaveable(packageName) { mutableIntStateOf(initialUser) }
    val user = if (picked in cloneUsers) picked else 0
    // True while the Overview action row is being scrolled: the pager then stays put.
    var actionRowBusy by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    // The running list is only refreshed on the Running screen and after actions, so it can be
    // minutes old here; read it again so "Running" and the process list are current.
    LaunchedEffect(packageName) { vm.refreshRunning() }

    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(450)
        settled = true
    }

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
                cloneCount = cloneUsers.size,
            )
            if (cloneUsers.isNotEmpty() && app.isInstalled) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (listOf(0) + cloneUsers).forEach { id ->
                        FilterChip(
                            selected = user == id,
                            onClick = { picked = id },
                            label = { Text(vm.userLabel(id)) },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
                        )
                    }
                }
            }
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
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                userScrollEnabled = !actionRowBusy,
            ) { page ->
                // Neighbouring tabs are built only after the open animation, so it isn't
                // competing with loading permissions or components.
                if (page != pager.currentPage && !settled) {
                    Box(Modifier.fillMaxSize())
                    return@HorizontalPager
                }
                when (tabs[page]) {
                    DetailTab.Overview -> OverviewPage(vm, app, user, onActionRowBusy = { actionRowBusy = it }, onOpenLogs = { onOpenLogs(user) }, onRemoved = onRemoved)
                    DetailTab.Permissions -> PermissionsPage(app.packageName, user)
                    DetailTab.AppOps -> AppOpsPage(app.packageName, user)
                    DetailTab.Components -> ComponentsPage(app.packageName)
                }
            }
        }
    }
}

@Composable
private fun Header(vm: AppsViewModel, app: AppInfo, isBlocked: Boolean, isRunning: Boolean, cloneCount: Int) {
    val context = LocalContext.current
    val bloat by produceState<BloatInfo?>(null, app.packageName) { value = Debloat.info(context, app.packageName) }
    var showBloat by remember { mutableStateOf(false) }
    bloat?.takeIf { showBloat }?.let { BloatDialog(it, app.label) { showBloat = false } }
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
            // Wraps to a second line when there are many badges (e.g. Blocked + Running + clones + Bloatware).
            FlowRow(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Badge(app.versionName.ifEmpty { "?" }, BadgeTone.Neutral)
                Badge(if (app.isSystem) "System" else "User", if (app.isSystem) BadgeTone.Neutral else BadgeTone.Accent)
                if (app.isUpdatedSystem) Badge("Updated")
                if (app.isFrozen) Badge("Frozen", BadgeTone.Warning)
                if (!app.isInstalled) Badge("Uninstalled", BadgeTone.Danger)
                if (isBlocked) Badge("Blocked", BadgeTone.Accent)
                if (isRunning) Badge("Running", BadgeTone.Good)
                if (cloneCount > 0) Badge(if (cloneCount == 1) "1 clone" else "$cloneCount clones", BadgeTone.Accent)
                bloat?.let { Badge("Bloatware", it.removal.tone(), onClick = { showBloat = true }) }
            }
        }
    }
}
