package io.github.sjoerd104.litemanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.BackgroundState
import io.github.sjoerd104.litemanager.root.CmdResult
import kotlinx.coroutines.launch

/** "Block background" and "Block background data" switches with the current state. */
@Composable
fun BackgroundCard(app: AppInfo, onResult: (String) -> Unit) {
    val context = LocalContext.current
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
            onResult(if (r.isSuccess) done else "Partly failed: ${r.err.joinToString("; ")}")
        }
    }

    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val s = state
            SwitchRow(
                title = "Block background",
                subtitle = "No background running, no wakelocks, restricted standby, off the battery whitelist. " +
                    "The app still works when it's open.",
                checked = s?.isBlocked == true,
                enabled = s != null && !busy,
            ) { block ->
                val current = s ?: return@SwitchRow
                if (block) {
                    change("Background blocked") { BackgroundControl.block(context, app.packageName, current) }
                } else {
                    change("Background allowed again") { BackgroundControl.unblock(context, app.packageName) }
                }
            }
            SwitchRow(
                title = "Block background data",
                subtitle = "No internet while in the background. Also stops push messages.",
                checked = s?.backgroundDataBlocked == true,
                enabled = s != null && !busy,
            ) { block ->
                change(if (block) "Background data blocked" else "Background data allowed") {
                    BackgroundControl.setBackgroundData(context, app.packageName, app.uid, block)
                }
            }
            if (s != null) {
                Text(
                    buildString {
                        if (s.isPartlyBlocked) append("Partly blocked • ")
                        append("Standby: ${s.bucketName}")
                        if (s.restrictionLevel.isNotEmpty()) append(" • Level: ${s.restrictionLevel.lowercase()}")
                        append("\nBackground: ${s.runAnyInBackground} • Wakelock: ${s.wakeLock}")
                        if (s.dozeWhitelisted) append("\nOn battery whitelist")
                        append("\nBoth switches are set again after every reboot.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
