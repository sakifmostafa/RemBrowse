package com.rembrowser.rembrowse.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp

/**
 * A command's [name] and, at the end, its [keys]: in a menu's or the palette's row, and in tooltips.
 *
 * Keys are named whole, however many they are and however large the text is: cut short,
 * Ctrl+Alt+Shift+Backspace named another key, B. When the two don't fit on one line, the keys go on
 * to the next between two of them, or the name between two words, or the keys go below the name,
 * whichever makes the lowest row.
 *
 * [keys] is one thing, or nothing: a [ShortcutHint] or [KeyCaps], or a sign such as an arrow, which
 * always stays beside the name.
 */
@Composable
internal fun NameAndKeys(
    name: @Composable () -> Unit,
    keys: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    /** Anything narrower stands in the middle of as much room, as at the end of Material's menu rows. */
    minKeysWidth: Dp = 0.dp
) = Layout(
    contents = listOf(name, keys),
    modifier = modifier,
    measurePolicy = remember(gap, minKeysWidth) { NameAndKeysPolicy(gap, minKeysWidth) }
)

private class NameAndKeysPolicy(private val gap: Dp, private val minKeysWidth: Dp) : MultiContentMeasurePolicy {

    /** What is left of [maxWidth] beside one of the two that is [width] wide. */
    private fun Density.beside(width: Int, maxWidth: Int): Int =
        if (maxWidth == Constraints.Infinity) maxWidth else (maxWidth - gap.roundToPx() - width).coerceAtLeast(0)

    /** What the name has in [maxWidth] beside its [keys], or null when they go below it. */
    private fun Density.roomForName(name: IntrinsicMeasurable, keys: IntrinsicMeasurable, maxWidth: Int): Int? {
        fun roomWith(keysWidth: Int) = beside(maxOf(keysWidth, minKeysWidth.roundToPx()), maxWidth)
        val room = roomWith(keys.maxIntrinsicWidth(Constraints.Infinity))
        val lines = keys.parentData as? KeyLines
        if (lines == null || name.maxIntrinsicWidth(Constraints.Infinity) <= room) return room

        fun heightWith(keysWidth: Int) = maxOf(name.minIntrinsicHeight(roomWith(keysWidth)), keys.minIntrinsicHeight(keysWidth))
        val longestWord = name.minIntrinsicWidth(Constraints.Infinity)
        val below = heightBelow(name, keys, maxWidth)
        return lines.widths
            .filter { longestWord <= roomWith(it) && heightWith(it) <= below }
            .minByOrNull(::heightWith)
            ?.let(::roomWith)
    }

    private fun Density.heightBelow(name: IntrinsicMeasurable, keys: IntrinsicMeasurable, maxWidth: Int): Int =
        name.minIntrinsicHeight(maxWidth) + gap.roundToPx() / 2 + keys.minIntrinsicHeight(maxWidth)

    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val name = measurables[0].single()
        val keys = measurables[1].firstOrNull()
            ?: return name.measure(constraints).let { layout(it.width, it.height) { it.placeRelative(0, 0) } }
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val room = roomForName(name, keys, constraints.maxWidth)

        if (room == null) {
            val above = name.measure(loose)
            val below = keys.measure(loose)
            val width = constraints.constrainWidth(maxOf(above.width, below.width))
            val top = above.height + gap.roundToPx() / 2
            return layout(width, constraints.constrainHeight(top + below.height)) {
                above.placeRelative(0, 0)
                below.placeRelative(width - below.width, top)
            }
        }
        val start = name.measure(loose.copy(maxWidth = room))
        // All that the name leaves: on one line it is often narrower than it might be
        val end = keys.measure(loose.copy(maxWidth = beside(start.width, constraints.maxWidth)))
        val endRoom = maxOf(end.width, minKeysWidth.roundToPx())
        val width = constraints.constrainWidth(start.width + gap.roundToPx() + endRoom)
        val height = constraints.constrainHeight(maxOf(start.height, end.height))
        return layout(width, height) {
            start.placeRelative(0, (height - start.height) / 2)
            end.placeRelative(width - endRoom + (endRoom - end.width) / 2, (height - end.height) / 2)
        }
    }

    // Said here, since what follows by itself from the above takes the name for as wide as its room
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int {
        val name = measurables[0].single()
        val keys = measurables[1].firstOrNull() ?: return name.maxIntrinsicHeight(width)
        val room = roomForName(name, keys, width) ?: return heightBelow(name, keys, width)
        val nameWidth = minOf(name.maxIntrinsicWidth(Constraints.Infinity), room)
        return maxOf(name.maxIntrinsicHeight(room), keys.maxIntrinsicHeight(beside(nameWidth, width)))
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int =
        maxIntrinsicHeight(measurables, width)
}

/**
 * Tells [NameAndKeys] how wide the keys with this modifier are on one line, on two and so on, to one
 * for each. Only worked out when it asks, which it does when one line is too much.
 */
internal class KeyLines(widths: () -> List<Int>) : ParentDataModifier {
    val widths: List<Int> by lazy(LazyThreadSafetyMode.NONE, widths)
    override fun Density.modifyParentData(parentData: Any?): Any = parentData ?: this@KeyLines
}

/** [KeyLines] for [keys] written in [style], each with [padding] at both its ends and [gap] to the next. */
@Composable
internal fun rememberKeyLines(keys: List<String>, style: TextStyle, padding: Dp = 0.dp, gap: Dp = 0.dp): KeyLines {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(keys, style, padding, gap, measurer, density) {
        KeyLines {
            with(density) {
                lineWidths(
                    keys.map { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width + padding.roundToPx() * 2 },
                    gap.roundToPx()
                )
            }
        }
    }
}

/**
 * How wide lines must be for [parts], side by side in their order with [gap] between them, to take
 * one line, two and so on, to one for each.
 */
internal fun lineWidths(parts: List<Int>, gap: Int = 0): List<Int> {
    // Every run of neighbours, any of which may be the widest line
    val runs = parts.indices.flatMap { from -> parts.drop(from).runningReduce { width, part -> width + gap + part } }.sorted()
    return parts.indices.map { index -> runs.first { linesWithin(it, parts, gap) <= index + 1 } }.distinct()
}

/** How many lines [parts] take when each line has as many as fit in [width]. */
private fun linesWithin(width: Int, parts: List<Int>, gap: Int): Int {
    if (parts.any { it > width }) return Int.MAX_VALUE
    var lines = 1
    var used = 0
    for (part in parts) {
        val with = if (used == 0) part else used + gap + part
        if (with > width) lines++
        used = if (with > width) part else with
    }
    return lines
}
