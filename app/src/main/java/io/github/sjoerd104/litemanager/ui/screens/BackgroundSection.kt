package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

/** "Block background" + "Block background data" switches and the live state under them. */
@Composable
fun BackgroundSection(app: AppInfo, onChanged: () -> Unit) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<BackgroundState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(app.packageName, reload) {
        state = BackgroundControl.state(app.packageName, app.uid)
    }

    fun change(done: String, action: suspend () -> CmdResult) {
        if (busy) return
        busy = true
        scope.launch {
            val r = action()
            reload++
            busy = false
            onChanged()
            snackbar.showSnackbar(if (r.isSuccess) done else "Partly failed: ${r.err.joinToString("; ")}")
        }
    }

    val s = state
    GroupTile(0, 3) {
        SwitchTileRow(
            title = "Block background",
            subtitle = "No background running or wakelocks, restricted standby, off the battery whitelist. Works normally while open.",
            checked = s?.isBlocked == true,
            enabled = s != null && !busy,
            icon = Icons.Rounded.Bedtime,
        ) { block ->
            val current = s ?: return@SwitchTileRow
            if (block) {
                change("Background blocked") { BackgroundControl.block(context, app.packageName, current) }
            } else {
                change("Background allowed again") { BackgroundControl.unblock(context, app.packageName) }
            }
        }
    }
    GroupTile(1, 3) {
        SwitchTileRow(
            title = "Block background data",
            subtitle = "No internet while in the background. Also stops push messages.",
            checked = s?.backgroundDataBlocked == true,
            enabled = s != null && !busy,
            icon = Icons.Rounded.SignalCellularOff,
        ) { block ->
            change(if (block) "Background data blocked" else "Background data allowed") {
                BackgroundControl.setBackgroundData(context, app.packageName, app.uid, block)
            }
        }
    }
    GroupTile(2, 3) {
        if (s == null) {
            Text("Reading state…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            InfoRow("Standby bucket", s.bucketName)
            InfoRow("Restriction", s.restrictionLevel.lowercase().replace('_', ' ').ifEmpty { "unknown" })
            InfoRow("Run in background", s.runAnyInBackground)
            InfoRow("Wakelocks", s.wakeLock)
            InfoRow("Battery whitelist", if (s.dozeWhitelisted) "yes" else "no")
            AnimatedVisibility(s.isPartlyBlocked) {
                Text(
                    "Partly blocked: turn the switch on to finish, or off to undo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "Both switches are set again after every reboot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
