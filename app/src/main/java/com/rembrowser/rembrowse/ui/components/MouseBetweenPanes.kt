package com.rembrowser.rembrowse.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * For a view shown inside Compose (`AndroidView`) beside another one, as the web pages and the
 * terminals of a split are: it goes on hearing the mouse, however quickly the mouse came over.
 *
 * The gap between two panes is narrow, and a quick movement crosses it without a step in it.
 * Compose 1.13.1 then hands one and the same event to both views, the one left and the one entered,
 * and marks it as used after the first. At the second it takes that mark for a claim by somebody
 * else, and hands that view nothing more until a press over it has ended (`PointerInteropFilter`,
 * in its Final pass): no hovering, no wheel, and not that press either, so the first click on a
 * page was lost.
 *
 * So the mark is taken off before the view's turn, which comes after this modifier's in that pass.
 * Only for a mouse that moves or scrolls with nothing pressed: whose a press or a drag is remains
 * decided by the mark.
 *
 * `MouseBetweenPanesTest` fails without this for as long as Compose has the fault.
 */
fun Modifier.keepsHearingMouse(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            if (isMouseWithNothingPressed(event)) unmark(event)
        }
    }
}

private fun isMouseWithNothingPressed(event: PointerEvent): Boolean = when (event.type) {
    PointerEventType.Move, PointerEventType.Enter, PointerEventType.Exit, PointerEventType.Scroll ->
        event.changes.none { it.pressed || it.previousPressed }
    else -> false
}

@Suppress("DEPRECATION") // Compose has no other way to take the mark off
private fun unmark(event: PointerEvent) {
    event.changes.forEach { change ->
        change.consumed.positionChange = false
        change.consumed.downChange = false
    }
}
