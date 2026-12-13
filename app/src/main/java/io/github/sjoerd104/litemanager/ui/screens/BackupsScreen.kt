package io.github.sjoerd104.litemanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.input.rememberTextFieldState
import io.github.sjoerd104.litemanager.data.AppSettings
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.BackupParts
import io.github.sjoerd104.litemanager.root.Backups
import io.github.sjoerd104.litemanager.ui.AppIcon
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.StickySearch
import io.github.sjoerd104.litemanager.ui.components.PullRefresh
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.RoundAction
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.SelectableIcon
import io.github.sjoerd104.litemanager.ui.components.SelectionActionBar
import io.github.sjoerd104.litemanager.ui.components.groupShape
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.ui.matchesQuery
import java.text.DateFormat
import java.util.Date

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}

/** Backups list: tap one to restore or delete it, long-press to pick several. */
@Composable
fun BackupsScreen(vm: AppsViewModel) {
    val backups by vm.backups.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val selected by vm.selectedBackups.collectAsStateWithLifecycle()
    val batch by vm.batch.collectAsStateWithLifecycle()
    val settings by vm.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val installed = remember(apps) { apps.filter { it.isInstalled }.associateBy { it.packageName } }
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<BackupMeta?>(null) }
    var confirmDelete by remember { mutableStateOf<List<BackupMeta>?>(null) }
    var reload by remember { mutableStateOf(0) }
    val selecting = selected.isNotEmpty()

    LaunchedEffect(settings.backupDir, reload) { vm.refreshBackups() }
    BackHandler(enabled = selecting && batch == null) { vm.clearBackupSelection() }

    val list = backups
    val shown = list.orEmpty().filter { matchesQuery(query, it.label, it.packageName) }
    val picked = list.orEmpty().filter { it.dir in selected }

    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            title = if (selecting) "${selected.size} selected" else "Backups",
            onBack = if (selecting && batch == null) vm::clearBackupSelection else null,
            backIcon = Icons.Rounded.Close,
            flatBar = true,
            actions = {
                if (selecting) {
                    IconButton(onClick = { vm.selectAllBackups(shown.map { it.dir }) }, enabled = batch == null) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "Select all shown")
                    }
                } else {
                    IconButton(onClick = { reload++ }) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                }
            },
        ) { padding ->
            if (list == null) {
                Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                return@ScreenScaffold
            }
            PullRefresh(onRefresh = { vm.refreshBackups() }, Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding()) {
                    stickyHeader(key = "search") {
                        StickySearch(query, { query = it }, "Search backups")
                    }
                    item(key = "where") {
                        Text(
                            "${list.size} backup${if (list.size == 1) "" else "s"} • ${formatBytes(list.sumOf { it.sizeBytes })} • ${Backups.displayPath(settings.backupDir)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                    if (list.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                "No backups yet.\n\nIn the Apps tab, long-press an app (and tap more to add them), then tap Back up. " +
                                    "Or open an app and tap Back up there.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                            )
                        }
                    }
                    itemsIndexed(shown, key = { _, m -> m.dir }) { i, m ->
                        BackupRow(
                            vm = vm,
                            meta = m,
                            index = i,
                            count = shown.size,
                            installedVersion = installed[m.packageName]?.versionCode,
                            selected = m.dir in selected,
                            onClick = {
                                when {
                                    batch != null -> Unit
                                    selecting -> vm.toggleBackup(m.dir)
                                    else -> open = m
                                }
                            },
                            onLongClick = { if (batch == null) vm.toggleBackup(m.dir) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selecting,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
            enter = slideInVertically { it * 2 } + fadeIn(),
            exit = slideOutVertically { it * 2 } + fadeOut(),
        ) {
            SelectionActionBar(batch) {
                item { RoundAction(Icons.Rounded.Restore, "Restore", { vm.restore(picked) }) }
                item { RoundAction(Icons.Rounded.DeleteForever, "Delete", { confirmDelete = picked }, danger = true) }
            }
        }
    }

    open?.let { m ->
        RestoreDialog(
            vm = vm,
            meta = m,
            installedVersion = installed[m.packageName]?.versionCode,
            onRestore = { parts, password ->
                open = null
                vm.restore(listOf(m), parts, password)
            },
            onDelete = {
                open = null
                confirmDelete = listOf(m)
            },
            onDismiss = { open = null },
        )
    }

    confirmDelete?.let { metas ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${if (metas.size == 1) "this backup" else "${metas.size} backups"}?") },
            text = { Text(metas.take(12).joinToString { it.label } + if (metas.size > 12) " and ${metas.size - 12} more" else "") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    vm.deleteBackups(metas)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BackupRow(
    vm: AppsViewModel,
    meta: BackupMeta,
    index: Int,
    count: Int,
    installedVersion: Long?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = groupShape(index, count)
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        label = "backupBg",
    )
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Surface(
        color = bg,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 2.dp)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SelectableIcon(selected) { if (installedVersion != null) AppIcon(vm.repository, meta.packageName, 44.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(meta.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${meta.versionName.ifEmpty { "?" }} • ${date.format(Date(meta.time))} • ${formatBytes(meta.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BadgeRow(Modifier.padding(top = 6.dp)) {
                    if (meta.user != 0) Badge(vm.userLabel(meta.user), BadgeTone.Warning)
                    val p = meta.parts
                    if (p.apk) Badge("APK")
                    if (p.data) Badge("Data")
                    if (p.external) Badge("External")
                    if (p.obb) Badge("OBB")
                    if (p.accounts) Badge("Logins")
                    if (meta.encryption != null) Badge("Encrypted", BadgeTone.Accent)
                    if (meta.keystoreKeys > 0) Badge("May need sign-in", BadgeTone.Warning)
                    when {
                        installedVersion == null -> Badge("Not installed", BadgeTone.Danger)
                        installedVersion > meta.versionCode -> Badge("Older than installed", BadgeTone.Neutral)
                        installedVersion < meta.versionCode -> Badge("Newer than installed", BadgeTone.Accent)
                    }
                }
            }
        }
    }
}

/** Pick what to restore (only parts the backup has), or delete the backup. */
@Composable
fun RestoreDialog(
    vm: AppsViewModel,
    meta: BackupMeta,
    installedVersion: Long?,
    /** Parts to restore, plus a typed backup password (null: use the saved one). */
    onRestore: (BackupParts, String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val has = meta.parts
    var apk by remember { mutableStateOf(has.apk) }
    var data by remember { mutableStateOf(has.data) }
    var external by remember { mutableStateOf(has.external) }
    var obb by remember { mutableStateOf(has.obb) }
    var accounts by remember { mutableStateOf(has.accounts) }
    val passwordState = rememberTextFieldState()
    val password = passwordState.text.toString()
    val hasPassword by vm.hasBackupPassword.collectAsStateWithLifecycle()
    // For an encrypted backup: does the saved password open it? (null while checking)
    val savedFits by produceState<Boolean?>(null, meta, hasPassword) { value = vm.savedPasswordFits(meta) }
    val encrypted = meta.encryption != null
    val otherPassword = encrypted && hasPassword && savedFits == false
    val askPassword = (encrypted && (!hasPassword || otherPassword)) || (accounts && !hasPassword)
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Restore, contentDescription = null) },
        title = { Text(if (meta.user == 0) meta.label else "${meta.label} (${vm.userLabel(meta.user)})") },
        text = {
            Column {
                Text(
                    "Version ${meta.versionName} • ${date.format(Date(meta.time))} • ${formatBytes(meta.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (installedVersion != null && installedVersion < meta.versionCode && !apk) {
                    Text(
                        "The installed version is older than the backup, so its data can't be restored without the APK.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (has.apk) PartCheck("App (APK)", apk) { apk = it }
                if (has.data) PartCheck("App data", data) { data = it }
                if (has.external) PartCheck("External data (Android/data)", external) { external = it }
                if (has.obb) PartCheck("Expansion files (OBB)", obb) { obb = it }
                if (has.accounts) PartCheck("Logins (Android accounts)", accounts) { accounts = it }
                if (askPassword) {
                    PasswordField(passwordState, "Backup password", Modifier.padding(top = 4.dp))
                    Text(
                        when {
                            otherPassword -> "This backup was made with another backup password. Type that one."
                            encrypted -> "This backup is encrypted. No backup password is saved on this phone, so type the one " +
                                "this backup was made with, or save it in Settings > Backup password."
                            else -> "No backup password is saved on this phone. Type the one this backup was made with, " +
                                "or save it in Settings > Backup password."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (meta.keystoreKeys > 0) {
                    Text(
                        "This app kept ${meta.keystoreKeys} key${if (meta.keystoreKeys == 1) "" else "s"} locked to the phone (Keystore). " +
                            "Those are never in a backup, so after a reinstall or clean flash it may ask you to sign in again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (installedVersion == null && has.accounts && !accounts) {
                    Text(
                        "The app isn't installed, so its Android accounts are gone. Tick Logins to bring them back.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (data || external || obb) {
                    Text(
                        "Restoring data replaces the app's current data. The app is stopped first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            val parts = BackupParts(apk = apk, data = data, external = external, obb = obb, accounts = accounts)
            val needsPassword = askPassword && password.isEmpty()
            TextButton(enabled = !parts.isEmpty && !needsPassword, onClick = { onRestore(parts, password.ifEmpty { null }) }) { Text("Restore") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun PartCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).combinedClickable(onClick = { onChange(!checked) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
