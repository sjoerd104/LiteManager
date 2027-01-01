package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import io.github.sjoerd104.litemanager.ui.components.LoadingInfoRow
import androidx.compose.material.icons.rounded.Speed
import io.github.sjoerd104.litemanager.root.Dexopt
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Box
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.data.AppUsage
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.sjoerd104.litemanager.data.ApkTools
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.data.AppUsageInfo
import io.github.sjoerd104.litemanager.data.FoundTracker
import io.github.sjoerd104.litemanager.root.BackgroundState
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.PackageActions
import io.github.sjoerd104.litemanager.root.Users
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.components.Expand
import io.github.sjoerd104.litemanager.ui.components.InfoRow
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.RoundAction
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.Tile
import io.github.sjoerd104.litemanager.ui.components.listPadding
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** An action that needs a yes before it runs. */
internal data class Confirm(
    val title: String,
    val text: String,
    val confirmLabel: String,
    val doneMessage: String,
    val run: suspend () -> CmdResult,
)

/**
 * Actions, background switches and details. [user] is the copy the actions apply to:
 * 0 for the main app, or a ColorOS clone user. Stop and the background switches always
 * cover the main app and every clone. [onRemoved] is called with a message when an action
 * removed the app from the phone.
 */
@Composable
fun OverviewPage(
    vm: AppsViewModel,
    app: AppInfo,
    user: Int = 0,
    onActionRowBusy: (Boolean) -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onRemoved: (message: String) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var busy by remember { mutableStateOf(false) }
    val clones by vm.clones.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val backups by vm.backups.collectAsStateWithLifecycle()
    val batch by vm.batch.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (vm.backups.value == null) vm.refreshBackups() }
    val backup = backups?.find { it.packageName == app.packageName && it.user == user }
    var showRestore by remember { mutableStateOf(false) }
    var deleteBackup by remember { mutableStateOf<BackupMeta?>(null) }
    var showBackup by remember { mutableStateOf(false) }
    var showDexopt by remember { mutableStateOf(false) }
    // Compiler state ("speed-profile (bg-dexopt)"); read on open and again after optimising.
    var dexStatus by remember(app.packageName) { mutableStateOf<String?>(null) }
    var dexRead by remember(app.packageName) { mutableStateOf(0) }
    LaunchedEffect(app.packageName, dexRead) {
        if (app.isInstalled) dexStatus = Dexopt.status(app.packageName) ?: "unknown"
    }
    // Copying a big app for Extract or Share takes a moment: the button shows how far it is.
    var extractProgress by remember { mutableStateOf<Float?>(null) }
    var shareProgress by remember { mutableStateOf<Float?>(null) }
    val copies = running.filter { it.packageName == app.packageName }.sortedBy { it.userId }
    var processesOpen by rememberSaveable { mutableStateOf(false) }
    val procArrow by animateFloatAsState(if (processesOpen) 180f else 0f, label = "procArrow")

    // While a finger is on the action row (or it's still flinging), the pager must not take
    // over the scroll. Then the row stops at its end with the normal overscroll effect.
    val rowState = rememberLazyListState()
    var touchingRow by remember { mutableStateOf(false) }
    val rowBusy = touchingRow || rowState.isScrollInProgress
    LaunchedEffect(rowBusy) { onActionRowBusy(rowBusy) }
    val userIds = listOf(0) + clones[app.packageName].orEmpty().map { it.userId }
    val isClone = user != 0
    val cloneLabel = vm.userLabel(user)
    /** Frozen state of the selected copy. */
    val frozen = if (isClone) clones[app.packageName].orEmpty().find { it.userId == user }?.enabled == false else app.isFrozen
    val target = if (isClone) "$cloneLabel of ${app.label}" else app.label

    /** Runs [action]; the snackbar shows [done], or the command's own output when null. */
    fun perform(done: String?, action: suspend () -> CmdResult) {
        if (busy) return
        busy = true
        scope.launch {
            val r = action()
            vm.reload(app.packageName)
            vm.refreshRunning()
            // A removed system app stays open: it can be restored from here.
            val left = vm.app(app.packageName)
            if (r.isSuccess && app.isInstalled && (left == null || (!left.isInstalled && !left.isSystem))) {
                // The buttons stay off while the screen closes.
                onRemoved("${app.label} uninstalled")
                return@launch
            }
            busy = false
            snackbar.showNow(if (r.isSuccess) done ?: r.message else "Failed: ${r.message}")
        }
    }

    // Section data lives here, not in the list items: items scrolled out of view are dropped, and
    // loading them again made them shrink and grow when scrolling back up.
    // The page is laid out in full right away; values not read yet show as placeholders of the
    // same size and fade in where they are, so nothing moves. The last read of this app is shown
    // at once while it's read again.
    val usageKey = "${app.packageName}:$user"
    val bgStates = remember(app.packageName, userIds) { mutableStateOf(vm.bgStateCache[app.packageName]) }
    val usageInfo = remember(app.packageName, user) { mutableStateOf(vm.usageCache[usageKey]) }
    val trackersFound = remember(app.packageName, app.versionCode) { mutableStateOf<List<FoundTracker>?>(null) }
    val trackerComps = remember(app.packageName) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(app.packageName, userIds) {
        if (app.isInstalled) bgStates.value = BackgroundControl.states(app.packageName, app.uid, userIds)
    }
    LaunchedEffect(app.packageName, user) {
        if (app.isInstalled) usageInfo.value = AppUsage.info(context, app.packageName, Users.uidFor(user, app.uid), user)
    }
    LaunchedEffect(app.packageName, user) {
        snapshotFlow { bgStates.value to usageInfo.value }.collect { (b, u) ->
            b?.let { vm.bgStateCache[app.packageName] = it }
            u?.let { vm.usageCache[usageKey] = it }
        }
    }

    val systemWarning = "${app.label} is a system app. Removing the wrong system app can break features " +
        "or cause a bootloop. Only continue if you know what it does."

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(top = 8.dp)) {
        item(key = "actions", contentType = "actions") {
            LazyRow(
                state = rowState,
                modifier = Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touchingRow = true
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            touchingRow = false
                        }
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                // Groups: app (open, stop, freeze, uninstall), storage, files, info; thin lines between.
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (app.isInstalled) {
                    val launch = vm.repository.launchIntent(app.packageName)
                    if (launch != null && app.isEnabled && !isClone) {
                        item {
                            RoundAction(Icons.Rounded.PlayArrow, "Open", {
                                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            })
                        }
                    }
                    item {
                        RoundAction(Icons.Rounded.StopCircle, "Stop", { perform(null) { PackageActions.forceStop(app.packageName) } }, enabled = !busy)
                    }
                    item {
                        if (frozen) {
                            RoundAction(Icons.Rounded.WbSunny, "Unfreeze", { perform("Unfrozen") { PackageActions.unfreeze(app.packageName, user) } }, enabled = !busy)
                        } else {
                            RoundAction(Icons.Rounded.AcUnit, "Freeze", {
                                val freeze = suspend { PackageActions.freeze(app.packageName, user) }
                                if (app.isSystem) {
                                    confirm = Confirm("Freeze system app?", systemWarning, "Freeze", "Frozen", freeze)
                                } else {
                                    perform("Frozen", freeze)
                                }
                            }, enabled = !busy)
                        }
                    }
                    item {
                        RoundAction(Icons.Rounded.DeleteForever, if (isClone) "Remove" else "Uninstall", {
                            confirm = when {
                                isClone -> Confirm(
                                    "Remove $cloneLabel?",
                                    "This clone of ${app.label} and all its data are removed. The main app and other clones stay.",
                                    "Remove",
                                    "Clone removed",
                                ) { PackageActions.uninstall(app.packageName, app.isSystem, user) }
                                else -> Confirm(
                                    "Uninstall ${app.label}?",
                                    if (app.isSystem) "$systemWarning\n\nIt's removed for the main user only. You can restore it from the Uninstalled filter."
                                    else if (userIds.size > 1) "The app, its ${userIds.size - 1} clone${if (userIds.size == 2) "" else "s"} and all data are removed."
                                    else "The app and all its data are removed.",
                                    "Uninstall",
                                    "Uninstalled",
                                ) { PackageActions.uninstall(app.packageName, app.isSystem) }
                            }
                        }, enabled = !busy, danger = true)
                    }
                    if (app.isUpdatedSystem && !isClone) {
                        item {
                            RoundAction(Icons.Rounded.History, "Updates", {
                                confirm = Confirm(
                                    "Uninstall updates?",
                                    "${app.label} goes back to the version that came with the phone. Its data may be cleared, " +
                                        "and the Play Store may update it again later.",
                                    "Uninstall updates",
                                    "Updates uninstalled",
                                ) { PackageActions.uninstallUpdates(app.packageName) }
                            }, enabled = !busy, danger = true)
                        }
                    }
                    item { GroupDivider() }
                    item {
                        RoundAction(Icons.Rounded.CleaningServices, "Cache", { perform("Cache cleared") { PackageActions.clearCache(app.packageName, user) } }, enabled = !busy)
                    }
                    item {
                        RoundAction(Icons.Rounded.DeleteSweep, "Data", {
                            confirm = Confirm(
                                "Clear data?",
                                "All data of $target is deleted: accounts, settings, files. This can't be undone.",
                                "Clear data",
                                "Data cleared",
                            ) { PackageActions.clearData(app.packageName, user) }
                        }, enabled = !busy)
                    }
                    item {
                        RoundAction(Icons.Rounded.Speed, "Optimise", { showDexopt = true }, enabled = batch == null)
                    }
                    item { GroupDivider() }
                    item {
                        RoundAction(Icons.Rounded.Backup, "Back up", {
                            showBackup = true
                        }, enabled = batch == null)
                    }
                    if (backup != null) {
                        item {
                            RoundAction(Icons.Rounded.Restore, "Restore", { showRestore = true }, enabled = batch == null)
                        }
                    }
                    item {
                        RoundAction(Icons.Rounded.Download, "Extract", {
                            scope.launch {
                                extractProgress = 0f
                                val msg = try {
                                    runCatching {
                                        val saved = ApkTools.extract(context, app) { extractProgress = it }
                                        (if (saved.existed) "Already in Downloads/LiteManager/" else "Saved to Downloads/LiteManager/") + saved.name
                                    }
                                        .getOrElse { "Extract failed: ${it.message}" }
                                } finally {
                                    extractProgress = null
                                }
                                snackbar.showNow(msg)
                            }
                        }, enabled = shareProgress == null, progress = extractProgress)
                    }
                    item {
                        RoundAction(Icons.Rounded.Share, "Share", {
                            scope.launch {
                                shareProgress = 0f
                                val intent = try {
                                    runCatching { ApkTools.shareIntent(context, app) { shareProgress = it } }
                                } finally {
                                    shareProgress = null
                                }
                                intent.mapCatching { context.startActivity(it) }
                                    .onFailure { snackbar.showNow("Share failed: ${it.message}") }
                            }
                        }, enabled = extractProgress == null, progress = shareProgress)
                    }
                    item { GroupDivider() }
                    item { RoundAction(Icons.AutoMirrored.Rounded.Subject, "Logs", onOpenLogs) }
                    item {
                        RoundAction(Icons.Rounded.Info, "System", {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                    .setData("package:${app.packageName}".toUri())
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        })
                    }
                } else {
                    item {
                        RoundAction(Icons.Rounded.RestoreFromTrash, "Restore", { perform("Restored") { PackageActions.restore(app.packageName) } }, enabled = !busy)
                    }
                }
            }
        }

        if (copies.isNotEmpty()) {
            val count = copies.sumOf { it.processes.size }
            item(key = "proc-label", contentType = "proc-label") {
                // Tap to show or hide the list; hidden by default.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { processesOpen = !processesOpen },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel(
                        "Processes",
                        modifier = Modifier.weight(1f),
                        trailing = "$count running • ${formatKb(copies.sumOf { it.rssKb })}",
                    )
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = if (processesOpen) "Hide processes" else "Show processes",
                        modifier = Modifier.padding(end = 16.dp, top = 12.dp).rotate(procArrow),
                    )
                }
            }
            item(key = "procs", contentType = "procs") {
                AnimatedVisibility(processesOpen, enter = Expand.enter, exit = Expand.exit) {
                    Tile {
                        copies.forEach { copy ->
                            ProcessRows(
                                copy,
                                userLabel = if (copy.userId == 0) null else vm.userLabel(copy.userId),
                                onKill = { proc ->
                                    perform(null) { PackageActions.killProcess(app.packageName, proc.pid) }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (app.isInstalled) {
            item(key = "bg-label", contentType = "bg-label") { SectionLabel("Background") }
            item(key = "bg", contentType = "bg") { BackgroundSection(app, userIds, vm::userLabel, onChanged = { vm.refreshBlocked() }, statesHolder = bgStates) }
        }

        if (app.isInstalled) {
            item(key = "usage-label", contentType = "usage-label") { SectionLabel("Storage and usage") }
            item(key = "usage", contentType = "usage") { UsageSection(app, user, usageInfo) }
            item(key = "trackers-label", contentType = "trackers-label") { SectionLabel("Trackers") }
            item(key = "trackers", contentType = "trackers") { TrackersSection(app, trackersFound, trackerComps) }
        }

        item(key = "info-label", contentType = "info-label") { SectionLabel("Details") }
        item(key = "info", contentType = "info") {
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            Tile {
                InfoRow("Version", "${app.versionName} (${app.versionCode})")
                InfoRow("UID", if (isClone) Users.uidFor(user, app.uid).toString() else app.uid.toString())
                if (userIds.size > 1) InfoRow("Clones", userIds.drop(1).joinToString { vm.userLabel(it) })
                if (app.isInstalled) LoadingInfoRow("Optimised", dexStatus, placeholderWidth = 120.dp)
                InfoRow("Target SDK", app.targetSdk.toString())
                InfoRow("Min SDK", app.minSdk.toString())
                InfoRow("Installed", date.format(Date(app.firstInstallTime)))
                InfoRow("Updated", date.format(Date(app.lastUpdateTime)))
                InfoRow("APK", app.sourceDir)
                InfoRow("Data", if (isClone) app.dataDir.replace("/user/0/", "/user/$user/") else app.dataDir)
            }
        }
    }

    if (showDexopt) {
        DexoptDialog(
            status = dexStatus,
            onConfirm = { mode ->
                showDexopt = false
                val started = vm.dexopt(app, mode, after = { dexStatus = null; dexRead++ })
                if (!started) scope.launch { snackbar.showNow("Another task is still running") }
            },
            onDismiss = { showDexopt = false },
        )
    }

    if (showBackup) {
        BackupDialog(
            vm, listOf(app),
            onConfirm = { parts ->
                showBackup = false
                if (!vm.backup(listOf(app), parts)) scope.launch { snackbar.showNow("Another task is still running") }
            },
            onDismiss = { showBackup = false },
        )
    }

    if (showRestore && backup != null) {
        RestoreDialog(
            vm = vm,
            meta = backup,
            installedVersion = if (app.isInstalled) app.versionCode else null,
            onRestore = { parts, password ->
                showRestore = false
                if (!vm.restore(listOf(backup), parts, password)) scope.launch { snackbar.showNow("Another task is still running") }
            },
            onDelete = {
                showRestore = false
                deleteBackup = backup
            },
            onDismiss = { showRestore = false },
        )
    }

    deleteBackup?.let { m ->
        DeleteBackupsDialog(
            listOf(m),
            onConfirm = {
                deleteBackup = null
                if (!vm.deleteBackups(listOf(m))) scope.launch { snackbar.showNow("Another task is still running") }
            },
            onDismiss = { deleteBackup = null },
        )
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(c.title) },
            text = { Text(c.text) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    perform(c.doneMessage, c.run)
                }) { Text(c.confirmLabel) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** Thin line between groups of buttons in the action row, centred on the round buttons. */
@Composable
private fun GroupDivider() {
    Box(
        Modifier
            .padding(start = 6.dp, end = 6.dp, top = 6.dp)
            .width(1.dp)
            .height(40.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}
