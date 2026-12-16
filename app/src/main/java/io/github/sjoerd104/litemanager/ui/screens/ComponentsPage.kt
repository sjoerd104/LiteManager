package io.github.sjoerd104.litemanager.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import io.github.sjoerd104.litemanager.ui.components.workingThumb
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.root.AppComponent
import io.github.sjoerd104.litemanager.root.ComponentType
import io.github.sjoerd104.litemanager.root.Components
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeRow
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.root.ActivityLauncher
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.TileRow
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.ui.matchesQuery
import kotlinx.coroutines.launch

/**
 * Activities, services, receivers and providers. Switch on = allowed.
 * Blocking uses the Intent Firewall, so the app's files are never touched.
 */
@Composable
fun ComponentsPage(packageName: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var comps by remember { mutableStateOf<List<AppComponent>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<ComponentType?>(null) }
    var blockedOnly by remember { mutableStateOf(false) }
    var trackersOnly by remember { mutableStateOf(false) }
    /** Activity whose Open / Add to home screen menu is showing. */
    var menuFor by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(packageName, reload) { comps = Components.load(context, packageName) }

    val list = comps
    if (list == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    val shown = list.filter {
        (type == null || it.type == type) && (!blockedOnly || it.isBlocked) && (!trackersOnly || it.tracker != null) &&
            matchesQuery(query, it.className)
    }
    val blockedCount = list.count { it.isBlocked }
    // Tracker components LiteManager can change (not ones blocked by another app's rules).
    val trackerComps = list.filter { it.tracker != null && !it.blockedByOther }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(top = 8.dp)) {
        item(key = "search") { SearchField(query, { query = it }, "Search components") }
        item(key = "chips") {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val chipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer)
                FilterChip(type == null, { type = null }, { Text("All ${list.size}") }, shape = RoundedCornerShape(12.dp), colors = chipColors)
                ComponentType.entries.forEach { t ->
                    val n = list.count { it.type == t }
                    if (n > 0) {
                        FilterChip(type == t, { type = if (type == t) null else t }, { Text("${t.title} $n") }, shape = RoundedCornerShape(12.dp), colors = chipColors)
                    }
                }
                FilterChip(blockedOnly, { blockedOnly = !blockedOnly }, { Text("Blocked $blockedCount") }, shape = RoundedCornerShape(12.dp), colors = chipColors)
                if (trackerComps.isNotEmpty()) {
                    FilterChip(trackersOnly, { trackersOnly = !trackersOnly }, { Text("Trackers ${trackerComps.size}") }, shape = RoundedCornerShape(12.dp), colors = chipColors)
                }
            }
        }
        if (trackerComps.isNotEmpty()) {
            item(key = "trackers") {
                val open = trackerComps.count { !it.isBlocked }
                val names = trackerComps.mapNotNull { it.tracker }.distinct()
                GroupTile(0, 1, Modifier.padding(bottom = 8.dp)) {
                    TileRow(
                        "${trackerComps.size} tracker component${if (trackerComps.size == 1) "" else "s"}",
                        subtitle = names.take(4).joinToString() + if (names.size > 4) " and ${names.size - 4} more" else "",
                    ) {
                        TextButton(
                            enabled = busy == null,
                            onClick = {
                                busy = "trackers"
                                scope.launch {
                                    val block = open > 0
                                    val r = Components.setBlockedMany(packageName, trackerComps, block)
                                    reload++
                                    busy = null
                                    snackbar.showSnackbar(
                                        if (!r.isSuccess) "Failed: ${r.message}"
                                        else if (block) "Blocked ${trackerComps.size} tracker components" else "Tracker components allowed again",
                                    )
                                }
                            },
                        ) { if (busy == "trackers") CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (open > 0) "Block all" else "Allow all") }
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty") {
                Text("Nothing here.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(24.dp))
            }
        }
        ComponentType.entries.forEach { t ->
            val inType = shown.filter { it.type == t }
            if (inType.isEmpty()) return@forEach
            item(key = "label-${t.name}") {
                SectionLabel(
                    t.title,
                    trailing = when {
                        t == ComponentType.Activity -> "${inType.count { it.isBlocked }} blocked • tap to open"
                        t.ifwTag == null -> "blocked with pm disable"
                        // The Intent Firewall only sees broadcasts sent to the component by name.
                        t == ComponentType.Receiver -> "${inType.count { it.isBlocked }} blocked • direct broadcasts only"
                        else -> "${inType.count { it.isBlocked }} blocked"
                    },
                )
            }
            itemsIndexed(inType, key = { _, c -> "${t.name}/${c.className}" }) { i, c ->
                // Tap an activity to open it or put it on the home screen.
                val onTap: (() -> Unit)? = if (t == ComponentType.Activity) ({ menuFor = c.className }) else null
                GroupTile(i, inType.size, Modifier.animateItem(), onClick = onTap) {
                    if (t == ComponentType.Activity) {
                        DropdownMenu(expanded = menuFor == c.className, onDismissRequest = { menuFor = null }) {
                            DropdownMenuItem(
                                text = { Text("Open") },
                                onClick = {
                                    menuFor = null
                                    scope.launch {
                                        val r = ActivityLauncher.open(packageName, c.className)
                                        if (!r.isSuccess) snackbar.showSnackbar("Can't open: ${r.message}")
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Add to home screen") },
                                onClick = {
                                    menuFor = null
                                    if (!ActivityLauncher.pin(context, packageName, c.className)) {
                                        scope.launch { snackbar.showSnackbar("Your launcher doesn't support adding shortcuts") }
                                    }
                                },
                            )
                        }
                    }
                    TileRow(c.shortName, subtitle = c.className) {
                        Switch(
                            checked = !c.isBlocked,
                            enabled = busy == null && !c.blockedByOther,
                            thumbContent = workingThumb(busy == c.className),
                            onCheckedChange = { allow ->
                                busy = c.className
                                scope.launch {
                                    val r = Components.setBlocked(context, packageName, c, block = !allow)
                                    reload++
                                    busy = null
                                    if (!r.isSuccess) snackbar.showSnackbar("Failed: ${r.message}")
                                }
                            },
                        )
                    }
                    if (c.exported || c.blockedByOther || c.disabled || c.offByApp || c.blockedByUs || c.tracker != null) {
                        BadgeRow(Modifier.padding(top = 6.dp)) {
                            c.tracker?.let { Badge(it, BadgeTone.Warning) }
                            if (c.exported) Badge("Exported")
                            if (c.blockedByUs) Badge("Blocked", BadgeTone.Accent)
                            if (c.disabled) Badge("Disabled", BadgeTone.Warning)
                            if (c.offByApp) Badge("Off by app")
                            if (c.blockedByOther) Badge("Blocked by other app's rules", BadgeTone.Neutral)
                        }
                    }
                }
            }
        }
    }
}
