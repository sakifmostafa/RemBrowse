package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.PanelLinks
import com.rembrowser.rembrowse.model.PanelPlace
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.ui.theme.RemMotion
import com.rembrowser.rembrowse.util.UrlResolver
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What the bar, the menu and the edge of the web panel on show do. */
@Immutable
internal class WebPanelActions(
    /** The user is in the panel: keys are about its page from now on. */
    val onEnter: () -> Unit,
    val onBack: () -> Unit,
    val onReloadOrStop: () -> Unit,
    val onHide: () -> Unit,
    val options: WebPanelOptions,
    /** Its edge is moving. [onKeepWidth] when that is done. */
    val onResize: (panelId: String, width: Int) -> Unit,
    val onKeepWidth: () -> Unit
)

/**
 * The least room the bar gives the name of the site, which says whose page a sign-in is. Where all of
 * its buttons would leave less, as on a small phone, some are in its menu instead: Reload and Open as a
 * tab, and in the narrowest windows Back, for which such a window has the system's.
 */
private val TitleRoom = 120.dp
private val TitlePadding = 8.dp

/** The rounded top of a panel that comes from below. */
private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** What puts it away: a swipe down over this much of its height, or one this fast, in dp a second. */
private const val SWIPE_AWAY = 0.25f
private val FlingAway = 500.dp

/**
 * The web panel on show: its bar, and its page as a pane has it. The caller gives it its place and
 * its size ([PanelPlace]) and keeps it at one place among its own children, so that the page's view
 * is only moved and resized, whatever becomes of the window.
 */
@Composable
internal fun WebPanelPane(
    /** [com.rembrowser.rembrowse.model.forWebPanel]. */
    uiState: BrowserUiState,
    place: PanelPlace,
    /** Its page has the whole window, as a video in fullscreen has. */
    fillsWindow: Boolean,
    /** Another page has: this one is kept as it is, out of sight. */
    hidden: Boolean,
    /** Something lies over it that takes the keyboard and the pointer for itself: the open tab rail. */
    outOfReach: Boolean,
    compact: Boolean,
    contentFocus: ContentFocus,
    actions: WebPanelActions,
    onFocusWebContent: (panelId: String) -> Unit,
    paneViewport: @Composable (page: BrowserTab, modifier: Modifier) -> Unit,
    paneOverlay: @Composable BoxScope.(page: BrowserTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val panel = uiState.panels.shown ?: return
    val page = uiState.panels.shownPage ?: return
    val colors = MaterialTheme.colorScheme
    // Out of sight it stays as it was: in a small window with a video its page would lose its place
    val lastSeen = remember { arrayOf(place) }
    if (!hidden) lastSeen[0] = place
    val covers = lastSeen[0] == PanelPlace.COVER && !fillsWindow
    val floats = lastSeen[0] == PanelPlace.OVER && !fillsWindow
    val framed = !covers && !fillsWindow
    val shape = if (covers) SheetShape else if (floats) FloatingRailShape else RectangleShape
    val edge = floatingRailEdge(colors)?.takeIf { floats }
    // What was behind it doesn't get the second tap of a double tap that puts it away
    NotesItsGoing()

    // How far down it is, of its height: from below it slides in, and it goes the way it is swiped
    val slide = remember { Animatable(if (place == PanelPlace.COVER) 1f else 0f) }
    val slideIn = RemMotion.defaultSpatial<Float>()
    LaunchedEffect(Unit) { slide.animateTo(0f, slideIn) }
    val height = remember { intArrayOf(1) }

    val refuses = hidden || outOfReach
    Column(
        modifier = modifier
            .sizeKeptWhile(hidden)
            .onSizeChanged { height[0] = it.height.coerceAtLeast(1) }
            .graphicsLayer {
                if (hidden) alpha = 0f
                // A spring can go past its end, and would show what is below the panel
                translationY = slide.value.coerceAtLeast(0f) * size.height
                shadowElevation = if (floats || covers) FloatingRailElevation.toPx() else 0f
                this.shape = shape
                clip = false
            }
            .background(colors.background, shape)
            .edgeTowardsPages(edge)
            .then(if (refuses) Modifier.clearAndSetSemantics {} else Modifier.semantics { paneTitle = "Web panel: ${panel.name}" })
            .onFocusChanged { if (it.hasFocus) actions.onEnter() }
            .focusProperties { onEnter = { if (refuses) cancelFocusChange() } }
            .focusGroup()
            .testTag("web_panel")
    ) {
        if (!fillsWindow) {
            WebPanelBar(
                panel = panel,
                page = page,
                sound = uiState.tabSounds[panel.id],
                covers = covers,
                actions = actions,
                modifier = if (covers) Modifier.swipedAway(slide, { height[0] }, actions.onHide) else Modifier
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (framed) Modifier.padding(end = RemDimens.PaneGap, bottom = 6.dp) else Modifier)
                .onFocusChanged { contentFocus.inPanel = it.hasFocus }
        ) {
            DisposableEffect(contentFocus) { onDispose { contentFocus.inPanel = false } }
            // Another panel in the place of this one has a view of its own
            key(page.id) {
                BrowserPane(
                    paneIndex = WebPanels.PANE,
                    uiState = uiState,
                    framed = framed,
                    // Beside the pages, it shows when it has the keys
                    isSplit = framed,
                    hidden = hidden,
                    keyboardShare = if (fillsWindow) 0f else 1f,
                    onFocusPane = { actions.onEnter() },
                    onReloadPane = { actions.onReloadOrStop() },
                    contentFocus = contentFocus,
                    onFocusWebContent = onFocusWebContent,
                    internalPage = { _, _ -> },
                    paneViewport = paneViewport,
                    paneOverlay = paneOverlay,
                    devTools = null,
                    size = DpSize.Zero,
                    compact = compact,
                    onHoldCursor = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/** A finger or a mouse pulls the panel down by this, and lets go of it there or puts it away. */
@Composable
private fun Modifier.swipedAway(slide: Animatable<Float, AnimationVector1D>, height: () -> Int, onHide: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val latestOnHide by rememberUpdatedState(onHide)
    val back = RemMotion.defaultSpatial<Float>()
    val away = RemMotion.fastEffects<Float>()
    val fling = with(LocalDensity.current) { FlingAway.toPx() }
    return draggable(
        state = rememberDraggableState { delta ->
            scope.launch { slide.snapTo((slide.value + delta / height()).coerceIn(0f, 1f)) }
        },
        orientation = Orientation.Vertical,
        onDragStopped = { velocity ->
            if (velocity > fling || slide.value > SWIPE_AWAY && velocity > -fling) {
                slide.animateTo(1f, away)
                latestOnHide()
            } else {
                slide.animateTo(0f, back)
            }
        }
    )
}

/** The line towards the pages of what floats over them, in [color]: see [floatingRailEdge]. */
private fun Modifier.edgeTowardsPages(color: Color?): Modifier = if (color == null) this else drawWithContent {
    drawContent()
    val stroke = FloatingRailEdgeWidth.toPx()
    val reach = 16.dp.toPx() + stroke
    val isRtl = layoutDirection == LayoutDirection.Rtl
    clipRect(left = if (isRtl) 0f else size.width - reach, right = if (isRtl) reach else size.width) {
        inset(stroke / 2) { drawOutline(FloatingRailShape.createOutline(size, layoutDirection, this), color, style = Stroke(stroke)) }
    }
}

/** While [hidden], it keeps the size it had, whatever the window's is by then. */
@Composable
private fun Modifier.sizeKeptWhile(hidden: Boolean): Modifier {
    val seen = remember { arrayOfNulls<Constraints>(1) }
    return layout { measurable, constraints ->
        val its = seen[0]?.takeIf { hidden } ?: constraints
        seen[0] = its
        val placeable = measurable.measure(its)
        layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) { placeable.place(0, 0) }
    }
}

/** Above its page, level with the toolbar beside it: what a panel needs, and nothing of what a tab has besides. */
@Composable
private fun WebPanelBar(
    panel: WebPanel,
    page: BrowserTab,
    sound: TabSound?,
    covers: Boolean,
    actions: WebPanelActions,
    modifier: Modifier = Modifier
) {
    val size = if (covers) RemDimens.CompactControlSize else RemDimens.ControlSize
    Column(modifier = modifier.fillMaxWidth().testTag("web_panel_bar"), horizontalAlignment = Alignment.CenterHorizontally) {
        if (covers) {
            // Where a finger looks for something to pull. The button does the same
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
            )
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (covers) RemDimens.CompactToolbarHeight else RemDimens.ToolbarHeight)
                .padding(start = 4.dp, end = if (covers) 4.dp else RemDimens.PaneGap)
        ) {
            val buttons = ((maxWidth - TitleRoom - TitlePadding * 2) / size).toInt()
            val hasAll = buttons >= 5
            val hasBack = buttons >= 3
            Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (hasBack) {
                    RemIconButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        label = "Back",
                        onClick = actions.onBack,
                        enabled = page.canGoBack,
                        size = size,
                        modifier = Modifier.testTag("web_panel_back")
                    )
                }
                if (hasAll) {
                    RemIconButton(
                        icon = if (page.isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                        label = reloadLabel(page),
                        onClick = actions.onReloadOrStop,
                        size = size,
                        modifier = Modifier.testTag("web_panel_reload")
                    )
                }
                WebPanelTitle(panel, page, Modifier.weight(1f).padding(horizontal = TitlePadding))
                if (hasAll) {
                    RemIconButton(
                        icon = Icons.AutoMirrored.Outlined.OpenInNew,
                        label = "Open as a tab",
                        onClick = { actions.options.onOpenAsTab(panel.id) },
                        size = size,
                        modifier = Modifier.testTag("web_panel_as_tab")
                    )
                }
                WebPanelMenu(panel, page, sound, size, hasBack, hasAll, actions)
                RemIconButton(
                    icon = if (covers) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    label = "Hide panel",
                    onClick = actions.onHide,
                    size = size,
                    modifier = Modifier.testTag("web_panel_hide")
                )
            }
        }
    }
}

private fun reloadLabel(page: BrowserTab): String = if (page.isLoading) "Stop loading" else "Reload"

/** The panel's name. On another site, as for a sign-in, that one's: a page there must not pass for the panel's own. */
@Composable
private fun WebPanelTitle(panel: WebPanel, page: BrowserTab, modifier: Modifier = Modifier) {
    val elsewhere = remember(page.url, panel.address) {
        UrlResolver.toSiteDisplay(page.url)?.takeIf { PanelLinks.isElsewhere(page.url, panel.address) }
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!page.isSecure && UrlResolver.isHttpUrl(page.url)) {
            Icon(
                imageVector = Icons.Outlined.LockOpen,
                contentDescription = "Connection is not secure",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = elsewhere ?: panel.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            // The end of an address is what says whose it is
            overflow = if (elsewhere != null) TextOverflow.StartEllipsis else TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }.testTag("web_panel_title")
        )
    }
}

/** The bar's menu, with what the bar itself has no room for on top. */
@Composable
private fun WebPanelMenu(
    panel: WebPanel,
    page: BrowserTab,
    sound: TabSound?,
    size: Dp,
    barHasBack: Boolean,
    barHasAll: Boolean,
    actions: WebPanelActions
) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        RemIconButton(
            icon = Icons.Outlined.MoreVert,
            label = "Panel options",
            onClick = { showMenu = true },
            size = size,
            modifier = Modifier.testTag("web_panel_menu")
        )
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            if (!barHasBack) {
                RemMenuItem(
                    text = { Text("Back") },
                    onClick = {
                        showMenu = false
                        actions.onBack()
                    },
                    enabled = page.canGoBack,
                    modifier = Modifier.testTag("web_panel_menu_back")
                )
            }
            if (!barHasAll) {
                RemMenuItem(
                    text = { Text(reloadLabel(page)) },
                    onClick = {
                        showMenu = false
                        actions.onReloadOrStop()
                    },
                    modifier = Modifier.testTag("web_panel_menu_reload")
                )
            }
            WebPanelOptionItems(panel, page, sound, actions.options, offersTab = !barHasAll, onDismiss = { showMenu = false })
        }
    }
}

/** The dimmed page and toolbar behind a panel that covers them. A tap there puts it away. */
@Composable
internal fun WebPanelScrim(onHide: () -> Unit, modifier: Modifier = Modifier) {
    val hide by rememberUpdatedState(onHide)
    val colors = MaterialTheme.colorScheme
    val shown = remember { Animatable(0f) }
    val fadeIn = RemMotion.defaultEffects<Float>()
    LaunchedEffect(Unit) { shown.animateTo(1f, fadeIn) }
    Box(
        modifier = modifier
            .graphicsLayer { alpha = shown.value }
            .background(colors.scrim.copy(alpha = railScrimAlpha(colors)))
            .pointerInput(Unit) { detectTapGestures { hide() } }
            .semantics {
                contentDescription = "Hide panel"
                onClick {
                    hide()
                    true
                }
            }
            .testTag("web_panel_scrim")
    )
}

/** A drag of the panel's edge, wherever it was taken: how far it is from where it began decides the width. */
@Stable
internal class PanelEdgeDrag(
    /** How wide the panel is shown, in dp: less than it was left where the window has no room. */
    private val width: () -> Float,
    /** Pixels to a dp, below zero where the window is mirrored: the edge is on the panel's left there. */
    private val scale: () -> Float,
    private val onResize: (width: Int) -> Unit,
    private val onEnd: () -> Unit
) : DividerDrag {
    private var from = 0f

    override fun start() {
        from = width()
    }

    override fun move(travel: Float) = onResize((from + travel / scale()).roundToInt())
    override fun end() = onEnd()
}

/**
 * The panel's edge towards the pages, to be dragged as the divider of a split is, by a finger from
 * beside it too ([fingersTakeDivider]). With the keyboard on it the arrow keys move it, Enter gives
 * the panel its first width again and Esc leaves it.
 */
@Composable
internal fun WebPanelEdge(
    panelId: String,
    width: Float,
    drag: PanelEdgeDrag,
    actions: WebPanelActions,
    isHeldByFinger: Boolean,
    onHeldChange: (PointerIcon?) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val outwards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionLeft else Key.DirectionRight
    fun set(width: Float) {
        actions.onResize(panelId, width.roundToInt())
        actions.onKeepWidth()
    }
    fun onKey(event: KeyEvent): Boolean {
        val act: () -> Unit = when (event.key) {
            Key.DirectionLeft, Key.DirectionRight -> { { set(width + if (event.key == outwards) KEY_STEP else -KEY_STEP) } }
            Key.MoveHome -> { { set(WebPanel.MIN_WIDTH.toFloat()) } }
            Key.MoveEnd -> { { set(WebPanel.MAX_WIDTH.toFloat()) } }
            Key.Enter, Key.NumPadEnter -> { { set(WebPanel.DEFAULT_WIDTH.toFloat()) } }
            Key.Escape -> onLeave
            else -> return false
        }
        if (event.type == KeyEventType.KeyDown) act()
        return true
    }
    SplitDivider(
        vertical = true,
        onDragStart = drag::start,
        onDragPx = drag::move,
        onDragEnd = drag::end,
        onReset = { set(WebPanel.DEFAULT_WIDTH.toFloat()) },
        onHeldChange = onHeldChange,
        description = "Edge of the web panel. Drag to resize",
        resetLabel = "Reset the width of the panel",
        tag = "web_panel_edge",
        isMarked = isFocused || isHeldByFinger,
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent(::onKey)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(width, WebPanel.MIN_WIDTH.toFloat()..WebPanel.MAX_WIDTH.toFloat())
                setProgress { set(it); true }
            }
            .focusable()
    )
}

/** How far an arrow key moves the edge, in dp. */
private const val KEY_STEP = 24f
