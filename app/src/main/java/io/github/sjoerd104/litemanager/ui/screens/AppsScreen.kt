package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.sjoerd104.litemanager.ui.BatchAction
import io.github.sjoerd104.litemanager.ui.BatchProgress
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.RoundAction
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.AppFilter
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.ui.AppIcon
import io.github.sjoerd104.litemanager.ui.AppSort
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.groupShape
import io.github.sjoerd104.litemanager.ui.components.listPadding

@Composable
fun AppsScreen(vm: AppsViewModel, onOpenApp: (String) -> Unit, onInstallApk: () -> Unit) {
    val apps by vm.visibleApps.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val runningSet = remember(running) { running.map { it.packageName }.toSet() }
    val clones by vm.clones.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val batch by vm.batch.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val selecting = selected.isNotEmpty()
    var sortMenu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<BatchAction?>(null) }

    // Back leaves selection mode first.
    BackHandler(enabled = selecting && batch == null) { vm.clearSelection() }

    fun start(action: BatchAction) {
        val systemPicked = selected.count { vm.app(it)?.isSystem == true }
        if (action.needsConfirm || (systemPicked > 0 && action in RISKY_FOR_SYSTEM)) {
            confirm = action
        } else {
            vm.runBatch(action) { scope.launch { snackbar.showSnackbar(it) } }
        }
    }

    Box(Modifier.fillMaxSize()) {
    ScreenScaffold(
        title = if (selecting) "${selected.size} selected" else "Apps",
        onBack = if (selecting && batch == null) vm::clearSelection else null,
        backIcon = Icons.Rounded.Close,
        actions = {
          if (selecting) {
            IconButton(onClick = { vm.selectAll(apps.map { it.packageName }) }, enabled = batch == null) {
                Icon(Icons.Rounded.SelectAll, contentDescription = "Select all shown")
            }
          } else {
            IconButton(onClick = onInstallApk) { Icon(Icons.Rounded.InstallMobile, contentDescription = "Install APK") }
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    AppSort.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.title) },
                            leadingIcon = { if (s == sort) Icon(Icons.Rounded.Check, contentDescription = null) },
                            onClick = { vm.setSort(s); sortMenu = false },
                        )
                    }
                }
            }
            IconButton(onClick = vm::refresh) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
          }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = listPadding()) {
            item(key = "search") { SearchField(query, vm::setQuery, "Search apps or packages") }
            item(key = "filters") {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppFilter.entries.forEach { f ->
                        FilterChip(
                            selected = f == filter,
                            onClick = { vm.setFilter(f) },
                            label = { Text(f.title) },
                            leadingIcon = if (f == filter) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.padding(0.dp)) }
                            } else null,
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        )
                    }
                }
            }
            item(key = "count") {
                AnimatedContent(
                    targetState = if (loading && apps.isEmpty()) null else apps.size,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "count",
                ) { count ->
                    if (count == null) {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    } else {
                        Text(
                            "$count apps • ${sort.title}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            itemsIndexed(apps, key = { _, a -> a.packageName }) { i, app ->
                AppRow(
                    vm = vm,
                    app = app,
                    index = i,
                    count = apps.size,
                    running = app.packageName in runningSet,
                    blocked = app.packageName in blocked,
                    cloneCount = clones[app.packageName]?.size ?: 0,
                    selected = app.packageName in selected,
                    onClick = {
                        when {
                            batch != null -> Unit
                            selecting -> vm.toggleSelected(app.packageName)
                            else -> onOpenApp(app.packageName)
                        }
                    },
                    onLongClick = { if (batch == null) vm.toggleSelected(app.packageName) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    AnimatedVisibility(
        visible = selecting,
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
        enter = slideInVertically { it * 2 } + fadeIn(),
        exit = slideOutVertically { it * 2 } + fadeOut(),
    ) {
        BatchBar(batch, onAction = ::start)
    }
    }

    confirm?.let { action ->
        val names = selected.mapNotNull(vm::app).filter { it.isInstalled }
        val system = names.count { it.isSystem }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${action.title} ${names.size} app${if (names.size == 1) "" else "s"}?") },
            text = {
                Text(
                    buildString {
                        if (action == BatchAction.Uninstall) append("User apps are removed with their data. ")
                        if (system > 0) {
                            append("$system of them ${if (system == 1) "is a system app" else "are system apps"}. ")
                            append("Doing this to the wrong system app can break features or cause a bootloop. ")
                            if (action == BatchAction.Uninstall) append("System apps are removed for the main user only and can be restored. ")
                        }
                        append("\n\n")
                        append(names.take(12).joinToString { it.label })
                        if (names.size > 12) append(" and ${names.size - 12} more")
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.runBatch(action) { scope.launch { snackbar.showSnackbar(it) } }
                }) { Text(action.title) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** Actions that need a yes when system apps are selected. */
private val RISKY_FOR_SYSTEM = setOf(BatchAction.Freeze, BatchAction.ForceStop, BatchAction.BlockBackground, BatchAction.BlockData, BatchAction.BlockWakeups)

private fun BatchAction.icon(): ImageVector = when (this) {
    BatchAction.ForceStop -> Icons.Rounded.StopCircle
    BatchAction.Freeze -> Icons.Rounded.AcUnit
    BatchAction.Unfreeze -> Icons.Rounded.WbSunny
    BatchAction.ClearCache -> Icons.Rounded.CleaningServices
    BatchAction.BlockBackground -> Icons.Rounded.Bedtime
    BatchAction.AllowBackground -> Icons.Rounded.LightMode
    BatchAction.BlockData -> Icons.Rounded.SignalCellularOff
    BatchAction.AllowData -> Icons.Rounded.SignalCellularAlt
    BatchAction.BlockWakeups -> Icons.Rounded.AlarmOff
    BatchAction.AllowWakeups -> Icons.Rounded.Alarm
    BatchAction.Uninstall -> Icons.Rounded.DeleteForever
}

private fun BatchAction.shortLabel(): String = when (this) {
    BatchAction.ForceStop -> "Stop"
    BatchAction.Freeze -> "Freeze"
    BatchAction.Unfreeze -> "Unfreeze"
    BatchAction.ClearCache -> "Cache"
    BatchAction.BlockBackground -> "Block bg"
    BatchAction.AllowBackground -> "Allow bg"
    BatchAction.BlockData -> "Block data"
    BatchAction.AllowData -> "Allow data"
    BatchAction.BlockWakeups -> "Block wake"
    BatchAction.AllowWakeups -> "Allow wake"
    BatchAction.Uninstall -> "Uninstall"
}

/** Floating pill with every batch action, or the progress while one runs. */
@Composable
private fun BatchBar(progress: BatchProgress?, onAction: (BatchAction) -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth(),
    ) {
        AnimatedContent(progress == null, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "batchBar") { idle ->
            if (idle) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(BatchAction.entries) { a ->
                        RoundAction(a.icon(), a.shortLabel(), { onAction(a) }, danger = a == BatchAction.Uninstall)
                    }
                }
            } else {
                val p = progress ?: return@AnimatedContent
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(
                        if (p.current.isEmpty()) "Finishing…" else "${p.action.doing} ${p.current} (${p.done + 1}/${p.total})",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LinearWavyProgressIndicator(
                        progress = { if (p.total == 0) 0f else p.done.toFloat() / p.total },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRow(
    vm: AppsViewModel,
    app: AppInfo,
    index: Int,
    count: Int,
    running: Boolean,
    blocked: Boolean,
    cloneCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = groupShape(index, count)
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        label = "rowBg",
    )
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
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    AppIcon(vm.repository, app.packageName, 44.dp)
                    // A check over the icon marks a selected app.
                    androidx.compose.animation.AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            app.versionName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val anyBadge = app.isSystem || app.isFrozen || !app.isInstalled || running || blocked || cloneCount > 0
                    if (anyBadge) {
                        BadgeRow(Modifier.padding(top = 6.dp)) {
                            if (!app.isInstalled) Badge("Uninstalled", BadgeTone.Danger)
                            if (app.isSystem) Badge("System")
                            if (app.isFrozen) Badge("Frozen", BadgeTone.Warning)
                            if (blocked) Badge("Blocked", BadgeTone.Accent)
                            if (running) Badge("Running", BadgeTone.Good)
                            if (cloneCount > 0) Badge(if (cloneCount == 1) "1 clone" else "$cloneCount clones")
                        }
                    }
                }
            }
    }
}
