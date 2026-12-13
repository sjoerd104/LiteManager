package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp

/**
 * Runs while a list item opens (and maybe another one closes), for [durationMs]. Every frame it
 * scrolls so the item with [key] stays where it was tapped ([startOffset], px from the top of
 * the list), unless it no longer fits below that: then it moves up just enough to show its
 * bottom, but never so far that its header leaves the top. Rows closing above it therefore
 * can't pull it away from the finger, and an opening row near the bottom comes into view
 * while it opens. A drag by the user cancels it (user input outranks this scroll).
 */
suspend fun LazyListState.keepInView(key: Any, startOffset: Int, marginPx: Int, durationMs: Long = 700) {
    scroll {
        var start = -1L
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0) {
                start = now
                last = now
            }
            val dt = (now - last) / 1_000_000f
            last = now
            val info = layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: break
            val bottom = info.viewportEndOffset - info.afterContentPadding - marginPx
            val desired = maxOf(minOf(startOffset, bottom - item.size), marginPx.coerceAtMost(maxOf(startOffset, 0)))
            val error = item.offset - desired
            when {
                // Pulled up by a row closing above: put it back at once, so it stays under the finger.
                error < 0 -> scrollBy(error.toFloat())
                // Needs to move up to be seen: ease towards it instead of following the unfold
                // edge frame by frame, which looked like a jump on tall rows.
                error > 0 -> scrollBy(maxOf(error * (1f - exp(-dt / EASE_MS)), minOf(error.toFloat(), 1f)))
            }
            if ((now - start) / 1_000_000 >= durationMs) break
        }
    }
}

/** Time constant of the ease into view, in ms (about 95% there after three of these). */
private const val EASE_MS = 110f
