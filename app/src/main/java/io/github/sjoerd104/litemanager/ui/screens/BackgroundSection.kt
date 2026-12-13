package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.root.OplusBattery
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.BackgroundState
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.ui.components.growWhenLoaded
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.InfoRow
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.SwitchTileRow
import kotlinx.coroutines.launch

/**
 * "Block background" + "Block background data" switches and the live state under them.
 * Both switches act on the main app and all its clones ([userIds]); the state shown is the
 * main app's, with one line summing up the clones.
 */
@Composable
fun BackgroundSection(
    app: AppInfo,
    userIds: List<Int>,
    userLabel: (Int) -> String,
    onChanged: () -> Unit,
    /**
     * Kept by the page, not by this list item: the list drops items scrolled out of view, and
     * reading everything again made the tile shrink and grow when scrolling back.
     */
    statesHolder: MutableState<Map<Int, BackgroundState>?> = remember { mutableStateOf(null) },
) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var states by statesHolder
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(app.packageName, userIds, reload) {
        // The first read is done by the page (OverviewPage); this reads again after a change.
        if (reload == 0) return@LaunchedEffect
        states = BackgroundControl.states(app.packageName, app.uid, userIds)
    }

    fun change(done: String, action: suspend () -> CmdResult) {
        if (busy) return
        busy = true
        scope.launch {
            val r = action()
            reload++
            busy = false
            onChanged()
            // A command's own note (e.g. "nothing to block") wins over the generic message.
            snackbar.showSnackbar(if (r.isSuccess) r.out.firstOrNull() ?: done else "Partly failed: ${r.err.joinToString("; ")}")
        }
    }

    val all = states
    val s = all?.get(0)
    val clones = all.orEmpty().filterKeys { it != 0 }
    val cloneNote = if (clones.isEmpty()) "" else " Includes ${clones.size} clone${if (clones.size == 1) "" else "s"}."
    GroupTile(0, 4) {
        SwitchTileRow(
            title = "Block background",
            subtitle = "No background running or wakelocks, restricted standby, off the battery whitelist. Works normally while open.$cloneNote",
            checked = all != null && all.values.all { it.isBlocked },
            enabled = all != null && !busy,
            icon = Icons.Rounded.Bedtime,
        ) { block ->
            val current = all ?: return@SwitchTileRow
            if (block) {
                change("Background blocked") { BackgroundControl.block(context, app.packageName, current) }
            } else {
                change("Background allowed again") { BackgroundControl.unblock(context, app.packageName, current.keys.toList()) }
            }
        }
    }
    GroupTile(1, 4) {
        SwitchTileRow(
            title = "Block background data",
            subtitle = "No internet while in the background. Also stops push messages.$cloneNote",
            checked = all != null && all.values.all { it.backgroundDataBlocked },
            enabled = all != null && !busy,
            icon = Icons.Rounded.SignalCellularOff,
        ) { block ->
            change(if (block) "Background data blocked" else "Background data allowed") {
                BackgroundControl.setBackgroundData(context, app.packageName, app.uid, all.orEmpty().keys.toList().ifEmpty { listOf(0) }, block)
            }
        }
    }
    GroupTile(2, 4) {
        SwitchTileRow(
            title = "Block wake-ups from other apps",
            subtitle = "Other apps can't start or bind its services, or send broadcasts straight to it. Android and the app itself still can.",
            checked = s?.wakeupsBlocked == true,
            enabled = s != null && !busy,
            icon = Icons.Rounded.AlarmOff,
        ) { block ->
            change(if (block) "Wake-ups from other apps blocked" else "Wake-ups allowed again") {
                BackgroundControl.setWakeupsBlocked(context, app.packageName, block)
            }
        }
    }
    GroupTile(3, 4, Modifier.growWhenLoaded()) {
        if (s == null) {
            Text("Reading state…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            InfoRow("Standby bucket", s.bucketName)
            InfoRow("Restriction", s.restrictionLevel.lowercase().replace('_', ' ').ifEmpty { "unknown" })
            InfoRow("Run in background", s.runAnyInBackground)
            InfoRow("Wakelocks", s.wakeLock)
            InfoRow("Battery whitelist", if (s.dozeWhitelisted) "yes" else "no")
            // Tapping opens ColorOS's own Allow / Smart / Restrict page for this app
            // (App info as a fallback).
            s.colorOsMode?.let { mode ->
                InfoRow(
                    "ColorOS battery",
                    "$mode  ›",
                    Modifier.clickable {
                        scope.launch {
                            val r = OplusBattery.openPage(app.packageName, app.label)
                            if (!r.isSuccess || r.out.any { it.startsWith("Error") }) {
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                            .setData(android.net.Uri.fromParts("package", app.packageName, null))
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        }
                    },
                )
            }
            if (clones.isNotEmpty()) {
                val blockedClones = clones.filterValues { it.isBlocked }.keys
                InfoRow(
                    "Clones blocked",
                    if (blockedClones.size == clones.size) "all ${clones.size}"
                    else "${blockedClones.size} of ${clones.size}" +
                        clones.keys.filterNot { it in blockedClones }.joinToString(prefix = " (open: ", postfix = ")") { userLabel(it) },
                )
            }
            AnimatedVisibility(s.isPartlyBlocked || (all.orEmpty().values.any { it.isBlocked } && !all.orEmpty().values.all { it.isBlocked })) {
                Text(
                    "Partly blocked: turn the switch on to finish, or off to undo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "All switches are set again after every reboot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
