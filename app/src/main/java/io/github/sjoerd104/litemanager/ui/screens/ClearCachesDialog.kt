package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.ui.AppsViewModel

/** Clears the cache of all user apps and/or all system apps; shows how much each frees first. */
@Composable
fun ClearCachesDialog(vm: AppsViewModel, onStarted: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val sizes by produceState<Map<AppInfo, Long>?>(null) { value = vm.cacheSizes() }
    var user by remember { mutableStateOf(true) }
    var system by remember { mutableStateOf(false) }
    val s = sizes
    val userApps = s?.filterKeys { !it.isSystem }.orEmpty()
    val systemApps = s?.filterKeys { it.isSystem }.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear caches") },
        text = {
            Column {
                if (s == null) {
                    Text("Reading cache sizes…", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Pick("User apps", userApps, user) { user = it }
                    Pick("System apps", systemApps, system) { system = it }
                    Text(
                        "Caches are temporary files apps make again when needed. App data and logins stay. " +
                            "Apps may be a bit slower the first time they open after this.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            val apps = (if (user) userApps.keys else emptySet()) + (if (system) systemApps.keys else emptySet())
            TextButton(
                enabled = s != null && apps.isNotEmpty(),
                onClick = { onStarted(vm.clearCaches(apps.toList())) },
            ) { Text("Clear ${formatBytes((if (user) userApps.values.sum() else 0L) + (if (system) systemApps.values.sum() else 0L))}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Pick(label: String, apps: Map<AppInfo, Long>, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = apps.isNotEmpty())
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${formatBytes(apps.values.sum())} in ${apps.size} app${if (apps.size == 1) "" else "s"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
