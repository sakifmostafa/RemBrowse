package com.rembrowser.rembrowse.engine

import android.view.InputDevice
import android.view.MotionEvent
import org.mozilla.geckoview.PanZoomController
import kotlin.math.abs

/** What pulling a pane's page down does: it loads the page again. */
interface PullAction {
    /** Pulling is turned on in Settings, and there is something to reload. */
    val enabled: Boolean

    fun reload()
}

/** Shows how far a page was pulled: the arrow at its top. */
interface PullFeedback {
    /**
     * The finger moved. [progress] is 0 where the pull was taken from the page and 1 where
     * letting go reloads ([armed]); it can run past 1.
     */
    fun update(progress: Float, armed: Boolean)

    /** The finger lifted, or the pull was called off; [reloads] when the page is loaded again. */
    fun end(reloads: Boolean)
}

/** When a finger pulling a page down reloads it instead of scrolling it. Pure, so tested on the JVM. */
object PullRules {
    /** How far the finger goes, once the pull is taken from the page, before letting go reloads (as in Android's own lists). */
    const val ARM_DP = 128f

    /** Down must beat sideways by this much. */
    const val DOWN_RATIO = 2f

    /** One finger on a touchscreen. A touchpad scrolls with a pretend finger, and a pen draws. */
    fun isPullStart(down: MotionEvent): Boolean =
        down.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) && down.pointerCount == 1 &&
            down.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER

    /**
     * Whether the page has no use for a pull, by what the engine says of the touch it started
     * with: the page is at its top, lets a scroll go on past it (`overscroll-behavior-y` not
     * `contain` or `none`, `touch-action` not `none`), and neither its script nor a scroll box in
     * it takes the touch. These answers of the engine are made for this very gesture.
     */
    fun pageLeavesPull(scroll: PageScroll): Boolean = when (scroll.handled) {
        PanZoomController.INPUT_RESULT_UNHANDLED, PanZoomController.INPUT_RESULT_HANDLED ->
            scroll.scrollable and PanZoomController.SCROLLABLE_FLAG_TOP == 0 &&
                scroll.overscroll and PanZoomController.OVERSCROLL_FLAG_VERTICAL != 0
        else -> false
    }
}

/**
 * Reloads a page that is pulled down from its top on a touchscreen and let go, as browsers on
 * phones do. The touch goes to the page as ever until the finger has gone down past the touch
 * slop and the engine has said that the page has no use for it ([PullRules.pageLeavesPull]). Then
 * the page gets a cancel and nothing more of the gesture, and [feedback] shows the arrow. A
 * finger that rested first is the page's: it is selecting text, or has a menu open.
 *
 * One per page view, after [TouchpadSwipeNavigator], which has the touchpad's. Main thread only.
 */
class PullToReload(
    private val density: Float,
    private val touchSlopPx: Float,
    private val longPressMs: Long,
    /** Hands the press to the page and calls back with how it was handled (later, on this thread). */
    private val sendDown: (down: MotionEvent, result: (PageScroll) -> Unit) -> Unit,
    private val feedback: PullFeedback? = null,
    /** A tick when letting go would reload. */
    private val haptic: () -> Unit = {},
    private val isPullStart: (MotionEvent) -> Boolean = PullRules::isPullStart
) {
    /** What a pull does; null leaves every touch to the page. */
    var action: PullAction? = null

    private enum class Mode {
        /** Everything goes to the page: no pull, or decided for the page until the finger lifts. */
        PAGE,

        /** Could become a pull: still going to the page while the finger and the engine decide. */
        UNDECIDED,

        /** Taken: nothing goes to the page; the arrow follows the finger. */
        PULLING,

        /** Taken and called off: the page has had its cancel, so the rest of the touch goes nowhere. */
        OVER
    }

    private var mode = Mode.PAGE
    private var gesture = 0
    private var pointerId = 0
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var pageScroll: PageScroll? = null
    private var takenAtPx = 0f
    private var armed = false

    /** Takes [event] as the page view would and gives [forward] what the page should still see. */
    fun handle(event: MotionEvent, forward: (MotionEvent) -> Unit) {
        when {
            event.actionMasked == MotionEvent.ACTION_DOWN -> {
                cancel()
                mode = Mode.PAGE
                if (action?.enabled == true && isPullStart(event)) {
                    mode = Mode.UNDECIDED
                    pointerId = event.getPointerId(0)
                    downTime = event.downTime
                    downX = event.x
                    downY = event.y
                    pageScroll = null
                    val id = ++gesture
                    sendDown(event) { scroll -> if (id == gesture) pageScroll = scroll }
                } else {
                    forward(event)
                }
            }
            mode == Mode.PULLING -> pulling(event)
            // Only of that touch: a touchpad's scroll comes without its press, which went to the page
            mode == Mode.OVER && event.downTime == downTime -> Unit
            else -> {
                if (mode == Mode.OVER) mode = Mode.PAGE
                if (mode == Mode.UNDECIDED) decide(event)
                if (mode == Mode.PULLING) takeFrom(event, forward) else forward(event)
            }
        }
    }

    private fun decide(event: MotionEvent) {
        if (event.actionMasked != MotionEvent.ACTION_MOVE) {
            // A second finger (a pinch), or a lift: the page's all along
            mode = Mode.PAGE
            return
        }
        val down = event.y - downY
        val across = abs(event.x - downX)
        if (maxOf(abs(down), across) <= touchSlopPx) return
        val rested = takenAtPx == 0f && event.eventTime - event.downTime >= longPressMs
        val scroll = pageScroll
        mode = when {
            rested || down < PullRules.DOWN_RATIO * across -> Mode.PAGE
            // Not known yet: the page, which can't scroll up from its top, has the moves until it is
            scroll == null -> Mode.UNDECIDED
            PullRules.pageLeavesPull(scroll) && action?.enabled == true -> Mode.PULLING
            else -> Mode.PAGE
        }
        // Counted from here, so a pull the engine answered for late still starts at no progress
        takenAtPx = down
    }

    private fun takeFrom(event: MotionEvent, forward: (MotionEvent) -> Unit) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        try {
            forward(cancel)
        } finally {
            cancel.recycle()
        }
        feedback?.update(0f, armed = false)
    }

    private fun pulling(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val finger = event.findPointerIndex(pointerId)
                if (finger < 0) return
                val progress = ((event.getY(finger) - downY - takenAtPx) / (PullRules.ARM_DP * density)).coerceAtLeast(0f)
                val nowArmed = progress >= 1f
                if (nowArmed && !armed) haptic()
                armed = nowArmed
                feedback?.update(progress, armed)
            }
            MotionEvent.ACTION_UP -> {
                val reloads = armed
                release()
                // Ended first, so the arrow is on its way out when the page starts loading
                feedback?.end(reloads)
                if (reloads) action?.reload()
            }
            MotionEvent.ACTION_CANCEL -> cancel()
            // The pulling finger lifted and another stays: called off
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == pointerId) cancel()
        }
    }

    /** Calls off a pull in progress (the page went away, the finger too): nothing is reloaded. */
    fun cancel() {
        val wasPulling = mode == Mode.PULLING
        val isOver = wasPulling || mode == Mode.OVER
        release()
        if (isOver) mode = Mode.OVER
        if (wasPulling) feedback?.end(reloads = false)
    }

    private fun release() {
        mode = Mode.PAGE
        takenAtPx = 0f
        armed = false
    }
}
