package io.github.sjoerd104.litemanager.ui.screens

import io.github.sjoerd104.litemanager.ui.components.showNow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.PermissionState
import io.github.sjoerd104.litemanager.data.Permissions
import io.github.sjoerd104.litemanager.ui.SearchField
import io.github.sjoerd104.litemanager.ui.components.GroupTile
import io.github.sjoerd104.litemanager.ui.components.LocalSnackbar
import io.github.sjoerd104.litemanager.ui.components.SectionLabel
import io.github.sjoerd104.litemanager.ui.components.TileRow
import io.github.sjoerd104.litemanager.ui.components.listPadding
import io.github.sjoerd104.litemanager.ui.matchesQuery
import kotlinx.coroutines.launch

@Composable
fun PermissionsPage(packageName: String, user: Int = 0) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    // Per copy: another copy's switches must not stay on screen while this one's are read.
    var perms by remember(packageName, user) { mutableStateOf<List<PermissionState>?>(null) }
    var unreadable by remember(packageName, user) { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(packageName, user, reload) {
        perms = Permissions.load(context, packageName, user)
        unreadable = perms == null
    }

    val list = perms
    if (list == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (unreadable) Text("Couldn't read this copy's permissions.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LoadingIndicator()
        }
        return
    }
    val shown = list.filter { matchesQuery(query, it.name, it.label) }
    val runtime = shown.filter { it.isRuntime }
    val install = shown.filterNot { it.isRuntime }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(top = 8.dp)) {
        item(key = "search") { SearchField(query, { query = it }, "Search permissions") }
        if (list.isEmpty()) {
            item(key = "empty") {
                Text(
                    "This app requests no permissions.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        if (runtime.isNotEmpty()) {
            item(key = "rt-label") { SectionLabel("Can be revoked", trailing = "${runtime.count { it.granted }}/${runtime.size} granted") }
            itemsIndexed(runtime, key = { _, p -> p.name }) { i, p ->
                GroupTile(i, runtime.size, Modifier.animateItem()) {
                    TileRow(p.shortName, subtitle = p.label) {
                        Switch(checked = p.granted, onCheckedChange = { grant ->
                            scope.launch {
                                val r = Permissions.setGranted(packageName, p.name, grant, user)
                                reload++
                                if (!r.isSuccess) snackbar.showNow("Failed: ${r.message}")
                            }
                        })
                    }
                }
            }
        }
        if (install.isNotEmpty()) {
            item(key = "in-label") { SectionLabel("Granted at install", trailing = "Android doesn't allow revoking these") }
            itemsIndexed(install, key = { _, p -> p.name }) { i, p ->
                GroupTile(i, install.size, Modifier.animateItem()) {
                    TileRow(p.shortName, subtitle = listOfNotNull(p.label, if (p.granted) null else "not granted").joinToString(" • ").ifEmpty { null })
                }
            }
        }
    }
}
