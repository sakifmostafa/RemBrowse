package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints as ComposeBoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/**
 * Compose's BoxWithConstraints, but one that also hears of a change of the density alone: another
 * interface size (Settings, Appearance), or another display size in Android's settings. Compose's
 * own goes by its room in pixels, which stays the same then, and leaves the content with the
 * sizes in dp from before: a phone's layout in a window that now has room for a laptop's, or the
 * other way round. Used everywhere instead of it.
 */
@Composable
fun BoxWithConstraints(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    propagateMinConstraints: Boolean = false,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    val density = LocalDensity.current
    ComposeBoxWithConstraints(modifier, contentAlignment, propagateMinConstraints) {
        ScopeAtDensity(this, density).content()
    }
}

/** [room] in dp of [density]. Another density makes it another scope, for which the content is composed again. */
private data class ScopeAtDensity(
    private val room: BoxWithConstraintsScope,
    private val density: Density
) : BoxWithConstraintsScope by room {
    override val minWidth: Dp get() = with(density) { constraints.minWidth.toDp() }
    override val maxWidth: Dp get() = dp(constraints.maxWidth)
    override val minHeight: Dp get() = with(density) { constraints.minHeight.toDp() }
    override val maxHeight: Dp get() = dp(constraints.maxHeight)

    private fun dp(most: Int): Dp = if (most == Constraints.Infinity) Dp.Infinity else with(density) { most.toDp() }
}
