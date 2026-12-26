package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * A [question] and its [answers], for a window or a pane that may be too low for both: a large
 * interface size, large text, a phone held sideways, the on-screen keyboard. The question then
 * scrolls above the answers, which stay in sight. Where they would leave only a slit to read it
 * through, they scroll along at its end instead.
 *
 * [evidence] is what the right answer hangs on, a server's key for one. It comes after the question
 * and stays in sight as well, so that nobody answers without having seen it, except where that
 * would leave next to nothing of the question.
 *
 * @param question made only once the room for it is known: what asks for the focus of a field in it
 * belongs in it as well.
 * @param contentPadding the space around them. It scrolls as well, so that in a low card a finger
 * can start anywhere, and the text has all of its height.
 * @param spacing between the parts of the question.
 * @param questionMaxHeight what the question takes at most above the answers, however much room there is.
 */
@Composable
internal fun AnswersInSight(
    question: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    evidence: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    spacing: Dp = 0.dp,
    questionMaxHeight: Dp = Dp.Infinity,
    answers: @Composable () -> Unit
) {
    // All of these are always there, though only one has anything to scroll: a field with the focus
    // is kept in sight as the keyboard comes up by the one that was there before it
    val questionScroll = rememberScrollState()
    val evidenceScroll = rememberScrollState()
    val scroll = rememberScrollState()
    val inUse = listOfNotNull(questionScroll, evidenceScroll.takeIf { evidence != null }, scroll)
    val questionFocus = remember { FocusRequester() }
    val line = lineToRead()
    val direction = LocalLayoutDirection.current
    val sides = Modifier.padding(
        start = contentPadding.calculateStartPadding(direction),
        end = contentPadding.calculateEndPadding(direction)
    )
    val text: @Composable () -> Unit = {
        Column(
            Modifier
                .focusRequester(questionFocus)
                .focusGroup()
                .linesWhereCut(questionScroll)
                .verticalScroll(questionScroll)
                .then(sides)
                .padding(top = contentPadding.calculateTopPadding()),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) { question() }
    }
    StaysInSight(
        above = {
            if (evidence == null) {
                text()
            } else {
                StaysInSight(above = text, enoughAbove = line * 2, scroll = evidenceScroll) { Box(sides) { evidence() } }
            }
        },
        enoughAbove = enoughToRead(),
        scroll = scroll,
        modifier = modifier,
        mostAbove = questionMaxHeight
    ) {
        Box(
            Modifier
                .scrollsByKeys(questionFocus, *inUse.toTypedArray())
                .then(sides)
                .padding(bottom = contentPadding.calculateBottomPadding())
        ) { answers() }
    }
}

/**
 * [below] in full, and [above], which scrolls by itself, in the room that is left, or in
 * [mostAbove] of it. If the room is less than [enoughAbove], both are there in full and [scroll]
 * together. Either is a single layout. With a [modifier] that fills the height, [below] is at the
 * bottom.
 */
@Composable
internal fun StaysInSight(
    above: @Composable () -> Unit,
    enoughAbove: Dp,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    mostAbove: Dp = Dp.Infinity,
    below: @Composable () -> Unit
) {
    BoxWithConstraints(modifier) {
        val height = constraints.maxHeight
        val filled = constraints.minHeight
        Layout(
            content = {
                above()
                below()
            },
            modifier = Modifier.linesWhereCut(scroll).verticalScroll(scroll)
        ) { (abovePart, belowPart), constraints ->
            val bottom = belowPart.measure(constraints.copy(minHeight = 0))
            val room = height - bottom.height
            val most = if (room >= enoughAbove.roundToPx()) minOf(room, mostAbove.roundToPx(), NO_LIMIT) else NO_LIMIT
            val top = abovePart.measure(constraints.copy(minHeight = 0, maxHeight = most))
            val both = maxOf(top.height + bottom.height, filled)
            layout(maxOf(top.width, bottom.width), both) {
                top.placeRelative(0, 0)
                bottom.placeRelative(0, both - bottom.height)
            }
        }
    }
}

/** Higher than any question, in pixels: a scroll area takes no height without an end. */
private const val NO_LIMIT = 0xFFFF

/** What has to be in sight of a text for it to be read by scrolling: three lines, as large as they are here. */
@Composable
internal fun enoughToRead(): Dp = lineToRead() * 3

@Composable
private fun lineToRead(): Dp = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }

/**
 * For the answers below a text that [scrolls]: from them, the arrow keys, Page Up and Page Down,
 * Home and End scroll it. The focus goes to nothing in a text, so the keyboard has no other way to
 * the rest of it. If there is something to fill in or to press among it ([text] being the
 * requester of all of it), the up arrow goes there.
 *
 * [scrolls] are those in use only: one that scrolls nothing says that it can, and would take the keys.
 */
@Composable
internal fun Modifier.scrollsByKeys(text: FocusRequester, vararg scrolls: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val line = with(LocalDensity.current) { 64.dp.toPx() }
    fun scroll(down: Boolean, distance: (ScrollState) -> Float): Boolean {
        val scroll = scrolls.firstOrNull { if (down) it.canScrollForward else it.canScrollBackward } ?: return false
        val by = if (down) distance(scroll) else -distance(scroll)
        scope.launch { if (reduceMotion) scroll.scrollBy(by) else scroll.animateScrollBy(by) }
        return true
    }
    return onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown || event.isCtrlPressed) return@onKeyEvent false
        when (event.key) {
            Key.DirectionUp -> text.requestFocus(FocusDirection.Up) || scroll(down = false) { line }
            Key.DirectionDown -> scroll(down = true) { line }
            Key.PageUp -> scroll(down = false) { it.viewportSize * 0.9f }
            Key.PageDown -> scroll(down = true) { it.viewportSize * 0.9f }
            Key.MoveHome -> scroll(down = false) { it.maxValue.toFloat() }
            Key.MoveEnd -> scroll(down = true) { it.maxValue.toFloat() }
            else -> false
        }
    }
}

/**
 * Brings this in sight as [news] comes or changes: with the answers in sight wherever the text is
 * scrolled to, what came of pressing one can appear where nobody looks. null is no news. What fails
 * a second time in the same words is, so what can be tried again counts its tries.
 */
@Composable
internal fun Modifier.comesInSight(news: Any?): Modifier {
    val inView = remember { BringIntoViewRequester() }
    LaunchedEffect(news) {
        if (news == null) return@LaunchedEffect
        // It has its place from the next frame on
        withFrameNanos { }
        inView.bringIntoView()
    }
    return bringIntoViewRequester(inView)
}

/** A line along the edge of what [scroll] scrolls where there is more behind it. Often nothing else tells of that. */
@Composable
internal fun Modifier.linesWhereCut(scroll: ScrollState): Modifier {
    val color = MaterialTheme.colorScheme.outline
    return drawWithContent {
        drawContent()
        val width = 1.dp.toPx()
        fun lineAt(y: Float) = drawLine(color, Offset(0f, y), Offset(size.width, y), width)
        if (scroll.canScrollBackward) lineAt(width / 2)
        if (scroll.canScrollForward) lineAt(size.height - width / 2)
    }
}
