// In GeckoView's package on purpose, as what it tests is.
package org.mozilla.geckoview

import android.app.Application
import android.os.Looper
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.IGeckoEditableChild
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers

/** Keys for a page's window, and when its text box hears none, over GeckoView's own text input. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PageKeysTest {

    private val session = GeckoSession()
    private val editable: GeckoEditable = ReflectionHelpers.getField(session.textInput, "mEditable")
    private val sent = mutableListOf<List<Any?>>()

    /** The engine's side of a window or of a text box, noting the keys it is sent. */
    private val engine = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGeckoEditableChild::class.java)) { _, method, arguments ->
        // All but the event itself, which comes last
        if (method.name == "onKeyEvent") sent += arguments.dropLast(1)
        null
    } as IGeckoEditableChild

    private fun key(action: Int, code: Int, meta: Int = 0, types: (Int) -> Int) =
        object : KeyEvent(5, 7, action, code, 2, meta, 3, 30, FLAG_FROM_SYSTEM) {
            override fun getUnicodeChar(metaState: Int) = types(metaState)
            override fun getUnicodeChar() = types(metaState)
        }

    private fun setState(state: Int) = ReflectionHelpers.setField(editable, "mIMEState", state)

    @Test
    fun aTextBoxIsCutOff_whenItIsTypedInButTheEngineHasLetGoOfIt() {
        assertFalse("No text box has the keyboard", session.isTextBoxCutOff)

        for (state in listOf(SessionTextInput.EditableListener.IME_STATE_ENABLED, SessionTextInput.EditableListener.IME_STATE_PASSWORD)) {
            setState(state)
            editable.mFocusedChild = engine
            assertFalse("Its window is in front", session.isTextBoxCutOff)

            editable.mFocusedChild = null
            assertTrue("Another window is", session.isTextBoxCutOff)
        }
    }

    @Test
    fun aKeyForTheWindow_isTheOneGeckoViewSendsAPageWithoutATextBox() {
        val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val altGr = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val keys = listOf(
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Q) { 'q'.code },
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Q) { 'q'.code },
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Q, shift) { if (it and shift != 0) 'Q'.code else 'q'.code },
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Q, altGr) { if (it and altGr != 0) '@'.code else 'q'.code },
            // Alt or Ctrl and a letter that types nothing with it
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, altGr) { if (it and altGr != 0) 0 else 'w'.code },
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_W, ctrl) { if (it and ctrl != 0) 0 else 'w'.code },
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL) { 0 }
        )
        editable.mDefaultChild = engine

        for (key in keys) {
            if (key.action == KeyEvent.ACTION_DOWN) session.textInput.onKeyDown(key.keyCode, key) else session.textInput.onKeyUp(key.keyCode, key)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val geckoViews = sent.toList()
        sent.clear()
        assertEquals("GeckoView sent them all", keys.size, geckoViews.size)

        for (key in keys) assertTrue(session.sendKeyToWindow(key))
        assertEquals(geckoViews, sent)
    }

    /** The engine holds on to each key it is to tell of. */
    @Test
    fun thePageIsAskedToTellOfAKey_onlyIfSomebodyWantsToKnow() {
        aPageWithATextBox()
        shadowOf(Looper.getMainLooper()).idle()
        focusInATextBox(false)
        val release = key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB) { 0 }
        val told = mutableListOf<KeyEvent>()
        session.sendKeyToWindow(release)
        session.sendKeyToWindow(release) { told += it }
        assertEquals(listOf(false, true), sent.map { it.last() })

        editable.onDefaultKeyEvent(editable.asBinder(), release)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(release), told)
    }

    @Test
    fun aTextBoxThatWantsNoKeyboardApp_isOneAllTheSame() {
        assertFalse(session.hasTextBox)
        focusInATextBox(true)
        assertTrue(session.hasTextBox)
        assertFalse(session.wantsNoKeyboardApp)
        for (state in listOf(SessionTextInput.EditableListener.IME_STATE_DISABLED, SessionTextInput.EditableListener.IME_STATE_UNKNOWN)) {
            setState(state)
            editable.mFocusedChild = engine
            assertTrue(session.wantsNoKeyboardApp)
            editable.mFocusedChild = null
            assertFalse("A link has the focus", session.wantsNoKeyboardApp)
        }
    }

    @Test
    fun whatATextBoxIsSent_isUnansweredAtFirst() {
        aPageWithATextBox()
        assertNull(session.unanswered)
        press(KeyEvent.KEYCODE_TAB)
        assertNotNull(session.unanswered)
    }

    @Test
    fun withoutAWindow_theKeyIsNotTaken() {
        assertFalse(session.sendKeyToWindow(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Q) { 'q'.code }))
    }

    private val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    private val alt = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON

    /** The page's focus is in a text box, or on a link. */
    private fun focusInATextBox(isThere: Boolean) {
        setState(if (isThere) SessionTextInput.EditableListener.IME_STATE_ENABLED else SessionTextInput.EditableListener.IME_STATE_DISABLED)
        editable.mFocusedChild = if (isThere) engine else null
    }

    private fun aPageWithATextBox() {
        session.textInput.view = View(ApplicationProvider.getApplicationContext())
        editable.mDefaultChild = engine
        focusInATextBox(true)
    }

    private fun press(code: Int, held: Int = 0) {
        val event = KeyEvent(5, 7, KeyEvent.ACTION_DOWN, code, 0, held, 3, 30)
        session.forgetModifiersLetGo(event)
        session.textInput.onKeyDown(code, event)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun letGo(code: Int, held: Int = 0) {
        session.textInput.onKeyUp(code, KeyEvent(5, 7, KeyEvent.ACTION_UP, code, 0, held, 3, 30))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** What the page hears is held as each of [codes] is pressed. */
    private fun heldWith(vararg codes: Int, held: Int = 0): List<Int> {
        sent.clear()
        for (code in codes) press(code, held)
        assertEquals(codes.toList(), sent.map { it[1] })
        return sent.map { it[3] as Int and (KeyEvent.META_SHIFT_ON or KeyEvent.META_ALT_ON) }
    }

    @Test
    fun shiftLetGoOnALink_isNotHeldForTheKeysAfterIt() {
        aPageWithATextBox()
        press(KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        press(KeyEvent.KEYCODE_TAB, shift)
        focusInATextBox(false)
        letGo(KeyEvent.KEYCODE_SHIFT_LEFT)

        assertEquals(listOf(0, 0), heldWith(KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER))
        focusInATextBox(true)
        assertEquals(listOf(0, 0), heldWith(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun aShiftStillHeld_staysSo_besideAnAltLetGoElsewhere() {
        aPageWithATextBox()
        press(KeyEvent.KEYCODE_ALT_LEFT, alt)
        focusInATextBox(false)
        letGo(KeyEvent.KEYCODE_ALT_LEFT)
        focusInATextBox(true)

        press(KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        val shiftOnly = KeyEvent.META_SHIFT_ON
        assertEquals(listOf(shiftOnly, shiftOnly), heldWith(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT, held = shift))
        letGo(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(listOf(0), heldWith(KeyEvent.KEYCODE_DPAD_LEFT))
    }

    /** A phone's own small keyboard. */
    @Implements(KeyCharacterMap::class)
    class OfASmallKeyboard {
        companion object {
            @JvmStatic
            @Implementation
            fun load(deviceId: Int): KeyCharacterMap = Shadow.newInstanceOf(KeyCharacterMap::class.java)

            @JvmStatic
            @Implementation
            fun nativeGetKeyboardType(map: Long): Int = KeyCharacterMap.ALPHA

            @JvmStatic
            @Implementation
            fun nativeGetCharacter(map: Long, keyCode: Int, metaState: Int): Char = 0.toChar()
        }
    }

    @Test
    @Config(shadows = [OfASmallKeyboard::class])
    fun onASmallKeyboard_shiftPressedAndLetGo_stillCountsForTheNextKey() {
        aPageWithATextBox()
        press(KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        letGo(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(listOf(KeyEvent.META_SHIFT_ON, 0), heldWith(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT))
    }
}
