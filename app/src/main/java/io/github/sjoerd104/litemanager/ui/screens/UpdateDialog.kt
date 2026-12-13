package io.github.sjoerd104.litemanager.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import io.github.sjoerd104.litemanager.data.Release
import io.github.sjoerd104.litemanager.ui.components.ChangelogText
import io.github.sjoerd104.litemanager.data.Updater
import kotlinx.coroutines.launch

private sealed interface UpdateStep {
    data object Ready : UpdateStep
    data class Downloading(val progress: Float) : UpdateStep
    data object Installing : UpdateStep
    data class Failed(val reason: String) : UpdateStep
}

/** Shows a new release with its notes; Update downloads, checks and installs it with root. */
@Composable
fun UpdateDialog(release: Release, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<UpdateStep>(UpdateStep.Ready) }
    val busy = step is UpdateStep.Downloading || step is UpdateStep.Installing
    val openPage = {
        context.startActivity(Intent(Intent.ACTION_VIEW, release.pageUrl.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = !busy, dismissOnBackPress = !busy),
        title = { Text("LiteManager ${release.version}") },
        text = {
            Column {
                Text(
                    "You have ${Updater.currentVersion}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!Updater.canInstall) {
                    Text(
                        "This is a test build with its own app ID, so it can't update itself. Get the release from GitHub.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (release.notes.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    ChangelogText(
                        release.notes,
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                when (val s = step) {
                    is UpdateStep.Downloading -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Downloading…", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        if (s.progress < 0f) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                    }
                    UpdateStep.Installing -> {
                        Spacer(Modifier.height(16.dp))
                        Text("Installing. LiteManager closes and opens again by itself.", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is UpdateStep.Failed -> {
                        Spacer(Modifier.height(16.dp))
                        Text(s.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    UpdateStep.Ready -> Unit
                }
            }
        },
        confirmButton = {
            if (Updater.canInstall && release.apkUrl != null) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            step = UpdateStep.Downloading(-1f)
                            val result = runCatching {
                                val file = Updater.download(context, release) { p -> step = UpdateStep.Downloading(p) }
                                Updater.verify(context, file)?.let { return@runCatching it }
                                step = UpdateStep.Installing
                                Updater.install(context, file)
                            }
                            val error = result.getOrElse { it.message ?: "Update failed" }
                            step = if (error == null) UpdateStep.Ready else UpdateStep.Failed(error)
                        }
                    },
                ) { Text(if (step is UpdateStep.Failed) "Try again" else "Update") }
            } else {
                TextButton(onClick = { openPage(); onDismiss() }) { Text("Open on GitHub") }
            }
        },
        dismissButton = {
            if (!busy) {
                if (Updater.canInstall) TextButton(onClick = openPage) { Text("GitHub") }
                TextButton(onClick = onDismiss) { Text("Later") }
            }
        },
    )
}
