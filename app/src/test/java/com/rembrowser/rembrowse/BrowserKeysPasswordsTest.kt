package com.rembrowser.rembrowse

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.value
import com.rembrowser.rembrowse.engine.LoginField
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakePagePasswords
import com.rembrowser.rembrowse.fakes.InMemoryPasswordSettingsStore
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.util.PageKeyTarget
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The keys for the saved passwords suggested in a page's sign-in field. The field keeps the focus,
 * so the keys are the page's until RemBrowse takes them.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class BrowserKeysPasswordsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private inner class FakePage : View(context), PageKeyTarget {
        override fun takesKeysPastKeyboardApp(enter: Boolean) = false
        override fun sendKeyPastKeyboardApp(event: KeyEvent) = false
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val page = FakePage()
    private val browser = BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val pages = FakePagePasswords()
    private var now = 1_000L
    private val passwords by lazy {
        val store = PasswordStore(folder.root, FakePasswordKey())
        listOf("alice", "bob", "carol").forEach { store.save(LoginWithPassword(SHOP, it, "pw-$it")).value() }
        PasswordsViewModel(pages, store, InMemoryPasswordSettingsStore(), scope, Dispatchers.Unconfined) { now }
            .apply { setAutofillApp(false) }
    }
    private val keys by lazy { BrowserKeys(browser, BrowserChromeState(), passwords = passwords) }

    @After
    fun tearDown() = scope.cancel()

    /** Into a sign-in field, long enough ago for the keys to count. */
    private fun suggest(tabId: String = browser.uiState.value.activeTabId!!): LoginField {
        passwords
        return pages.enter(SHOP, tabId).also { now += 500 }
    }

    /** As the window does: before the keyboard app, then the activity's dispatch. False: the page gets it. */
    private fun send(action: Int, keyCode: Int, focus: View?, meta: Int = 0, repeat: Int = 0): Boolean {
        val time = SystemClock.uptimeMillis()
        val event = KeyEvent(
            time, time, action, keyCode, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD
        )
        return keys.beforeIme(event, focus) || keys.dispatch(event, focus)
    }

    /** A key pressed and let go; the two halves must go the same way, or the page is left with one of them. */
    private fun press(keyCode: Int, focus: View? = page, meta: Int = 0): Boolean {
        val taken = send(KeyEvent.ACTION_DOWN, keyCode, focus, meta)
        assertEquals("The release goes where the press went", taken, send(KeyEvent.ACTION_UP, keyCode, focus, meta))
        return taken
    }

    private val marked get() = passwords.uiState.value.suggestions!!.marked

    @Test
    fun theArrows_goRoundTheSuggestions_andEnterChoosesTheMarkedOne() {
        val field = suggest()
        assertTrue(press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(0, marked)
        assertTrue(press(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals("Up from the first is the last", 2, marked)
        assertTrue(press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(1, marked)
        assertTrue("Marking fills nothing in", pages.filledIn.isEmpty())

        assertTrue(press(KeyEvent.KEYCODE_ENTER))
        assertEquals(listOf(field to "bob"), pages.filledIn.map { it.first to it.second.username })
        assertNull(passwords.uiState.value.suggestions)
        assertFalse("The next Enter sends the form", press(KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun enterWithNoneMarked_isThePages() {
        suggest()
        assertFalse(press(KeyEvent.KEYCODE_ENTER))
        assertFalse(press(KeyEvent.KEYCODE_NUMPAD_ENTER))
        assertTrue(pages.filledIn.isEmpty())
    }

    @Test
    fun escape_putsThemAway_once() {
        val field = suggest()
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE))
        assertNull(passwords.uiState.value.suggestions)
        assertEquals(listOf(field), pages.closed)
        assertFalse(press(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test
    fun typing_goesOnToTheField() {
        suggest()
        assertFalse(press(KeyEvent.KEYCODE_A))
        assertFalse(press(KeyEvent.KEYCODE_TAB))
        assertFalse(press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertNotNull(passwords.uiState.value.suggestions)
    }

    @Test
    fun inTheFirstHalfSecond_theKeysAreThePages() {
        suggest()
        now -= 1
        listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE).forEach { assertFalse(press(it)) }
        assertEquals(-1, marked)
        now += 499
        assertFalse("Each of them starts it again", press(KeyEvent.KEYCODE_DPAD_DOWN))
        now += 499
        assertFalse(press(KeyEvent.KEYCODE_A))
        now += 1
        assertTrue("Other keys don't", press(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test
    fun aKeyHeldSinceBefore_marksAndChoosesNothing() {
        suggest()
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, page, repeat = 3))
        assertEquals(-1, marked)
        passwords.mark(1)
        assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, page, repeat = 1))
        assertTrue(pages.filledIn.isEmpty())
    }

    @Test
    fun aKeyHeldDown_keepsTheHalfSecondFromEnding() {
        suggest()
        now -= 500
        passwords.mark(1)
        repeat(20) {
            now += 50
            assertFalse(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, page, repeat = it + 1))
        }
        assertFalse("Let go, and pressed again at once", press(KeyEvent.KEYCODE_ENTER))
        assertTrue(pages.filledIn.isEmpty())
        now += 500
        assertTrue(press(KeyEvent.KEYCODE_ENTER))
        assertEquals("alice", pages.filledIn.single().second.username)
    }

    @Test
    fun withAModifier_theArrowsAreTheFields() {
        suggest()
        assertFalse("Selects text", press(KeyEvent.KEYCODE_DPAD_UP, meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON))
        assertEquals(-1, marked)
    }

    @Test
    fun withTheFocusElsewhere_orOnAnotherTab_nothingIsTaken() {
        suggest()
        passwords.mark(1)
        // The address bar, or a terminal in the pane beside it
        assertFalse(press(KeyEvent.KEYCODE_DPAD_DOWN, focus = View(context)))
        assertFalse(press(KeyEvent.KEYCODE_ENTER, focus = View(context)))
        assertFalse(press(KeyEvent.KEYCODE_ENTER, focus = null))
        assertEquals(0, marked)

        suggest(tabId = "another tab")
        passwords.mark(1)
        assertFalse(press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertFalse(press(KeyEvent.KEYCODE_ENTER))
        assertEquals(0, marked)
        assertTrue(pages.filledIn.isEmpty())
    }

    @Test
    fun withoutSuggestions_everyKeyIsThePages() {
        passwords
        listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE).forEach { assertFalse(press(it)) }
    }

    private companion object {
        const val SHOP = "https://shop.example"
    }
}
