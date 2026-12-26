package com.rembrowser.rembrowse

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The rest of an Enter that did something as it went down, in the address bar or in a popup that is
 * gone: its repeats and its release reach nobody. The page has the keyboard by then, and must
 * not see half a press, nor one that the user never made there.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserKeysEnterTest {

    private val focused = View(ApplicationProvider.getApplicationContext<Context>())
    private val chrome = BrowserChromeState()
    private val browser = BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository())
    private val keys = BrowserKeys(browser, chrome)

    /** Which of the two ways a key takes: past the keyboard app first, or, in a window without that, only the activity's. */
    private val ways = listOf<(KeyEvent) -> Boolean>(
        { keys.beforeIme(it, focused) || keys.dispatch(it, focused) },
        { keys.dispatch(it, focused) }
    )

    private fun event(action: Int, repeat: Int, keyCode: Int) =
        SystemClock.uptimeMillis().let { KeyEvent(it, it, action, keyCode, repeat, 0) }

    /** What the views get to see of a press held for two repeats, or only of what follows when it went [down] elsewhere. */
    private fun seenOf(way: (KeyEvent) -> Boolean, down: Boolean, keyCode: Int = KeyEvent.KEYCODE_ENTER, onDown: () -> Unit = {}): List<String> {
        val seen = mutableListOf<String>()
        if (down) {
            if (!way(event(KeyEvent.ACTION_DOWN, 0, keyCode))) seen += "down"
            onDown()
        }
        for (repeat in 1..2) if (!way(event(KeyEvent.ACTION_DOWN, repeat, keyCode))) seen += "again"
        if (!way(event(KeyEvent.ACTION_UP, 0, keyCode))) seen += "up"
        return seen
    }

    private val wholePress = listOf("down", "again", "again", "up")

    @Test
    fun anEnterTakenByAPopup_isOverForEverybody_andTheNextIsThePages() {
        for (way in ways) for (keyCode in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            chrome.swallowNextEnterUp = true
            assertEquals(emptyList<String>(), seenOf(way, down = false, keyCode))
            assertEquals(wholePress, seenOf(way, down = true, keyCode))
        }
    }

    @Test
    fun anEnterInTheAddressBar_isOverOnceItHasOpenedThePage() {
        for (way in ways) {
            browser.onAddressBarFocusChange(true)
            assertEquals("The bar's", listOf("down"), seenOf(way, down = true) { browser.onAddressBarFocusChange(false) })
            assertEquals(wholePress, seenOf(way, down = true))
        }
    }

    /** A keyboard app that gets them first may type them itself, as line breaks into a text box of the page. */
    @Test
    fun theRest_isTakenBeforeTheKeyboardApp() {
        chrome.swallowNextEnterUp = true
        assertTrue(keys.beforeIme(event(KeyEvent.ACTION_DOWN, 1, KeyEvent.KEYCODE_ENTER), focused))
        assertTrue(keys.beforeIme(event(KeyEvent.ACTION_UP, 0, KeyEvent.KEYCODE_ENTER), focused))
        for (repeat in 0..1) assertFalse(keys.beforeIme(event(KeyEvent.ACTION_DOWN, repeat, KeyEvent.KEYCODE_ENTER), focused))
    }

    /** The popup's own window had the release, as when it opened another one. */
    @Test
    fun aReleaseThatNeverComes_takesNothingOfTheNextPress() {
        for (way in ways) {
            chrome.swallowNextEnterUp = true
            assertEquals(wholePress, seenOf(way, down = true))
        }
    }

    /** The page, or a keyboard app that types into it, takes the next one before the activity hears of it. */
    @Test
    fun norDoesTheAddressBars() {
        browser.onAddressBarFocusChange(true)
        assertFalse(keys.dispatch(event(KeyEvent.ACTION_DOWN, 0, KeyEvent.KEYCODE_ENTER), focused))
        browser.onAddressBarFocusChange(false)
        for (repeat in 0..2) assertFalse(keys.beforeIme(event(KeyEvent.ACTION_DOWN, repeat, KeyEvent.KEYCODE_ENTER), focused))
        assertFalse(keys.beforeIme(event(KeyEvent.ACTION_UP, 0, KeyEvent.KEYCODE_ENTER), focused))
    }

    @Test
    fun otherKeysHeld_areLeftAlone() {
        for (way in ways) {
            chrome.swallowNextEnterUp = true
            assertEquals(listOf("again", "again", "up"), seenOf(way, down = false, KeyEvent.KEYCODE_SPACE))
        }
    }
}
