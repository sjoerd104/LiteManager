package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.root.BackupParts
import io.github.sjoerd104.litemanager.ui.AppsViewModel

/**
 * Asks what to back up. APK and app data are ticked; external data and OBB only show as
 * options when at least one of the [apps] has them (checked first).
 */
@Composable
fun BackupDialog(vm: AppsViewModel, apps: List<AppInfo>, onConfirm: (BackupParts) -> Unit, onDismiss: () -> Unit) {
    var found by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var apk by remember { mutableStateOf(true) }
    var data by remember { mutableStateOf(true) }
    var external by remember { mutableStateOf(false) }
    var obb by remember { mutableStateOf(false) }

    LaunchedEffect(apps) {
        val s = vm.settings.current()
        val (ext, ob) = vm.availableParts(apps)
        found = ext to ob
        // Settings can make external data / OBB ticked by default, when the apps have them.
        external = s.backupExternal && ext > 0
        obb = s.backupObb && ob > 0
    }

    val one = apps.size == 1
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Backup, contentDescription = null) },
        title = { Text(if (one) "Back up ${apps.first().label}?" else "Back up ${apps.size} apps?") },
        text = {
            Column {
                PartRow("App (APK)", null, apk) { apk = it }
                PartRow("App data", "Settings, logins and files, without caches", data) { data = it }
                val f = found
                if (f == null) {
                    Text("Checking for external data…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                } else {
                    if (f.first > 0) {
                        PartRow("External data", if (one) "Android/data" else "Android/data • ${f.first} of ${apps.size} apps have it", external) { external = it }
                    }
                    if (f.second > 0) {
                        PartRow("Expansion files (OBB)", if (one) "Android/obb" else "Android/obb • ${f.second} of ${apps.size} apps have it", obb) { obb = it }
                    }
                }
                Text(
                    "Each app keeps one backup; this replaces the previous one once it's done.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            val parts = BackupParts(apk = apk, data = data, external = external, obb = obb)
            TextButton(enabled = found != null && !parts.isEmpty, onClick = { onConfirm(parts) }) { Text("Back up") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun PartRow(label: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Column {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
