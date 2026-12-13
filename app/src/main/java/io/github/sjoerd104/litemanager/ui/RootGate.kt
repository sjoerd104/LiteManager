package io.github.sjoerd104.litemanager.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.root.Migration
import io.github.sjoerd104.litemanager.root.Root

private enum class RootState { Checking, Granted, Denied }

/** Shows [content] only after root has been granted. */
@Composable
fun RootGate(content: @Composable () -> Unit) {
    var state by remember { mutableStateOf(RootState.Checking) }
    var attempt by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    LaunchedEffect(attempt) {
        state = RootState.Checking
        val granted = Root.request()
        // Settings from the old app ID were copied in. They may already be loaded in
        // memory, so start fresh once to pick them up.
        if (granted && Migration.runOnce(context) && restartApp(context)) return@LaunchedEffect
        if (granted) {
            Migration.adoptOnce(context)
            Migration.cleanupOnce(context)
        }
        state = if (granted) RootState.Granted else RootState.Denied
    }

    when (state) {
        RootState.Granted -> content()
        RootState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        RootState.Denied -> Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Root access needed", style = MaterialTheme.typography.headlineSmall)
            Text(
                "LiteManager only works with root.\n\n" +
                    "KernelSU / KernelSU-Next / APatch: there is no pop-up. Open the manager, " +
                    "go to Superuser and switch LiteManager on.\n\n" +
                    "Magisk: allow the root request when it appears.",
                textAlign = TextAlign.Center,
            )
            Button(onClick = { attempt++ }) { Text("Try again") }
        }
    }
}

private fun restartApp(context: Context): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(intent)
    Runtime.getRuntime().exit(0)
    return true
}
