package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sjoerd104.litemanager.data.Proc
import io.github.sjoerd104.litemanager.data.RunningApp
import io.github.sjoerd104.litemanager.ui.components.TileRow

/** "main" for the app's own process, ":channel" style suffix for the others. */
fun processShortName(packageName: String, proc: Proc): String =
    proc.name.removePrefix(packageName).ifEmpty { "main" }

/**
 * One row per process of [app]: short name, PID and memory, and a button to kill
 * just that process. [userLabel] is shown for clones ("Clone 997").
 */
@Composable
fun ProcessRows(app: RunningApp, userLabel: String?, onKill: (Proc) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        app.processes.forEach { proc ->
            TileRow(
                title = processShortName(app.packageName, proc),
                subtitle = listOfNotNull("PID ${proc.pid}", formatKb(proc.rssKb), userLabel).joinToString(" • "),
            ) {
                IconButton(onClick = { onKill(proc) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Kill process ${proc.pid}")
                }
            }
        }
    }
}
