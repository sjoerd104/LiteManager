package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import io.github.sjoerd104.litemanager.wakelocks.alarmParts
import io.github.sjoerd104.litemanager.wakelocks.ALARM_UID
import io.github.sjoerd104.litemanager.wakelocks.SCREEN_OFF_AWAKE_KEY
import io.github.sjoerd104.litemanager.wakelocks.SCREEN_OFF_KEY
import io.github.sjoerd104.litemanager.wakelocks.wakeKey
import io.github.sjoerd104.litemanager.wakelocks.StuckCounts
import io.github.sjoerd104.litemanager.wakelocks.ALL_APPS_KERNEL_TAG
import io.github.sjoerd104.litemanager.wakelocks.KERNEL_UID
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Animatable
import io.github.sjoerd104.litemanager.ui.components.keepInView
import kotlinx.coroutines.Job
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.sjoerd104.litemanager.wakelocks.TagNames
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import android.content.ClipData
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.ui.AppIcon
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.components.Expand
import io.github.sjoerd104.litemanager.ui.components.PullRefresh
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.InfoRow
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.Tile
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.wakelocks.Ledger
import io.github.sjoerd104.litemanager.wakelocks.LedgerMath
import io.github.sjoerd104.litemanager.wakelocks.Snapshot
import io.github.sjoerd104.litemanager.wakelocks.WakeMap
import io.github.sjoerd104.litemanager.wakelocks.WakeStat
import io.github.sjoerd104.litemanager.wakelocks.WakelockStore
import io.github.sjoerd104.litemanager.wakelocks.keyTag
import io.github.sjoerd104.litemanager.wakelocks.keyUid
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

enum class WakeRange(val title: String) { Unplug("Android"), FullCharge("Full charge"), Reset("Since reset") }

/** Wakelocks of one uid (an app, or a system component). */
/** [stuck]: tags whose count can't be real (see [StuckCounts]); shown, but left out of [total]. */
data class WakeGroup(
    val uid: Int,
    val packageName: String?,
    val name: String,
    val total: WakeStat,
    val tags: List<Pair<String, WakeStat>>,
    val stuck: Set<String> = emptySet(),
    /** Android user this copy belongs to (0 = main, else a clone or profile). */
    val user: Int = 0,
)

fun formatMs(ms: Long): String {
    val s = ms / 1000
    return when {
        s >= 3600 -> "${s / 3600}h ${(s % 3600) / 60}m"
        s >= 60 -> "${s / 60}m ${s % 60}s"
        s >= 1 -> "${s}s"
        else -> "${ms}ms"
    }
}

private val SYSTEM_UIDS = mapOf(
    0 to "Kernel / root", 1000 to "Android system", 1001 to "Phone", 1002 to "Bluetooth", 1013 to "Media",
    1027 to "NFC", 1041 to "Audio server", 1047 to "Camera server", 1068 to "Secure element",
    1073 to "Network stack", 2000 to "Shell",
)

/** (package, display name) for a uid, clones included. [hint]: package name to use when the uid has several. */
private fun appName(context: Context, uid: Int, apps: Map<String, AppInfo>, userLabel: (Int) -> String, hint: String? = null): Pair<String?, String> {
    // An app clone (user 997 etc.) has the same app id as the main app, so look the
    // package up through the main user's uid; asking for another user's uid can fail.
    val user = uid / 100_000
    val appUid = uid % 100_000
    val pkg = hint?.takeIf { apps.containsKey(it) }
        ?: runCatching { context.packageManager.getPackagesForUid(appUid)?.firstOrNull() }.getOrNull()
    val base = pkg?.let { apps[it]?.label } ?: SYSTEM_UIDS[appUid] ?: pkg ?: "UID $uid"
    return pkg to if (user != 0) "$base (${userLabel(user)})" else base
}

/**
 * Wake-up alarms, per package, most first. Per package, not per uid:
 * many system packages share uid 1000 (Android itself, ColorOS battery, …).
 * [WakeGroup.uid] is only an id here (for expanding and list keys).
 */
private fun alarmGroups(context: Context, stats: WakeMap, apps: Map<String, AppInfo>, userLabel: (Int) -> String): List<WakeGroup> =
    stats.entries.filter { keyUid(it.key) == ALARM_UID && it.value.count > 0 }
        .mapNotNull { e -> alarmParts(e.key)?.let { (uid, pkg, tag) -> Triple(uid, pkg, tag to e.value) } }
        .groupBy { it.first to it.second }
        .map { (owner, rows) ->
            val (uid, alarmPkg) = owner
            // The alarm names its own package; don't guess another one from a shared uid.
            val pkg = alarmPkg.takeIf { apps.containsKey(it) }
            val base = when {
                alarmPkg == "android" -> "Android system"
                pkg != null -> apps.getValue(pkg).label
                else -> alarmPkg
            }
            val user = uid / 100_000
            val shown = if (user != 0) "$base (${userLabel(user)})" else base
            val tags = rows.map { it.third }.sortedByDescending { it.second.count }
            WakeGroup("$uid|$alarmPkg".hashCode(), pkg, shown, tags.fold(WakeStat(0, 0)) { a, b -> a + b.second }, tags, user = user)
        }.sortedByDescending { it.total.count }

private fun group(context: Context, stats: WakeMap, apps: Map<String, AppInfo>, userLabel: (Int) -> String): List<WakeGroup> {
    val stuckKeys = StuckCounts.find(stats)
    return stats.entries.filter { keyUid(it.key) >= 0 }.groupBy { keyUid(it.key) }.map { (uid, entries) ->
        val (pkg, name) = appName(context, uid, apps, userLabel)
        val stuck = entries.filter { it.key in stuckKeys }.map { keyTag(it.key) }.toSet()
        // Real tags first (biggest first), stuck ones at the end.
        val tags = entries.map { keyTag(it.key) to it.value }.sortedWith(compareBy<Pair<String, WakeStat>> { it.first in stuck }.thenByDescending { it.second.ms })
        val total = tags.filter { it.first !in stuck }.fold(WakeStat(0, 0)) { a, b -> a + b.second }
        WakeGroup(uid, pkg, name, total, tags, stuck, user = uid / 100_000)
    }.filter { it.total.ms > 0 || it.stuck.isNotEmpty() }.sortedByDescending { it.total.ms }
}

/** Kernel wakelocks worth showing: all but the apps' combined one (in the summary) and Android's suspend bookkeeping. */
private fun kernelRows(stats: WakeMap): List<Pair<String, WakeStat>> =
    stats.filter { (k, v) ->
        keyUid(k) == KERNEL_UID && v.ms > 0 && keyTag(k) != ALL_APPS_KERNEL_TAG && !keyTag(k).startsWith("SuspendControl.")
    }.map { keyTag(it.key) to it.value }.sortedByDescending { it.second.ms }

@Composable
fun WakelocksScreen(vm: AppsViewModel, onOpenApp: (pkg: String, user: Int) -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val byPkg = remember(apps) { apps.associateBy { it.packageName } }

    // Range and the open row stay when coming back from an app's details.
    var range by rememberSaveable { mutableStateOf(WakeRange.Unplug) }
    var ledger by remember { mutableStateOf(vm.wakelockCache?.first) }
    var snap by remember { mutableStateOf(vm.wakelockCache?.second) }
    var loading by remember { mutableStateOf(vm.wakelockCache == null) }
    val clipboard = LocalClipboard.current
    var expanded by rememberSaveable { mutableStateOf<Int?>(null) }
    // 0 = apps, 1 = kernel
    var view by rememberSaveable { mutableStateOf(0) }
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    var revealJob by remember { mutableStateOf<Job?>(null) }

    /** One row open at a time; the opened row stays under the finger and comes fully into view. */
    fun toggle(uid: Int, key: String) {
        revealJob?.cancel()
        if (expanded == uid) {
            expanded = null
            return
        }
        expanded = uid
        val offset = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset ?: return
        revealJob = scope.launch { listState.keepInView(key, offset, marginPx) }
    }

    suspend fun read() {
        loading = true
        val r = WakelockStore.tick(context)
        if (r != null) {
            ledger = r.first
            snap = r.second
            vm.wakelockCache = Triple(r.first, r.second, System.currentTimeMillis())
        } else if (snap == null) {
            snackbar.showNow("Couldn't read battery stats")
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        // A reading from the last two minutes is shown as is (refresh and pulling down read again).
        val cached = vm.wakelockCache
        if (cached != null && System.currentTimeMillis() - cached.third < 2 * 60_000) {
            loading = false
            return@LaunchedEffect
        }
        read()
    }

    fun resetNow() {
        scope.launch {
            val r = WakelockStore.reset(context)
            if (r != null) {
                ledger = r.first
                snap = r.second
                vm.wakelockCache = Triple(r.first, r.second, System.currentTimeMillis())
                range = WakeRange.Reset
                snackbar.showNow("Counting from now")
            }
        }
    }

    ScreenScaffold(title = "Wakelocks") { padding ->
        val l = ledger
        val s = snap
        if (s == null || l == null) {
            if (loading) {
                Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            } else {
                // Scrollable so pulling down can try again.
                PullRefresh(onRefresh = { read() }, Modifier.padding(padding).fillMaxSize()) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                        Text("No data", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 120.dp))
                    }
                }
            }
            return@ScreenScaffold
        }

        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        val fullAt = LedgerMath.lastFullCharge(l)
        val (stats, note) = when (range) {
            WakeRange.Unplug -> s.stats to buildString {
                append("Android's own count")
                s.startedAt?.let { append(" since ").append(date.format(Date(it))) }
                append(": ${formatMs(s.timeOnBatteryMs)} on battery. Android decides when to start it over, usually after a big charge; ")
                append("some apps and system services reset it too. Full charge and Since reset keep counting through that.")
            }
            WakeRange.FullCharge -> if (fullAt == null) {
                null to "No full charge seen yet. LiteManager checks every 15 minutes, so charge to 100% once with tracking on."
            } else {
                LedgerMath.since(l, fullAt, s) to "Since ${date.format(Date(fullAt))} (accurate to about 15 minutes)."
            }
            WakeRange.Reset -> if (l.resetAt == 0L) {
                null to "Tap Reset to start counting from now."
            } else {
                LedgerMath.since(l, l.resetAt, s) to "Since ${date.format(Date(l.resetAt))}."
            }
        }
        val groups = remember(stats, apps) { stats?.let { group(context, it, byPkg, vm::userLabel) }.orEmpty() }
        val kernel = remember(stats) { stats?.let(::kernelRows).orEmpty() }
        val alarms = remember(stats, apps) { stats?.let { alarmGroups(context, it, byPkg, vm::userLabel) }.orEmpty() }
        val maxWakes = alarms.maxOfOrNull { it.total.count }?.coerceAtLeast(1) ?: 1
        // All app wakelocks together, as the kernel saw them (overlaps counted once).
        val allApps = stats?.get(wakeKey(KERNEL_UID, ALL_APPS_KERNEL_TAG))?.ms
        val maxMs = groups.maxOfOrNull { it.total.ms }?.coerceAtLeast(1L) ?: 1L
        val screenOff = stats?.get(SCREEN_OFF_KEY)?.ms
        val screenOffAwake = stats?.get(SCREEN_OFF_AWAKE_KEY)?.ms

        PullRefresh(onRefresh = { read() }, Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = listPadding()) {
                item(key = "range") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        WakeRange.entries.forEachIndexed { i, r ->
                            SegmentedButton(
                                selected = range == r,
                                onClick = { range = r; expanded = null },
                                shape = SegmentedButtonDefaults.itemShape(i, WakeRange.entries.size),
                            ) { Text(r.title, maxLines = 1) }
                        }
                    }
                }
                item(key = "view") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        listOf("Apps", "Kernel", "Alarms").forEachIndexed { i, t ->
                            SegmentedButton(
                                selected = view == i,
                                onClick = { view = i; expanded = null },
                                shape = SegmentedButtonDefaults.itemShape(i, 3),
                            ) { Text(t, maxLines = 1) }
                        }
                    }
                }
                item(key = "summary") {
                    AnimatedContent(range to view, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "summary") { _ ->
                        Column {
                            SectionLabel("Summary")
                            Tile {
                                // Android's own alarm count runs since boot, these two since its battery stats reset.
                                if (screenOff != null && screenOff > 0 && screenOffAwake != null && !(view == 2 && range == WakeRange.Unplug)) {
                                    val sleep = ((screenOff - screenOffAwake).coerceAtLeast(0) * 100.0 / screenOff).toInt()
                                    InfoRow("Screen off", formatMs(screenOff))
                                    InfoRow("Deep sleep", "$sleep% (awake ${formatMs(screenOffAwake)})")
                                }
                                if (view == 0) {
                                    InfoRow("Kept awake by apps", formatMs(allApps ?: groups.sumOf { it.total.ms }))
                                    InfoRow("Wakelocks", groups.sumOf { it.total.count }.toString())
                                    InfoRow("Apps", groups.count { it.total.ms > 0 }.toString())
                                } else if (view == 1) {
                                    InfoRow("Kernel wakelocks", kernel.size.toString())
                                    InfoRow("Times held", kernel.sumOf { it.second.count }.toString())
                                } else {
                                    InfoRow("Wake-up alarms", "${alarms.sumOf { it.total.count }}×")
                                    InfoRow("Apps", alarms.size.toString())
                                }
                                Text(
                                    if (view == 2) {
                                        "Alarms that may wake the phone, counted every time they go off, also when it was already " +
                                            "awake. Android counts these since the phone started" +
                                            (if (range == WakeRange.Unplug) "." else "; this shows the change.")
                                    } else {
                                        "Only while the screen was off. Wakelocks while you use the phone aren't counted. " +
                                            "Kernel wakelocks overlap each other, so they don't add up."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                                // The Android note is about its battery stats, which alarms aren't part of.
                                if (view != 2 || range != WakeRange.Unplug) {
                                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                }
                                if (range == WakeRange.Reset) {
                                    FilledTonalButton(onClick = ::resetNow, modifier = Modifier.padding(top = 10.dp)) {
                                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Reset")
                                    }
                                }
                            }
                        }
                    }
                }
                if (stats != null && view == 2) {
                    item(key = "alarm-label") { SectionLabel("By app", trailing = "times gone off") }
                    if (alarms.isEmpty()) {
                        item(key = "alarm-empty") {
                            Text(
                                if (range == WakeRange.Unplug && ALARM_UID !in s.covers) "Couldn't read the alarms. Pull down to try again."
                                else "Nothing yet. Wake-up alarms are counted from the first reading after updating LiteManager.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            )
                        }
                    }
                    itemsIndexed(alarms, key = { _, g -> "alarm-${range.name}-${g.uid}" }) { i, g ->
                        WakeGroupTile(
                            vm = vm,
                            g = g,
                            index = i,
                            count = alarms.size,
                            fraction = g.total.count.toFloat() / maxWakes,
                            expanded = expanded == g.uid,
                            onToggle = { toggle(g.uid, "alarm-${range.name}-${g.uid}") },
                            onOpenApp = onOpenApp,
                            onCopyTag = { tag ->
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("alarm tag", tag)))
                                    snackbar.showNow("Tag copied")
                                }
                            },
                            alarms = true,
                            modifier = Modifier.animateItem(placementSpec = null),
                        )
                    }
                } else if (stats != null && view == 1) {
                    item(key = "kernel-label") { SectionLabel("Kernel", trailing = "drivers and hardware") }
                    if (kernel.isEmpty()) {
                        item(key = "kernel-empty") {
                            Text(
                                "Nothing yet. Kernel wakelocks are counted from the first reading after updating " +
                                    "LiteManager, and only while the screen is off.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            )
                        }
                    } else {
                        item(key = "kernel-${range.name}") {
                            KernelTile(kernel, onCopy = { tag ->
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("wakelock tag", tag)))
                                    snackbar.showNow("Name copied")
                                }
                            })
                        }
                    }
                } else if (stats != null) {
                    item(key = "list-label") { SectionLabel("By app", trailing = "tap for details") }
                    itemsIndexed(groups, key = { _, g -> "${range.name}-${g.uid}" }) { i, g ->
                        WakeGroupTile(
                            vm = vm,
                            g = g,
                            index = i,
                            count = groups.size,
                            fraction = g.total.ms.toFloat() / maxMs,
                            expanded = expanded == g.uid,
                            onToggle = { toggle(g.uid, "${range.name}-${g.uid}") },
                            onOpenApp = onOpenApp,
                            onCopyTag = { tag ->
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("wakelock tag", tag)))
                                    snackbar.showNow("Tag copied")
                                }
                            },
                            // No placement animation: rows below an opening or closing row move
                            // with it frame by frame instead of trailing behind on a spring.
                            modifier = Modifier.animateItem(placementSpec = null),
                        )
                    }
                } else if (range == WakeRange.FullCharge) {
                    item(key = "settings") {
                        GroupTile(0, 1, onClick = onOpenSettings, modifier = Modifier.padding(top = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Settings, contentDescription = null)
                                Spacer(Modifier.width(12.dp))
                                Text("Tracking settings")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WakeGroupTile(
    vm: AppsViewModel,
    g: WakeGroup,
    index: Int,
    count: Int,
    fraction: Float,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenApp: (pkg: String, user: Int) -> Unit,
    onCopyTag: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Wake-up alarms: count first, sorted by count. */
    alarms: Boolean = false,
) {
    val arrow by animateFloatAsState(if (expanded) 180f else 0f, tween(200), label = "arrow")
    val bar by animateFloatAsState(fraction, label = "bar")
    GroupTile(index, count, modifier) {
        // Only the header reacts to the tap (its press highlight reaches the tile's edges), so
        // the highlight doesn't spread over the list that opens under it.
        Row(
            Modifier.bleed(horizontal = 18.dp, top = 14.dp, bottom = 8.dp).clickable(onClick = onToggle)
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (g.packageName != null) {
                // Tap the icon to open the app's details (tapping the row expands it).
                AppIcon(
                    vm.repository, g.packageName, 36.dp,
                    Modifier.clip(RoundedCornerShape(26)).clickable(onClickLabel = "Open app details") { onOpenApp(g.packageName, g.user) },
                )
            } else {
                Box(Modifier.size(36.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        alarms -> "${g.total.count}× • ${g.tags.size} alarm${if (g.tags.size == 1) "" else "s"}"
                        g.total.ms == 0L && g.stuck.isNotEmpty() -> "Stuck count only • ${g.tags.size} tag${if (g.tags.size == 1) "" else "s"}"
                        else -> "${formatMs(g.total.ms)} • ${g.total.count}× • ${g.tags.size} tag${if (g.tags.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { bar }, modifier = Modifier.fillMaxWidth().height(4.dp), drawStopIndicator = {})
            }
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.rotate(arrow))
        }
        AnimatedVisibility(expanded, enter = Expand.enter, exit = Expand.exit) {
            // Opens to the biggest few tags (a short, quick unfold even for apps with dozens),
            // with the rest one tap away. Rows roll in one after another.
            var showAll by remember { mutableStateOf(false) }
            Column(Modifier.padding(top = 12.dp)) {
                // The tags sit in an inset block; each bar is relative to the app's biggest tag.
                val top = g.tags.filter { it.first !in g.stuck }.maxOfOrNull { if (alarms) it.second.count.toLong() else it.second.ms }?.coerceAtLeast(1L) ?: 1L
                fun share(st: WakeStat) = (if (alarms) st.count.toFloat() else st.ms.toFloat()) / top
                val first = g.tags.take(TAG_PREVIEW)
                val rest = g.tags.drop(TAG_PREVIEW)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(vertical = 4.dp),
                ) {
                    first.forEachIndexed { n, (tag, stat) ->
                        TagRow(tag, stat, share(stat), onCopy = { onCopyTag(tag) }, Modifier.rollIn(n), stuck = tag in g.stuck, alarm = alarms)
                    }
                    if (rest.isNotEmpty()) {
                        AnimatedVisibility(showAll, enter = Expand.enter, exit = Expand.exit) {
                            Column {
                                rest.forEach { (tag, stat) -> TagRow(tag, stat, share(stat), onCopy = { onCopyTag(tag) }, stuck = tag in g.stuck, alarm = alarms) }
                            }
                        }
                        TextButton(
                            onClick = { showAll = !showAll },
                            modifier = Modifier.padding(horizontal = 4.dp).rollIn(first.size),
                        ) {
                            Text(if (showAll) "Show fewer" else "Show all ${g.tags.size} tags")
                        }
                    }
                }
                if (g.packageName != null) {
                    FilledTonalButton(
                        onClick = { onOpenApp(g.packageName, g.user) },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).rollIn(first.size + 1),
                    ) { Text("Open details & block") }
                }
            }
        }
    }
}

/** One tag: short name, what it is, its share as a thin bar, and time and count on the right. Tap copies the full tag. */
@Composable
private fun TagRow(
    tag: String,
    stat: WakeStat,
    fraction: Float,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    stuck: Boolean = false,
    kernel: Boolean = false,
    alarm: Boolean = false,
) {
    val described = remember(tag, kernel, alarm) {
        when {
            kernel -> TagNames.describeKernel(tag)
            alarm -> TagNames.describeAlarm(tag)
            else -> TagNames.describe(tag)
        }
    }
    // A stuck count is shown for what it is, without a bar, and doesn't count anywhere.
    val name = if (stuck) described.copy(detail = "Stuck count, not real: left out of the totals") else described
    Row(
        modifier.fillMaxWidth().clickable(onClickLabel = "Copy tag", onClick = onCopy).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            name.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!stuck) {
                Box(
                    Modifier.padding(top = 6.dp).fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(3.dp)
                        .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (alarm) "${stat.count}×" else formatMs(stat.ms),
                style = MaterialTheme.typography.labelLarge,
                color = if (stuck) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                textDecoration = if (stuck) TextDecoration.LineThrough else null,
            )
            if (!alarm && stat.count > 0) {
                Text("${stat.count}×", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Kernel wakelocks shown before "Show all". */
private const val KERNEL_PREVIEW = 20

/** Tags shown when a row opens; the rest sit behind "Show all". */
private const val TAG_PREVIEW = 8

/**
 * Fades the [index]th row in and lets it drop the last few dp into place, a little after the
 * one above it, so an opening list rolls out from the top instead of appearing at once.
 */
@Composable
private fun Modifier.rollIn(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 150, delayMillis = 10 + index * 14, easing = LinearOutSlowInEasing))
    }
    val shift = with(LocalDensity.current) { 8.dp.toPx() }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * -shift
    }
}

/**
 * Lets this element reach past its parent's padding ([horizontal] on both sides, [top], [bottom])
 * without changing the layout, e.g. so a press highlight fills a tile to its edges. Pad the
 * content back in after this.
 */
private fun Modifier.bleed(horizontal: Dp, top: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val h = horizontal.roundToPx()
    val t = top.roundToPx()
    val b = bottom.roundToPx()
    val wide = constraints.copy(
        minWidth = constraints.minWidth + 2 * h,
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * h else constraints.maxWidth,
    )
    val placeable = measurable.measure(wide)
    layout(placeable.width - 2 * h, (placeable.height - t - b).coerceAtLeast(0)) {
        placeable.place(-h, -t)
    }
}

/** The kernel's own wakelocks (Wi-Fi, Bluetooth, modem, sensors…) while the screen was off. */
@Composable
private fun KernelTile(rows: List<Pair<String, WakeStat>>, onCopy: (String) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val top = rows.firstOrNull()?.second?.ms?.coerceAtLeast(1L) ?: 1L
    val first = rows.take(KERNEL_PREVIEW)
    val rest = rows.drop(KERNEL_PREVIEW)
    GroupTile(0, 1) {
        Column(Modifier.fillMaxWidth()) {
            first.forEach { (tag, stat) -> TagRow(tag, stat, stat.ms.toFloat() / top, onCopy = { onCopy(tag) }, kernel = true) }
            if (rest.isNotEmpty()) {
                AnimatedVisibility(showAll, enter = Expand.enter, exit = Expand.exit) {
                    Column { rest.forEach { (tag, stat) -> TagRow(tag, stat, stat.ms.toFloat() / top, onCopy = { onCopy(tag) }, kernel = true) } }
                }
                TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(if (showAll) "Show fewer" else "Show all ${rows.size}")
                }
            }
        }
    }
}
