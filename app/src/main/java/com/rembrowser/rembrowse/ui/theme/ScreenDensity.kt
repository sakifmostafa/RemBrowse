package com.rembrowser.rembrowse.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.rembrowser.rembrowse.util.unscaled

/**
 * The screen's own density, whatever size the interface has (Settings, Appearance, "Interface
 * size"): for what belongs to a page, a terminal's text or the screen rather than to the interface,
 * whose own is LocalDensity.
 */
@Composable
fun screenDensity(): Density {
    val context = LocalContext.current
    val own = context.unscaled
    if (own === context) return LocalDensity.current
    // Android's display and font size change it, and every such change is a new configuration
    val configuration = LocalConfiguration.current
    return remember(own, configuration) { Density(own) }
}

/** How many dp of the interface make one dp of the screen, which is also a page's CSS pixel at 100% zoom. */
@Composable
fun interfaceDpPerScreenDp(): Float = screenDensity().density / LocalDensity.current.density
