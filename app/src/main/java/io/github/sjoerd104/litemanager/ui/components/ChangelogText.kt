package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * Splits changelog text into items: "- " starts a bullet, indented lines continue the one
 * before (the file wraps long lines), other lines are plain paragraphs. "**" is dropped.
 */
fun changelogItems(text: String): List<Pair<Boolean, String>> {
    val out = mutableListOf<Pair<Boolean, String>>()
    for (raw in text.replace("**", "").lines()) {
        val line = raw.trimEnd()
        when {
            line.isBlank() -> continue
            line.trimStart().startsWith("- ") -> out += true to line.trimStart().removePrefix("- ").trim()
            raw.startsWith(" ") && out.isNotEmpty() -> out[out.lastIndex] = out.last().first to out.last().second + " " + line.trim()
            else -> out += false to line.trim()
        }
    }
    return out
}

/** Changelog / release notes as a tidy bullet list with hanging indents. */
@Composable
fun ChangelogText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    val items = remember(text) { changelogItems(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (bullet, s) ->
            if (bullet) {
                Row {
                    Text("•", style = style, color = MaterialTheme.colorScheme.primary)
                    androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                    Text(s, style = style)
                }
            } else {
                Text(s, style = style)
            }
        }
    }
}
