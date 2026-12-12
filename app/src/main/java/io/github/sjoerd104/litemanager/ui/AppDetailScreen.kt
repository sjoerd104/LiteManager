package io.github.sjoerd104.litemanager.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.PackageActions
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** An action that needs a yes before it runs. */
private data class Confirm(
    val title: String,
    val text: String,
    val confirmLabel: String,
    val run: suspend () -> CmdResult,
    val doneMessage: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    vm: AppsViewModel,
    packageName: String,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAppOps: () -> Unit,
) {
    // Read from the full list so the screen updates after every action.
    val apps by vm.apps.collectAsStateWithLifecycle()
    val app = apps.find { it.packageName == packageName }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var busy by remember { mutableStateOf(false) }

    /** Runs [action]; the snackbar shows [doneMessage], or the command's own output when null. */
    fun perform(doneMessage: String?, action: suspend () -> CmdResult) {
        if (busy) return
        busy = true
        scope.launch {
            val result = action()
            vm.reload(packageName)
            busy = false
            snackbar.showSnackbar(
                if (result.isSuccess) doneMessage ?: result.message else "Failed: ${result.message}",
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(app?.label ?: packageName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (app == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This app is no longer installed.")
            }
        } else Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Header(vm, app)
            HorizontalDivider()

            if (app.isInstalled) {
                BackgroundCard(app, onResult = { msg -> scope.launch { snackbar.showSnackbar(msg) } })
            }

            // ---- Actions ----
            if (app.isInstalled) {
                val launch = vm.repository.launchIntent(app.packageName)
                if (launch != null && app.isEnabled) {
                    ActionRow(Icons.Default.PlayArrow, "Open") {
                        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                ActionRow(Icons.Default.Close, "Force stop") {
                    perform(null) { PackageActions.forceStop(app.packageName) }
                }
                ActionRow(Icons.Default.Refresh, "Clear cache") {
                    perform("Cache cleared") { PackageActions.clearCache(app.packageName) }
                }
                ActionRow(Icons.Default.Delete, "Clear data") {
                    confirm = Confirm(
                        title = "Clear data?",
                        text = "All data of ${app.label} is deleted: accounts, settings, files. This can't be undone.",
                        confirmLabel = "Clear data",
                        run = { PackageActions.clearData(app.packageName) },
                        doneMessage = "Data cleared",
                    )
                }
                if (app.isFrozen) {
                    ActionRow(Icons.Default.Done, "Unfreeze") {
                        perform("Unfrozen") { PackageActions.unfreeze(app.packageName) }
                    }
                } else {
                    ActionRow(Icons.Default.Lock, "Freeze") {
                        val freeze = suspend { PackageActions.freeze(app.packageName) }
                        if (app.isSystem) {
                            confirm = Confirm(
                                title = "Freeze system app?",
                                text = systemWarning(app),
                                confirmLabel = "Freeze",
                                run = freeze,
                                doneMessage = "Frozen",
                            )
                        } else {
                            perform("Frozen", freeze)
                        }
                    }
                }
                ActionRow(Icons.Default.Warning, if (app.isSystem) "Uninstall for this user" else "Uninstall") {
                    confirm = Confirm(
                        title = "Uninstall ${app.label}?",
                        text = if (app.isSystem) {
                            systemWarning(app) + "\n\nYou can restore it later from the Uninstalled filter."
                        } else {
                            "The app and all its data are removed."
                        },
                        confirmLabel = "Uninstall",
                        run = { PackageActions.uninstall(app.packageName, app.isSystem) },
                        doneMessage = "Uninstalled",
                    )
                }
                HorizontalDivider()
                ActionRow(Icons.Default.Person, "Permissions", onClick = onOpenPermissions)
                ActionRow(Icons.Default.Settings, "App ops", onClick = onOpenAppOps)
                ActionRow(Icons.Default.Info, "System app info") {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.parse("package:${app.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            } else {
                ActionRow(Icons.Default.Done, "Restore") {
                    perform("Restored") { PackageActions.restore(app.packageName) }
                }
            }

            HorizontalDivider()
            InfoSection(app)
        }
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
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancel") }
            },
        )
    }
}

private fun systemWarning(app: AppInfo) =
    "${app.label} is a system app. Removing the wrong system app can break features " +
        "or cause a bootloop. Only continue if you know what it does."

@Composable
private fun Header(vm: AppsViewModel, app: AppInfo) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(vm.repository, app.packageName, 56.dp)
        Column {
            Text(app.label, style = MaterialTheme.typography.titleLarge)
            SelectionContainer {
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val tags = buildList {
                add(if (app.isSystem) "System" else "User")
                if (app.isUpdatedSystem) add("Updated")
                if (app.isFrozen) add("Frozen")
                if (!app.isInstalled) add("Uninstalled")
            }
            Text(
                tags.joinToString(" • "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
    )
}

@Composable
private fun InfoSection(app: AppInfo) {
    val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Info", style = MaterialTheme.typography.titleMedium)
        InfoLine("Version", "${app.versionName} (${app.versionCode})")
        InfoLine("UID", app.uid.toString())
        InfoLine("Target SDK", app.targetSdk.toString())
        InfoLine("Min SDK", app.minSdk.toString())
        InfoLine("Installed", date.format(Date(app.firstInstallTime)))
        InfoLine("Updated", date.format(Date(app.lastUpdateTime)))
        InfoLine("APK", app.sourceDir)
        InfoLine("Data", app.dataDir)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}
