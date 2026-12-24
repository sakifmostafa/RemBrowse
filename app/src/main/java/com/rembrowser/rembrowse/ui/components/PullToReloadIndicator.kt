package com.rembrowser.rembrowse.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rembrowser.rembrowse.engine.PullFeedback

/**
 * The state of the arrow a pull shows at the top of a page; the pull reports to it
 * ([PullFeedback]) and [PullToReloadIndicator] draws it. One per page pane.
 */
@Stable
class PullIndicatorState : PullFeedback {
    /** 0 where the pull started, 1 or more where letting go reloads. */
    var progress by mutableFloatStateOf(0f)
        private set

    var armed by mutableStateOf(false)
        private set

    /** The finger is down. False once it lifts, while the arrow leaves. */
    var active by mutableStateOf(false)
        private set

    /** The last pull loaded the page again. */
    var reloads by mutableStateOf(false)
        private set

    override fun update(progress: Float, armed: Boolean) {
        this.progress = progress
        this.armed = armed
        reloads = false
        active = true
    }

    override fun end(reloads: Boolean) {
        this.reloads = reloads
        if (!reloads) armed = false
        active = false
    }
}

/**
 * The reload arrow that comes down from the top of a page as it is pulled (see
 * [GestureIndicator]). Reload is also in the More menu and on F5. How the page is loading then
 * shows as ever, in the line at its top.
 */
@Composable
fun PullToReloadIndicator(state: PullIndicatorState, modifier: Modifier = Modifier) {
    GestureIndicator(
        edge = GestureEdge.TOP,
        icon = Icons.Outlined.Refresh,
        active = state.active,
        progress = { state.progress },
        armed = state.armed,
        done = state.reloads,
        testTag = "pull_arrow",
        modifier = modifier,
        turns = 270f
    )
}
