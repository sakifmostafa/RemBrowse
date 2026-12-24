package com.rembrowser.rembrowse.engine

import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.PanZoomController
import org.robolectric.annotation.Config

private const val TOP = PanZoomController.SCROLLABLE_FLAG_TOP
private const val BOTTOM = PanZoomController.SCROLLABLE_FLAG_BOTTOM
private const val PAST = PanZoomController.OVERSCROLL_FLAG_VERTICAL

/** At its top, free to be pulled. */
private val atTop = PageScroll(PanZoomController.INPUT_RESULT_HANDLED, BOTTOM, PAST)

/** Pulling a page down on a touchscreen, at 1 dp to the pixel: taken past 10, reloading 128 further. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PullToReloadTest {

    private val toPage = mutableListOf<Int>()
    private val shown = mutableListOf<String>()
    private var answer: ((PageScroll) -> Unit)? = null
    private var ticks = 0
    private var reloads = 0
    private var on = true

    private val pull = PullToReload(
        density = 1f,
        touchSlopPx = 10f,
        longPressMs = 400,
        sendDown = { _, result ->
            toPage += MotionEvent.ACTION_DOWN
            answer = result
        },
        feedback = object : PullFeedback {
            override fun update(progress: Float, armed: Boolean) {
                shown += "%.2f".format(progress) + if (armed) "!" else ""
            }

            override fun end(reloads: Boolean) {
                shown += if (reloads) "reloads" else "gone"
            }
        },
        haptic = { ticks++ }
    ).apply {
        action = object : PullAction {
            override val enabled get() = on
            override fun reload() {
                reloads++
            }
        }
    }

    private fun touch(
        action: Int, x: Float, y: Float, time: Long = 20, fingers: List<Int> = listOf(0),
        source: Int = InputDevice.SOURCE_TOUCHSCREEN, tool: Int = MotionEvent.TOOL_TYPE_FINGER, pressedAt: Long = 0
    ) {
        val properties = Array(fingers.size) { i -> MotionEvent.PointerProperties().apply { id = fingers[i]; toolType = tool } }
        val coords = Array(fingers.size) { i -> MotionEvent.PointerCoords().apply { this.x = x + i * 50; this.y = y; pressure = 1f } }
        val event = MotionEvent.obtain(pressedAt, pressedAt + time, action, fingers.size, properties, coords, 0, 0, 1f, 1f, 3, 0, source, 0)
        pull.handle(event) { toPage += it.actionMasked }
        event.recycle()
    }

    private fun down(y: Float = 100f) = touch(MotionEvent.ACTION_DOWN, 200f, y, time = 0)
    private fun move(y: Float, x: Float = 200f, time: Long = 20) = touch(MotionEvent.ACTION_MOVE, x, y, time)
    private fun up(y: Float) = touch(MotionEvent.ACTION_UP, 200f, y)

    /** Everything but the press went on to the page, and nothing was shown or reloaded. */
    private fun assertThePageKeptIt() {
        assertFalse("No cancel", MotionEvent.ACTION_CANCEL in toPage)
        assertEquals(emptyList<String>(), shown)
        assertEquals(0, reloads)
    }

    @Test
    fun aPagePulledFarEnough_isReloadedWhenLetGo() {
        down()
        answer!!(atTop)
        move(105f)
        assertEquals("Within the slop it is the page's", listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE), toPage)
        move(120f)
        move(184f)
        assertEquals(0, ticks)
        move(248f)
        move(300f)
        assertEquals("One tick when it is far enough", 1, ticks)
        assertEquals("Not before it is let go", 0, reloads)
        up(300f)
        assertEquals(1, reloads)
        assertEquals(listOf("0.00", "0.50", "1.00!", "1.41!", "reloads"), shown)
        assertEquals(
            "The page gets a cancel and nothing after it",
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL), toPage
        )
    }

    @Test
    fun aPullLetGoTooSoon_orTakenBackUp_doesNothing() {
        down()
        answer!!(atTop)
        move(120f)
        move(200f)
        up(200f)
        assertEquals(0, reloads)
        assertEquals("gone", shown.last())

        down()
        answer!!(atTop)
        move(120f)
        move(260f)
        move(90f)
        assertEquals("0.00", shown.last())
        up(90f)
        assertEquals(0, reloads)
    }

    @Test
    fun aPageThatIsNotAtItsTop_orHasAUseForTheTouch_keepsIt() {
        val handled = PanZoomController.INPUT_RESULT_HANDLED
        listOf(
            PageScroll(handled, TOP or BOTTOM, PAST),
            PageScroll(handled, BOTTOM, 0),
            PageScroll(PanZoomController.INPUT_RESULT_HANDLED_CONTENT, 0, PAST),
            PageScroll(PanZoomController.INPUT_RESULT_IGNORED, 0, PAST)
        ).forEach { scroll ->
            down()
            answer!!(scroll)
            move(150f)
            move(400f)
            up(400f)
            assertThePageKeptIt()
        }
        assertTrue("A page too short to scroll", PullRules.pageLeavesPull(PageScroll(PanZoomController.INPUT_RESULT_UNHANDLED, 0, PAST)))
    }

    @Test
    fun aFingerGoingUp_orAcross_orThatRestedFirst_isThePages() {
        for (end in listOf(200f to 40f, 280f to 130f)) {
            down()
            answer!!(atTop)
            move(end.second, x = end.first)
            // Whatever it does then
            move(400f)
            up(400f)
        }
        down()
        answer!!(atTop)
        move(101f, time = 300)
        move(150f, time = 450)
        move(400f, time = 500)
        up(400f)
        assertThePageKeptIt()
    }

    @Test
    fun aSecondFinger_isAPinch_beforeThePull_andLeavesOneAlone() {
        down()
        answer!!(atTop)
        touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 200f, 100f, fingers = listOf(0, 1))
        touch(MotionEvent.ACTION_MOVE, 200f, 300f, fingers = listOf(0, 1))
        up(300f)
        assertThePageKeptIt()

        down()
        answer!!(atTop)
        move(120f)
        touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 200f, 260f, fingers = listOf(0, 1))
        touch(MotionEvent.ACTION_MOVE, 200f, 260f, fingers = listOf(0, 1))
        assertEquals("1.09!", shown.last())
        // The finger that pulls lifts, the other stays
        touch(MotionEvent.ACTION_POINTER_UP, 200f, 260f, fingers = listOf(0, 1))
        touch(MotionEvent.ACTION_UP, 250f, 260f, fingers = listOf(1))
        assertEquals("gone", shown.last())
        assertEquals(0, reloads)
        assertEquals("After its cancel the page gets nothing more", MotionEvent.ACTION_CANCEL, toPage.last())
        // A touchpad's scroll comes without its press, which goes straight to the page
        touch(MotionEvent.ACTION_MOVE, 200f, 200f, pressedAt = 5_000)
        assertEquals(MotionEvent.ACTION_MOVE, toPage.last())
        // The next touch is the page's again
        down()
        assertTrue(answer != null)
        move(90f)
        assertEquals(MotionEvent.ACTION_MOVE, toPage.last())
    }

    @Test
    fun aLateAnswer_startsThePullWhereTheFingerIs() {
        down()
        move(150f)
        move(200f, time = 450)
        assertEquals(emptyList<String>(), shown)
        answer!!(atTop)
        move(210f, time = 460)
        move(274f, time = 480)
        assertEquals(listOf("0.00", "0.50"), shown)

        // An answer about an earlier touch says nothing of this one
        val old = answer!!
        up(274f)
        shown.clear()
        down()
        old(atTop)
        move(300f)
        assertEquals(emptyList<String>(), shown)
    }

    @Test
    fun aMouse_aTouchpad_aPen_andPullingTurnedOff_areThePages() {
        fun drag(source: Int, tool: Int) {
            touch(MotionEvent.ACTION_DOWN, 200f, 100f, 0, source = source, tool = tool)
            answer?.invoke(atTop)
            touch(MotionEvent.ACTION_MOVE, 200f, 400f, source = source, tool = tool)
            touch(MotionEvent.ACTION_UP, 200f, 400f, source = source, tool = tool)
            assertThePageKeptIt()
        }
        drag(InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE)
        drag(InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_FINGER)
        drag(InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS, MotionEvent.TOOL_TYPE_STYLUS)
        on = false
        drag(InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_FINGER)
    }

    @Test
    fun aPageThatGoesAwayMidway_callsThePullOff() {
        down()
        answer!!(atTop)
        move(120f)
        move(300f)
        pull.cancel()
        assertEquals("gone", shown.last())
        pull.cancel()
        assertEquals("Once", 1, shown.count { it == "gone" })
        up(300f)
        assertEquals(0, reloads)

        down()
        answer!!(atTop)
        move(120f)
        touch(MotionEvent.ACTION_CANCEL, 200f, 300f)
        assertEquals(2, shown.count { it == "gone" })
    }
}
