package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.AppFilter
import io.github.sjoerd104.litemanager.data.Proc
import io.github.sjoerd104.litemanager.data.RunningApp
import androidx.compose.material3.TextButton
import io.github.sjoerd104.litemanager.root.PackageActions
import io.github.sjoerd104.litemanager.ui.AppIcon
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.ui.matchesQuery
import kotlinx.coroutines.launch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.shape.RoundedCornerShape

fun formatKb(kb: Long): String = when {
    kb >= 1024 * 1024 -> "%.1f GB".format(kb / 1024.0 / 1024.0)
    kb >= 1024 -> "%.0f MB".format(kb / 1024.0)
    else -> "$kb KB"
}

@Composable
fun RunningScreen(vm: AppsViewModel, onOpenApp: (String) -> Unit) {
    val running by vm.running.collectAsStateWithLifecycle()
    val loading by vm.runningLoading.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val byPkg = remember(apps) { apps.associateBy { it.packageName } }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.refreshRunning() }

    val shown = running.filter { r ->
        val app = byPkg[r.packageName]
        (showSystem || app?.isSystem != true) && matchesQuery(query, r.packageName, app?.label)
    }
    val total = shown.sumOf { it.rssKb }

    ScreenScaffold(
        title = "Running",
        actions = {
            IconButton(onClick = vm::refreshRunning) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            AnimatedVisibility(loading && running.isNotEmpty()) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }
            if (loading && running.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding()) {
                item(key = "search") { SearchField(query, { query = it }, "Search running apps") }
                item(key = "chips") {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = showSystem,
                            onClick = { showSystem = !showSystem },
                            label = { Text("Show system apps") },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
                        )
                    }
                }
                item(key = "label") { SectionLabel("${shown.size} apps", trailing = "${formatKb(total)} in use") }
                itemsIndexed(shown, key = { _, r -> r.key }) { i, r ->
                    val app = byPkg[r.packageName]
                    val label = app?.label ?: r.packageName
                    GroupTile(i, shown.size, Modifier.animateItem(), onClick = { expanded = if (expanded == r.key) null else r.key }) {
                        RunningRow(
                            vm = vm,
                            r = r,
                            label = label,
                            isSystem = app?.isSystem == true,
                            isBlocked = r.packageName in blocked,
                            userLabel = if (r.userId == 0) null else vm.userLabel(r.userId),
                            expanded = expanded == r.key,
                            onOpen = { onOpenApp(r.packageName) },
                            onKill = { proc ->
                                scope.launch {
                                    val res = PackageActions.killProcess(r.packageName, proc.pid)
                                    vm.refreshRunning()
                                    snackbar.showSnackbar(if (res.isSuccess) res.message else "Failed: ${res.message}")
                                }
                            },
                        ) {
                            scope.launch {
                                val res = PackageActions.forceStop(r.packageName)
                                vm.refreshRunning()
                                snackbar.showSnackbar(if (res.isSuccess) "$label: ${res.message}" else "Failed: ${res.message}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningRow(
    vm: AppsViewModel,
    r: RunningApp,
    label: String,
    isSystem: Boolean,
    isBlocked: Boolean,
    userLabel: String?,
    expanded: Boolean,
    onOpen: () -> Unit,
    onKill: (Proc) -> Unit,
    onStop: () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(vm.repository, r.packageName, 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${formatKb(r.rssKb)} • ${r.processes.size} process${if (r.processes.size == 1) "" else "es"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (r.processes.size > 1 && !expanded) {
                    Text(
                        r.processes.joinToString(", ") { processShortName(r.packageName, it).removePrefix(":") },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSystem || isBlocked || userLabel != null) {
                    BadgeRow(Modifier.padding(top = 4.dp)) {
                        if (userLabel != null) Badge(userLabel, BadgeTone.Warning)
                        if (isSystem) Badge("System")
                        if (isBlocked) Badge("Blocked", BadgeTone.Accent)
                    }
                }
            }
            FilledTonalIconButton(onClick = onStop) { Icon(Icons.Rounded.StopCircle, contentDescription = "Force stop") }
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 54.dp, top = 8.dp)) {
                ProcessRows(r, userLabel = null, onKill = onKill)
                TextButton(onClick = onOpen) { Text("App details") }
            }
        }
    }
}
