package com.rembrowser.rembrowse.ui.components

import android.provider.Settings
import android.view.ViewTreeObserver
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.PermissionRequest
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.ui.theme.RemMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * How long the card's answers ignore input after a request appears in it, so a click or tap
 * aimed at the page just before the card came up cannot answer it (click-jacking).
 */
internal const val PermissionActionDelayMillis = 500L

/** The card's widest; on a narrower pane it takes the pane's width less the insets. */
private val PromptMaxWidth = 400.dp

/** The space between the card and the find bar above it. */
private val PromptGap = 8.dp

/** How the answers look when a wait starts: dimmed, as disabled controls are. */
private const val ActionsWaitingAlpha = 0.38f

/**
 * As far as the answers fade during the wait. Short of full, so they only look ready once they
 * are, whatever the system's animation speed; then they finish fading in.
 */
private const val ActionsAlmostReadyAlpha = 0.7f

/** How far the answers may move on screen (layout rounding, say) without starting the wait again. */
private val ActionsMoveSlack = 4.dp

/**
 * The permission question of the page shown in this pane, if its tab has one waiting: a card
 * that hangs from the pane's top-start corner, where a desktop browser hangs its bubble under
 * the site's padlock. It sits beside the find bar when the pane is wide enough for both, and
 * slides below it otherwise. Call it from the pane's own box, like the find bar.
 *
 * Keyboard focus is never moved into the card, so a key meant for the page cannot answer it.
 *
 * @param request the oldest request of this pane's tab, or null.
 * @param findBarOpen whether this pane's find bar is showing.
 * @param onAnswer answers a request (BrowserViewModel.answerPermission).
 * @param onReturnFocus called when an answer was given with keyboard focus in the card, which
 *   then leaves; focus should go back to the page.
 */
@Composable
fun BoxScope.PermissionPromptOverlay(
    request: PermissionRequest?,
    findBarOpen: Boolean,
    onAnswer: (requestId: String, answer: PermissionAnswer) -> Unit,
    onReturnFocus: () -> Unit = {}
) {
    // What was last shown here, so the card can still be drawn while it animates away
    var shown by remember { mutableStateOf<PermissionRequest?>(null) }
    if (request != null) shown = request
    val reduceMotion = rememberReduceMotion()

    PaneCardOverlay(visible = request != null, findBarOpen = findBarOpen, reduceMotion = reduceMotion) { cardModifier, room ->
        shown?.let { current ->
            PermissionPromptCard(
                request = current,
                onAnswer = onAnswer,
                onReturnFocus = onReturnFocus,
                reduceMotion = reduceMotion,
                modifier = cardModifier.heightIn(max = room)
            )
        }
    }
}

/**
 * The place of a card that asks the user something about the page in this pane, and how it comes
 * and goes there (see [PermissionPromptOverlay]). [card] takes the modifier that gives it its width,
 * and the height there is for it.
 */
@Composable
internal fun BoxScope.PaneCardOverlay(
    visible: Boolean,
    findBarOpen: Boolean,
    reduceMotion: Boolean,
    card: @Composable AnimatedVisibilityScope.(modifier: Modifier, room: Dp) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.matchParentSize()) {
        // Beside the find bar only if both fit at full width; the card never changes width
        val besideFindBar = !findBarOpen ||
            maxWidth >= FindBarInset * 2 + PromptMaxWidth + PromptGap + FindBarMaxWidth
        val restsAt = if (besideFindBar) FindBarInset else FindBarInset + FindBarHeight + PromptGap
        val top by animateDpAsState(
            targetValue = restsAt,
            animationSpec = if (reduceMotion) snap() else RemMotion.defaultSpatial(),
            label = "permissionPromptTop"
        )
        AnimatedVisibility(
            visible = visible,
            enter = if (reduceMotion) {
                EnterTransition.None
            } else {
                slideInVertically(RemMotion.defaultSpatial()) { -it / 4 } + fadeIn(RemMotion.defaultEffects())
            },
            exit = if (reduceMotion) {
                ExitTransition.None
            } else {
                slideOutVertically(RemMotion.fastSpatial()) { -it / 4 } + fadeOut(RemMotion.fastEffects())
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(0, top.roundToPx()) }
                .padding(horizontal = FindBarInset)
        ) {
            card(
                Modifier.width(min(PromptMaxWidth, maxWidth - FindBarInset * 2).coerceAtLeast(0.dp)),
                (maxHeight - restsAt - FindBarInset).coerceAtLeast(0.dp)
            )
        }
    }
}

/**
 * The card itself: what the site wants, Block, Allow this time (camera, microphone, location and
 * the local network only) and Allow, and a close button that refuses this request without
 * remembering anything. Esc closes it too while keyboard focus is in it.
 *
 * A request that follows another in the same card crossfades in, and every new request holds
 * its answers back for [PermissionActionDelayMillis].
 */
@Composable
fun PermissionPromptCard(
    request: PermissionRequest,
    onAnswer: (requestId: String, answer: PermissionAnswer) -> Unit,
    modifier: Modifier = Modifier,
    onReturnFocus: () -> Unit = {},
    reduceMotion: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    var focusInside by remember { mutableStateOf(false) }
    val answer = { id: String, given: PermissionAnswer ->
        onAnswer(id, given)
        if (focusInside) onReturnFocus()
    }

    Surface(
        modifier = modifier
            .onFocusChanged { focusInside = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Escape) {
                    // Both halves of the press are taken, so the release reaches nothing else
                    if (event.type == KeyEventType.KeyDown) answer(request.id, PermissionAnswer.DISMISS)
                    true
                } else {
                    false
                }
            }
            .testTag("permission_prompt"),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 6.dp
    ) {
        val fadeInSpec = RemMotion.defaultEffects<Float>()
        val fadeOutSpec = RemMotion.fastEffects<Float>()
        AnimatedContent(
            targetState = request,
            contentKey = { it.id },
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    // The old request leaves quicker than the new one arrives
                    fadeIn(fadeInSpec) togetherWith fadeOut(fadeOutSpec)
                }.using(SizeTransform(clip = false))
            },
            label = "permissionPromptContent"
        ) { current ->
            PromptContent(
                request = current,
                onAnswer = { given -> answer(current.id, given) },
                reduceMotion = reduceMotion,
                // A request that follows another fades in; its wait starts once it is all there
                appearing = transition.currentState != EnterExitState.Visible
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromptContent(
    request: PermissionRequest,
    onAnswer: (PermissionAnswer) -> Unit,
    reduceMotion: Boolean,
    appearing: Boolean
) {
    val colors = MaterialTheme.colorScheme

    // Each request's answers ignore taps until they have been on screen, in one place, for
    // PermissionActionDelayMillis (see ActionGuard)
    val guard = rememberActionGuard(request.id, reduceMotion, appearing)
    val answerWhenArmed = { given: PermissionAnswer -> if (guard.takesTap()) onAnswer(given) }

    AnswersInSight(contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 12.dp), question = {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(40.dp)
                    .background(colors.tertiaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                // Decorative: the words beside it say what is asked
                Icon(
                    imageVector = permissionIcon(request.kinds),
                    contentDescription = null,
                    tint = colors.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 8.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .testTag("permission_prompt_message")
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface)) {
                            append(request.displayHost)
                        }
                        append(" wants to")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text = permissionAskText(request.kinds, request.embeddedHost),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            RemIconButton(
                icon = Icons.Outlined.Close,
                label = "Not now (Esc)",
                onClick = { onAnswer(PermissionAnswer.DISMISS) },
                size = 32.dp,
                iconSize = 18.dp,
                modifier = Modifier.testTag("permission_dismiss")
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp)
                .guardedBy(guard),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(
                onClick = { answerWhenArmed(PermissionAnswer.BLOCK) },
                modifier = Modifier.testTag("permission_block")
            ) { Text("Block") }
            if (request.offersAllowOnce) {
                TextButton(
                    onClick = { answerWhenArmed(PermissionAnswer.ALLOW_ONCE) },
                    modifier = Modifier.testTag("permission_allow_once")
                ) { Text("Allow this time") }
            }
            PrimaryDialogButton(
                label = "Allow",
                onClick = { answerWhenArmed(PermissionAnswer.ALLOW) },
                modifier = Modifier.testTag("permission_allow")
            )
        }
    }
}

/**
 * Tells of every press that begins in a pane, on the page or on what lies over it, before either
 * hears of it. The pane has [tellsOfPresses] and gives it to its overlays, for an [ActionGuard].
 */
internal class PanePresses {
    private val listeners = mutableSetOf<() -> Unit>()

    fun add(listener: () -> Unit) {
        listeners += listener
    }

    fun remove(listener: () -> Unit) {
        listeners -= listener
    }

    fun tell() = listeners.toList().forEach { it() }
}

/** The presses in the pane around this; null outside of one. */
internal val LocalPanePresses = staticCompositionLocalOf<PanePresses?> { null }

/** Whether something in the same window lies over the panes and their cards: the tab switcher, or the rail opened over the page. */
internal val LocalPanesCovered = compositionLocalOf { false }

/**
 * Counts what has gone from over the panes without having taken the window's focus: the address
 * bar's list or menu, a notice at the bottom of the window, Android's toolbar for selected text. A
 * card beside one can be answered meanwhile, so none is [LocalPanesCovered]. But the second tap of
 * a double tap that closes it lands on what was behind, and an [ActionGuard] has to wait anew.
 */
internal object GoneFromPanes {
    var count = 0
        private set

    fun note() {
        count++
    }
}

/** Counts what calls this once it has gone; see [GoneFromPanes]. */
@Composable
internal fun NotesItsGoing() = DisposableEffect(Unit) { onDispose(GoneFromPanes::note) }

/** Tells [presses] of each finger, mouse button or pen that goes down here, and takes none of them. */
internal fun Modifier.tellsOfPresses(presses: PanePresses): Modifier = pointerInput(presses) {
    awaitPointerEventScope {
        while (true) {
            if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) presses.tell()
        }
    }
}

/**
 * The [ActionGuard] of what is asked about [subject], which waits anew for each. While it is still
 * [appearing] (fading in) the wait doesn't begin, nor while something lies in front of it: another
 * window, or what [LocalPanesCovered] tells of. A page can put its own list or question there, and
 * the second tap of a double tap that closes it lands on what was behind. So it begins again when
 * something without the focus has gone from there, too ([GoneFromPanes]). The actions take
 * [guardedBy], and each asks [ActionGuard.takesTap] first.
 */
@Composable
internal fun rememberActionGuard(subject: Any, reduceMotion: Boolean, appearing: Boolean = false): ActionGuard {
    val scope = rememberCoroutineScope()
    val slackPx = with(LocalDensity.current) { ActionsMoveSlack.toPx() }
    val readySpec = RemMotion.fastEffects<Float>()
    val guard = remember(subject) { ActionGuard(scope, reduceMotion, slackPx, readySpec) }
    val inSight = !appearing && LocalWindowInfo.current.isWindowFocused && !LocalPanesCovered.current
    LaunchedEffect(guard, inSight) { if (inSight) guard.onInSight() else guard.onOutOfSight() }
    // Every frame the window draws, the answers are looked for where they are now: a move of
    // something around them (the card sliding below the find bar) is not reported otherwise
    val view = LocalView.current
    val presses = LocalPanePresses.current
    DisposableEffect(guard, view, presses) {
        val onPressInPane = guard::onPressInPane
        presses?.add(onPressInPane)
        val observer = view.viewTreeObserver
        val onPreDraw = ViewTreeObserver.OnPreDrawListener {
            guard.checkPosition()
            true
        }
        observer.addOnPreDrawListener(onPreDraw)
        onDispose {
            presses?.remove(onPressInPane)
            (observer.takeIf { it.isAlive } ?: view.viewTreeObserver).removeOnPreDrawListener(onPreDraw)
        }
    }
    return guard
}

/** Tells [guard] where these actions are drawn and when they are pressed, and dims them while it holds them back. */
internal fun Modifier.guardedBy(guard: ActionGuard): Modifier = this
    .onGloballyPositioned { guard.onPlaced(it) }
    .drawWithContent {
        drawContent()
        guard.onDrawn()
    }
    .graphicsLayer { alpha = guard.displayAlpha }
    .onPreviewKeyEvent { guard.holdsBack(it) }
    .pointerInput(guard) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            guard.onPress()
            try {
                // In the last pass: the action hears of the release before that
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed })
            } finally {
                // Compose drops a gesture without a word when the display's density changes in it
                guard.onRelease()
            }
        }
    }

/**
 * Keeps a request's answers from taking a tap or click aimed at something else (click-jacking):
 * they ignore input until they have been drawn, fully faded in, with nothing in front of them, and
 * left in the same place on screen for [PermissionActionDelayMillis]. Drawn, not composed: a card
 * can be composed some frames before anyone sees it. Any move of more than [ActionsMoveSlack] (the
 * find bar opening above the card, the pane resized, a fullscreen page ending, the answers wrapping
 * differently) starts the wait again, so answers that jump under the pointer cannot be hit at once.
 * Where they are is looked at after layout, on every frame the window draws, and at the tap itself.
 * So is whether something has gone from in front of them that took no focus ([GoneFromPanes]).
 *
 * So does any press in the pane while they wait ([PanePresses]), on the page beside the card too:
 * a page that has the user tap as fast as they can knows about where the answers come up, and one
 * tap of many lands on them sooner or later. They wait until nothing was pressed for that long.
 *
 * Meanwhile the answers are dimmed, and fade only part of the way in, so they look ready only
 * once they are. The wait is real time, whatever the system's animation speed.
 */
@Stable
internal class ActionGuard(
    private val scope: CoroutineScope,
    private val reduceMotion: Boolean,
    private val slackPx: Float,
    /** How the answers fade the rest of the way in once they take input. */
    private val readySpec: FiniteAnimationSpec<Float>
) {
    /** Whether the wait is over. [takesTap] also makes sure the answers have not moved since. */
    var armed by mutableStateOf(false)
        private set

    private val alpha = Animatable(ActionsWaitingAlpha)

    /**
     * The answers' opacity, read in their graphics layer. Never full while they ignore input,
     * also in the frame a move restarts the wait, before the fade is set back.
     */
    val displayAlpha: Float
        get() = if (armed) alpha.value else minOf(alpha.value, ActionsAlmostReadyAlpha)

    private var inSight = false
    private var drawn = false

    /** The answers' place in the layout, and where they were in the window when the wait began. */
    private var coordinates: LayoutCoordinates? = null
    private var waitStartedAt: Rect? = null
    private var wait: Job? = null

    /** How much had gone from over the panes when the wait began. */
    private var goneBefore = 0

    /** Where the answers are in the window now, or null before they are laid out. */
    private val bounds: Rect?
        get() = coordinates?.takeIf { it.isAttached }?.boundsInWindow()

    /** The content's own fade-in (a request following another) is over, or what lay in front of it has gone. */
    fun onInSight() {
        inSight = true
        if (drawn && waitStartedAt == null) restart()
    }

    /** It fades in still, or something lies in front of it. A press going on by then doesn't answer: nothing is armed before the next [restart]. */
    fun onOutOfSight() {
        inSight = false
        waitStartedAt = null
        armed = false
        wait?.cancel()
        wait = scope.launch { alpha.snapTo(ActionsWaitingAlpha) }
    }

    fun onDrawn() {
        drawn = true
        if (inSight && waitStartedAt == null) restart() else checkPosition()
    }

    fun onPlaced(layoutCoordinates: LayoutCoordinates) {
        coordinates = layoutCoordinates
        checkPosition()
    }

    /** Starts the wait again if the answers moved since it began, or something went from in front of them. */
    fun checkPosition() {
        val from = waitStartedAt ?: return
        val now = bounds ?: return
        // A press going on began beside what has gone, so it was meant for the answers
        val hasGone = GoneFromPanes.count != goneBefore && press == null
        goneBefore = GoneFromPanes.count
        if (hasGone || from.movedBeyond(now, slackPx)) restart()
    }

    /** Whether the press going on now may answer as it ends; null while there is none. */
    private var press: Boolean? = null

    fun onPress() {
        checkPosition()
        press = armed
    }

    fun onRelease() {
        press = null
    }

    /** Something was pressed in the pane, here or on the page. The answers hear of it after this. */
    fun onPressInPane() {
        if (!armed) waitAgain()
    }

    /**
     * Whether [event] is kept from the answers: a key pressed too early, which counts as it is let
     * go, however long that takes, and the repeats of a held one, which they would take for a press.
     */
    fun holdsBack(event: KeyEvent): Boolean {
        if (!event.isPress()) return false
        if (event.nativeKeyEvent.repeatCount > 0) return true
        checkPosition()
        if (!armed) waitAgain()
        return !armed
    }

    /**
     * Whether a tap now may answer: the wait is over and the answers are still where it began. A
     * page can guess when they come up. So a press, which counts as it ends, must have begun after
     * the wait as well, or the page could ask the user to press and hold.
     */
    fun takesTap(): Boolean {
        checkPosition()
        val takes = armed && press != false
        if (!takes) waitAgain()
        return takes
    }

    /** The wait from its start, unless it can't begin yet. */
    private fun waitAgain() {
        if (waitStartedAt != null) restart()
    }

    private fun restart() {
        if (press != null) press = false
        waitStartedAt = bounds ?: Rect.Zero
        goneBefore = GoneFromPanes.count
        // At once, not in the coroutine: a tap in this same frame must already be ignored
        armed = false
        wait?.cancel()
        wait = scope.launch {
            alpha.snapTo(ActionsWaitingAlpha)
            if (!reduceMotion) {
                launch {
                    alpha.animateTo(
                        ActionsAlmostReadyAlpha,
                        tween(PermissionActionDelayMillis.toInt(), easing = LinearEasing)
                    )
                }
            }
            delay(PermissionActionDelayMillis)
            armed = true
            if (reduceMotion) alpha.snapTo(1f) else alpha.animateTo(1f, readySpec)
        }
    }
}

/** Whether any edge of this rectangle and [other] are more than [slack] apart. */
private fun Rect.movedBeyond(other: Rect, slack: Float): Boolean =
    abs(left - other.left) > slack || abs(top - other.top) > slack ||
        abs(right - other.right) > slack || abs(bottom - other.bottom) > slack

/** The outlined icon for what a request asks for; camera wins when both camera and microphone are asked. */
internal fun permissionIcon(kinds: Set<SitePermissionKind>): ImageVector = when {
    SitePermissionKind.CAMERA in kinds -> Icons.Outlined.Videocam
    SitePermissionKind.MICROPHONE in kinds -> Icons.Outlined.Mic
    else -> kinds.firstOrNull()?.icon ?: Icons.Outlined.Videocam
}

/** The outlined icon for one kind, as Settings lists it. */
internal val SitePermissionKind.icon: ImageVector
    get() = when (this) {
        SitePermissionKind.CAMERA -> Icons.Outlined.Videocam
        SitePermissionKind.MICROPHONE -> Icons.Outlined.Mic
        SitePermissionKind.LOCATION -> Icons.Outlined.LocationOn
        SitePermissionKind.NOTIFICATIONS -> Icons.Outlined.Notifications
        SitePermissionKind.PROTECTED_CONTENT -> Icons.Outlined.SmartDisplay
        SitePermissionKind.STORAGE_ACCESS -> Icons.Outlined.Cookie
        SitePermissionKind.LOCAL_NETWORK -> Icons.Outlined.Router
        SitePermissionKind.LOCAL_DEVICE -> Icons.Outlined.Devices
    }

/**
 * What the site wants, as the second line of the card: "Use your camera and microphone",
 * "Know your location", "Connect to devices on your local network", or for cookies
 * "Let **embedded.example** use its cookies on this site".
 */
internal fun permissionAskText(kinds: Set<SitePermissionKind>, embeddedHost: String?): AnnotatedString {
    val boldHost = SpanStyle(fontWeight = FontWeight.SemiBold)
    val phrases = buildList {
        val camera = SitePermissionKind.CAMERA in kinds
        val microphone = SitePermissionKind.MICROPHONE in kinds
        when {
            camera && microphone -> add(AnnotatedString("use your camera and microphone"))
            camera -> add(AnnotatedString("use your camera"))
            microphone -> add(AnnotatedString("use your microphone"))
        }
        if (SitePermissionKind.LOCATION in kinds) add(AnnotatedString("know your location"))
        if (SitePermissionKind.NOTIFICATIONS in kinds) add(AnnotatedString("show notifications"))
        if (SitePermissionKind.PROTECTED_CONTENT in kinds) add(AnnotatedString("play protected content (DRM)"))
        if (SitePermissionKind.LOCAL_NETWORK in kinds) add(AnnotatedString("connect to devices on your local network"))
        if (SitePermissionKind.LOCAL_DEVICE in kinds) add(AnnotatedString("connect to apps and services on this device"))
        if (SitePermissionKind.STORAGE_ACCESS in kinds) {
            add(
                buildAnnotatedString {
                    append("let ")
                    if (embeddedHost != null) {
                        withStyle(boldHost) { append(embeddedHost) }
                    } else {
                        append("an embedded site")
                    }
                    append(" use its cookies on this site")
                }
            )
        }
    }
    return buildAnnotatedString {
        phrases.forEachIndexed { index, phrase ->
            when {
                index == 0 -> Unit
                index == phrases.lastIndex -> append(" and ")
                else -> append(", ")
            }
            if (index == 0 && phrase.isNotEmpty()) {
                append(phrase.text.take(1).uppercase())
                append(phrase.subSequence(1, phrase.length))
            } else {
                append(phrase)
            }
        }
    }
}

/** What a decision in Settings is about: "Camera", "Cookies for embedded.example". */
internal fun sitePermissionLabel(kind: SitePermissionKind, embeddedHost: String?): String = when (kind) {
    SitePermissionKind.CAMERA -> "Camera"
    SitePermissionKind.MICROPHONE -> "Microphone"
    SitePermissionKind.LOCATION -> "Location"
    SitePermissionKind.NOTIFICATIONS -> "Notifications"
    SitePermissionKind.PROTECTED_CONTENT -> "Protected content"
    SitePermissionKind.STORAGE_ACCESS -> if (embeddedHost != null) "Cookies for $embeddedHost" else "Cookies for embedded sites"
    SitePermissionKind.LOCAL_NETWORK -> "Devices on your local network"
    SitePermissionKind.LOCAL_DEVICE -> "Apps and services on this device"
}

