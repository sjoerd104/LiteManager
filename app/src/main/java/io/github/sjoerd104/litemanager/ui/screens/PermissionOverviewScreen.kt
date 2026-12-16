package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.workingThumb
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.GroupUse
import io.github.sjoerd104.litemanager.data.PermGroup
import io.github.sjoerd104.litemanager.data.PermissionOverview
import io.github.sjoerd104.litemanager.ui.AppIcon
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.TileRow
import io.github.sjoerd104.litemanager.ui.components.listPadding
import kotlinx.coroutines.launch

private fun iconFor(id: String): ImageVector = when (id) {
    "location" -> Icons.Rounded.LocationOn
    "camera" -> Icons.Rounded.PhotoCamera
    "microphone" -> Icons.Rounded.Mic
    "contacts" -> Icons.Rounded.Contacts
    "phone" -> Icons.Rounded.Call
    "calllog" -> Icons.Rounded.History
    "sms" -> Icons.Rounded.Sms
    "calendar" -> Icons.Rounded.CalendarMonth
    "photos" -> Icons.Rounded.PhotoLibrary
    "audio" -> Icons.Rounded.MusicNote
    "storage" -> Icons.Rounded.Folder
    "nearby" -> Icons.Rounded.Bluetooth
    "activity" -> Icons.AutoMirrored.Rounded.DirectionsRun
    "sensors" -> Icons.Rounded.MonitorHeart
    else -> Icons.Rounded.Notifications
}

@Composable
private fun SystemChip(showSystem: Boolean, onToggle: () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        FilterChip(
            selected = showSystem,
            onClick = onToggle,
            label = { Text("Show system apps") },
            shape = RoundedCornerShape(12.dp),
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
}

/**
 * Permission overview: each permission group with how many apps may use it, and per group
 * every app that asks for it with a switch. [groupId] null shows the groups.
 */
@Composable
fun PermissionOverviewScreen(vm: AppsViewModel, groupId: String?, onBack: () -> Unit, onOpenGroup: (String) -> Unit, onOpenApp: (String) -> Unit) {
    val uses by vm.permissionUses.collectAsStateWithLifecycle()
    var showSystem by rememberSaveable { mutableStateOf(vm.permissionShowSystem) }
    LaunchedEffect(showSystem) { vm.permissionShowSystem = showSystem }
    LaunchedEffect(Unit) { if (groupId == null || vm.permissionUses.value == null) vm.loadPermissionUses() }
    val group = groupId?.let { PermGroup.byId(it) }

    fun visible(u: GroupUse) = vm.app(u.pkg)?.let { it.isInstalled && (showSystem || !it.isSystem) } == true

    ScreenScaffold(title = group?.title ?: "Permissions", onBack = onBack) { padding ->
        val all = uses
        if (all == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            return@ScreenScaffold
        }
        if (group == null) {
            val groups = PermGroup.ALL.map { g -> g to all[g.id].orEmpty().filter(::visible) }.filter { it.second.isNotEmpty() }
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = listPadding()) {
                item(key = "chips") { SystemChip(showSystem) { showSystem = !showSystem } }
                item(key = "label") { SectionLabel("Apps allowed to use", trailing = "tap to see which") }
                itemsIndexed(groups, key = { _, p -> p.first.id }) { i, (g, list) ->
                    val allowed = list.count { it.allowed }
                    GroupTile(i, groups.size, onClick = { onOpenGroup(g.id) }) {
                        TileRow(g.title, subtitle = "$allowed of ${list.size} apps that ask", icon = iconFor(g.id))
                    }
                }
            }
        } else {
            PermissionGroupList(vm, group, all[group.id].orEmpty().filter(::visible), padding, showSystem, { showSystem = !showSystem }, onOpenApp)
        }
    }
}

@Composable
private fun PermissionGroupList(
    vm: AppsViewModel,
    g: PermGroup,
    uses: List<GroupUse>,
    padding: androidx.compose.foundation.layout.PaddingValues,
    showSystem: Boolean,
    onToggleSystem: () -> Unit,
    onOpenApp: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var busy by remember { mutableStateOf<String?>(null) }
    // Allowed first, each part by name; kept stable while switching so rows don't jump.
    val order = remember(g.id, showSystem, uses.size) {
        uses.sortedWith(compareByDescending<GroupUse> { it.allowed }.thenBy { vm.label(it.pkg).lowercase() }).map { it.pkg }
    }
    val byPkg = uses.associateBy { it.pkg }
    val rows = order.mapNotNull { byPkg[it] }
    LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = listPadding()) {
        item(key = "chips") { SystemChip(showSystem, onToggleSystem) }
        item(key = "label") {
            SectionLabel("${rows.count { it.allowed }} of ${rows.size} allowed", trailing = "turning off closes the app")
        }
        itemsIndexed(rows, key = { _, u -> u.pkg }) { i, u ->
            GroupTile(i, rows.size) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(
                        vm.repository, u.pkg, 36.dp,
                        Modifier.clickable(onClickLabel = "Open app details") { onOpenApp(u.pkg) },
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(vm.label(u.pkg), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            PermissionOverview.describe(g, u),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = u.allowed,
                        enabled = busy == null,
                        thumbContent = workingThumb(busy == u.pkg),
                        onCheckedChange = { allow ->
                            busy = u.pkg
                            scope.launch {
                                val r = vm.setPermissionGroup(g, u, allow)
                                busy = null
                                if (!r.isSuccess) snackbar.showSnackbar("Couldn't change it: ${r.message}")
                            }
                        },
                    )
                }
            }
        }
        if (rows.isEmpty()) {
            item(key = "empty") {
                Text(
                    "No ${if (showSystem) "" else "user "}apps ask for this.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
    }
}
