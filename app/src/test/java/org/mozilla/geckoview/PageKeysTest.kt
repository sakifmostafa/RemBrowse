// In GeckoView's package on purpose, as what it tests is.
package org.mozilla.geckoview

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.IGeckoEditableChild
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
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

    @Test
    fun withoutAWindow_theKeyIsNotTaken() {
        assertFalse(session.sendKeyToWindow(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Q) { 'q'.code }))
    }
}
