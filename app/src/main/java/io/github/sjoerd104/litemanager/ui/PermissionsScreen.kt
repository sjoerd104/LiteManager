package io.github.sjoerd104.litemanager.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import io.github.sjoerd104.litemanager.data.PermissionState
import io.github.sjoerd104.litemanager.data.Permissions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(packageName: String, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var perms by remember { mutableStateOf<List<PermissionState>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(packageName, reload) {
        perms = Permissions.load(context, packageName)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Permissions • $title", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = perms
        if (list == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (list.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This app requests no permissions.")
            }
        } else {
            val shown = list.filter { matchesQuery(query, it.name, it.label) }
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                item(key = "search") {
                    SearchField(query, { query = it }, "Search permissions")
                }
                items(shown, key = { it.name }) { p ->
                    ListItem(
                        headlineContent = { Text(p.shortName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            val kind = if (p.isRuntime) "Runtime" else if (p.granted) "Granted at install" else "Not granted"
                            Text(
                                listOfNotNull(p.label, kind).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            if (p.isRuntime) {
                                Switch(
                                    checked = p.granted,
                                    onCheckedChange = { grant ->
                                        scope.launch {
                                            val r = Permissions.setGranted(packageName, p.name, grant)
                                            reload++
                                            if (!r.isSuccess) snackbar.showSnackbar("Failed: ${r.message}")
                                        }
                                    },
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
