package io.github.sjoerd104.litemanager.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos

/**
 * Runs while a list item opens (and maybe another one closes), for [durationMs]. Every frame it
 * scrolls so the item with [key] stays where it was tapped ([startOffset], px from the top of
 * the list), unless it no longer fits below that: then it moves up just enough to show its
 * bottom, but never so far that its header leaves the top. Rows closing above it therefore
 * can't pull it away from the finger, and an opening row near the bottom comes into view
 * while it opens. A drag by the user cancels it (user input outranks this scroll).
 */
suspend fun LazyListState.keepInView(key: Any, startOffset: Int, marginPx: Int, durationMs: Long = 450) {
    scroll {
        var start = -1L
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0) start = now
            val info = layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: break
            val bottom = info.viewportEndOffset - info.afterContentPadding - marginPx
            val desired = maxOf(minOf(startOffset, bottom - item.size), marginPx.coerceAtMost(maxOf(startOffset, 0)))
            val delta = item.offset - desired
            if (delta != 0) scrollBy(delta.toFloat())
            if ((now - start) / 1_000_000 >= durationMs) break
        }
    }
}
