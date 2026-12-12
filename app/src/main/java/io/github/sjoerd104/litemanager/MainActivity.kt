package io.github.sjoerd104.litemanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.sjoerd104.litemanager.ui.AppDetailScreen
import io.github.sjoerd104.litemanager.ui.AppListScreen
import io.github.sjoerd104.litemanager.ui.AppOpsScreen
import io.github.sjoerd104.litemanager.ui.PermissionsScreen
import io.github.sjoerd104.litemanager.ui.AppsViewModel
import io.github.sjoerd104.litemanager.ui.RootGate
import io.github.sjoerd104.litemanager.ui.theme.LiteManagerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LiteManagerTheme {
                Surface(Modifier.fillMaxSize()) {
                    RootGate {
                        val vm: AppsViewModel = viewModel()
                        val nav = rememberNavController()
                        NavHost(nav, startDestination = "apps") {
                            composable("apps") {
                                AppListScreen(vm, onOpenApp = { pkg -> nav.navigate("app/$pkg") })
                            }
                            composable("app/{pkg}") { entry ->
                                val pkg = entry.arguments?.getString("pkg").orEmpty()
                                AppDetailScreen(
                                    vm,
                                    pkg,
                                    onBack = { nav.popBackStack() },
                                    onOpenPermissions = { nav.navigate("app/$pkg/permissions") },
                                    onOpenAppOps = { nav.navigate("app/$pkg/appops") },
                                )
                            }
                            composable("app/{pkg}/permissions") { entry ->
                                val pkg = entry.arguments?.getString("pkg").orEmpty()
                                PermissionsScreen(pkg, vm.label(pkg), onBack = { nav.popBackStack() })
                            }
                            composable("app/{pkg}/appops") { entry ->
                                val pkg = entry.arguments?.getString("pkg").orEmpty()
                                AppOpsScreen(pkg, vm.label(pkg), onBack = { nav.popBackStack() })
                            }
                        }
                    }
                }
            }
        }
    }
}
