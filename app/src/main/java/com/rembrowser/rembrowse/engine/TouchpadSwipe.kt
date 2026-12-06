package com.rembrowser.rembrowse.engine

import android.os.Build
import android.view.MotionEvent
import android.view.VelocityTracker
import org.mozilla.geckoview.PanZoomController
import kotlin.math.abs

/** Which way a two-finger swipe navigates. */
enum class SwipeDirection { BACK, FORWARD }

/**
 * What GeckoView says about the touch a swipe started with (`PanZoomController.InputResultDetail`):
 * who handled it ([handled], an `INPUT_RESULT_*`), which ways the scroll container under the
 * fingers can still scroll ([scrollable], `SCROLLABLE_FLAG_*`: a side set means it can still
 * scroll towards that side), and which ways it may hand a scroll on past its edge ([overscroll],
 * `OVERSCROLL_FLAG_*`, from CSS `overscroll-behavior`).
 */
data class PageScroll(val handled: Int, val scrollable: Int, val overscroll: Int)

/**
 * What the page itself says about a touch that started (RemBrowse's page helper, see
 * assets/extensions/page_menu/pageMenu.js): whether a scroll box under the finger, or the page,
 * still has a use for a sideways scroll towards the left ([keepsLeft]) or the right
 * ([keepsRight]), because it can still scroll that way or its `overscroll-behavior-x` stops a
 * scroll at its edge. [x] and [y] are where that touch started, in the page view's pixels: the
 * word comes on its own, a little later, and may be about an earlier touch (a touchscreen tap's,
 * on a busy page), so it is matched to a swipe's press by place.
 */
data class PageSides(val keepsLeft: Boolean, val keepsRight: Boolean, val x: Float, val y: Float)

/** Where a pane's two-finger swipes go: back and forward in the tab it shows. */
interface SwipeNavigation {
    /** Swipes are turned on in Settings. */
    val enabled: Boolean

    /** Settings asks for the other way round: fingers moving left go back. */
    val reverseDirection: Boolean
        get() = false

    /** There is somewhere to go that way. */
    fun canGo(direction: SwipeDirection): Boolean

    fun go(direction: SwipeDirection)
}

/** Shows how far a swipe has gone: the arrow over the page. */
interface SwipeFeedback {
    /**
     * The swipe moved. [progress] is 0 where the swipe was taken from the page and 1 where
     * letting go navigates ([armed]); it can run past 1.
     */
    fun update(direction: SwipeDirection, progress: Float, armed: Boolean)

    /** The fingers lifted, or the swipe was called off; [navigated] when it went back or forward. */
    fun end(navigated: Boolean)
}

/** When a touchpad's two-finger swipe navigates instead of scrolling. Pure, so tested on the JVM. */
object SwipeRules {
    /** How far the fingers go sideways before the swipe can be taken from the page. */
    const val START_DP = 24f

    /** How far they go, in all, before letting go navigates (Chrome on Android: 96 dp). */
    const val ARM_DP = 96f

    /** A flick this fast towards the swipe navigates even before [ARM_DP]... */
    const val FLING_DP_PER_SECOND = 1000f

    /** ...once it has gone this share of the way. */
    const val FLING_MIN_PROGRESS = 0.3f

    /** Sideways must beat up-and-down by this much (desktop Chrome: 2.5). */
    const val HORIZONTAL_RATIO = 2.5f

    /**
     * How long, from the first move the page sees, a swipe waits for the page's own word
     * ([PageSides]) when GeckoView's answer may stand for a scroll box it doesn't name
     * ([mayHideAScrollBox]). Pages the helper can't run in (Firefox's error pages, the PDF
     * viewer) never answer: after this the swipe goes by GeckoView's answer alone.
     */
    const val PAGE_SIDES_WAIT_MS = 150L

    /**
     * How far from a swipe's press the touch the page's word is about may have started and still
     * be that press: the page gives whole CSS pixels, which the helper turns into the view's.
     */
    const val PAGE_SIDES_MATCH_DP = 8f

    /**
     * Moving right is Back, left is Forward. Android's pretend finger for a touchpad scroll moves
     * the way the page scrolls, not always the way the fingers do: with the touchpad's reverse
     * scrolling (`Settings.System` `touchpad_natural_scrolling` = 0) it moves against them. The
     * navigator turns its movement into the fingers' before choosing where to go, and uses it as
     * it comes to ask the page (BACK there meaning the page would slide right, to show what is
     * to its left).
     */
    fun directionOf(dx: Float): SwipeDirection = if (dx > 0f) SwipeDirection.BACK else SwipeDirection.FORWARD

    /**
     * Whether the page leaves a sideways swipe alone, so it can navigate. [direction] is in the
     * page's terms ([directionOf] of the pretend finger): BACK when the page would slide right to
     * show what is to its left. As
     * in Chrome: only a scroll the page can't use. The scroll container under the fingers (the
     * page itself, or an inner one such as a chat's message list) must be at its edge that way,
     * and must let a scroll go on past it (`overscroll-behavior-x` not `contain` or `none`).
     * Gecko fills both in for the results it works out for a touch, handled or not
     * (APZInputBridge.cpp); a page with `touch-action: none` there reports no overscroll, so
     * maps keep the gesture. Unknown or ignored results keep it too.
     *
     * Gecko does not always name the container under the fingers: for an inner one that can't
     * scroll down, such as a row of cards that scrolls sideways, it reports the page in its place
     * (HANDLED, with the page's flags: Gecko's answers are made for a dynamic toolbar and
     * pull-to-refresh, which only care about scrolling down and up). Such an answer is checked
     * against the page's own word too ([mayHideAScrollBox], [pageSidesLeaveSwipe]).
     *
     * Known limits, as Gecko reports only the container under the fingers: a page that turns
     * off swipe navigation only on its root (`overscroll-behavior-x: none`) may still navigate
     * over an inner list when the page's own word doesn't come in time, a zoomed-in page goes back
     * instead of panning sideways when the fingers are over an inner list, and a page whose
     * script takes touches itself (`preventDefault`, a carousel with `touch-action: pan-y`) can
     * lose a swipe to navigation. Chrome navigates in the last case too, as it never hands
     * touchpad swipes to a page's touch handlers. The page's own word covers only the top page,
     * outside closed shadow roots: a row inside a frame (an embed) or inside a closed shadow root
     * goes by GeckoView's answer alone, as before the word was asked for. Settings turns swipes
     * off.
     */
    fun pageLeavesSwipe(scroll: PageScroll, direction: SwipeDirection): Boolean {
        val towards = when (direction) {
            // Back shows what is to the left: the container must not be able to scroll left
            SwipeDirection.BACK -> PanZoomController.SCROLLABLE_FLAG_LEFT
            SwipeDirection.FORWARD -> PanZoomController.SCROLLABLE_FLAG_RIGHT
        }
        if (scroll.scrollable and towards != 0) return false
        return when (scroll.handled) {
            // Nothing there scrolls (UNHANDLED), or the page or an inner container does
            PanZoomController.INPUT_RESULT_UNHANDLED,
            PanZoomController.INPUT_RESULT_HANDLED,
            PanZoomController.INPUT_RESULT_HANDLED_CONTENT ->
                scroll.overscroll and PanZoomController.OVERSCROLL_FLAG_HORIZONTAL != 0
            else -> false
        }
    }

    /**
     * Whether GeckoView's answer may stand for a scroll box under the fingers that it doesn't
     * name: an answer naming the page (HANDLED) is also what Gecko gives for an inner box that
     * can't scroll down, in the page's place (APZInputBridge.cpp, UpdateForTouchEvent).
     */
    fun mayHideAScrollBox(scroll: PageScroll): Boolean = scroll.handled == PanZoomController.INPUT_RESULT_HANDLED

    /**
     * Whether the page's own word leaves a sideways swipe alone: nothing under the finger has a
     * use for a scroll that way. [direction] is in the page's terms, as for [pageLeavesSwipe].
     */
    fun pageSidesLeaveSwipe(sides: PageSides, direction: SwipeDirection): Boolean = when (direction) {
        // Back shows what is to the left: nothing may still scroll left
        SwipeDirection.BACK -> !sides.keepsLeft
        SwipeDirection.FORWARD -> !sides.keepsRight
    }

    /**
     * A touchpad's two-finger scroll starting: Android reports it as one pretend finger on a
     * mouse source, pressed without a button. A pinch starts the same way; Android 14 and later
     * classify it, and an older one shows it with a second finger, which hands the gesture back.
     */
    fun isTwoFingerScrollStart(down: MotionEvent): Boolean {
        if (!TouchpadInputFilter.isTouchpadFinger(down)) return false
        if (down.buttonState != 0 || down.pointerCount != 1) return false
        return !(Build.VERSION.SDK_INT >= 34 && down.classification == MotionEvent.CLASSIFICATION_PINCH)
    }
}

/**
 * Turns a touchpad's two-finger sideways swipe on a page into Back or Forward, as Chrome does:
 * only when the page has nothing to scroll that way (see [SwipeRules.pageLeavesSwipe]) and the
 * tab has somewhere to go. The swipe's press goes to GeckoView with
 * `onTouchEventForDetailResult`, which says how the page handles it, possibly a few moves later;
 * when that answer may stand for a scroll box it doesn't name, the page's own word
 * ([onPageSides]) is waited for too, for a while. Until they are known, and once the page keeps
 * the gesture, every event goes on to the page as before. When the swipe is taken, the page gets
 * a cancel and nothing more of that gesture, and [feedback] shows the arrow. Up-and-down scrolling, pinches, clicks and the touchscreen never
 * reach the swipe logic.
 *
 * One per page view, after [TouchpadInputFilter] (so a resting pair of fingers has already been
 * held back). Main thread only.
 */
class TouchpadSwipeNavigator(
    private val density: Float,
    private val touchSlopPx: Float,
    /** Hands the press to the page and calls back with how it was handled (later, on this thread). */
    private val sendDown: (down: MotionEvent, result: (PageScroll) -> Unit) -> Unit,
    private val feedback: SwipeFeedback? = null,
    /** A tick when letting go would navigate. */
    private val haptic: () -> Unit = {},
    private val isSwipeStart: (MotionEvent) -> Boolean = SwipeRules::isTwoFingerScrollStart,
    /**
     * Android's pretend finger moves with the fingers on the pad (natural scrolling, the
     * default); false when the touchpad's reverse scrolling is on, and it moves against them.
     */
    private val fingersMoveWithPage: () -> Boolean = { true }
) {
    /** Where swipes go; null leaves every gesture to the page. */
    var navigation: SwipeNavigation? = null

    private enum class Mode {
        /** Not a swipe: everything goes to the page. */
        OFF,

        /** Could become a swipe: still going to the page while the fingers and the page decide. */
        UNDECIDED,

        /** Decided for the page: everything goes to it until the fingers lift. */
        PAGE,

        /** Taken: nothing goes to the page; the arrow follows the fingers. */
        SWIPING
    }

    private var mode = Mode.OFF
    private var gesture = 0
    private var downX = 0f

    /** 1 when the pretend finger moves the way the fingers do, -1 when against them. */
    private var fingerSign = 1f
    private var downY = 0f
    private var pageScroll: PageScroll? = null
    private var pageSides: PageSides? = null

    /** When the page saw the first move, by event time; -1 before. */
    private var firstMoveTime = -1L

    /**
     * How far along the swipe could first have been taken, had it not waited for the page's word
     * ([PageSides]); -1 while it hasn't waited. Progress counts from there, as it did before the
     * wait, so waiting never makes a swipe longer.
     */
    private var waitedFromPx = -1f

    private var direction = SwipeDirection.BACK
    private var takenAtPx = 0f
    private var armed = false
    private var velocity: VelocityTracker? = null

    /** Takes [event] as the page view would and gives [forward] what the page should still see. */
    fun handle(event: MotionEvent, forward: (MotionEvent) -> Unit) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // A swipe whose lift never came is called off
            if (mode == Mode.SWIPING) feedback?.end(navigated = false)
            release()
            val nav = navigation
            if (nav != null && nav.enabled && isSwipeStart(event)) {
                mode = Mode.UNDECIDED
                fingerSign = (if (fingersMoveWithPage()) 1f else -1f) * (if (nav.reverseDirection) -1f else 1f)
                downX = event.x
                downY = event.y
                val id = ++gesture
                velocity = VelocityTracker.obtain().also { it.addMovement(event) }
                sendDown(event) { scroll -> if (id == gesture) pageScroll = scroll }
            } else {
                forward(event)
            }
            return
        }

        when (mode) {
            Mode.OFF, Mode.PAGE -> forward(event)
            Mode.UNDECIDED -> undecided(event, forward)
            Mode.SWIPING -> swiping(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
        }
    }

    private fun undecided(event: MotionEvent, forward: (MotionEvent) -> Unit) {
        velocity?.addMovement(event)
        // A flick can lift while the page's word is still awaited, always on pages the helper
        // can't run in: it is decided then, by what is known, as it was before the wait
        val lifting = event.actionMasked == MotionEvent.ACTION_UP && waitedFromPx >= 0
        if (event.actionMasked != MotionEvent.ACTION_MOVE && !lifting) {
            // A second finger (a pinch) makes it the page's; a lift before anything was decided
            // was the page's all along
            mode = Mode.PAGE
            forward(event)
            return
        }
        if (firstMoveTime < 0) firstMoveTime = event.eventTime
        val dx = event.x - downX
        val dy = event.y - downY
        val across = abs(dx)
        val upDown = abs(dy)
        when {
            upDown > touchSlopPx && across < SwipeRules.HORIZONTAL_RATIO * upDown -> {
                mode = Mode.PAGE
                forward(event)
            }
            across >= SwipeRules.START_DP * density && across >= SwipeRules.HORIZONTAL_RATIO * upDown -> {
                // Where the page would scroll, and where the fingers say to go
                val pageWay = SwipeRules.directionOf(dx)
                val towards = SwipeRules.directionOf(dx * fingerSign)
                val scroll = pageScroll
                val nav = navigation
                val sides = pageSides
                when {
                    // Not known yet: the page has the moves until it is
                    scroll == null -> forward(event)
                    nav == null || !SwipeRules.pageLeavesSwipe(scroll, pageWay) || !nav.canGo(towards) -> {
                        mode = Mode.PAGE
                        forward(event)
                    }
                    // GeckoView may have named the page in place of a scroll box under the
                    // fingers: the page's own word is waited for, a while
                    sides == null && SwipeRules.mayHideAScrollBox(scroll) && !lifting &&
                        event.eventTime - firstMoveTime < SwipeRules.PAGE_SIDES_WAIT_MS -> {
                        if (waitedFromPx < 0) waitedFromPx = across
                        forward(event)
                    }
                    sides != null && !SwipeRules.pageSidesLeaveSwipe(sides, pageWay) -> {
                        mode = Mode.PAGE
                        forward(event)
                    }
                    else -> {
                        takeOver(event, towards, if (waitedFromPx >= 0) waitedFromPx else across, forward)
                        // The lift itself then ends the swipe: a flick navigates
                        if (lifting) swiping(event, tracked = true)
                    }
                }
            }
            else -> forward(event)
        }
    }

    private fun takeOver(event: MotionEvent, towards: SwipeDirection, across: Float, forward: (MotionEvent) -> Unit) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        try {
            forward(cancel)
        } finally {
            cancel.recycle()
        }
        mode = Mode.SWIPING
        direction = towards
        // Counted from here, so a swipe GeckoView answered for late still starts at no progress
        takenAtPx = across
        armed = false
        feedback?.update(towards, 0f, armed = false)
    }

    /** [tracked] when [event] is already in [velocity]. */
    private fun swiping(event: MotionEvent, tracked: Boolean = false) {
        if (!tracked) velocity?.addMovement(event)
        // Along the swipe, in the pretend finger's movement
        val sign = (if (direction == SwipeDirection.BACK) 1f else -1f) * fingerSign
        val travel = (event.x - downX) * sign
        val progress = ((travel - takenAtPx) / ((SwipeRules.ARM_DP - SwipeRules.START_DP) * density))
            .coerceAtLeast(0f)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val nowArmed = progress >= 1f
                if (nowArmed && !armed) haptic()
                armed = nowArmed
                feedback?.update(direction, progress, armed)
            }
            MotionEvent.ACTION_UP -> {
                val speed = velocity?.run {
                    computeCurrentVelocity(1000)
                    xVelocity * sign
                } ?: 0f
                val flung = speed >= SwipeRules.FLING_DP_PER_SECOND * density &&
                    progress >= SwipeRules.FLING_MIN_PROGRESS
                val go = progress >= 1f || flung
                // Ended first, so the arrow is on its way out when the page changes
                feedback?.end(navigated = go)
                if (go) navigation?.go(direction)
            }
            MotionEvent.ACTION_CANCEL -> feedback?.end(navigated = false)
            // A finger added or lifted: still this swipe
            else -> Unit
        }
    }

    /**
     * The page's own word on a touch that started ([PageSides]), from its helper. Kept only while
     * the swipe is still undecided, and only when it is about the swipe's press, by where that
     * touch started: a word that comes later, or about another touch (a touchscreen's), changes
     * nothing.
     */
    fun onPageSides(sides: PageSides) {
        if (mode != Mode.UNDECIDED) return
        val near = SwipeRules.PAGE_SIDES_MATCH_DP * density
        if (abs(sides.x - downX) <= near && abs(sides.y - downY) <= near) pageSides = sides
    }

    /** Calls off a swipe in progress (the page went away): the arrow leaves, nothing navigates. */
    fun cancel() {
        if (mode == Mode.SWIPING) feedback?.end(navigated = false)
        release()
    }

    private fun release() {
        mode = Mode.OFF
        pageScroll = null
        pageSides = null
        firstMoveTime = -1L
        waitedFromPx = -1f
        armed = false
        velocity?.recycle()
        velocity = null
    }
}
