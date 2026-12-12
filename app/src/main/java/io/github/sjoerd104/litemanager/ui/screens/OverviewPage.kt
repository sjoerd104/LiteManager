package io.github.sjoerd104.litemanager.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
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
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.PackageActions
import io.github.sjoerd104.litemanager.ui.AppsViewModel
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

@Composable
fun OverviewPage(vm: AppsViewModel, app: AppInfo) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var busy by remember { mutableStateOf(false) }

    /** Runs [action]; the snackbar shows [done], or the command's own output when null. */
    fun perform(done: String?, action: suspend () -> CmdResult) {
        if (busy) return
        busy = true
        scope.launch {
            val r = action()
            vm.reload(app.packageName)
            vm.refreshRunning()
            busy = false
            snackbar.showSnackbar(if (r.isSuccess) done ?: r.message else "Failed: ${r.message}")
        }
    }

    val systemWarning = "${app.label} is a system app. Removing the wrong system app can break features " +
        "or cause a bootloop. Only continue if you know what it does."

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(top = 8.dp)) {
        item(key = "actions") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (app.isInstalled) {
                    val launch = vm.repository.launchIntent(app.packageName)
                    if (launch != null && app.isEnabled) {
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
                        if (app.isFrozen) {
                            RoundAction(Icons.Rounded.WbSunny, "Unfreeze", { perform("Unfrozen") { PackageActions.unfreeze(app.packageName) } }, enabled = !busy)
                        } else {
                            RoundAction(Icons.Rounded.AcUnit, "Freeze", {
                                val freeze = suspend { PackageActions.freeze(app.packageName) }
                                if (app.isSystem) {
                                    confirm = Confirm("Freeze system app?", systemWarning, "Freeze", "Frozen", freeze)
                                } else {
                                    perform("Frozen", freeze)
                                }
                            }, enabled = !busy)
                        }
                    }
                    item {
                        RoundAction(Icons.Rounded.CleaningServices, "Cache", { perform("Cache cleared") { PackageActions.clearCache(app.packageName) } }, enabled = !busy)
                    }
                    item {
                        RoundAction(Icons.Rounded.DeleteSweep, "Data", {
                            confirm = Confirm(
                                "Clear data?",
                                "All data of ${app.label} is deleted: accounts, settings, files. This can't be undone.",
                                "Clear data",
                                "Data cleared",
                            ) { PackageActions.clearData(app.packageName) }
                        }, enabled = !busy)
                    }
                    item {
                        RoundAction(Icons.Rounded.DeleteForever, "Uninstall", {
                            confirm = Confirm(
                                "Uninstall ${app.label}?",
                                if (app.isSystem) "$systemWarning\n\nIt's removed for this user only. You can restore it from the Uninstalled filter."
                                else "The app and all its data are removed.",
                                "Uninstall",
                                "Uninstalled",
                            ) { PackageActions.uninstall(app.packageName, app.isSystem) }
                        }, enabled = !busy, danger = true)
                    }
                    item {
                        RoundAction(Icons.Rounded.Download, "Extract", {
                            scope.launch {
                                val msg = runCatching { "Saved to Downloads/LiteManager/" + ApkTools.extract(context, app) }
                                    .getOrElse { "Extract failed: ${it.message}" }
                                snackbar.showSnackbar(msg)
                            }
                        })
                    }
                    item {
                        RoundAction(Icons.Rounded.Share, "Share", {
                            scope.launch {
                                runCatching { context.startActivity(ApkTools.shareIntent(context, app)) }
                                    .onFailure { snackbar.showSnackbar("Share failed: ${it.message}") }
                            }
                        })
                    }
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

        if (app.isInstalled) {
            item(key = "bg-label") { SectionLabel("Background") }
            item(key = "bg") { BackgroundSection(app, onChanged = { vm.refreshBlocked() }) }
        }

        item(key = "info-label") { SectionLabel("Details") }
        item(key = "info") {
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            Tile {
                InfoRow("Version", "${app.versionName} (${app.versionCode})")
                InfoRow("UID", app.uid.toString())
                InfoRow("Target SDK", app.targetSdk.toString())
                InfoRow("Min SDK", app.minSdk.toString())
                InfoRow("Installed", date.format(Date(app.firstInstallTime)))
                InfoRow("Updated", date.format(Date(app.lastUpdateTime)))
                InfoRow("APK", app.sourceDir)
                InfoRow("Data", app.dataDir)
            }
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
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
