package com.rembrowser.rembrowse

import android.content.Context
import android.os.Looper
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.ui.Shortcuts
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.keys
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.IGeckoEditableChild
import org.mozilla.geckoview.GeckoSession
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Keys that somebody chose, pressed in a page, in a terminal and in the developer tools. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserKeysShortcutsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val chrome = BrowserChromeState()
    private val shortcuts = Shortcuts()
    private val browserKeys = BrowserKeys(BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository()), chrome, shortcuts = shortcuts)

    private fun event(action: Int, text: String, repeat: Int = 0): KeyEvent {
        val pressed = keys(text)
        val meta = (if (pressed.ctrl) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or
            (if (pressed.alt) KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON else 0) or
            (if (pressed.shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0)
        return KeyEvent(0, 0, action, pressed.keyCode, repeat, meta, KeyCharacterMap.BUILT_IN_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
    }

    /** Whether the palette opens with these keys, pressed and held in [focus], past the keyboard app or by the activity alone. */
    private fun opensThePalette(text: String, focus: View, beforeIme: Boolean = true): Boolean {
        chrome.showCommandPalette = false
        val way: (KeyEvent) -> Boolean = { if (beforeIme) browserKeys.beforeIme(it, focus) else browserKeys.dispatch(it, focus) }
        val taken = way(event(KeyEvent.ACTION_DOWN, text))
        assertEquals("$text is taken only if it does something", chrome.showCommandPalette, taken)
        chrome.showCommandPalette = false
        // The rest of the press goes where its start went, and a held key does it once
        assertEquals(text, taken, way(event(KeyEvent.ACTION_DOWN, text, repeat = 1)))
        assertFalse(chrome.showCommandPalette)
        assertEquals(text, taken, way(event(KeyEvent.ACTION_UP, text)))
        return taken
    }

    @Test
    fun theyWorkInAPage_andTheStandardOnesNoLongerDo() {
        val page = View(context)
        for (beforeIme in listOf(true, false)) {
            assertTrue(opensThePalette("Ctrl+K", page, beforeIme))
            for (chosen in listOf("Ctrl+M", "Alt+M", "F8", "Ctrl+Shift+M", "Ctrl+Enter", "Alt+Esc", "Ctrl+Space")) {
                shortcuts.choose(BrowserShortcut.COMMAND_PALETTE, keys(chosen))
                assertTrue(chosen, opensThePalette(chosen, page, beforeIme))
                assertFalse(opensThePalette("Ctrl+K", page, beforeIme))
            }
            shortcuts.useStandardKeys()
        }
    }

    @Test
    fun aTerminalsShell_keepsWhatItsProgramsCanUse() {
        val terminal = TerminalScreenView(context)
        assertTrue(opensThePalette("Ctrl+Shift+K", terminal))
        shortcuts.choose(BrowserShortcut.COMMAND_PALETTE, keys("Ctrl+M"))
        assertFalse(opensThePalette("Ctrl+M", terminal))
        assertFalse(opensThePalette("Ctrl+Shift+K", terminal))
        shortcuts.choose(BrowserShortcut.COMMAND_PALETTE, keys("Alt+Shift+M"))
        assertTrue(opensThePalette("Alt+Shift+M", terminal))
    }

    @Test
    fun theDeveloperTools_leaveTheCommandItsNewKeys() {
        val tools = PaneGeckoView(context).apply { takesCode = true }
        shortcuts.choose(BrowserShortcut.COMMAND_PALETTE, keys("Ctrl+M"))
        assertTrue(opensThePalette("Ctrl+M", tools))
        assertFalse(opensThePalette("Ctrl+K", tools))
    }

    /** A page gets Enter before the keyboard app does, with Ctrl as well: many sites send a message with it. */
    @Test
    fun ctrlEnter_isThePages_unlessItWasChosen() {
        GeckoAppShell.setApplicationContext(context)
        val heard = mutableListOf<Any?>()
        val engine = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGeckoEditableChild::class.java)) { _, method, arguments ->
            if (method.name == "onKeyEvent") heard += arguments[1]
            null
        }
        val session = GeckoSession()
        val page = PaneGeckoView(context).apply { setSession(session) }
        val input: Any = ReflectionHelpers.getField(session.textInput, "mEditable")
        for (child in listOf("mDefaultChild", "mFocusedChild")) ReflectionHelpers.setField(input, child, engine)
        ReflectionHelpers.setField(input, "mIMEState", 1)
        fun press(text: String) {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) assertTrue(text, browserKeys.beforeIme(event(action, text), page))
            shadowOf(Looper.getMainLooper()).idle()
        }

        press("Ctrl+Enter")
        assertEquals("Its press and its release", listOf<Any?>(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ENTER), heard)
        assertFalse(chrome.showCommandPalette)

        heard.clear()
        shortcuts.choose(BrowserShortcut.COMMAND_PALETTE, keys("Ctrl+Enter"))
        press("Ctrl+Enter")
        assertEquals(emptyList<Any?>(), heard)
        assertTrue(chrome.showCommandPalette)
        press("Enter")
        assertEquals("Without Ctrl it is the page's as ever", listOf<Any?>(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ENTER), heard)
        page.releaseSession()
    }
}
