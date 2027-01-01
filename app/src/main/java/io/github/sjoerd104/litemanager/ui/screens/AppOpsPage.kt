package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.root.AppOp
import io.github.sjoerd104.litemanager.root.AppOps
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.components.Badge
import io.github.sjoerd104.litemanager.ui.components.BadgeTone
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.TileRow
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.ui.matchesQuery
import kotlinx.coroutines.launch

@Composable
fun AppOpsPage(packageName: String, user: Int = 0) {
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    // Per copy: another copy's ops must not stay on screen while this one's are read.
    var ops by remember(packageName, user) { mutableStateOf<List<AppOp>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(packageName, user, reload) { ops = AppOps.withCommon(AppOps.get(packageName, user)) }

    val list = ops
    if (list == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    val shown = list.filter { matchesQuery(query, it.name, it.name.replace('_', ' '), it.mode) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(top = 8.dp)) {
        item(key = "search") { SearchField(query, { query = it }, "Search ops or modes (e.g. ignore)") }
        item(key = "label") { SectionLabel("Tap an op to change it", trailing = "${shown.size} ops") }
        itemsIndexed(shown, key = { _, op -> op.name }) { i, op ->
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.animateItem()) {
                GroupTile(i, shown.size, onClick = { menu = true }) {
                    TileRow(op.name, subtitle = op.detail.ifEmpty { null }) {
                        Badge(
                            op.mode,
                            when (op.mode) {
                                "allow" -> BadgeTone.Good
                                "ignore", "deny" -> BadgeTone.Danger
                                "foreground" -> BadgeTone.Warning
                                else -> BadgeTone.Neutral
                            },
                        )
                    }
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    AppOps.modesFor(op.name).forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode, color = if (mode == op.mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                            onClick = {
                                menu = false
                                if (mode != op.mode) scope.launch {
                                    val r = AppOps.set(packageName, op.name, mode, user)
                                    reload++
                                    if (!r.isSuccess) snackbar.showNow("Failed: ${r.message}")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
