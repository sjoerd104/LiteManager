package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.ui.components.showNow
import android.view.WindowManager
import androidx.lifecycle.lifecycleScope
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import io.github.sjoerd104.litemanager.root.Ssaid.REBOOT_NOTE
import io.github.sjoerd104.litemanager.root.Root
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.sjoerd104.litemanager.data.AppSettings
import io.github.sjoerd104.litemanager.data.BatchRunner
import io.github.sjoerd104.litemanager.data.SettingsStore
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.RootGate
import io.github.sjoerd104.litemanager.ui.components.PassThroughWhenLeaving
import io.github.sjoerd104.litemanager.ui.components.BarItem
import io.github.sjoerd104.litemanager.ui.components.FloatingBar
import io.github.sjoerd104.litemanager.ui.components.FloatingBarHeight
import io.github.sjoerd104.litemanager.ui.components.LocalBottomBarClearance
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.screens.AppDetailScreen
import io.github.sjoerd104.litemanager.ui.screens.LogsScreen
import io.github.sjoerd104.litemanager.ui.screens.UpdateDialog
import io.github.sjoerd104.litemanager.data.Updater
import io.github.sjoerd104.litemanager.data.WhatsNew
import io.github.sjoerd104.litemanager.ui.screens.PermissionOverviewScreen
import io.github.sjoerd104.litemanager.ui.screens.WhatsNewDialog
import io.github.sjoerd104.litemanager.ui.screens.AppsScreen
import io.github.sjoerd104.litemanager.ui.screens.BackupsScreen
import io.github.sjoerd104.litemanager.ui.screens.RunningScreen
import io.github.sjoerd104.litemanager.ui.screens.SettingsScreen
import io.github.sjoerd104.litemanager.ui.screens.WakelocksScreen
import io.github.sjoerd104.litemanager.ui.screens.rememberApkInstaller
import io.github.sjoerd104.litemanager.ui.theme.LiteManagerTheme
import io.github.sjoerd104.litemanager.ui.theme.Motion
import io.github.sjoerd104.litemanager.wakelocks.WakelockTracker
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Screens in the back stack. The first entry is always one of the four top-level tabs. */
sealed interface Route {
    data object Apps : Route
    data object Running : Route
    data object Wakelocks : Route
    data object Backups : Route
    data object Settings : Route
    /** App details; [user] is the copy shown first (0 = main app, else a clone). */
    data class App(val pkg: String, val user: Int = 0) : Route
    /** Logcat; [pkg] limits it to one app (as [user]'s copy). */
    data class Logs(val pkg: String? = null, val user: Int = 0) : Route
    /** Permission overview; [group] opens one permission group's app list. */
    data class Permissions(val group: String? = null) : Route

    companion object {
        fun encode(r: Route): String = when (r) {
            Apps -> "apps"
            Running -> "running"
            Wakelocks -> "wakelocks"
            Backups -> "backups"
            Settings -> "settings"
            is App -> "app:${r.user}:${r.pkg}"
            is Logs -> if (r.pkg == null) "logs" else "logs:${r.user}:${r.pkg}"
            is Permissions -> if (r.group == null) "perms" else "perms:${r.group}"
        }

        fun decode(s: String): Route? = when {
            s == "apps" -> Apps
            s == "running" -> Running
            s == "wakelocks" -> Wakelocks
            s == "backups" -> Backups
            s == "settings" -> Settings
            s.startsWith("app:") -> s.removePrefix("app:").split(":", limit = 2).let { p ->
                if (p.size == 2) p[0].toIntOrNull()?.let { App(p[1], it) } else App(p[0])
            }
            s == "logs" -> Logs()
            s == "perms" -> Permissions()
            s.startsWith("perms:") -> Permissions(s.removePrefix("perms:"))
            s.startsWith("logs:") -> s.removePrefix("logs:").split(":", limit = 2).let { p ->
                if (p.size == 2) p[0].toIntOrNull()?.let { Logs(p[1], it) } else null
            }
            else -> null
        }

        /**
         * Keeps the back stack when Android recreates the activity (dark mode switch,
         * rotation, font size change), instead of dropping back to the app list.
         */
        val StackSaver = listSaver<SnapshotStateList<Route>, String>(
            save = { stack -> stack.map(::encode) },
            restore = { saved ->
                val routes = saved.mapNotNull(::decode)
                if (routes.isNotEmpty() && routes[0] in TopLevel) routes.toMutableStateList() else mutableStateListOf<Route>(Apps)
            },
        )
    }
}

/** Height of the Apps screen's batch action bar (round buttons with labels plus padding). */
private val BatchBarHeight = 104.dp

private val TopLevel = listOf(Route.Apps, Route.Running, Route.Wakelocks, Route.Backups, Route.Settings)

private val BarItems = listOf(
    BarItem("Apps", Icons.Outlined.Apps, Icons.Rounded.Apps),
    BarItem("Running", Icons.Outlined.Memory, Icons.Rounded.Memory),
    BarItem("Wakelocks", Icons.Outlined.BatteryChargingFull, Icons.Rounded.BatteryChargingFull),
    BarItem("Backups", Icons.Outlined.Backup, Icons.Rounded.Backup),
    BarItem("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Long system jobs (optimising all apps): keep the screen on while LiteManager is open.
        lifecycleScope.launch {
            BatchRunner.progress.map { it?.keepAwake == true }.distinctUntilChanged().collect { on ->
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        val store = SettingsStore(applicationContext)
        setContent {
            val settings by store.settings.collectAsStateWithLifecycle(AppSettings())
            LiteManagerTheme(settings) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    RootGate { AppShell(settings) }
                }
            }
        }
    }
}

@Composable
private fun AppShell(settings: AppSettings) {
    val context = LocalContext.current
    val vm: AppsViewModel = viewModel()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val backStack = rememberSaveable(saver = Route.StackSaver) { mutableStateListOf<Route>(Route.Apps) }
    // Set right before a top-level switch, so the transition can tell it apart from "open deeper".
    var tabSwitch by remember { mutableStateOf(false) }

    LaunchedEffect(settings.trackWakelocks) {
        if (settings.trackWakelocks) WakelockTracker.schedule(context) else WakelockTracker.cancel(context)
    }

    val goBack: () -> Unit = {
        tabSwitch = false
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
    val open: (Route) -> Unit = { r ->
        tabSwitch = false
        backStack.add(r)
    }
    val selectTab: (Int) -> Unit = { i ->
        val target = TopLevel[i]
        if (backStack.first() != target) {
            if (vm.batch.value == null) {
                vm.clearSelection()
                vm.clearBackupSelection()
            }
            tabSwitch = true
            while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
            backStack[0] = target
        }
    }

    val installApk = rememberApkInstaller(onInstalled = { pkg ->
        scope.launch {
            vm.reload(pkg)
            open(Route.App(pkg))
        }
    })

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val atTop = backStack.size == 1
    // While apps are selected, the Apps screen shows its batch bar instead of the tab bar.
    val appsSelected = vm.selected.collectAsStateWithLifecycle().value.isNotEmpty()
    val backupsSelected = vm.selectedBackups.collectAsStateWithLifecycle().value.isNotEmpty()
    val selecting = (appsSelected && backStack.last() == Route.Apps) || (backupsSelected && backStack.last() == Route.Backups)

    // New release: checked each time LiteManager starts (release builds, if not turned off in Settings).
    LaunchedEffect(Unit) {
        context.getSystemService(android.app.NotificationManager::class.java)?.cancel(UpdatedReceiver.ID)
        if (!Updater.autoCheckDue() || !SettingsStore(context).current().autoUpdateCheck) return@LaunchedEffect
        val release = runCatching { Updater.checkNewer(context) }.getOrNull() ?: return@LaunchedEffect
        val result = snackbar.showNow(
            message = "LiteManager ${release.version} is available",
            actionLabel = "View",
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) Updater.dialog.value = release
    }
    // Once after an update: this version's changelog.
    var whatsNew by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(Unit) { whatsNew = WhatsNew.pending(context) }
    whatsNew?.let { (version, notes) ->
        WhatsNewDialog(version, notes, onDismiss = {
            WhatsNew.markSeen(context)
            whatsNew = null
        })
    }

    val updateDialog by Updater.dialog.collectAsStateWithLifecycle()
    updateDialog?.let { UpdateDialog(it, onDismiss = { Updater.dialog.value = null }) }

    // Batch results (done / failed) show wherever the user is when the batch ends.
    // A restore that put an old device ID (SSAID) back needs a reboot before those apps open.
    // collectLatest: a new result replaces the one still showing (e.g. "wrong password" from
    // the try before), instead of waiting until that one is closed.
    LaunchedEffect(Unit) {
        BatchRunner.results.collectLatest { message ->
            snackbar.currentSnackbarData?.dismiss()
            val needsReboot = REBOOT_NOTE in message
            val result = snackbar.showNow(
                message = message,
                actionLabel = if (needsReboot) "Reboot" else null,
                withDismissAction = needsReboot || message.length > 60,
                duration = if (needsReboot || message.length > 60) SnackbarDuration.Indefinite else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && needsReboot) Root.exec("svc power reboot || reboot")
        }
    }
    // A new batch starting closes the old result, so it can't be mistaken for the new one.
    LaunchedEffect(Unit) {
        BatchRunner.progress.map { it != null }.distinctUntilChanged().collect { running -> if (running) snackbar.currentSnackbarData?.dismiss() }
    }

    CompositionLocalProvider(
        LocalSnackbar provides snackbar,
        LocalBottomBarClearance provides when {
            selecting -> BatchBarHeight + 12.dp + navBottom
            atTop -> FloatingBarHeight + 12.dp + navBottom
            else -> navBottom
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = backStack,
                onBack = goBack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                transitionSpec = { if (tabSwitch) Motion.fadeThrough() else Motion.forward() },
                popTransitionSpec = { Motion.back() },
                predictivePopTransitionSpec = { _ -> Motion.predictiveBack() },
                entryProvider = entryProvider {
                    // PassThroughWhenLeaving: a leaving screen stays on top during the animation;
                    // this stops it from catching taps meant for the screen underneath.
                    entry<Route.Apps> {
                        PassThroughWhenLeaving {
                            AppsScreen(
                                vm,
                                onOpenApp = { open(Route.App(it)) },
                            )
                        }
                    }
                    entry<Route.Running> { PassThroughWhenLeaving { RunningScreen(vm, onOpenApp = { pkg, user -> open(Route.App(pkg, user)) }) } }
                    entry<Route.Wakelocks> {
                        PassThroughWhenLeaving {
                            WakelocksScreen(vm, onOpenApp = { pkg, user -> open(Route.App(pkg, user)) }, onOpenSettings = { selectTab(TopLevel.indexOf(Route.Settings)) })
                        }
                    }
                    entry<Route.Backups> { PassThroughWhenLeaving { BackupsScreen(vm) } }
                    entry<Route.Settings> { PassThroughWhenLeaving { SettingsScreen(vm, onOpenLogs = { open(Route.Logs()) }, onInstallApk = installApk, onOpenPermissions = { open(Route.Permissions()) }) } }
                    entry<Route.App> { r ->
                        PassThroughWhenLeaving {
                            AppDetailScreen(
                                vm, r.pkg, r.user, onBack = goBack,
                                onOpenLogs = { user -> open(Route.Logs(r.pkg, user)) },
                                onRemoved = { message ->
                                    if (backStack.last() == r) goBack()
                                    // In this scope, so the message stays when the details close.
                                    scope.launch { snackbar.showNow(message) }
                                },
                            )
                        }
                    }
                    entry<Route.Logs> { r -> PassThroughWhenLeaving { LogsScreen(r.pkg, r.user, onBack = goBack) } }
                    entry<Route.Permissions> { r ->
                        PassThroughWhenLeaving {
                            PermissionOverviewScreen(
                                vm, r.group, onBack = goBack,
                                onOpenGroup = { open(Route.Permissions(it)) },
                                onOpenApp = { open(Route.App(it)) },
                            )
                        }
                    }
                },
            )

            AnimatedVisibility(
                visible = atTop && !selecting,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
                enter = slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it * 2 } + fadeIn(),
                exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it * 2 } + fadeOut(),
            ) {
                FloatingBar(BarItems, TopLevel.indexOf(backStack.first()), selectTab)
            }
        }
    }
}
