package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.root.DexoptMode

/** Pick how to optimise one app: like Android at night, fully, or undo. */
@Composable
fun DexoptDialog(status: String?, onConfirm: (DexoptMode) -> Unit, onDismiss: () -> Unit) {
    var mode by rememberSaveable { mutableStateOf(DexoptMode.Optimise) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Optimise app") },
        text = {
            Column {
                Text(
                    "Now: ${status ?: "reading…"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Column(Modifier.selectableGroup()) {
                    DexoptMode.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = mode == m, onClick = { mode = m }, role = Role.RadioButton)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mode == m, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(m.title, style = MaterialTheme.typography.bodyLarge)
                                Text(m.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(mode) }) { Text(if (mode == DexoptMode.Reset) "Undo" else "Optimise") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
