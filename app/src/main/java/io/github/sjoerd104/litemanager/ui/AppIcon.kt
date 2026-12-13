package io.github.sjoerd104.litemanager.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.sjoerd104.litemanager.data.AppRepository

/**
 * Rounded square like most launchers. Hides the square corners of old-style (non-adaptive)
 * icons, which some apps ship with a white or coloured background; round icons fit inside it.
 */
private val IconShape = RoundedCornerShape(26)

/** Loads the icon off the main thread; shows empty space until it's ready. */
@Composable
fun AppIcon(repository: AppRepository, packageName: String, size: Dp, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    // Icons already in the cache show in the first frame (no blank flash when scrolling back),
    // others load off the main thread.
    val bitmap by produceState(repository.cachedIcon(packageName), packageName) {
        if (value == null) value = repository.icon(packageName, px)
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) {
        Image(image, contentDescription = null, modifier = modifier.size(size).clip(IconShape))
    } else {
        Box(modifier.size(size))
    }
}
