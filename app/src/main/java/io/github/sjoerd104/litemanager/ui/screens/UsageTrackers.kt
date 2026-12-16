package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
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
import io.github.sjoerd104.litemanager.ui.components.Placeholder
import io.github.sjoerd104.litemanager.ui.components.LoadingInfoRow
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.data.AppUsageInfo
import io.github.sjoerd104.litemanager.data.FoundTracker
import io.github.sjoerd104.litemanager.data.Trackers
import io.github.sjoerd104.litemanager.root.Components
import io.github.sjoerd104.litemanager.ui.components.growWhenLoaded
import io.github.sjoerd104.litemanager.ui.components.InfoRow
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.Tile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** App size, last use and data use for the selected copy ([user]) of [app]. */
@Composable
fun UsageSection(app: AppInfo, user: Int, holder: MutableState<AppUsageInfo?> = remember { mutableStateOf(null) }) {
    // Read by the page (OverviewPage), so it's there before this shows.
    val info by holder
    // Always the same rows (placeholders first, "—" when Android has no number), so the tile
    // keeps its size and values fade in where they are.
    Tile {
        val i = info
        val st = i?.storage
        fun v(get: (AppUsageInfo) -> String?): String? = if (i == null) null else get(i) ?: "—"
        LoadingInfoRow("App", v { st?.appBytes?.let(::formatBytes) }, placeholderWidth = 64.dp)
        LoadingInfoRow("Data", v { st?.dataBytes?.let(::formatBytes) }, placeholderWidth = 64.dp)
        LoadingInfoRow("Cache", v { st?.cacheBytes?.let(::formatBytes) }, placeholderWidth = 64.dp)
        LoadingInfoRow(
            "Last used",
            v { it.lastUsed?.let { t -> DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t)) } },
            placeholderWidth = 130.dp,
        )
        LoadingInfoRow("Wi-Fi, 30 days", v { it.wifi30d?.let(::formatBytes) }, placeholderWidth = 64.dp)
        LoadingInfoRow("Mobile data, 30 days", v { it.mobile30d?.let(::formatBytes) }, placeholderWidth = 64.dp)
    }
}

/**
 * Known trackers in the app's code (App Manager's list, based on Exodus Privacy), and a button
 * that blocks the components (services, receivers, activities, providers) belonging to them.
 */
@Composable
fun TrackersSection(
    app: AppInfo,
    foundHolder: MutableState<List<FoundTracker>?> = remember { mutableStateOf(null) },
    compsHolder: MutableState<Pair<Int, Int>?> = remember { mutableStateOf(null) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    // Both kept by the page (see BackgroundSection), so scrolling back doesn't redo them.
    LaunchedEffect(app.packageName, app.versionCode) {
        if (foundHolder.value != null) return@LaunchedEffect
        foundHolder.value = withContext(Dispatchers.IO) {
            val ai = runCatching { context.packageManager.getApplicationInfo(app.packageName, PackageManager.ApplicationInfoFlags.of(0)) }.getOrNull()
            val apks = listOfNotNull(ai?.sourceDir) + ai?.splitSourceDirs.orEmpty()
            runCatching { Trackers.scanApks(context, "${app.packageName}:${app.versionCode}", apks) }.getOrDefault(emptyList())
        }
    }
    // Tracker components and how many are blocked; read again after blocking.
    LaunchedEffect(app.packageName, reload) {
        if (reload == 0 && compsHolder.value != null) return@LaunchedEffect
        compsHolder.value = runCatching {
            Components.load(context, app.packageName).filter { it.tracker != null && !it.blockedByOther }
                .let { list -> list.size to list.count { it.isBlocked } }
        }.getOrNull()
    }
    val found by foundHolder
    val comps by compsHolder
    Tile(Modifier.growWhenLoaded()) {
        val all = found
        val list = all?.filter { it.confirmed }
        val standBy = all?.filterNot { it.confirmed }.orEmpty()
        when {
            list == null -> Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Scanning the app's code", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Placeholder(width = 64.dp)
            }
            list.isEmpty() -> Text("No known trackers found.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> list.take(15).forEach { TrackerRow(it) }
        }
        if (list != null && list.size > 15) {
            Text("and ${list.size - 15} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (standBy.isNotEmpty()) {
            Text(
                "Not confirmed as trackers: " + standBy.joinToString { it.name },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        val c = comps
        if (c != null && c.first > 0) {
            val allBlocked = c.second == c.first
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${c.first} tracker component${if (c.first == 1) "" else "s"}, ${c.second} blocked",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val all = Components.load(context, app.packageName).filter { it.tracker != null && !it.blockedByOther }
                            val r = Components.setBlockedMany(app.packageName, all, block = !allBlocked)
                            reload++
                            busy = false
                            snackbar.showNow(
                                if (!r.isSuccess) "Failed: ${r.message}"
                                else if (!allBlocked) "Blocked ${all.size} tracker components" else "Tracker components allowed again",
                            )
                        }
                    },
                ) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (allBlocked) "Allow all" else "Block all") }
            }
            Text(
                "Blocking stops the trackers' own services, receivers and screens. Code the app calls directly still runs; " +
                    "Block background data cuts most of what's left.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (!list.isNullOrEmpty() && c != null && c.first == 0) {
            Text(
                "These trackers have no components to block; their code runs when the app calls it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun TrackerRow(t: FoundTracker) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(
            "${t.classes} class${if (t.classes == 1) "" else "es"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
