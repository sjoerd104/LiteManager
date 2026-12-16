package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import io.github.sjoerd104.litemanager.ui.components.RoundAction
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import io.github.sjoerd104.litemanager.data.LogLevel
import io.github.sjoerd104.litemanager.data.LogLine
import io.github.sjoerd104.litemanager.data.LogcatParser
import io.github.sjoerd104.litemanager.data.LogcatStream
import io.github.sjoerd104.litemanager.root.Users
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.ScreenScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_LINES = 5000

/**
 * Live logcat. With [packageName] it only shows that app, as [user]'s copy (Android's `logcat --uid`). Lines come
 * from a separate root process and are added in small batches, so the list stays smooth.
 * Tap a line to copy it.
 */
@Composable
fun LogsScreen(packageName: String?, user: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val clipboard = LocalClipboard.current

    val appLabel = remember(packageName) {
        packageName?.let { p ->
            runCatching {
                val pm = context.packageManager
                pm.getApplicationInfo(p, PackageManager.ApplicationInfoFlags.of(0)).loadLabel(pm).toString()
            }.getOrDefault(p)
        }
    }
    val uid = remember(packageName, user) {
        packageName?.let { p ->
            runCatching { context.packageManager.getApplicationInfo(p, PackageManager.ApplicationInfoFlags.of(0)).uid }
                .getOrNull()?.let { Users.uidFor(user, it) }
        }
    }

    var all by remember { mutableStateOf<List<LogLine>>(emptyList()) }
    var paused by remember { mutableStateOf(false) }
    var minLevel by remember { mutableStateOf(LogLevel.Verbose) }
    var query by remember { mutableStateOf("") }
    var allBuffers by remember { mutableStateOf(false) }
    var received by remember { mutableIntStateOf(0) }
    var waitedLong by remember { mutableStateOf(false) }

    val stream = remember { LogcatStream(scope) }
    DisposableEffect(uid, allBuffers) {
        all = emptyList()
        received = 0
        waitedLong = false
        stream.start(uid, if (allBuffers) "main,system,crash,events,radio" else "main,system,crash")
        onDispose { stream.stop() }
    }

    // Read new lines in batches of up to 200 ms.
    LaunchedEffect(stream) {
        var nextId = 0L
        val pending = ArrayList<LogLine>()
        while (true) {
            val first = stream.lines.receive()
            val raw = ArrayList<String>().apply { add(first) }
            delay(200)
            while (true) raw += stream.lines.tryReceive().getOrNull() ?: break
            for (line in raw) {
                LogcatParser.parse(line, nextId++, pending.lastOrNull() ?: all.lastOrNull())?.let(pending::add)
            }
            received += raw.size
            if (!paused) {
                val merged = all + pending
                all = if (merged.size > MAX_LINES) merged.subList(merged.size - MAX_LINES, merged.size).toList() else merged
                pending.clear()
            } else if (pending.size > MAX_LINES) {
                pending.subList(0, pending.size - MAX_LINES).clear()
            }
        }
    }
    LaunchedEffect(uid, allBuffers) {
        delay(4000)
        waitedLong = true
    }

    val shown by remember(minLevel, query) {
        derivedStateOf {
            val q = query.trim()
            val min = LogLevel.rank(minLevel.letter)
            all.filter { l ->
                LogLevel.rank(l.level) >= min &&
                    (q.isEmpty() || l.tag.contains(q, ignoreCase = true) || l.message.contains(q, ignoreCase = true))
            }
        }
    }

    val listState = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || last.index >= info.totalItemsCount - 2
        }
    }
    LaunchedEffect(listState.isScrollInProgress, atBottom) {
        if (listState.isScrollInProgress) follow = atBottom
    }
    LaunchedEffect(shown.size, follow) {
        if (follow && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    fun share() {
        scope.launch {
            val name = "logcat-${packageName ?: "all"}-${System.currentTimeMillis() / 1000}.txt"
            val file = LogcatStream.writeForSharing(context.cacheDir, name, shown)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    ScreenScaffold(
        title = appLabel?.let { "Logs: $it" } ?: "Logcat",
        onBack = onBack,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                SearchField(query, { query = it }, "Search tag or text")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LogLevel.entries.forEach { level ->
                        FilterChip(
                            selected = minLevel == level,
                            onClick = { minLevel = level },
                            label = { Text(if (level == LogLevel.Verbose) "All" else "${level.title}+") },
                        )
                    }
                    FilterChip(selected = allBuffers, onClick = { allBuffers = !allBuffers }, label = { Text("Events & radio") })
                }
                Text(
                    buildString {
                        append("${shown.size} of ${all.size} lines")
                        if (paused) append(" • paused")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (all.isEmpty() && waitedLong) {
                    Text(
                        if (packageName != null) "$appLabel hasn't logged anything since logging started. Open it and its lines appear here."
                        else if (received == 0) "No log lines arrive. Logging may be turned off on this phone, for example with " +
                            "Developer options > Logger buffer sizes > Off, or by a module."
                        else "Nothing logged yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(shown, key = { it.id }, contentType = { "line" }) { line ->
                        LogRow(line, onClick = {
                            scope.launch {
                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("log line", line.asText())))
                                snackbar.showNow("Line copied")
                            }
                        })
                    }
                    item { Box(Modifier.navigationBarsPadding().padding(bottom = 108.dp)) }
                }
            }
            // Controls at the bottom, within reach of a thumb.
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
            ) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp).animateContentSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    RoundAction(
                        if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        if (paused) "Resume" else "Pause",
                        { paused = !paused },
                    )
                    RoundAction(Icons.Rounded.DeleteSweep, "Clear", { all = emptyList() })
                    RoundAction(Icons.Rounded.Share, "Share", ::share, enabled = shown.isNotEmpty())
                    if (!follow && shown.isNotEmpty()) {
                        RoundAction(Icons.Rounded.KeyboardArrowDown, "Newest", { follow = true })
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRow(line: LogLine, onClick: () -> Unit) {
    val levelColor = when (line.level) {
        'E', 'F', 'A' -> MaterialTheme.colorScheme.error
        'W' -> if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFF8A5A00) else Color(0xFFFFC94D)
        'I' -> MaterialTheme.colorScheme.primary
        'D' -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 3.dp),
    ) {
        if (line.time.isNotEmpty()) {
            Text(
                "${line.time.substringAfter(' ')}  ${line.pid}  ${line.level}  ${line.tag}",
                color = levelColor,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        Text(
            line.message,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            color = if (line.level == 'E' || line.level == 'F' || line.level == 'A') MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}
