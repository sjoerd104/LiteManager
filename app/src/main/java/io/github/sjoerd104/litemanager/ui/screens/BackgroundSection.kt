package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.root.Rom
import io.github.sjoerd104.litemanager.ui.components.LoadingInfoRow
import io.github.sjoerd104.litemanager.root.OplusBattery
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

    /** Row whose change is running (shows a spinner in its switch). */
    var changing by remember { mutableStateOf<String?>(null) }

    fun change(row: String, done: String, action: suspend () -> CmdResult) {
        if (busy) return
        busy = true
        changing = row
        scope.launch {
            val r = action()
            reload++
            busy = false
            changing = null
            onChanged()
            // A command's own note (e.g. "nothing to block") wins over the generic message.
            snackbar.showSnackbar(if (r.isSuccess) r.out.firstOrNull() ?: done else "Partly failed: ${r.err.joinToString("; ")}")
        }
    }

    val all = states
    val s = all?.get(0)
    val clones = all.orEmpty().filterKeys { it != 0 }
    // From the user list (known right away), so the text doesn't change once the state is read.
    val cloneCount = userIds.size - 1
    val cloneNote = if (cloneCount <= 0) "" else " Includes $cloneCount clone${if (cloneCount == 1) "" else "s"}."
    GroupTile(0, 4) {
        SwitchTileRow(
            title = "Block background",
            subtitle = "No background running or wakelocks, restricted standby, off the battery whitelist. Works normally while open.$cloneNote",
            checked = all != null && all.values.all { it.isBlocked },
            enabled = all != null && !busy,
            loading = all == null,
            working = changing == "bg",
            icon = Icons.Rounded.Bedtime,
        ) { block ->
            val current = all ?: return@SwitchTileRow
            if (block) {
                change("bg", "Background blocked") { BackgroundControl.block(context, app.packageName, current) }
            } else {
                change("bg", "Background allowed again") { BackgroundControl.unblock(context, app.packageName, current.keys.toList()) }
            }
        }
    }
    GroupTile(1, 4) {
        SwitchTileRow(
            title = "Block background data",
            subtitle = "No internet while in the background. Also stops push messages.$cloneNote",
            checked = all != null && all.values.all { it.backgroundDataBlocked },
            enabled = all != null && !busy,
            loading = all == null,
            working = changing == "data",
            icon = Icons.Rounded.SignalCellularOff,
        ) { block ->
            change("data", if (block) "Background data blocked" else "Background data allowed") {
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
            working = changing == "wake",
            icon = Icons.Rounded.AlarmOff,
        ) { block ->
            change("wake", if (block) "Wake-ups from other apps blocked" else "Wake-ups allowed again") {
                BackgroundControl.setWakeupsBlocked(context, app.packageName, block)
            }
        }
    }
    // Same rows before and after reading (placeholders first), so the tile keeps its size.
    val colorOsRow = s?.colorOsMode != null || (s == null && Rom.known?.isColorOS == true)
    GroupTile(3, 4) {
        LoadingInfoRow("Standby bucket", s?.bucketName)
        LoadingInfoRow("Restriction", s?.let { it.restrictionLevel.lowercase().replace('_', ' ').ifEmpty { "unknown" } }, placeholderWidth = 110.dp)
        LoadingInfoRow("Run in background", s?.runAnyInBackground, placeholderWidth = 60.dp)
        LoadingInfoRow("Wakelocks", s?.wakeLock, placeholderWidth = 60.dp)
        LoadingInfoRow("Battery whitelist", s?.let { if (it.dozeWhitelisted) "yes" else "no" }, placeholderWidth = 40.dp)
        if (colorOsRow) {
            // Tapping opens ColorOS's own Allow / Smart / Restrict page for this app
            // (App info as a fallback).
            LoadingInfoRow(
                "ColorOS battery",
                s?.colorOsMode?.let { "$it  ›" },
                Modifier.clickable(enabled = s?.colorOsMode != null) {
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
        if (cloneCount > 0) {
            val blockedClones = clones.filterValues { it.isBlocked }.keys
            LoadingInfoRow(
                "Clones blocked",
                if (s == null) null
                else if (blockedClones.size == clones.size) "all ${clones.size}"
                else "${blockedClones.size} of ${clones.size}" +
                    clones.keys.filterNot { it in blockedClones }.joinToString(prefix = " (open: ", postfix = ")") { userLabel(it) },
            )
        }
        if (s != null) {
            AnimatedVisibility(s.isPartlyBlocked || (all.orEmpty().values.any { it.isBlocked } && !all.orEmpty().values.all { it.isBlocked })) {
                Text(
                    "Partly blocked: turn the switch on to finish, or off to undo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Text(
            "All switches are set again after every reboot.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
