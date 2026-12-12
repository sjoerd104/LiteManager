package io.github.sjoerd104.litemanager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import io.github.sjoerd104.litemanager.root.AppOp
import io.github.sjoerd104.litemanager.root.AppOps
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppOpsScreen(packageName: String, title: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var ops by remember { mutableStateOf<List<AppOp>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(packageName, reload) {
        ops = AppOps.withCommon(AppOps.get(packageName))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("App ops • $title", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = ops
        if (list == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val shown = list.filter { matchesQuery(query, it.name, it.name.replace('_', ' '), it.mode) }
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                item(key = "search") {
                    SearchField(query, { query = it }, "Search ops or modes")
                }
                items(shown, key = { it.name }) { op ->
                    OpRow(op) { mode ->
                        scope.launch {
                            val r = AppOps.set(packageName, op.name, mode)
                            reload++
                            if (!r.isSuccess) snackbar.showSnackbar("Failed: ${r.message}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpRow(op: AppOp, onSet: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val color = when (op.mode) {
        "allow" -> MaterialTheme.colorScheme.primary
        "ignore", "deny" -> MaterialTheme.colorScheme.error
        else -> Color.Unspecified
    }
    Box {
        ListItem(
            modifier = Modifier.clickable { menu = true },
            headlineContent = { Text(op.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = if (op.detail.isNotEmpty()) {
                { Text(op.detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else {
                null
            },
            trailingContent = { Text(op.mode, color = color, style = MaterialTheme.typography.labelLarge) },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            AppOps.MODES.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode) },
                    onClick = {
                        menu = false
                        if (mode != op.mode) onSet(mode)
                    },
                )
            }
        }
    }
}
