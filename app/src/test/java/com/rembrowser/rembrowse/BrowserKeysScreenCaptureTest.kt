package com.rembrowser.rembrowse

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.util.PageKeyTarget
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The screenshot overlay and the keys held down when it came up: the release of Ctrl and Alt of
 * Ctrl+Alt+S, let go while the overlay is up, goes to the page that saw them pressed once it has
 * the keyboard again, before its next key, and nothing else reaches it while the overlay is up.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserKeysScreenCaptureTest {

    /** Every key a page was sent past the keyboard app, and every key that went on to the views, in order. */
    private val log = mutableListOf<String>()

    /**
     * A web page's view. [session] is what a tab keeps when its view is made anew; null when the
     * view has no page.
     */
    private inner class FakePage(val name: String, val session: Any? = Any()) : View(context), PageKeyTarget {
        override val pageIdentity: Any? get() = session
        override fun takesKeysPastKeyboardApp(enter: Boolean) = session != null
        override fun sendKeyPastKeyboardApp(event: KeyEvent): Boolean {
            if (session == null) return false
            log += "$name got ${describe(event)}"
            return true
        }
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val chrome = BrowserChromeState()
    private val keys = BrowserKeys(BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository()), chrome)
    private var meta = 0

    // KeyEvent.keyCodeToString gives only numbers under Robolectric
    private val names = mapOf(
        KeyEvent.KEYCODE_ALT_LEFT to "KEYCODE_ALT_LEFT", KeyEvent.KEYCODE_CTRL_LEFT to "KEYCODE_CTRL_LEFT",
        KeyEvent.KEYCODE_SHIFT_LEFT to "KEYCODE_SHIFT_LEFT", KeyEvent.KEYCODE_A to "KEYCODE_A",
        KeyEvent.KEYCODE_B to "KEYCODE_B", KeyEvent.KEYCODE_V to "KEYCODE_V"
    )

    private fun describe(event: KeyEvent) =
        (if (event.action == KeyEvent.ACTION_DOWN) "down " else "up ") + (names[event.keyCode] ?: event.keyCode.toString())

    /** A key going down or up on a physical keyboard, with the modifiers held at that moment. */
    private fun key(action: Int, keyCode: Int): KeyEvent {
        val bit = when (keyCode) {
            KeyEvent.KEYCODE_CTRL_LEFT -> KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
            KeyEvent.KEYCODE_ALT_LEFT -> KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
            KeyEvent.KEYCODE_SHIFT_LEFT -> KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
            else -> 0
        }
        if (action == KeyEvent.ACTION_DOWN) meta = meta or bit
        val event = KeyEvent(
            SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, keyCode, 0, meta,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD
        )
        if (action == KeyEvent.ACTION_UP) meta = meta and bit.inv()
        return event
    }

    /**
     * As the window does: before the keyboard app, then the activity's dispatch; a key taken by
     * neither goes on to the focused view.
     */
    private fun send(event: KeyEvent, focus: View?): Boolean {
        val taken = keys.beforeIme(event, focus) || keys.dispatch(event, focus)
        if (!taken) log += "views got ${describe(event)}"
        return taken
    }

    private fun down(keyCode: Int, focus: View?) = send(key(KeyEvent.ACTION_DOWN, keyCode), focus)
    private fun up(keyCode: Int, focus: View?) = send(key(KeyEvent.ACTION_UP, keyCode), focus)

    /** Ctrl+Alt+S with [focus] on the keyboard, S let go at once: the overlay is up, Ctrl and Alt still held. */
    private fun startScreenshot(focus: View?) {
        assertFalse("Ctrl goes to the page", down(KeyEvent.KEYCODE_CTRL_LEFT, focus))
        assertFalse("Alt goes to the page", down(KeyEvent.KEYCODE_ALT_LEFT, focus))
        assertTrue("Ctrl+Alt+S is the browser's", down(KeyEvent.KEYCODE_S, focus))
        assertTrue(up(KeyEvent.KEYCODE_S, focus))
        assertTrue("The overlay is up", chrome.screenCapture.isSelecting)
        log.clear()
    }

    /** Alt, then Ctrl, let go on the overlay, which has the keyboard while it is up. */
    private fun letGoOnTheOverlay() {
        val overlay = View(context)
        assertTrue("Alt's release is taken", up(KeyEvent.KEYCODE_ALT_LEFT, overlay))
        assertTrue("Ctrl's release is taken", up(KeyEvent.KEYCODE_CTRL_LEFT, overlay))
    }

    @Test
    fun aShortcut_letsGoOfShiftAndAltInThePage_firstAndOnlyWhatIsHeld() {
        val page = FakePage("page")
        down(KeyEvent.KEYCODE_CTRL_LEFT, page)
        down(KeyEvent.KEYCODE_SHIFT_LEFT, page)
        log.clear()
        assertTrue("Ctrl+Shift+Tab is the browser's", down(KeyEvent.KEYCODE_TAB, page))
        assertEquals(listOf("page got up KEYCODE_SHIFT_LEFT"), log)
        up(KeyEvent.KEYCODE_TAB, page); up(KeyEvent.KEYCODE_SHIFT_LEFT, View(context)); log.clear()

        assertTrue("Ctrl+Tab too", down(KeyEvent.KEYCODE_TAB, page))
        assertEquals("With nothing to let go of", emptyList<String>(), log)
        up(KeyEvent.KEYCODE_TAB, page); up(KeyEvent.KEYCODE_CTRL_LEFT, page)

        down(KeyEvent.KEYCODE_ALT_LEFT, page); log.clear()
        assertTrue("Alt+Left is Back", down(KeyEvent.KEYCODE_DPAD_LEFT, page))
        assertEquals(listOf("page got up KEYCODE_ALT_LEFT"), log)
    }

    @Test
    fun ctrlAndAltLetGoWhileTheOverlayIsUp_reachThePage_beforeItsNextKey() {
        val page = FakePage("page")
        startScreenshot(page)
        letGoOnTheOverlay()
        // A page without the focus would lose them
        assertEquals("Nothing sent while the overlay is up", emptyList<String>(), log)

        chrome.screenCapture.cancel()
        // Back on the page, Ctrl+V: the releases go first, once, and Ctrl+V then goes on as usual
        down(KeyEvent.KEYCODE_CTRL_LEFT, page)
        down(KeyEvent.KEYCODE_V, page)
        assertEquals(
            listOf(
                "page got up KEYCODE_ALT_LEFT",
                "page got up KEYCODE_CTRL_LEFT",
                "views got down KEYCODE_CTRL_LEFT",
                "views got down KEYCODE_V"
            ),
            log
        )
    }

    @Test
    fun aTabShownInANewView_stillGetsItsReleases() {
        // Switching to another tab and back makes a new view for the same tab and session
        val session = Any()
        startScreenshot(FakePage("old view", session))
        letGoOnTheOverlay()
        chrome.screenCapture.cancel()

        val newView = FakePage("new view", session)
        down(KeyEvent.KEYCODE_V, newView)
        assertEquals(
            listOf("new view got up KEYCODE_ALT_LEFT", "new view got up KEYCODE_CTRL_LEFT", "views got down KEYCODE_V"),
            log
        )
    }

    @Test
    fun theReleasesWait_untilTheirPageHasTheKeyboardAgain_andGoOnce() {
        val page = FakePage("page")
        startScreenshot(page)
        letGoOnTheOverlay()
        chrome.screenCapture.cancel()

        // Typing in the address bar, then in another tab's page, first: nothing for this page yet
        down(KeyEvent.KEYCODE_A, View(context))
        down(KeyEvent.KEYCODE_A, FakePage("other page"))
        assertEquals(listOf("views got down KEYCODE_A", "views got down KEYCODE_A"), log)
        log.clear()

        down(KeyEvent.KEYCODE_A, page)
        down(KeyEvent.KEYCODE_B, page)
        assertEquals(
            listOf(
                "page got up KEYCODE_ALT_LEFT",
                "page got up KEYCODE_CTRL_LEFT",
                "views got down KEYCODE_A",
                "views got down KEYCODE_B"
            ),
            log
        )
    }

    @Test
    fun aSecondScreenshot_keepsTheReleasesStillOwedToTheFirstPage() {
        // Split view: a screenshot over the left page, Esc, then one over the right page
        val left = FakePage("left")
        val right = FakePage("right")
        startScreenshot(left)
        letGoOnTheOverlay()
        chrome.screenCapture.cancel()
        startScreenshot(right)
        letGoOnTheOverlay()
        chrome.screenCapture.cancel()

        down(KeyEvent.KEYCODE_A, right)
        down(KeyEvent.KEYCODE_A, left)
        assertEquals(
            listOf(
                "right got up KEYCODE_ALT_LEFT",
                "right got up KEYCODE_CTRL_LEFT",
                "views got down KEYCODE_A",
                "left got up KEYCODE_ALT_LEFT",
                "left got up KEYCODE_CTRL_LEFT",
                "views got down KEYCODE_A"
            ),
            log
        )
    }

    @Test
    fun anOverlayPutUpFromAMenu_owesNothing_evenAfterAScreenshotByKeyboard() {
        val page = FakePage("page")
        startScreenshot(page)
        // Ctrl and Alt let go before choosing: nothing owed
        chrome.screenCapture.cancel()
        up(KeyEvent.KEYCODE_ALT_LEFT, page)
        up(KeyEvent.KEYCODE_CTRL_LEFT, page)

        // Shift held on the page, then the overlay put up from the menu: Shift's release goes
        // on to the overlay as before, and the earlier screenshot's page isn't sent a stray one
        down(KeyEvent.KEYCODE_SHIFT_LEFT, page)
        assertTrue(chrome.screenCapture.start())
        log.clear()
        assertFalse(up(KeyEvent.KEYCODE_SHIFT_LEFT, View(context)))
        chrome.screenCapture.cancel()
        down(KeyEvent.KEYCODE_B, page)
        assertEquals(listOf("views got up KEYCODE_SHIFT_LEFT", "views got down KEYCODE_B"), log)
    }

    @Test
    fun keysPressedWhileTheOverlayIsUp_neverReachThePage_releasesIncluded() {
        val page = FakePage("page")
        startScreenshot(page)
        letGoOnTheOverlay()
        val overlay = View(context)

        // A letter, and Shift pressed and let go while choosing: taken, press and release
        assertTrue(down(KeyEvent.KEYCODE_A, overlay))
        assertTrue(up(KeyEvent.KEYCODE_A, overlay))
        assertTrue(down(KeyEvent.KEYCODE_SHIFT_LEFT, overlay))
        assertTrue(up(KeyEvent.KEYCODE_SHIFT_LEFT, overlay))
        assertTrue("Still choosing", chrome.screenCapture.isSelecting)

        chrome.screenCapture.cancel()
        down(KeyEvent.KEYCODE_B, page)
        assertEquals(
            "Only the releases of Alt and Ctrl, held from before",
            listOf("page got up KEYCODE_ALT_LEFT", "page got up KEYCODE_CTRL_LEFT", "views got down KEYCODE_B"),
            log
        )
    }

    @Test
    fun aLetterHeldFromBefore_isLetGoOnTheOverlay_notSentToThePage() {
        val page = FakePage("page")
        startScreenshot(page)
        // Only modifiers are owed; any other release goes on to the overlay, which keeps it
        assertFalse(up(KeyEvent.KEYCODE_V, View(context)))
        chrome.screenCapture.cancel()
        log.clear()
        down(KeyEvent.KEYCODE_B, page)
        assertEquals(listOf("views got down KEYCODE_B"), log)
    }

    @Test
    fun withoutAWebPage_theReleaseGoesOnToTheOverlay() {
        // A terminal, the start page or the address bar had the keyboard: nothing to send it to
        startScreenshot(View(context))
        assertFalse(up(KeyEvent.KEYCODE_ALT_LEFT, View(context)))
        chrome.screenCapture.cancel()

        // A page view with no page in it
        meta = 0
        val empty = FakePage("empty", session = null)
        startScreenshot(empty)
        assertFalse(up(KeyEvent.KEYCODE_ALT_LEFT, View(context)))
        chrome.screenCapture.cancel()
        log.clear()
        assertFalse(down(KeyEvent.KEYCODE_B, empty))
        assertEquals(listOf("views got down KEYCODE_B"), log)
    }

    @Test
    fun afterTheOverlayCloses_releasesGoWhereTheyGo() {
        val page = FakePage("page")
        startScreenshot(page)
        chrome.screenCapture.cancel()
        // The page has the keyboard again and gets the release the usual way, not from here
        assertFalse(up(KeyEvent.KEYCODE_ALT_LEFT, page))
        assertFalse(up(KeyEvent.KEYCODE_CTRL_LEFT, page))
        assertEquals(listOf("views got up KEYCODE_ALT_LEFT", "views got up KEYCODE_CTRL_LEFT"), log)
    }
}
