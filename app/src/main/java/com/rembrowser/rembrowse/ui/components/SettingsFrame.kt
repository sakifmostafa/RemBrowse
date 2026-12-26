package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints

/**
 * The list of [sections] with the [page] of the open one, beside it or below it. Each is one
 * element.
 *
 * One layout for both forms, so that the page stays the same one when the window, or the
 * interface's size, changes from one form to the other. In a Row for the one and a Column for the
 * other it would be made again, without the place it is scrolled to and what is typed in its
 * fields. Movable content would keep these, but after such a move Compose (1.13.1) goes on giving
 * out the old places of what is on the page until it is scrolled, and a menu would open away from
 * its button.
 */
@Composable
internal fun SettingsFrame(beside: Boolean, page: @Composable () -> Unit, sections: @Composable () -> Unit) {
    Layout(
        content = {
            sections()
            page()
        },
        modifier = Modifier.fillMaxSize()
    ) { (list, body), room ->
        val width = room.maxWidth
        val height = room.maxHeight
        val first = list.measure(Constraints(maxWidth = width, maxHeight = height))
        val second = body.measure(
            if (beside) {
                Constraints.fixed(width - first.width, height)
            } else {
                Constraints.fixed(width, height - first.height).copy(minWidth = 0)
            }
        )
        layout(width, height) {
            first.placeRelative(0, 0)
            second.placeRelative(if (beside) first.width else 0, if (beside) 0 else first.height)
        }
    }
}
