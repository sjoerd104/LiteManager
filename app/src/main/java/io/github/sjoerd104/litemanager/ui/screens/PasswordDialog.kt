package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.BackupPassword

/** Sets (or changes) the password that encrypts logins in backups. */
@Composable
fun PasswordDialog(isChange: Boolean, onSave: (String) -> Unit, onRemove: (() -> Unit)?, onDismiss: () -> Unit) {
    val firstState = rememberTextFieldState()
    val secondState = rememberTextFieldState()
    val first = firstState.text.toString()
    val second = secondState.text.toString()
    val tooShort = first.length < BackupPassword.MIN_LENGTH
    val mismatch = second.isNotEmpty() && second != first
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
        title = { Text(if (isChange) "Change backup password" else "Set backup password") },
        text = {
            Column {
                Text(
                    "Logins in backups are encrypted with this password. You need it to restore them, " +
                        "also on a clean flash or another phone. LiteManager can't recover a forgotten password.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isChange) {
                    Text(
                        "Backups made before keep the password they were made with.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                PasswordField(firstState, "Password", Modifier.padding(top = 12.dp))
                PasswordField(secondState, "Repeat password", Modifier.padding(top = 8.dp))
                val hint = when {
                    first.isNotEmpty() && tooShort -> "At least ${BackupPassword.MIN_LENGTH} characters"
                    mismatch -> "The passwords don't match"
                    else -> null
                }
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !tooShort && second == first, onClick = { onSave(first) }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
internal fun PasswordField(state: TextFieldState, label: String, modifier: Modifier = Modifier) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
    )
}
