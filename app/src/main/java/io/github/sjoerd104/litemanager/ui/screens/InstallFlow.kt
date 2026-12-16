package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.sjoerd104.litemanager.data.ApkPreview
import io.github.sjoerd104.litemanager.data.ApkTools
import io.github.sjoerd104.litemanager.ui.components.InfoRow
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import kotlinx.coroutines.launch

/**
 * Pick an .apk / .apks / .xapk / .apkm, preview it, install with root.
 * Returns the function that opens the file picker.
 */
@Composable
fun rememberApkInstaller(onInstalled: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<ApkPreview?>(null) }
    var working by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        scope.launch {
            runCatching { ApkTools.prepare(context, uri) }
                .onSuccess { preview = it }
                .onFailure { snackbar.showNow("Can't read this file: ${it.message}") }
            working = false
        }
    }

    val p = preview
    if (p != null) {
        AlertDialog(
            onDismissRequest = { if (!working) preview = null },
            icon = { Icon(Icons.Rounded.InstallMobile, contentDescription = null) },
            title = { Text("Install ${p.label}?") },
            text = {
                Column {
                    InfoRow("Package", p.packageName)
                    InfoRow("Version", p.versionName)
                    InfoRow("Files", if (p.isSplit) "${p.files.size} APKs (split)" else "1 APK")
                    if (working) LinearWavyProgressIndicator()
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = {
                    working = true
                    scope.launch {
                        val r = ApkTools.install(p)
                        working = false
                        preview = null
                        snackbar.showNow(if (r.isSuccess) "${p.label} installed" else "Install failed: ${r.message}")
                        if (r.isSuccess) onInstalled(p.packageName)
                    }
                }) { Text("Install") }
            },
            dismissButton = { TextButton(enabled = !working, onClick = { preview = null }) { Text("Cancel") } },
        )
    }

    return {
        picker.launch(
            arrayOf(
                "application/vnd.android.package-archive",
                "application/zip",
                "application/octet-stream",
                "application/x-zip-compressed",
            ),
        )
    }
}
