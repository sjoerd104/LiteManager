package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.data.Removal
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Backup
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
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.sjoerd104.litemanager.ui.BatchAction
import io.github.sjoerd104.litemanager.data.BatchProgress
import io.github.sjoerd104.litemanager.ui.components.PullRefresh
import io.github.sjoerd104.litemanager.ui.components.RoundAction
import io.github.sjoerd104.litemanager.ui.components.SelectableIcon
import io.github.sjoerd104.litemanager.ui.components.SelectionActionBar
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import io.github.sjoerd104.litemanager.ui.StickySearch
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.groupShape
import io.github.sjoerd104.litemanager.ui.components.listPadding

@Composable
fun AppsScreen(vm: AppsViewModel, onOpenApp: (String) -> Unit) {
    val apps by vm.visibleApps.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val sizes by vm.sizes.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val blockedInfo by vm.blockedInfo.collectAsStateWithLifecycle()
    val bloat by vm.bloat.collectAsStateWithLifecycle()
    val bloatLevel by vm.bloatLevel.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val runningSet = remember(running) { running.map { it.packageName }.toSet() }
    val clones by vm.clones.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val batch by vm.batch.collectAsStateWithLifecycle()
    val selecting = selected.isNotEmpty()
    // Selected apps the search leaves out: still part of a batch, so they're always pointed out.
    val hidden = remember(selected, apps) { selected - apps.map { it.packageName }.toSet() }
    var sortMenu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<BatchAction?>(null) }
    var backupPick by remember { mutableStateOf<List<AppInfo>?>(null) }

    // Back leaves selection mode first.
    BackHandler(enabled = selecting && batch == null) { vm.clearSelection() }

    fun start(action: BatchAction) {
        if (action == BatchAction.Backup) {
            backupPick = selected.mapNotNull(vm::app).filter { it.isInstalled }
            return
        }
        val systemPicked = selected.count { vm.app(it)?.isSystem == true }
        if (action.needsConfirm || hidden.isNotEmpty() || (systemPicked > 0 && action in RISKY_FOR_SYSTEM)) {
            confirm = action
        } else {
            vm.runBatch(action)
        }
    }

    Box(Modifier.fillMaxSize()) {
    ScreenScaffold(
        title = if (selecting) "${selected.size} selected" + (if (hidden.isEmpty()) "" else " (${hidden.size} hidden)") else "Apps",
        flatBar = true,
    ) { padding ->
        PullRefresh(onRefresh = { vm.reloadApps() }, Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding()) {
                // Sticky: the search box stays at the top while scrolling through the list.
                stickyHeader(key = "search") {
                    StickySearch(query, vm::setQuery, "Search apps or packages")
                }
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
                if (filter == AppFilter.Bloatware) {
                    item(key = "bloat-levels") {
                        Column {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                (listOf<Removal?>(null) + Removal.entries).forEach { level ->
                                    FilterChip(
                                        selected = level == bloatLevel,
                                        onClick = { vm.setBloatLevel(level) },
                                        label = { Text(level?.title ?: "Any") },
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                }
                            }
                            Text(
                                bloatLevel?.explanation ?: "Rated by the bloatware list App Manager uses. Check each app before removing it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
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
                            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    buildString {
                                        append("$count apps")
                                        if (filter == AppFilter.Unused && sort == AppSort.Name) append(" • longest unused first")
                                        if (sort == AppSort.Size && sizes.isEmpty()) append(" (reading sizes…)")
                                        if (filter == AppFilter.Unused && usage == null) append(" (reading usage…)")
                                        if (filter == AppFilter.Blocked && blockedInfo == null) append(" (reading…)")
                                        if (filter == AppFilter.Bloatware && bloat == null) append(" (reading…)")
                                        if (filter == AppFilter.Unused && usage != null) append(" • not opened for ${AppFilter.UNUSED_DAYS}+ days")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Box {
                                    TextButton(onClick = { sortMenu = true }) {
                                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(sort.title)
                                    }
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
                            }
                        }
                    }
                }
                itemsIndexed(apps, key = { _, a -> a.packageName }, contentType = { _, _ -> "app" }) { i, app ->
                    AppRow(
                        vm = vm,
                        app = app,
                        index = i,
                        count = apps.size,
                        running = app.packageName in runningSet,
                        blocked = app.packageName in blocked,
                        cloneCount = clones[app.packageName]?.size ?: 0,
                        selected = app.packageName in selected,
                        extra = when {
                            sort == AppSort.Size -> listOfNotNull(
                                sizes[app.packageName]?.let { formatBytes(it) },
                                // The rating stays in view when sorting the bloatware by size.
                                if (filter == AppFilter.Bloatware) bloat?.get(app.packageName)?.removal?.title else null,
                            ).joinToString(" • ").ifEmpty { null }
                            filter == AppFilter.Unused -> usage?.let { u ->
                                val days = (System.currentTimeMillis() - AppsViewModel.idleSince(app, u)) / (24L * 60 * 60 * 1000)
                                if (app.packageName in u.lastUsed) "$days days" else "$days+ days"
                            }
                            filter == AppFilter.Blocked -> blockedInfo?.get(app.packageName)?.joinToString()
                            filter == AppFilter.Bloatware -> bloat?.get(app.packageName)?.let { "${it.listTitle} • ${it.removal.title}" }
                            else -> null
                        },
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
    }

    AnimatedVisibility(
        visible = selecting,
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
        enter = slideInVertically { it * 2 } + fadeIn(),
        exit = slideOutVertically { it * 2 } + fadeOut(),
    ) {
        BatchBar(
            batch,
            onAction = ::start,
            onCancel = vm::clearSelection,
            onSelectAll = { vm.selectAll(apps.map { it.packageName }) },
        )
    }
    }

    backupPick?.let { picked ->
        BackupDialog(
            vm, picked,
            onConfirm = { parts ->
                backupPick = null
                vm.backup(picked, parts)
            },
            onDismiss = { backupPick = null },
        )
    }

    confirm?.let { action ->
        // Hidden ones first, so they're among the names shown.
        val names = selected.mapNotNull(vm::app).filter { it.isInstalled }.sortedBy { it.packageName !in hidden }
        val hiddenCount = names.count { it.packageName in hidden }
        val system = names.count { it.isSystem }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${action.title} ${names.size} app${if (names.size == 1) "" else "s"}?") },
            text = {
                Text(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    text = buildString {
                        if (action == BatchAction.Uninstall) append("User apps are removed with their data. ")
                        if (system > 0) {
                            append("$system of them ${if (system == 1) "is a system app" else "are system apps"}. ")
                            append("Doing this to the wrong system app can break features or cause a bootloop. ")
                            if (action == BatchAction.Uninstall) append("System apps are removed for the main user only and can be restored. ")
                        }
                        if (action == BatchAction.Uninstall || action == BatchAction.Freeze) {
                            val risky = names.mapNotNull { bloat?.get(it.packageName) }.filter { it.removal == Removal.Caution || it.removal == Removal.Unsafe }
                            if (risky.isNotEmpty()) append("${risky.size} ${if (risky.size == 1) "is" else "are"} rated Caution or Unsafe on the bloatware list. ")
                            val replace = names.filter { bloat?.get(it.packageName)?.removal == Removal.Replace }
                            if (replace.isNotEmpty()) append("Get a replacement first for ${replace.joinToString { it.label }}. ")
                        }
                        if (hiddenCount > 0) append("$hiddenCount of them ${if (hiddenCount == 1) "isn't" else "aren't"} in the list on screen now (named first). ")
                        append("\n\n")
                        append(names.take(12).joinToString { it.label })
                        if (names.size > 12) append(" and ${names.size - 12} more")
                        if (action == BatchAction.Uninstall || action == BatchAction.Freeze) {
                            names.forEach { a -> bloat?.get(a.packageName)?.warning?.let { append("\n\n${a.label}: $it") } }
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.runBatch(action)
                }) { Text(action.title) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** Actions that need a yes when system apps are selected. */
private val RISKY_FOR_SYSTEM = setOf(BatchAction.Freeze, BatchAction.ForceStop, BatchAction.BlockBackground, BatchAction.BlockData, BatchAction.BlockWakeups, BatchAction.BlockTrackers)

private fun BatchAction.icon(): ImageVector = when (this) {
    BatchAction.ForceStop -> Icons.Rounded.StopCircle
    BatchAction.Freeze -> Icons.Rounded.AcUnit
    BatchAction.Unfreeze -> Icons.Rounded.WbSunny
    BatchAction.ClearCache -> Icons.Rounded.CleaningServices
    BatchAction.Optimise -> Icons.Rounded.Speed
    BatchAction.BlockBackground -> Icons.Rounded.Bedtime
    BatchAction.AllowBackground -> Icons.Rounded.LightMode
    BatchAction.BlockData -> Icons.Rounded.SignalCellularOff
    BatchAction.AllowData -> Icons.Rounded.SignalCellularAlt
    BatchAction.BlockWakeups -> Icons.Rounded.AlarmOff
    BatchAction.AllowWakeups -> Icons.Rounded.Alarm
    BatchAction.BlockTrackers -> Icons.Rounded.GppGood
    BatchAction.AllowTrackers -> Icons.Rounded.GppMaybe
    BatchAction.Backup -> Icons.Rounded.Backup
    BatchAction.Uninstall -> Icons.Rounded.DeleteForever
}

private fun BatchAction.shortLabel(): String = when (this) {
    BatchAction.ForceStop -> "Stop"
    BatchAction.Freeze -> "Freeze"
    BatchAction.Unfreeze -> "Unfreeze"
    BatchAction.ClearCache -> "Cache"
    BatchAction.Optimise -> "Optimise"
    BatchAction.BlockBackground -> "Block bg"
    BatchAction.AllowBackground -> "Allow bg"
    BatchAction.BlockData -> "Block data"
    BatchAction.AllowData -> "Allow data"
    BatchAction.BlockWakeups -> "Block wake"
    BatchAction.AllowWakeups -> "Allow wake"
    BatchAction.BlockTrackers -> "Block trackers"
    BatchAction.AllowTrackers -> "Allow trackers"
    BatchAction.Backup -> "Back up"
    BatchAction.Uninstall -> "Uninstall"
}

/** The background on/off pairs, grouped under one "Background" button. */
private val BACKGROUND_ACTIONS = listOf(
    BatchAction.BlockBackground, BatchAction.AllowBackground,
    BatchAction.BlockData, BatchAction.AllowData,
    BatchAction.BlockWakeups, BatchAction.AllowWakeups,
    BatchAction.BlockTrackers, BatchAction.AllowTrackers,
)

/** Floating pill with the batch actions, or the progress while one runs. */
@Composable
private fun BatchBar(progress: BatchProgress?, onAction: (BatchAction) -> Unit, onCancel: () -> Unit, onSelectAll: () -> Unit) {
    var backgroundMenu by remember { mutableStateOf(false) }
    SelectionActionBar(progress) {
        item { RoundAction(Icons.Rounded.Close, "Cancel", onCancel) }
        item { RoundAction(Icons.Rounded.SelectAll, "All", onSelectAll) }
        items(BatchAction.entries.filter { it !in BACKGROUND_ACTIONS && it != BatchAction.Uninstall }) { a ->
            RoundAction(a.icon(), a.shortLabel(), { onAction(a) })
        }
        item {
            Box {
                RoundAction(Icons.Rounded.Bedtime, "Background", { backgroundMenu = true })
                DropdownMenu(expanded = backgroundMenu, onDismissRequest = { backgroundMenu = false }) {
                    BACKGROUND_ACTIONS.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.title) },
                            leadingIcon = { Icon(a.icon(), contentDescription = null) },
                            onClick = {
                                backgroundMenu = false
                                onAction(a)
                            },
                        )
                    }
                }
            }
        }
        item { RoundAction(BatchAction.Uninstall.icon(), BatchAction.Uninstall.shortLabel(), { onAction(BatchAction.Uninstall) }, danger = true) }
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
    /** Shown instead of the version: size, screen time or days unused, depending on sort and filter. */
    extra: String? = null,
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
                SelectableIcon(selected) { AppIcon(vm.repository, app.packageName, 44.dp) }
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
                            extra ?: app.versionName,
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
