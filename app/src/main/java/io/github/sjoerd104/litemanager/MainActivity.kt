package io.github.sjoerd104.litemanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.github.sjoerd104.litemanager.ui.AppDetailScreen
import io.github.sjoerd104.litemanager.ui.AppListScreen
import io.github.sjoerd104.litemanager.ui.AppOpsScreen
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.PermissionsScreen
import io.github.sjoerd104.litemanager.ui.RootGate
import io.github.sjoerd104.litemanager.ui.theme.LiteManagerTheme

/** Screens in the back stack. */
sealed interface Route {
    data object Apps : Route
    data class App(val pkg: String) : Route
    data class Permissions(val pkg: String) : Route
    data class AppOps(val pkg: String) : Route
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LiteManagerTheme {
                Surface(Modifier.fillMaxSize()) {
                    RootGate {
                        val vm: AppsViewModel = viewModel()
                        val backStack = remember { mutableStateListOf<Route>(Route.Apps) }
                        val goBack: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

                        NavDisplay(
                            backStack = backStack,
                            onBack = goBack,
                            entryProvider = entryProvider {
                                entry<Route.Apps> {
                                    AppListScreen(vm, onOpenApp = { backStack.add(Route.App(it)) })
                                }
                                entry<Route.App> { r ->
                                    AppDetailScreen(
                                        vm,
                                        r.pkg,
                                        onBack = goBack,
                                        onOpenPermissions = { backStack.add(Route.Permissions(r.pkg)) },
                                        onOpenAppOps = { backStack.add(Route.AppOps(r.pkg)) },
                                    )
                                }
                                entry<Route.Permissions> { r ->
                                    PermissionsScreen(r.pkg, vm.label(r.pkg), onBack = goBack)
                                }
                                entry<Route.AppOps> { r ->
                                    AppOpsScreen(r.pkg, vm.label(r.pkg), onBack = goBack)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
