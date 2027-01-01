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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.root.BackupParts
import io.github.sjoerd104.litemanager.data.AppSettings
import io.github.sjoerd104.litemanager.ui.AppsViewModel

/**
 * Asks what to back up. APK and app data are ticked; external data and OBB only show as
 * options when at least one of the [apps] has them (checked first).
 */
@Composable
fun BackupDialog(vm: AppsViewModel, apps: List<AppInfo>, onConfirm: (BackupParts) -> Unit, onDismiss: () -> Unit) {
    var found by remember { mutableStateOf<AppsViewModel.PartCounts?>(null) }
    var apk by remember { mutableStateOf(true) }
    var data by remember { mutableStateOf(true) }
    var external by remember { mutableStateOf(false) }
    var obb by remember { mutableStateOf(false) }
    var accounts by remember { mutableStateOf(true) }
    var onlyChanged by remember { mutableStateOf(true) }
    var setPassword by remember { mutableStateOf(false) }
    val hasPassword by vm.hasBackupPassword.collectAsStateWithLifecycle()
    val settings by vm.settings.settings.collectAsStateWithLifecycle(AppSettings())
    // Encryption on but no password yet (after importing a setup): nothing can be backed up.
    val needsPassword = settings.encryptBackups && !hasPassword

    LaunchedEffect(apps) {
        val s = vm.settings.current()
        val counts = vm.availableParts(apps)
        found = counts
        // Settings can make external data / OBB ticked by default, when the apps have them.
        external = s.backupExternal && counts.external > 0
        obb = s.backupObb && counts.obb > 0
    }

    val one = apps.size == 1
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Backup, contentDescription = null) },
        title = { Text(if (one) "Back up ${apps.first().label}?" else "Back up ${apps.size} apps?") },
        text = {
            Column {
                PartRow("App (APK)", null, apk) { apk = it }
                PartRow("App data", "Settings and files, without caches", data) { data = it }
                val f = found
                if (f == null) {
                    Text("Checking for external data…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                } else {
                    if (f.external > 0) {
                        PartRow("External data", if (one) "Android/data" else "Android/data • ${f.external} of ${apps.size} apps have it", external) { external = it }
                    }
                    if (f.obb > 0) {
                        PartRow("Expansion files (OBB)", if (one) "Android/obb" else "Android/obb • ${f.obb} of ${apps.size} apps have it", obb) { obb = it }
                    }
                    if (f.accounts > 0) {
                        val count = if (one) "" else " • ${f.accounts} of ${apps.size} apps have them"
                        if (hasPassword) {
                            PartRow("Logins (Android accounts)", "Encrypted with your backup password$count", accounts) { accounts = it }
                        } else {
                            PartRow("Logins (Android accounts)", "Needs a backup password$count", false) { setPassword = true }
                            TextButton(onClick = { setPassword = true }, modifier = Modifier.padding(start = 40.dp)) { Text("Set backup password") }
                        }
                    }
                }
                val keys = found?.keystore ?: 0
                if (keys > 0) {
                    Text(
                        (if (one) "This app keeps" else "$keys of these apps keep") +
                            " keys locked to this phone (Keystore). No backup can carry those, so after a reinstall " +
                            "or clean flash ${if (one) "it" else "they"} may ask you to sign in again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                if (!one) {
                    PartRow("Skip unchanged apps", "Not updated or used since their last backup", onlyChanged) { onlyChanged = it }
                }
                if (needsPassword) {
                    Text(
                        "Encryption is on, but no backup password is set on this phone. Set it first, or turn off " +
                            "Encrypt backups in Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    TextButton(onClick = { setPassword = true }) { Text("Set backup password") }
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
            val parts = BackupParts(
                apk = apk,
                data = data,
                external = external,
                obb = obb,
                accounts = accounts && hasPassword && (found?.accounts ?: 0) > 0,
                onlyChanged = onlyChanged && !one,
            )
            TextButton(enabled = found != null && !parts.isEmpty && !needsPassword, onClick = { onConfirm(parts) }) { Text("Back up") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (setPassword) {
        PasswordDialog(
            isChange = false,
            onSave = {
                vm.setBackupPassword(it)
                accounts = true
                setPassword = false
            },
            onRemove = null,
            onDismiss = { setPassword = false },
        )
    }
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
