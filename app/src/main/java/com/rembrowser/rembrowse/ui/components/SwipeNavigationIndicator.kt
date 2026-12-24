package com.rembrowser.rembrowse.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rembrowser.rembrowse.engine.SwipeDirection
import com.rembrowser.rembrowse.engine.SwipeFeedback

/**
 * The state of the arrow a two-finger swipe shows over a page; the swipe reports to it
 * ([SwipeFeedback]) and [SwipeNavigationIndicator] draws it. One per page pane.
 */
@Stable
class SwipeIndicatorState : SwipeFeedback {
    var direction by mutableStateOf<SwipeDirection?>(null)
        private set

    /** 0 where the swipe started, 1 or more where letting go navigates. */
    var progress by mutableFloatStateOf(0f)
        private set

    var armed by mutableStateOf(false)
        private set

    /** The fingers are down. False once they lift, while the arrow leaves. */
    var active by mutableStateOf(false)
        private set

    /** The last swipe went back or forward. */
    var navigated by mutableStateOf(false)
        private set

    override fun update(direction: SwipeDirection, progress: Float, armed: Boolean) {
        this.direction = direction
        this.progress = progress
        this.armed = armed
        navigated = false
        active = true
    }

    override fun end(navigated: Boolean) {
        this.navigated = navigated
        if (!navigated) armed = false
        active = false
    }
}

/**
 * A round arrow that slides in from the pane's edge as the fingers move: from the left for Back,
 * from the right for Forward (see [GestureIndicator]). Back and Forward are on the toolbar and on
 * Alt+Left and Alt+Right, too.
 */
@Composable
fun SwipeNavigationIndicator(state: SwipeIndicatorState, modifier: Modifier = Modifier) {
    val direction = state.direction ?: return
    val back = direction == SwipeDirection.BACK
    GestureIndicator(
        edge = if (back) GestureEdge.LEFT else GestureEdge.RIGHT,
        icon = if (back) Icons.AutoMirrored.Outlined.ArrowBack else Icons.AutoMirrored.Outlined.ArrowForward,
        active = state.active,
        progress = { state.progress },
        armed = state.armed,
        done = state.navigated,
        testTag = "swipe_arrow",
        modifier = modifier
    )
}
