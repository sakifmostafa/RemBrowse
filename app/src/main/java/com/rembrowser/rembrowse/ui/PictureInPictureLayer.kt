package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/**
 * The browser, with [video] alone over all of it while there is one. Under it the browser keeps
 * the size it had: laid out anew in a window a few centimetres wide, every page would reflow and
 * lose its place.
 */
@Composable
fun PictureInPictureLayer(video: (@Composable (Modifier) -> Unit)?, browser: @Composable () -> Unit) {
    val size = remember { arrayOfNulls<Constraints>(1) }
    val covered = video != null
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.layout { measurable, constraints ->
                val kept = size[0]?.takeIf { covered } ?: constraints.also { size[0] = it }
                val placeable = measurable.measure(kept)
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
        ) {
            browser()
        }
        if (video != null) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) { video(Modifier.fillMaxSize()) }
        }
    }
}
