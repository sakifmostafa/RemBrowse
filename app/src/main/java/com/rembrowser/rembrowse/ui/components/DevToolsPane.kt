package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.zIndex
import com.rembrowser.rembrowse.engine.DevToolsState
import com.rembrowser.rembrowse.engine.PointerDevices
import com.rembrowser.rembrowse.model.DevToolsPlace
import com.rembrowser.rembrowse.model.DevToolsShares
import com.rembrowser.rembrowse.model.PaneTyping
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.util.unscaled
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** The developer tools as the panes show them, each with the page of its tab. */
@Immutable
class PaneDevTools(
    /** The tabs whose tools are open. */
    val open: Map<String, DevToolsState>,
    val shares: DevToolsShares,
    val actions: PaneDevToolsActions,
    /** The tools of a tab themselves. They take the keyboard as [LocalPaneKeyboard] has it. */
    val viewport: @Composable (tabId: String, modifier: Modifier) -> Unit
)

@Stable
interface PaneDevToolsActions {
    /** Whether [tabId]'s are open now: a pane may hear of it a frame later. */
    fun isOpen(tabId: String): Boolean
    fun stopPicking(tabId: String)
    fun tryAgain(tabId: String)
    fun close(tabId: String)

    /** The divider is dragged: [share] is the tools' part, beside the page or below it. */
    fun resize(isBeside: Boolean, share: Float)
    fun keepSize()
    fun resetSize(isBeside: Boolean)
}

/** The row of the More menu that opens and closes the developer tools of the page in front. */
@Immutable
class DevToolsMenuEntry(
    val isOpen: Boolean,
    /** Asked as the menu opens. */
    val canInspect: () -> Boolean,
    val onToggle: () -> Unit
)

/** The most the tools have of a small window while something is chosen in the page above them. */
private const val SHARE_WHILE_PICKING = 0.3f

/** What the tools get of their pane now. */
internal fun DevToolsShares.whilePicking(isPicking: Boolean, compact: Boolean): DevToolsShares =
    if (isPicking && compact) with(isBeside = false, share = minOf(below, SHARE_WHILE_PICKING)) else this

/**
 * Over the page while the next click or tap in it is for its tools. At the bottom, as a page can be
 * scrolled up from under it, and not down.
 */
@Composable
internal fun DevToolsPickingBar(isColour: Boolean, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val byMouse = remember(context) { PointerDevices.hasMouseOrTouchpad(context) }
    // On the inverse surface of a notice, with the ring that goes with it
    CompositionLocalProvider(
        LocalFocusRingColor provides colors.inversePrimary,
        LocalRippleConfiguration provides noticeFocusRing(colors)
    ) {
        Surface(
            modifier = modifier.padding(8.dp).widthIn(max = NoticeMaxWidth).testTag("dev_tools_picking"),
            shape = MaterialTheme.shapes.medium,
            color = colors.inverseSurface,
            contentColor = colors.inverseOnSurface,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .heightIn(min = 48.dp)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = (if (byMouse) "Click" else "Tap") + if (isColour) " a colour in the page" else " an element to inspect it",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false).padding(vertical = 4.dp)
                )
                TextButton(
                    onClick = onCancel,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.inversePrimary),
                    modifier = Modifier.testTag("dev_tools_picking_cancel")
                ) { Text("Cancel") }
            }
        }
    }
}

/** What is in the developer tools' place, each of which takes the keyboard its own way. */
internal enum class DevToolsContent {
    TOOLS, FAILED, OUT_OF_REACH;

    companion object {
        fun of(state: DevToolsState): DevToolsContent = when {
            state.hasFailed -> FAILED
            state.isPageOutOfReach -> OUT_OF_REACH
            else -> TOOLS
        }
    }
}

/** Where everything is in a pane of this [DevToolsPlace], in dp of the interface. */
internal class DevToolsBounds(val place: DevToolsPlace, pane: DpSize, density: Density) {
    private val gap = RemDimens.PaneGap
    private val pageExtent = with(density) { place.page.toDp() }
    private val toolsExtent = with(density) { place.tools.toDp() }

    /** What the on-screen keyboard has taken of the height the page's view would have, in pixels. */
    val takenFromPage: Int = if (place.isBeside) {
        place.takenFromPage
    } else {
        (place.page + place.takenFromPage - with(density) { max(pageExtent, LeastExtent).roundToPx() }).coerceAtLeast(0)
    }

    val page: Modifier = if (place.isBeside) Modifier.size(pageExtent, pane.height) else Modifier.cutTo(pane.width, pageExtent)

    val tools: Modifier = if (place.isBeside) {
        Modifier.offset(x = pageExtent + gap).size(toolsExtent, pane.height)
    } else {
        Modifier.offset(y = pageExtent + gap).cutTo(pane.width, toolsExtent)
    }

    val gapBetween: Modifier = if (place.isBeside) {
        Modifier.offset(x = pageExtent).size(gap, pane.height)
    } else {
        Modifier.offset(y = pageExtent).size(pane.width, gap)
    }

    val divider: Modifier = if (place.isBeside) {
        Modifier.offset(x = pageExtent - DividerGrabMargin).size(gap + DividerGrabMargin * 2, pane.height)
    } else {
        Modifier.offset(y = pageExtent - DividerGrabMargin).size(pane.width, gap + DividerGrabMargin * 2)
    }

    /** The middle of the divider, from the pane's left or top edge. */
    val middle: Dp = pageExtent + gap / 2

    private companion object {
        /**
         * A page's view is never lower than this: with the on-screen keyboard up in a low window there
         * may be nothing left for it, and it is cut off rather than have no size at all.
         */
        val LeastExtent = 48.dp

        fun Modifier.cutTo(width: Dp, height: Dp): Modifier = if (height >= LeastExtent) {
            size(width, height)
        } else {
            size(width, height).clipToBounds().wrapContentHeight(Alignment.Top, unbounded = true).height(LeastExtent)
        }
    }
}

/** How a pane of [size] is divided between its page and the page's developer tools. */
@Composable
internal fun devToolsBounds(size: DpSize, shares: DevToolsShares, keyboard: Int, typing: PaneTyping): DevToolsBounds {
    val density = LocalDensity.current
    val context = LocalContext.current
    // Whether both have room side by side is a matter of the screen's dp: they are pages, whose size
    // that of the interface doesn't change
    val ofScreen = remember(context) { context.unscaled }.resources.displayMetrics.density
    return remember(size, shares, keyboard, typing, density, ofScreen) {
        with(density) {
            val place = DevToolsPlace.of(
                width = size.width.roundToPx(),
                height = size.height.roundToPx(),
                gap = RemDimens.PaneGap.roundToPx(),
                density = ofScreen,
                shares = shares,
                keyboard = keyboard,
                typing = typing
            )
            DevToolsBounds(place, size, density)
        }
    }
}

/** How many pixels the on-screen keyboard has taken from a pane that gets [share] of a change in the window's height. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun keyboardTakes(share: Float): Int {
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).getBottom(density)
    return ((WindowInsets.imeAnimationTarget.getBottom(density) - bars).coerceAtLeast(0) * share).roundToInt()
}

/**
 * The developer tools of [tabId]'s page: themselves, a quiet line while they load, or what there is to
 * say in their place. There is a way out of each.
 */
@Composable
internal fun DevToolsPane(
    tabId: String,
    state: DevToolsState,
    devTools: PaneDevTools,
    compact: Boolean,
    keyboard: PaneKeyboard,
    modifier: Modifier = Modifier
) {
    val close = { devTools.actions.close(tabId) }
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .semantics { paneTitle = "Developer tools" }
            .testTag("dev_tools")
    ) {
        when (DevToolsContent.of(state)) {
            DevToolsContent.FAILED -> DevToolsFailed(
                compact = compact,
                keyboard = keyboard,
                onTryAgain = { devTools.actions.tryAgain(tabId) },
                onClose = close
            )
            DevToolsContent.OUT_OF_REACH -> DevToolsOutOfReach(compact, keyboard, close)
            DevToolsContent.TOOLS -> {
                CompositionLocalProvider(LocalPaneKeyboard provides keyboard) {
                    devTools.viewport(tabId, Modifier.fillMaxSize())
                }
                if (!state.isReady) DevToolsOpening(compact, close)
            }
        }
    }
}

/** Over the tools until all of them is there, so that nothing in their place jumps about. */
@Composable
private fun DevToolsOpening(compact: Boolean, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceContainerLowest)
            // Nobody presses what they can't see: this lies over it. It uses up nothing itself, which
            // would call off a press of the button when the finger moves a little.
            .pointerInput(Unit) {}
            .testTag("dev_tools_opening")
    ) {
        if (rememberReduceMotion()) {
            Box(Modifier.fillMaxWidth().height(2.dp))
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = colors.primary,
                trackColor = Color.Transparent,
                gapSize = 0.dp
            )
        }
        DevToolsBar("Opening the developer tools…", compact, onClose)
    }
}

/** In place of the tools' own bar, with the same way out in the same place. */
@Composable
private fun DevToolsBar(
    title: String,
    compact: Boolean,
    onClose: () -> Unit,
    closeFocus: FocusRequester = remember { FocusRequester() },
    /** What else can be done about it, in sight however low the pane is. */
    answer: (@Composable () -> Unit)? = null
) {
    val height = if (compact) RemDimens.CompactControlSize else RemDimens.ControlSize
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Large text in a low pane has more lines than there is room for
        Box(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .heightIn(min = height)
                    .wrapContentHeight()
                    .padding(vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        if (answer != null) Box(modifier = Modifier.height(height), contentAlignment = Alignment.Center) { answer() }
        RemIconButton(
            icon = Icons.Outlined.Close,
            label = "Close developer tools",
            onClick = onClose,
            size = height,
            modifier = Modifier.focusRequester(closeFocus).testTag("dev_tools_close")
        )
    }
}

@Composable
private fun DevToolsFailed(compact: Boolean, keyboard: PaneKeyboard, onTryAgain: () -> Unit, onClose: () -> Unit) {
    val again = remember { FocusRequester() }
    TakesPaneKeyboard(keyboard, again)
    Box(modifier = Modifier.fillMaxSize().testTag("dev_tools_failed")) {
        DevToolsBar("The developer tools didn’t open. Trying again may help.", compact, onClose) {
            TextButton(
                onClick = onTryAgain,
                modifier = Modifier.focusRequester(again).testTag("dev_tools_try_again")
            ) { Text("Try again") }
        }
    }
}

/** The tab shows a page of RemBrowse's or the engine's own for now. */
@Composable
private fun DevToolsOutOfReach(compact: Boolean, keyboard: PaneKeyboard, onClose: () -> Unit) {
    val close = remember { FocusRequester() }
    TakesPaneKeyboard(keyboard, close)
    Box(modifier = Modifier.fillMaxSize().testTag("dev_tools_out_of_reach")) {
        DevToolsBar(
            title = "The developer tools work on web pages. They’ll be back when this tab shows one.",
            compact = compact,
            onClose = onClose,
            closeFocus = close
        )
    }
}

/** Gives the keyboard to [target] when the tools' place in the pane is given it. */
@Composable
private fun TakesPaneKeyboard(keyboard: PaneKeyboard, target: FocusRequester) {
    DisposableEffect(keyboard, target) {
        val take = { target.requestFocus(); Unit }
        keyboard.taker = take
        onDispose { if (keyboard.taker === take) keyboard.taker = null }
    }
}

/**
 * The divider between a page and its developer tools: the split's, which the arrow keys move too
 * once it has the keyboard. A finger has more room to take it by; see [fingersTakeDivider].
 */
@Composable
internal fun DevToolsDivider(
    bounds: DevToolsBounds,
    actions: PaneDevToolsActions,
    drag: DevToolsDrag,
    /** False while it stays where it is: there is only the gap then. */
    isFree: Boolean,
    /** Whether a finger that took it beside itself has it now. */
    isHeldByFinger: Boolean,
    onHeldChange: (PointerIcon?) -> Unit,
    onLeave: () -> Unit
) {
    val place by rememberUpdatedState(bounds.place)
    val isBeside = bounds.place.isBeside
    var isFocused by remember { mutableStateOf(false) }
    val step = with(LocalDensity.current) { 24.dp.toPx() }
    fun move(travel: Float) {
        actions.resize(isBeside, place.shareAfter(travel))
        actions.keepSize()
    }
    fun onKey(event: KeyEvent): Boolean {
        val travel = when (event.key) {
            Key.DirectionLeft -> if (isBeside) -step else return false
            Key.DirectionRight -> if (isBeside) step else return false
            Key.DirectionUp -> if (isBeside) return false else -step
            Key.DirectionDown -> if (isBeside) return false else step
            Key.MoveHome -> Float.NEGATIVE_INFINITY
            Key.MoveEnd -> Float.POSITIVE_INFINITY
            Key.Enter, Key.NumPadEnter -> {
                if (event.type == KeyEventType.KeyDown) actions.resetSize(isBeside)
                return true
            }
            Key.Escape -> {
                if (event.type == KeyEventType.KeyDown) onLeave()
                return true
            }
            else -> return false
        }
        if (event.type == KeyEventType.KeyDown) move(travel)
        return true
    }
    // The gap itself, in the colour around the panes: the page goes on under it when there is no room for it
    Box(modifier = bounds.gapBetween.background(MaterialTheme.colorScheme.background))
    if (!isFree) return
    SplitDivider(
        vertical = isBeside,
        onDragStart = drag::start,
        onDragPx = drag::move,
        onDragEnd = drag::end,
        onReset = { actions.resetSize(isBeside) },
        onHeldChange = onHeldChange,
        description = "Divider between the page and the developer tools",
        resetLabel = "Reset the size of the developer tools",
        tag = "dev_tools_divider",
        isMarked = isFocused || isHeldByFinger,
        // Over the edge of either, and between the two for the Tab key
        modifier = bounds.divider
            .zIndex(1f)
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent(::onKey)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(place.shareAfter(0f), 0f..1f)
                setProgress { share ->
                    actions.resize(isBeside, share)
                    actions.keepSize()
                    true
                }
            }
            .focusable()
    )
}

/** A drag of a divider, wherever it was taken: how far it is from where it began decides the size. */
@Stable
internal interface DividerDrag {
    fun start()
    fun move(travel: Float)
    fun end()
}

@Stable
internal class DevToolsDrag(private val place: () -> DevToolsPlace?, private val actions: () -> PaneDevToolsActions?) : DividerDrag {
    private var from: DevToolsPlace? = null

    override fun start() {
        from = place()
    }

    override fun move(travel: Float) {
        from?.let { actions()?.resize(it.isBeside, it.shareAfter(travel)) }
    }

    override fun end() {
        from = null
        actions()?.keepSize()
    }
}

/**
 * Lets a finger take the divider, whose middle is [middle] from the left or top edge of this, from up
 * to 24dp away: a strip of 48dp, of which what is beside it loses nothing. It hears of the press
 * and of a scroll along the divider as ever, and only a move across it is taken from it.
 */
internal fun Modifier.fingersTakeDivider(
    isBeside: Boolean,
    middle: () -> Dp,
    drag: DividerDrag,
    onHeldChange: (Boolean) -> Unit
): Modifier = pointerInput(isBeside, drag) {
    // The divider hears of presses on itself on its own
    val near = (RemDimens.PaneGap / 2 + DividerGrabMargin).toPx()
    val far = 24.dp.toPx()
    val slop = viewConfiguration.touchSlop
    awaitPointerEventScope {
        while (true) {
            val press = awaitPointerEvent(PointerEventPass.Initial)
            val down = press.changes.singleOrNull()?.takeIf { it.changedToDown() } ?: continue
            if (!isFingerPress(down.type, press.buttons)) continue
            val distance = abs((if (isBeside) down.position.x else down.position.y) - middle().toPx())
            if (distance <= near || distance > far) continue
            var dragFrom: Float? = null
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                    val moved = change.position - down.position
                    val across = if (isBeside) moved.x else moved.y
                    val along = if (isBeside) moved.y else moved.x
                    if (dragFrom == null) {
                        if (abs(along) > slop && abs(along) >= abs(across)) break
                        if (abs(across) > slop) {
                            // Not counted, so that the divider doesn't jump
                            dragFrom = sign(across) * slop
                            onHeldChange(true)
                            drag.start()
                        }
                    }
                    dragFrom?.let {
                        drag.move(across - it)
                        change.consume()
                    }
                    if (!change.pressed) break
                }
            } finally {
                if (dragFrom != null) {
                    drag.end()
                    onHeldChange(false)
                }
            }
        }
    }
}
