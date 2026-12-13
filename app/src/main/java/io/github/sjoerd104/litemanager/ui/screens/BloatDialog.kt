package io.github.sjoerd104.litemanager.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.sjoerd104.litemanager.data.BloatInfo
import io.github.sjoerd104.litemanager.data.Removal
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone

fun Removal.tone(): BadgeTone = when (this) {
    Removal.Delete -> BadgeTone.Good
    Removal.Replace -> BadgeTone.Accent
    Removal.Caution -> BadgeTone.Warning
    Removal.Unsafe -> BadgeTone.Danger
}

/** What android-debloat-list says about an app: rating, warning, description, links. */
@Composable
fun BloatDialog(info: BloatInfo, appLabel: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
        title = { Text(appLabel) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BadgeRow {
                    Badge(info.removal.title, info.removal.tone())
                    Badge(info.listTitle)
                }
                Text(
                    info.removal.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                info.warning?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                }
                if (info.description.isNotEmpty()) {
                    Text(info.description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                }
                if (info.dependencies.isNotEmpty()) {
                    Section("Needs")
                    info.dependencies.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (info.requiredBy.isNotEmpty()) {
                    Section("Needed by")
                    info.requiredBy.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (info.links.isNotEmpty()) {
                    Section("More info")
                    info.links.forEach { url ->
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }) { Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                Text(
                    "Source: android-debloat-list (also used by App Manager)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}
