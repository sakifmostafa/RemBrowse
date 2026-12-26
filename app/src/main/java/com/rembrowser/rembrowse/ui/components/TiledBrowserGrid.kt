package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.PageRendering
import com.rembrowser.rembrowse.model.PaneDropTarget
import com.rembrowser.rembrowse.model.PaneTyping
import com.rembrowser.rembrowse.model.SplitOrientation
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.isPaneActive
import com.rembrowser.rembrowse.ui.hideSoftKeyboard
import com.rembrowser.rembrowse.ui.theme.RemDimens
import kotlin.math.abs
import kotlin.math.sign

/** The keyboard's way to "the page", which is whatever the pane in front shows. */
@Stable
class ContentFocus {
    /** The focus of the pane in front, whichever pane that is; of the web panel while the user is in it. */
    internal val pane = FocusRequester()

    /** How often it was asked for: the pane takes the keyboard from whatever has it, and gives it to its page. */
    internal var requests by mutableIntStateOf(0)
        private set

    /** How many of the [requests] are done with, or were taken back. */
    private var settled = 0

    internal val isRequested: Boolean
        get() = settled != requests

    /** How often the pane was left with the keyboard: its page gets it, if nothing has asked for it since. */
    internal var fallBacks by mutableIntStateOf(0)
        private set

    /** Whether the keyboard is in one of the panes, whichever it is. */
    internal var inPanes = false

    /** Whether it is in the web panel's page. */
    internal var inPanel = false

    /** Whether nothing in the window has the keyboard. */
    internal var isNowhere by mutableStateOf(false)

    /** The tabs where it was with the page's developer tools last, not with the page. */
    private val inDevTools = mutableSetOf<String>()

    internal fun isInDevTools(tabId: String): Boolean = tabId in inDevTools

    /** What gets it when the pane showing [tabId] does: the page's developer tools, or else the page. */
    internal fun prefer(tabId: String, devTools: Boolean) {
        if (devTools) inDevTools += tabId else inDevTools -= tabId
    }

    /**
     * Whether the developer tools were asked for by name, or the page was; null for whichever had it
     * last. Kept apart from [prefer]: GeckoView can let go of the focus and take it back a moment
     * after it got it, when the keyboard app has lost sight of it, and that doesn't undo what was
     * asked for meanwhile.
     */
    private var isForDevTools: Boolean? = null

    /** Whether the developer tools of the pane showing [tabId] get it, not the page. */
    internal fun goesToDevTools(tabId: String): Boolean = isForDevTools ?: isInDevTools(tabId)

    internal fun request(forDevTools: Boolean? = null) {
        if (forDevTools != null) isForDevTools = forDevTools
        requests++
    }

    /** What was asked for is done, or something else is to have the keyboard after all. */
    internal fun settle() {
        settled = requests
        isForDevTools = null
    }

    /**
     * For when what had the keyboard is gone and nothing has asked for it: another tab was chosen
     * with a key, the page's tab was closed, a card over the page was answered.
     */
    internal fun fallBack() {
        if (pane.requestFocus(FocusDirection.Enter)) fallBacks++
    }
}

/** What in a pane takes the keyboard when the pane is given it, besides a web page: a terminal's screen or a field of its. */
internal class PaneKeyboard {
    var taker: (() -> Unit)? = null
}

/** The [PaneKeyboard] of the pane around this; null outside of one. */
internal val LocalPaneKeyboard = staticCompositionLocalOf<PaneKeyboard?> { null }

/**
 * What part of the height the on-screen keyboard takes from the window comes off the pane around
 * this, asked when the pane has its new size. In fullscreen that is none: the page has the whole
 * window, and the keyboard lies over it until it is gone.
 */
internal val LocalKeyboardShare = staticCompositionLocalOf<() -> Float> { { 0f } }

/** Whether the keyboard is with a pane itself, and whether it is there or with anything in the pane. */
private class FocusInPane {
    var self = false
    var within = false

    /** Whether it is with what the pane shows, not with the pane itself or a bar or card over it. */
    var page = false

    /** Whether it is with the page's developer tools. */
    var devTools = false

    /** Which of the two keeps its height when the on-screen keyboard comes up. */
    var typing by mutableStateOf(PaneTyping.NEITHER)
        private set

    fun noteTyping() {
        typing = if (devTools) PaneTyping.DEV_TOOLS else if (page) PaneTyping.PAGE else PaneTyping.NEITHER
    }

    /** Whether a press here has brought the pane to the front just now. */
    var isPressed = false
}

/**
 * The content area: one to four panes, arranged by the layout tree, with a draggable divider in
 * every split.
 *
 * Panes are laid out side by side in one flat box and keyed by the tab they show, so whatever
 * happens to the layout (a split, a closed pane, a tab moved to another pane) the web view of a
 * tab that stays on screen is only moved and resized, never destroyed and recreated.
 *
 * While a page is fullscreen its pane covers the whole area. The other panes stay where they
 * are underneath it, composed but out of reach, so leaving fullscreen shows them at once.
 *
 * @param onResizeSplit the divider of the split at `path` is being dragged to `ratio`, which may
 * be outside the allowed range.
 * @param dragState a tab being dragged from the rail; the grid shows where it would land.
 */
@Composable
fun TiledBrowserGrid(
    uiState: BrowserUiState,
    compact: Boolean,
    onFocusPane: (Int) -> Unit,
    onResizeSplit: (path: String, ratio: Float) -> Unit,
    onCommitSplit: () -> Unit,
    onResetSplit: (path: String) -> Unit,
    onReloadPane: (Int) -> Unit,
    contentFocus: ContentFocus,
    onFocusWebContent: (tabId: String) -> Unit,
    internalPage: @Composable (tab: BrowserTab, modifier: Modifier) -> Unit,
    paneViewport: @Composable (tab: BrowserTab, modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    dragState: TabDragState? = null,
    /** The window has shrunk to a video, and shows nothing of the panes. */
    pictureInPicture: Boolean = false,
    /** The developer tools open in some of the tabs; null for a browser without any. */
    devTools: PaneDevTools? = null,
    /** Drawn over each visible pane's page, such as the find bar of the page being searched. */
    paneOverlay: @Composable BoxScope.(tab: BrowserTab) -> Unit = {}
) {
    val isSplit = uiState.isSplit
    val fullscreenTabId = uiState.fullscreenTabId?.takeIf { it in uiState.paneTabIds }
    val fullscreen = fullscreenTabId != null
    // A lone pane on a small window uses every pixel; otherwise panes float on the chrome.
    val framed = !fullscreen && (!compact || isSplit)

    // The resize cursor of the divider being dragged, held for the whole area: the pointer
    // leaves the divider's own bounds whenever it runs ahead of it or past a limit.
    var resizeCursor by remember { mutableStateOf<PointerIcon?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onFocusChanged { contentFocus.inPanes = it.hasFocus }
            // Must stay on this box, which does not move. Compose only delivers a pointer move
            // that changed position for some node on its path, measured in the node's own
            // coordinates; a divider that keeps up with the pointer sees none, and without a
            // still node above it those moves (and their share of the drag) would be dropped.
            .pointerHoverIcon(resizeCursor ?: PointerIcon.Default, overrideDescendants = resizeCursor != null)
            .padding(
                start = if (framed && compact) 6.dp else 0.dp,
                end = if (framed) 6.dp else 0.dp,
                bottom = if (framed) 6.dp else 0.dp
            )
    ) {
        val density = LocalDensity.current
        val gap = RemDimens.PaneGap
        val totalWidth = maxWidth
        val totalHeight = maxHeight
        // In dp, like everything else here
        // Panes nobody sees keep the size they had. In picture-in-picture, a few centimetres, their
        // pages would reflow and lose their place. From fullscreen on, not only from there: the
        // window may shrink before the app hears why.
        val keptSize = remember { arrayOfNulls<DpSize>(1) }
        val keptDensity = remember { floatArrayOf(density.density) }
        val area = keptSize[0]?.takeIf { pictureInPicture || fullscreen }
            ?: DpSize(totalWidth, totalHeight).also {
                keptSize[0] = it
                keptDensity[0] = density.density
            }
        // And they keep it in pixels when the interface's size changes meanwhile: a small window
        // that a page makes fill the screen may only then have room for the size chosen
        val keptDp = keptDensity[0] / density.density
        val geometry = remember(uiState.layout, area) {
            uiState.layout.geometry(area.width.value, area.height.value, gap.value)
        }

        var originInRoot by remember { mutableStateOf(Offset.Zero) }
        Box(modifier = Modifier.matchParentSize().onGloballyPositioned { originInRoot = it.positionInRoot() })
        if (dragState != null) {
            val hitTest by rememberUpdatedState { position: Offset, tabId: String ->
                if (fullscreen) {
                    null
                } else {
                    geometry.dropTargetAt(
                        x = (position.x - originInRoot.x) / density.density,
                        y = (position.y - originInRoot.y) / density.density,
                        draggedTabId = tabId,
                        slack = gap.value
                    )
                }
            }
            DisposableEffect(dragState) {
                dragState.hitTest = { position, tabId -> hitTest(position, tabId) }
                onDispose { dragState.hitTest = null }
            }
        }

        geometry.panes.forEachIndexed { paneIndex, placement ->
            key(placement.tabId) {
                val fillsWindow = placement.tabId == fullscreenTabId
                val rect = placement.rect
                val size = DpSize(rect.width.dp * keptDp, rect.height.dp * keptDp)
                BrowserPane(
                    paneIndex = paneIndex,
                    uiState = uiState,
                    framed = framed,
                    isSplit = isSplit && !fullscreen,
                    hidden = fullscreen && !fillsWindow,
                    keyboardShare = if (fullscreen) 0f else uiState.layout.heightShareOf(placement.tabId),
                    onFocusPane = onFocusPane,
                    onReloadPane = onReloadPane,
                    contentFocus = contentFocus,
                    onFocusWebContent = onFocusWebContent,
                    internalPage = internalPage,
                    paneViewport = paneViewport,
                    paneOverlay = paneOverlay,
                    // A fullscreen page, or a video in a small window, is there alone
                    devTools = devTools?.takeUnless { fullscreen || pictureInPicture },
                    size = size,
                    compact = compact,
                    onHoldCursor = { cursor -> resizeCursor = cursor },
                    modifier = if (fillsWindow) {
                        Modifier.zIndex(1f).size(totalWidth, totalHeight)
                    } else {
                        Modifier
                            .offset(x = rect.left.dp * keptDp, y = rect.top.dp * keptDp)
                            // Not cut to a window that has become smaller
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .size(size)
                    }
                )
            }
        }

        if (!fullscreen) {
            val ratios = remember(uiState.layout) { uiState.layout.splits().associate { it.path to it.ratio } }
            geometry.dividers.forEach { divider ->
                // A split that turns (side by side to stacked) gets a new divider, not the old
                // one with a gesture still set up for the other axis
                key(divider.path, divider.orientation) {
                    val vertical = divider.orientation == SplitOrientation.ROW
                    val extentPx = with(density) { divider.extent.dp.toPx().coerceAtLeast(1f) }
                    val rect = divider.rect
                    val ratio = ratios[divider.path] ?: 0.5f
                    // Where the split was when the drag began; the pointer's travel is added to it
                    val ratioAtDragStart = remember { floatArrayOf(ratio) }
                    SplitDivider(
                        vertical = vertical,
                        onDragStart = { ratioAtDragStart[0] = ratio },
                        onDragPx = { travel -> onResizeSplit(divider.path, ratioAtDragStart[0] + travel / extentPx) },
                        onDragEnd = onCommitSplit,
                        onReset = { onResetSplit(divider.path) },
                        onHeldChange = { cursor -> resizeCursor = cursor },
                        modifier = if (vertical) {
                            Modifier
                                .offset(x = rect.left.dp - DividerGrabMargin, y = rect.top.dp)
                                .size(width = gap + DividerGrabMargin * 2, height = rect.height.dp)
                        } else {
                            Modifier
                                .offset(x = rect.left.dp, y = rect.top.dp - DividerGrabMargin)
                                .size(width = rect.width.dp, height = gap + DividerGrabMargin * 2)
                        }
                    )
                }
            }
        }

        if (dragState != null) DropHighlight(dragState)
    }
}

/**
 * Where a dragged tab will land: half a pane for a split, the whole pane to take it over.
 * Reads the pointer position in a scope of its own, so a drag does not recompose the panes.
 */
@Composable
private fun DropHighlight(dragState: TabDragState) {
    val target = dragState.target ?: return
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(RemDimens.PaneRadius)
    val label = when (target.zone) {
        DropZone.CENTER -> "Show here"
        DropZone.LEFT -> "Split left"
        DropZone.RIGHT -> "Split right"
        DropZone.TOP -> "Split above"
        DropZone.BOTTOM -> "Split below"
    }
    val rect = target.highlight
    Box(
        modifier = Modifier
            .zIndex(2f)
            .offset(x = rect.left.dp, y = rect.top.dp)
            .size(width = rect.width.dp, height = rect.height.dp)
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.28f))
            .border(2.dp, colors.primary, shape)
            .testTag("pane_drop_highlight")
            .semantics { contentDescription = "$label, pane ${target.paneIndex + 1}" },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onPrimary,
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.primary)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

/** One pane, or with the index [WebPanels.PANE] the web panel's page. */
@Composable
internal fun BrowserPane(
    paneIndex: Int,
    uiState: BrowserUiState,
    framed: Boolean,
    isSplit: Boolean,
    /** Covered by a fullscreen page: kept alive, but not there for pointer, keyboard or reader. */
    hidden: Boolean,
    /** See [LocalKeyboardShare]. */
    keyboardShare: Float,
    onFocusPane: (Int) -> Unit,
    onReloadPane: (Int) -> Unit,
    contentFocus: ContentFocus,
    onFocusWebContent: (tabId: String) -> Unit,
    internalPage: @Composable (tab: BrowserTab, modifier: Modifier) -> Unit,
    paneViewport: @Composable (tab: BrowserTab, modifier: Modifier) -> Unit,
    paneOverlay: @Composable BoxScope.(tab: BrowserTab) -> Unit,
    devTools: PaneDevTools?,
    /** The pane's, for sharing it out between the page and its developer tools. */
    size: DpSize,
    compact: Boolean,
    onHoldCursor: (PointerIcon?) -> Unit,
    modifier: Modifier = Modifier
) {
    val tab = uiState.tabForPane(paneIndex) ?: return
    val colors = MaterialTheme.colorScheme
    val isPanel = paneIndex == WebPanels.PANE
    val isActive = uiState.isPaneActive(paneIndex)
    val shape = if (framed) RoundedCornerShape(RemDimens.PaneRadius) else RoundedCornerShape(0.dp)
    val showFocusRing = isSplit && isActive
    val borderColor by animateColorAsState(
        targetValue = if (showFocusRing) colors.primary else colors.outlineVariant,
        label = "paneBorder"
    )
    val latestOnFocusPane by rememberUpdatedState(onFocusPane)
    val presses = remember { PanePresses() }

    // The pane is the keyboard-focus target for "the page". The pane itself takes focus first
    // (so the text field that had it lets go), then the view of the web page or terminal inside it.
    val ownFocus = remember { FocusRequester() }
    val paneFocus = if (isActive && !hidden) contentFocus.pane else ownFocus
    val focusNow = remember { FocusInPane() }
    val keyboard = remember { PaneKeyboard() }
    val showsWebContent = tab.isWebPage && !tab.crashed
    // The page is not in the window but behind it, seen through a hole the size of its view
    // (see PageRendering.DIRECT). Nothing drawn here can clip it, so the pane's rounded
    // corners are painted over it instead, in the colour of the chrome around the pane. A web
    // panel's never is: it can lie over another page.
    val pageBehindWindow = showsWebContent && !isPanel && uiState.settings.pageRendering == PageRendering.DIRECT

    val toolsState = devTools?.open?.get(tab.id)
    val toolsContent = toolsState?.let(DevToolsContent::of)
    val isPicking = toolsState?.picksInPage == true
    val toolsKeyboard = remember { PaneKeyboard() }
    val takenByKeyboard = if (toolsState == null) 0 else keyboardTakes(keyboardShare)
    val bounds = if (devTools == null || toolsState == null) {
        null
    } else {
        devToolsBounds(
            size = size,
            shares = devTools.shares.whilePicking(isPicking, compact),
            keyboard = takenByKeyboard,
            typing = if (takenByKeyboard == 0) PaneTyping.NEITHER else focusNow.typing
        )
    }
    val latestBounds by rememberUpdatedState(bounds)
    val latestDevTools by rememberUpdatedState(devTools)
    val toolsDrag = remember { DevToolsDrag({ latestBounds?.place }, { latestDevTools?.actions }) }
    var isDraggedByFinger by remember { mutableStateOf(false) }
    // Where the tools are smaller for the while, a drag would make that the size they keep
    val isDividerFree = !(isPicking && compact)
    // The page loses less to the keyboard than its pane where its tools are the ones to make room
    val latestKeyboardShare by rememberUpdatedState(
        if (bounds == null || takenByKeyboard == 0) keyboardShare else keyboardShare * bounds.takenFromPage / takenByKeyboard
    )

    LaunchedEffect(contentFocus.requests, contentFocus.fallBacks, showsWebContent, isActive, hidden, toolsContent) {
        if (!isActive || hidden) return@LaunchedEffect
        // Asked now: they may have been opened, and be meant, before the pane shows them
        val toTools = contentFocus.goesToDevTools(tab.id) && latestDevTools?.actions?.isOpen(tab.id) == true
        // A pane that comes to the front takes the keyboard along if it was in another one, and by a
        // press from anywhere: an address half typed was for the other one, too. (A page's or a
        // terminal's view, or a field here, has taken it itself by now.)
        val comesAlong = (contentFocus.inPanes || contentFocus.inPanel || focusNow.isPressed) && !focusNow.within
        focusNow.isPressed = false
        // What the pane shows keeps it, if it is there already: to lose it and get it back closes a
        // page's open list and ends a terminal's selection
        val isThere = if (toTools) focusNow.devTools else focusNow.page
        if ((contentFocus.isRequested && !isThere) || comesAlong) paneFocus.requestFocus()
        // Also when the pane was left with it, and when it had no page yet to give it to
        if (focusNow.self) {
            when {
                toTools -> toolsKeyboard.taker?.invoke()
                showsWebContent -> onFocusWebContent(tab.id)
                else -> keyboard.taker?.invoke()
            }
        }
        contentFocus.settle()
    }

    // What was chosen in the page shows in its tools, and the next key is for them
    val wasPicking = remember { booleanArrayOf(false) }
    val view = LocalView.current
    LaunchedEffect(isPicking) {
        // To see as much of the page as there is
        if (isPicking && focusNow.within && takenByKeyboard > 0) view.hideSoftKeyboard()
        // Nothing was when the page went where they can't look into it
        val hasEnded = wasPicking[0] && !isPicking && toolsState?.isPageOutOfReach == false
        if (hasEnded && latestDevTools?.actions?.isOpen(tab.id) == true && focusNow.within) {
            contentFocus.prefer(tab.id, devTools = true)
            contentFocus.request(forDevTools = true)
        }
        wasPicking[0] = isPicking
    }

    Box(
        modifier = modifier
            .then(if (pageBehindWindow) Modifier else Modifier.clip(shape))
            .background(colors.surfaceContainerLowest)
            .focusRequester(paneFocus)
            .focusProperties { canFocus = !hidden }
            .onFocusChanged {
                focusNow.self = it.isFocused
                focusNow.within = it.hasFocus
            }
            .focusable()
            .then(
                if (framed) {
                    Modifier.border(if (showFocusRing) 1.5.dp else 1.dp, borderColor, shape)
                } else {
                    Modifier
                }
            )
            .then(
                if (pageBehindWindow && framed) {
                    Modifier.cornersPaintedOver(RemDimens.PaneRadius, colors.background)
                } else {
                    Modifier
                }
            )
            .tellsOfPresses(presses)
            .then(
                if (bounds == null || !isDividerFree) {
                    Modifier
                } else {
                    Modifier.fingersTakeDivider(
                        isBeside = bounds.place.isBeside,
                        middle = { latestBounds?.middle ?: Dp.Infinity },
                        drag = toolsDrag,
                        onHeldChange = { isDraggedByFinger = it }
                    )
                }
            )
            .pointerInput(paneIndex, isActive, hidden) {
                if (!isActive && !hidden) {
                    // Observe the gesture's start without consuming it, so the page still receives it
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (activatesPane(event.type)) {
                                focusNow.isPressed = true
                                latestOnFocusPane(paneIndex)
                            }
                        }
                    }
                }
            }
            .then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier.testTag("browser_pane_$paneIndex"))
    ) {
        // The page's part of the pane, which is all of it without tools. It is one box either way: the
        // page's view is only moved and resized as they come and go.
        Box(modifier = bounds?.page ?: Modifier.fillMaxSize()) {
            val whole = Modifier
                .onFocusChanged {
                    focusNow.page = it.hasFocus
                    focusNow.noteTyping()
                    if (it.hasFocus) contentFocus.prefer(tab.id, devTools = false)
                }
                .fillMaxSize()
            when {
                tab.isNewTabPage && tab.isPrivate -> PrivateTabPage(modifier = whole)
                tab.isNewTabPage -> NewTabPage(modifier = whole)
                // RemBrowse's own pages (Settings) are native too; no web view is created for them
                tab.isInternalPage -> CompositionLocalProvider(LocalPaneKeyboard provides keyboard) {
                    internalPage(tab, whole)
                }
                tab.crashed -> CrashedPane(
                    title = if (isPanel) "This panel stopped working" else "This tab stopped working",
                    onReload = { onReloadPane(paneIndex) },
                    modifier = whole
                )
                // Pages behind the window are stacked by the system, not by this box: one under
                // a fullscreen page could show through it, so it gives its view up for the while
                hidden && pageBehindWindow -> Unit
                else -> CompositionLocalProvider(LocalKeyboardShare provides remember { { latestKeyboardShare } }) {
                    paneViewport(tab, whole)
                }
            }

            // Over the start page too, when Back or Forward leads from there to a page
            if (tab.isLoading) {
                LinearProgressIndicator(
                    progress = { tab.progress.coerceIn(5, 100) / 100f },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(2.dp),
                    color = colors.primary,
                    trackColor = Color.Transparent,
                    // A loading line, not a meter: no gap before the (invisible) track and no stop
                    // dot at its end, which would sit alone at the top right of a square pane
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }

            if (isPicking) {
                DevToolsPickingBar(
                    isColour = toolsState.isPickingColour,
                    onCancel = { latestDevTools?.actions?.stopPicking(tab.id) },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            if (!hidden) CompositionLocalProvider(LocalPanePresses provides presses) { paneOverlay(tab) }
        }

        if (devTools != null && toolsState != null && bounds != null) {
            DevToolsDivider(
                bounds = bounds,
                actions = devTools.actions,
                drag = toolsDrag,
                isFree = isDividerFree,
                isHeldByFinger = isDraggedByFinger,
                onHeldChange = onHoldCursor,
                onLeave = contentFocus::request
            )
            DevToolsPane(
                tabId = tab.id,
                state = toolsState,
                devTools = devTools,
                compact = compact,
                keyboard = toolsKeyboard,
                modifier = bounds.tools.onFocusChanged {
                    focusNow.devTools = it.hasFocus
                    focusNow.noteTyping()
                    if (it.hasFocus) contentFocus.prefer(tab.id, devTools = true)
                }
            )
        }
    }
}

/**
 * Whether a pointer event of [type] over an inactive pane makes it the active one: the start of
 * a gesture that acts on what the pane shows. That is a press (a finger, a pen, a mouse button, a
 * touchpad click) and, on Android 14 and later, a touchpad's two-finger scroll or pinch, which
 * Compose 1.13 reports with nothing pressed, as the start of a pan ([PointerEventType.PanStart])
 * or a zoom ([PointerEventType.ScaleStart]). A page's view takes the keyboard focus for those too
 * (GeckoView asks for it on every press it is handed), so without them a pane scrolled with two
 * fingers got the typing while the address bar and the shortcuts stayed with the other one.
 * Hovering and a mouse wheel leave the active pane as it is.
 */
internal fun activatesPane(type: PointerEventType): Boolean =
    type == PointerEventType.Press || type == PointerEventType.PanStart || type == PointerEventType.ScaleStart

/**
 * Paints the area between the pane's rectangle and its rounded outline, after the content and
 * before whatever is drawn later (the pane's border). For content that cannot be clipped.
 */
private fun Modifier.cornersPaintedOver(radius: Dp, color: Color): Modifier = drawWithCache {
    val bounds = Rect(Offset.Zero, size)
    val corners = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(bounds)
        addRoundRect(RoundRect(bounds, CornerRadius(radius.toPx())))
    }
    onDrawWithContent {
        drawContent()
        drawPath(corners, color)
    }
}

/** Shown when a tab's content process crashed repeatedly and needs a manual reload. */
@Composable
private fun CrashedPane(title: String, onReload: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Reload to pick up where you left off.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onReload) {
            Text("Reload")
        }
    }
}

/**
 * The gap between panes. Drag to resize, double-tap or double-click to reset to an even split.
 * Assistive technology gets the reset as its action, since dragging is not available to it.
 *
 * @param onDragPx how far along the split's axis the pointer is from where the drag began.
 * @param onHeldChange the resize cursor while the divider is pressed, null once it is let go.
 */
@Composable
internal fun SplitDivider(
    vertical: Boolean,
    onDragStart: () -> Unit,
    onDragPx: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onReset: () -> Unit,
    onHeldChange: (PointerIcon?) -> Unit,
    modifier: Modifier = Modifier,
    description: String = "Pane divider. Drag to resize",
    resetLabel: String = "Reset to an even split",
    tag: String = if (vertical) "split_divider_vertical" else "split_divider_horizontal",
    /** Highlighted for another reason than the pointer's: it has the keyboard, or is dragged from beside it. */
    isMarked: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    var isHeld by remember { mutableStateOf(false) }
    var isHovered by remember { mutableStateOf(false) }
    val highlighted = isHeld || isHovered || isMarked

    // The gesture below outlives recompositions, so it must always reach the latest lambdas;
    // otherwise a resized window would keep dividing by the old width.
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDragPx)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnReset by rememberUpdatedState(onReset)
    val haptics = LocalHapticFeedback.current
    val latestOnHeldChange by rememberUpdatedState(onHeldChange)

    val handleColor by animateColorAsState(
        targetValue = if (highlighted) colors.primary else colors.outlineVariant,
        label = "dividerHandle"
    )
    val resizeIcon = remember(vertical) {
        PointerIcon(
            if (vertical) {
                android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
            } else {
                android.view.PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW
            }
        )
    }

    // The grab area reaches over the edges of the pages beside it, and there the page's view
    // would otherwise show its own cursor
    val cursorClaim = LocalChromePointerIconClaim.current
    val claimant = remember { Any() }
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(cursorClaim) {
        onDispose {
            cursorClaim.set(claimant, false)
            if (isHeld) latestOnHeldChange(null)
        }
    }

    Box(
        modifier = modifier
            .onPlaced { coordinates[0] = it }
            .pointerHoverIcon(resizeIcon)
            .semantics {
                contentDescription = description
                onClick(label = resetLabel) {
                    latestOnReset()
                    true
                }
            }
            .pointerInput(vertical, cursorClaim) {
                detectDividerGestures(
                    vertical = vertical,
                    // The divider moves under the pointer as it is dragged, so the drag is
                    // measured where nothing moves
                    positionInRoot = { local ->
                        coordinates[0]?.takeIf { it.isAttached }?.localToRoot(local) ?: local
                    },
                    onPointerOver = { hovered, held ->
                        // Told at once, not on the next frame: the cursor is chosen right after
                        // the event that put the pointer here
                        cursorClaim.set(claimant, hovered || held)
                        isHovered = hovered
                        if (held != isHeld) {
                            isHeld = held
                            latestOnHeldChange(if (held) resizeIcon else null)
                        }
                    },
                    onDragStart = { latestOnDragStart() },
                    onDrag = { latestOnDrag(it) },
                    onDragEnd = { latestOnDragEnd() },
                    onDoubleClick = { byFinger ->
                        if (byFinger) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        latestOnReset()
                    }
                )
            }
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        DividerHandle(vertical = vertical, color = handleColor, thick = highlighted)
    }
}

/**
 * The divider's whole pointer handling, for finger and mouse alike.
 *
 * A drag reports the pointer's travel from the press, not step by step: the divider then stays
 * under the pointer however the steps arrive, and after waiting at a limit it moves again only
 * when the pointer comes back to it. A press let go without travelling is a click, and two in
 * quick succession are a double click, even if the mouse slipped a pixel during either: a mouse
 * starts dragging on the slightest move, which must not cost it the double click.
 *
 * @param positionInRoot converts a position on the divider to one in the window.
 * @param onPointerOver whether a mouse pointer is over the divider, and whether it is pressed.
 */
private suspend fun PointerInputScope.detectDividerGestures(
    vertical: Boolean,
    positionInRoot: (Offset) -> Offset,
    onPointerOver: (hovered: Boolean, held: Boolean) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (travelPx: Float) -> Unit,
    onDragEnd: () -> Unit,
    /** A double click or double tap; true when it was a finger's (for its haptic). */
    onDoubleClick: (byFinger: Boolean) -> Unit
) {
    val clickSlop = viewConfiguration.touchSlop
    val doubleClickMillis = viewConfiguration.doubleTapTimeoutMillis
    var hovered = false

    // A pressed pointer still gets Enter and Exit as it crosses the divider's edge
    fun noteHover(event: PointerEvent) {
        when (event.type) {
            PointerEventType.Enter -> hovered = true
            PointerEventType.Exit -> hovered = false
        }
    }

    try {
        awaitPointerEventScope {
            var lastClickAt: Long? = null
            while (true) {
                val event = awaitPointerEvent()
                noteHover(event)
                onPointerOver(hovered, false)
                val down = event.changes.firstOrNull { it.changedToDown() } ?: continue
                val isMouse = down.type == PointerType.Mouse
                // The other mouse buttons are not for dragging, nor a touchpad's right click,
                // which Android reports as a finger with the secondary button down
                if (!event.buttons.isPrimaryPressed && (isMouse || event.buttons.hasOtherThanPrimary())) continue
                val byFinger = isFingerPress(down.type, event.buttons)
                down.consume()
                onPointerOver(hovered, true)

                val secondClick = lastClickAt?.let { down.uptimeMillis - it <= doubleClickMillis } ?: false
                lastClickAt = null
                val dragSlop = if (isMouse) clickSlop * MouseSlopFraction else clickSlop
                val start = positionInRoot(down.position)
                var dragOrigin = 0f
                var dragging = false
                var strayed = false
                var clickedAt: Long? = null
                try {
                    while (true) {
                        val next = awaitPointerEvent()
                        noteHover(next)
                        val change = next.changes.firstOrNull { it.id == down.id } ?: break
                        val offset = positionInRoot(change.position) - start
                        val travel = if (vertical) offset.x else offset.y
                        if (offset.getDistance() > clickSlop) strayed = true
                        if (!dragging && abs(travel) > dragSlop) {
                            dragging = true
                            // A finger's first few pixels are not counted, so the pane does not jump
                            dragOrigin = sign(travel) * dragSlop
                            onDragStart()
                        }
                        if (dragging) onDrag(travel - dragOrigin)
                        if (!change.pressed) {
                            // Consumed already: the gesture was taken away, not finished
                            if (!change.isConsumed && !strayed) clickedAt = change.uptimeMillis
                            change.consume()
                            break
                        }
                        change.consume()
                    }
                } finally {
                    onPointerOver(hovered, false)
                    if (dragging) onDragEnd()
                }
                if (clickedAt != null && secondClick) onDoubleClick(byFinger) else lastClickAt = clickedAt
            }
        }
    } finally {
        onPointerOver(false, false)
    }
}

/** Whether a button other than the primary one is down: a right or middle click. */
internal fun PointerButtons.hasOtherThanPrimary(): Boolean = isSecondaryPressed || isTertiaryPressed

/**
 * A mouse starts dragging almost at once, a finger only after the touch slop. The same ratio
 * Compose's own drag detection uses.
 */
private const val MouseSlopFraction = 0.125f / 18f

/** How far the divider's grab area reaches over the edge of each neighbouring pane. */
internal val DividerGrabMargin = 6.dp

/** A grip: an accent pill with two columns of dots, wider than the gap it sits in. */
@Composable
private fun DividerHandle(vertical: Boolean, color: Color, thick: Boolean) {
    val colors = MaterialTheme.colorScheme
    val dot = colors.onPrimaryContainer
    val across = if (thick) 14.dp else 12.dp
    val along = 44.dp
    Canvas(
        modifier = Modifier
            .requiredSize(width = if (vertical) across else along, height = if (vertical) along else across)
            .clip(CircleShape)
            .background(colors.primaryContainer)
            .border(1.dp, color, CircleShape)
    ) {
        val radius = 1.25.dp.toPx()
        val step = 6.dp.toPx()
        val side = 2.5.dp.toPx()
        for (i in -1..1) {
            for (j in listOf(-1f, 1f)) {
                val centre = if (vertical) {
                    Offset(size.width / 2f + j * side, size.height / 2f + i * step)
                } else {
                    Offset(size.width / 2f + i * step, size.height / 2f + j * side)
                }
                drawCircle(color = dot, radius = radius, center = centre)
            }
        }
    }
}
