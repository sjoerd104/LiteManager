package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.animation.AnimatedContent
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
    var sortMenu by remember { mutableStateOf(false) }

    ScreenScaffold(
        title = "Apps",
        actions = {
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
                    onClick = { onOpenApp(app.packageName) },
                    modifier = Modifier.animateItem(),
                )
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = groupShape(index, count)
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = shape,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 2.dp),
    ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(vm.repository, app.packageName, 44.dp)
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
