package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import io.github.sjoerd104.litemanager.data.BatchRunner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sjoerd104.litemanager.data.BatchProgress

/**
 * Floating pill shown while items are selected: a scrollable row of round actions, or the
 * progress of the running batch.
 */
@Composable
fun SelectionActionBar(progress: BatchProgress?, onStop: () -> Unit = BatchRunner::stop, actions: LazyListScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth(),
    ) {
        AnimatedContent(progress == null, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "actionBar") { idle ->
            if (idle) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    content = actions,
                )
            } else {
                val p = progress ?: return@AnimatedContent
                Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(
                            when {
                                p.stopping -> "Stopping after ${p.current}…"
                                p.current.isEmpty() -> "Finishing…"
                                else -> "${p.doing} ${p.current} (${p.done + 1}/${p.total})"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        LinearWavyProgressIndicator(
                            progress = { if (p.total == 0) 0f else p.done.toFloat() / p.total },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        )
                    }
                    if (!p.stopping && p.current.isNotEmpty()) {
                        TextButton(onClick = onStop) { Text("Stop") }
                    }
                }
            }
        }
    }
}
