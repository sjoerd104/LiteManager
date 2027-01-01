package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import androidx.compose.material.icons.rounded.Speed
import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.sjoerd104.litemanager.CrashLog
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sjoerd104.litemanager.root.Backups
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.BuildConfig
import io.github.sjoerd104.litemanager.data.AppSettings
import io.github.sjoerd104.litemanager.data.ThemeMode
import io.github.sjoerd104.litemanager.root.Rom
import io.github.sjoerd104.litemanager.root.RomInfo
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.SwitchTileRow
import io.github.sjoerd104.litemanager.data.Updater
import androidx.compose.material3.SnackbarDuration
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.sjoerd104.litemanager.data.SetupExport
import io.github.sjoerd104.litemanager.ui.components.TileRow
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.ui.theme.Accents
import io.github.sjoerd104.litemanager.wakelocks.WakelockTracker
import kotlinx.coroutines.launch

private const val REPO_URL = "https://github.com/sjoerd104/LiteManager"

@Composable
fun SettingsScreen(vm: AppsViewModel, onOpenLogs: () -> Unit = {}, onInstallApk: () -> Unit = {}, onOpenPermissions: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by vm.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val store = vm.settings
    val rom by produceState<RomInfo?>(null) { value = Rom.detect() }
    val snackbar = LocalSnackbar.current
    var locationMenu by remember { mutableStateOf(false) }
    var passwordDialog by remember { mutableStateOf(false) }
    val crashFile = remember { CrashLog.file(context.applicationContext as android.app.Application) }
    var crash by remember { mutableStateOf(runCatching { crashFile.takeIf { it.exists() }?.readText() }.getOrNull()) }
    var crashDialog by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var setupBusy by remember { mutableStateOf(false) }
    var clearCaches by remember { mutableStateOf(false) }
    var optimiseAll by remember { mutableStateOf(false) }
    val batch by vm.batch.collectAsStateWithLifecycle()
    val optimising = batch?.title == "Optimise all apps"
    val exportSetup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val msg = runCatching {
                val json = SetupExport.toJson(SetupExport.collect(context))
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } ?: error("can't write the file")
                }
                "Setup exported"
            }.getOrElse { "Export failed: ${it.message}" }
            snackbar.showNow(msg)
        }
    }
    val importSetup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        setupBusy = true
        scope.launch {
            val msg = runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("can't read the file")
                }
                val setup = SetupExport.fromJson(text) ?: error("not a LiteManager setup file")
                SetupExport.apply(context, setup).also { vm.refreshBlocked() }
            }.getOrElse { "Import failed: ${it.message}" }
            setupBusy = false
            snackbar.showNow(msg, withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }
    val aboutCount = if (crash != null) 5 else 4
    val hasPassword by vm.hasBackupPassword.collectAsStateWithLifecycle()
    // Android's folder picker; the folder is turned into a path root can write to.
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        val path = Backups.pathFromTreeDocId(uri.authority, docId)
        scope.launch {
            when {
                path == null -> snackbar.showNow("Pick a folder on internal storage or an SD card")
                !Backups.isUsableDir(path) -> snackbar.showNow("Pick or create a folder, not the whole storage or Android/data")
                else -> {
                    store.setBackupDir(path)
                    snackbar.showNow("Backups go to ${Backups.displayPath(path)}")
                }
            }
        }
    }

    if (optimiseAll) {
        AlertDialog(
            onDismissRequest = { optimiseAll = false },
            title = { Text("Optimise all apps") },
            text = {
                Text(
                    "Runs Android's nightly app optimisation now, for every app that needs it. " +
                        "This can take several minutes and uses a lot of power, so it's best on the charger. " +
                        "You can leave LiteManager meanwhile; a notification shows it's still running.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    optimiseAll = false
                    if (!vm.dexoptAll()) scope.launch { snackbar.showNow("Another task is still running") }
                }) { Text("Start") }
            },
            dismissButton = { TextButton(onClick = { optimiseAll = false }) { Text("Cancel") } },
        )
    }

    if (clearCaches) {
        ClearCachesDialog(
            vm,
            onStarted = { started ->
                clearCaches = false
                if (!started) scope.launch { snackbar.showNow("Another task is still running") }
            },
            onDismiss = { clearCaches = false },
        )
    }

    ScreenScaffold(title = "Settings") { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = listPadding()) {
            item(key = "look") { SectionLabel("Appearance") }
            item(key = "theme") {
                GroupTile(0, 4) {
                    TileRow("Theme", icon = Icons.Rounded.DarkMode)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        ThemeMode.entries.forEachIndexed { i, mode ->
                            SegmentedButton(
                                selected = s.themeMode == mode,
                                onClick = { scope.launch { store.setThemeMode(mode) } },
                                shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                            ) { Text(mode.title) }
                        }
                    }
                }
            }
            item(key = "amoled") {
                GroupTile(1, 4) {
                    SwitchTileRow("AMOLED black", "Pure black backgrounds in dark mode", s.amoled, icon = Icons.Rounded.Contrast) {
                        scope.launch { store.setAmoled(it) }
                    }
                }
            }
            item(key = "dynamic") {
                GroupTile(2, 4) {
                    SwitchTileRow("Dynamic colour", "Colours from your wallpaper", s.dynamicColor, icon = Icons.Rounded.Palette) {
                        scope.launch { store.setDynamicColor(it) }
                    }
                }
            }
            item(key = "accent") {
                GroupTile(3, 4) {
                    TileRow(
                        "Accent colour",
                        subtitle = if (s.dynamicColor) "Turn off dynamic colour to pick one" else Accents.getOrNull(s.accent)?.name,
                        icon = Icons.Rounded.Palette,
                    )
                    AnimatedVisibility(!s.dynamicColor) {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(top = 12.dp).animateContentSize(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Accents.forEachIndexed { i, accent ->
                                val selected = s.accent == i
                                val ring by animateDpAsState(if (selected) 3.dp else 0.dp, spring(Spring.DampingRatioMediumBouncy), label = "ring")
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(accent.onDark)
                                        .border(BorderStroke(ring, MaterialTheme.colorScheme.onSurface), CircleShape)
                                        .clickable { scope.launch { store.setAccent(i) } },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) Icon(Icons.Rounded.Check, contentDescription = accent.name, tint = MaterialTheme.colorScheme.surface)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "wl") { SectionLabel("Wakelocks") }
            item(key = "track") {
                GroupTile(0, 1) {
                    SwitchTileRow(
                        "Track in background",
                        "Saves wakelock stats every 15 minutes. Needed for \"since last full charge\" and \"since reset\". Uses very little battery.",
                        s.trackWakelocks,
                        icon = Icons.Rounded.Timeline,
                    ) { on ->
                        scope.launch {
                            store.setTrackWakelocks(on)
                            if (on) WakelockTracker.schedule(context) else WakelockTracker.cancel(context)
                        }
                    }
                }
            }

            item(key = "bk") { SectionLabel("Backups") }
            item(key = "bk-dir") {
                GroupTile(0, 5, onClick = { locationMenu = true }) {
                    TileRow(
                        "Location",
                        subtitle = Backups.displayPath(s.backupDir) + if (s.backupDir == Backups.DEFAULT_DIR) " (default)" else "",
                        icon = Icons.Rounded.Folder,
                    )
                    DropdownMenu(expanded = locationMenu, onDismissRequest = { locationMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Internal storage/LiteManager/Backups") },
                            onClick = {
                                locationMenu = false
                                scope.launch { store.setBackupDir(null) }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Pick a folder…") },
                            onClick = {
                                locationMenu = false
                                pickFolder.launch(null)
                            },
                        )
                    }
                }
            }
            item(key = "bk-ext") {
                GroupTile(1, 5) {
                    SwitchTileRow(
                        "Include external data",
                        "Android/data of each app. Can be big for games. APK and app data are always included.",
                        s.backupExternal,
                        icon = Icons.Rounded.SdStorage,
                    ) { scope.launch { store.setBackupExternal(it) } }
                }
            }
            item(key = "bk-obb") {
                GroupTile(2, 5) {
                    SwitchTileRow(
                        "Include expansion files (OBB)",
                        "Android/obb, mostly game downloads.",
                        s.backupObb,
                        icon = Icons.Rounded.Inventory2,
                    ) { scope.launch { store.setBackupObb(it) } }
                }
            }
            item(key = "bk-pw") {
                GroupTile(3, 5, onClick = { passwordDialog = true }) {
                    TileRow(
                        "Backup password",
                        subtitle = if (hasPassword) "Set. Logins (Android accounts) in backups are encrypted with it"
                        else "Not set. Needed to back up logins, so they also come back after a clean flash",
                        icon = Icons.Rounded.Key,
                    )
                }
            }
            item(key = "bk-enc") {
                GroupTile(4, 5) {
                    SwitchTileRow(
                        "Encrypt backups",
                        if (hasPassword) "APKs and app data of new backups are encrypted with the backup password. " +
                            "Restoring needs that password, also after a clean flash."
                        else if (s.encryptBackups) "On, but no backup password is set. New backups wait until you set one."
                        else "Set a backup password first",
                        s.encryptBackups,
                        enabled = hasPassword || s.encryptBackups,
                        icon = Icons.Rounded.Lock,
                    ) { scope.launch { store.setEncryptBackups(it) } }
                }
            }

            item(key = "tools") { SectionLabel("Tools") }
            item(key = "install-apk") {
                GroupTile(0, 7, onClick = onInstallApk) {
                    TileRow("Install APK", subtitle = "Install an APK or split APKs (.apks, .apkm, .xapk) from a file", icon = Icons.Rounded.InstallMobile)
                }
            }
            item(key = "permissions") {
                GroupTile(1, 7, onClick = onOpenPermissions) {
                    TileRow("Permission overview", subtitle = "Which apps may use location, camera, microphone and more, with a switch per app", icon = Icons.Rounded.Shield)
                }
            }
            item(key = "logcat") {
                GroupTile(2, 7, onClick = onOpenLogs) {
                    TileRow("Logcat", subtitle = "Live system log, with filters and search. Each app also has its own Logs button", icon = Icons.AutoMirrored.Rounded.Subject)
                }
            }
            item(key = "clear-caches") {
                GroupTile(3, 7, onClick = { clearCaches = true }) {
                    TileRow("Clear caches", subtitle = "Of all user apps, system apps or both. Shows how much it frees first", icon = Icons.Rounded.CleaningServices)
                }
            }
            item(key = "optimise-all") {
                GroupTile(4, 7, onClick = { if (optimising) vm.stopBatch() else optimiseAll = true }) {
                    TileRow(
                        "Optimise all apps",
                        subtitle = when {
                            optimising && batch?.stopping == true -> "Stopping…"
                            optimising -> "Running. Tap to stop"
                            else -> "Run Android's nightly app optimisation (dexopt) now"
                        },
                        icon = Icons.Rounded.Speed,
                    )
                }
            }
            item(key = "setup-export") {
                GroupTile(5, 7, onClick = { exportSetup.launch("LiteManager-setup.json") }) {
                    TileRow(
                        "Export setup",
                        subtitle = "Settings and all blocks (background, data, wake-ups, components) to a file. The backup password isn't included",
                        icon = Icons.Rounded.Upload,
                    )
                }
            }
            item(key = "setup-import") {
                GroupTile(6, 7, onClick = { if (!setupBusy) importSetup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) {
                    TileRow(
                        "Import setup",
                        subtitle = if (setupBusy) "Importing…" else "Sets everything from an exported file again. After a clean flash, restore your apps first",
                        icon = Icons.Rounded.Download,
                    )
                }
            }

            item(key = "updates") { SectionLabel("Updates") }
            item(key = "update-check") {
                GroupTile(0, 2, onClick = {
                    if (!checking) {
                        checking = true
                        scope.launch {
                            runCatching { Updater.latest() }
                                .onSuccess { r ->
                                    when {
                                        r == null -> snackbar.showNow("No release published yet")
                                        Updater.isNewer(r.version, Updater.currentVersion) -> Updater.dialog.value = r
                                        else -> snackbar.showNow("You have the latest version (${Updater.currentVersion})")
                                    }
                                }
                                .onFailure { snackbar.showNow("Couldn't check: ${it.message}") }
                            checking = false
                        }
                    }
                }) {
                    TileRow(
                        "Check for updates",
                        subtitle = if (checking) "Checking…" else "Looks at the latest release on GitHub",
                        icon = Icons.Rounded.SystemUpdate,
                    )
                }
            }
            item(key = "update-auto") {
                GroupTile(1, 2) {
                    SwitchTileRow(
                        "Check automatically",
                        if (Updater.canInstall) "Each time LiteManager starts. Internet is only used for this"
                        else "Off in test builds; they come from GitHub Actions",
                        s.autoUpdateCheck && Updater.canInstall,
                        enabled = Updater.canInstall,
                        icon = Icons.Rounded.Autorenew,
                    ) { scope.launch { store.setAutoUpdateCheck(it) } }
                }
            }

            item(key = "about") { SectionLabel("About") }
            item(key = "version") {
                GroupTile(0, aboutCount) {
                    TileRow("LiteManager ${BuildConfig.VERSION_NAME}", subtitle = "by @Sjoerd104", icon = Icons.Rounded.Verified)
                }
            }
            item(key = "system") {
                GroupTile(1, aboutCount) {
                    TileRow(
                        "System",
                        subtitle = rom?.let {
                            it.description + if (it.isColorOS) " • ColorOS battery options shown" else ""
                        } ?: "Checking…",
                        icon = Icons.Rounded.PhoneAndroid,
                    )
                }
            }
            item(key = "source") {
                GroupTile(2, aboutCount, onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, REPO_URL.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) {
                    TileRow("Source code", subtitle = "github.com/sjoerd104/LiteManager", icon = Icons.Rounded.Code)
                }
            }
            item(key = "license") {
                GroupTile(3, aboutCount) {
                    TileRow(
                        "License",
                        subtitle = "GPL-3.0-or-later. Inspired by App Manager and KernelPilot. Root via libsu.",
                        icon = Icons.Rounded.Gavel,
                    )
                }
            }
            if (crash != null) {
                item(key = "crash") {
                    GroupTile(4, aboutCount, onClick = { crashDialog = true }) {
                        TileRow(
                            "Last crash",
                            subtitle = crash?.lineSequence()?.drop(1)?.firstOrNull()?.substringBefore(",") ?: "",
                            icon = Icons.Rounded.BugReport,
                        )
                    }
                }
            }
        }
    }

    if (crashDialog) {
        AlertDialog(
            onDismissRequest = { crashDialog = false },
            icon = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
            title = { Text("Last crash") },
            text = {
                Text(
                    crash.orEmpty().lines().take(14).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, crash)
                    context.startActivity(Intent.createChooser(send, "Share crash log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = {
                    crashFile.delete()
                    crash = null
                    crashDialog = false
                }) { Text("Delete") }
            },
        )
    }

    if (passwordDialog) {
        PasswordDialog(
            isChange = hasPassword,
            onSave = {
                vm.setBackupPassword(it)
                passwordDialog = false
                scope.launch { snackbar.showNow("Backup password saved") }
            },
            onRemove = if (hasPassword) ({
                vm.setBackupPassword(null)
                passwordDialog = false
            }) else null,
            onDismiss = { passwordDialog = false },
        )
    }
}
