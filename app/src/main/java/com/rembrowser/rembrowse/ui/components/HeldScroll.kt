package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt

/** The modifiers for a [page] that scrolls and for the element on it that keeps its place ([rememberHeldScroll]). */
internal class HeldScroll(val page: Modifier, val hold: Modifier)

/**
 * Vertical scrolling for a page that is still there when the interface's size changes (Settings).
 * Scroll positions count pixels, and a larger size makes everything above longer: the page would
 * seem to jump back. Here the element with [HeldScroll.hold] stays at its height in the window, so
 * that the size can be changed again without looking for its buttons, or as near to it as leaves
 * all of it in sight. Without it in sight, what is at the top of the page stays there.
 */
@Composable
internal fun rememberHeldScroll(): HeldScroll {
    val density = LocalDensity.current.density
    val last = remember { LastLayout(density) }
    // Asked while everything is still laid out as before
    val top = remember(density) { last.topInSight() }
    val state = rememberSaveable(density, saver = ScrollState.Saver) { ScrollState(last.scrolledAt(density, top ?: 0f)) }
    SideEffect {
        last.state = state
        last.density = density
    }
    LaunchedEffect(density) {
        if (top == null) return@LaunchedEffect
        // Lines above it may have broken elsewhere, which is known once they are laid out
        withFrameNanos { }
        state.scrollBy(last.offBy(top))
    }
    return remember(state) {
        HeldScroll(
            page = Modifier.onPlaced { last.page = it }.verticalScroll(state),
            hold = Modifier.onPlaced { last.held = it }
        )
    }
}

/** The page as last laid out. */
private class LastLayout(var density: Float) {
    var state: ScrollState? = null
    var page: LayoutCoordinates? = null
        get() = field?.takeIf { it.isAttached }
    var held: LayoutCoordinates? = null
        get() = field?.takeIf { it.isAttached }

    /** How far down the window the element held is, if its top is in sight. */
    fun topInSight(): Float? {
        val page = page ?: return null
        val from = page.positionInRoot().y
        return held?.positionInRoot()?.y?.takeIf { it in from..from + page.size.height }
    }

    /** Where to scroll to at [newDensity] for what is [top] down the window to stay there, if all grows alike. */
    fun scrolledAt(newDensity: Float, top: Float): Int {
        val scrolled = state?.value ?: return 0
        return ((scrolled + top) * newDensity / density - top).roundToInt().coerceAtLeast(0)
    }

    /** How far the element held is below [top], or below the place nearest to it that shows all of the element. */
    fun offBy(top: Float): Float {
        val page = page ?: return 0f
        val held = held ?: return 0f
        val highest = page.positionInRoot().y
        val lowest = highest + page.size.height - held.size.height
        return held.positionInRoot().y - top.coerceAtMost(lowest).coerceAtLeast(highest)
    }
}
