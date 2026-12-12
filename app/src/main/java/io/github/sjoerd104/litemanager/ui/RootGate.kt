package io.github.sjoerd104.litemanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.root.Root

private enum class RootState { Checking, Granted, Denied }

/** Shows [content] only after root has been granted. */
@Composable
fun RootGate(content: @Composable () -> Unit) {
    var state by remember { mutableStateOf(RootState.Checking) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        state = RootState.Checking
        state = if (Root.request()) RootState.Granted else RootState.Denied
    }

    when (state) {
        RootState.Granted -> content()
        RootState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        RootState.Denied -> Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Root access needed", style = MaterialTheme.typography.headlineSmall)
            Text(
                "LiteManager only works with root. Grant root in your root manager " +
                    "(KernelSU, Magisk or APatch), then try again.",
                textAlign = TextAlign.Center,
            )
            Button(onClick = { attempt++ }) { Text("Try again") }
        }
    }
}
