package com.rembrowser.rembrowse.ui

import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.engine.KeysBetweenBoxesTest
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.fakes.FakeWebPanelStore
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.WebPanel
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.IGeckoEditableChild
import org.mozilla.gecko.IGeckoEditableParent
import org.mozilla.geckoview.GeckoSession
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * What is typed right after Tab waits until the next text box has the keyboard
 * ([com.rembrowser.rembrowse.engine.KeysBetweenBoxes]). Typed in a web panel, it is the panel's, whatever
 * becomes of the panel meanwhile: it may be a password, and the page beside has a text box, too.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi", shadows = [KeysBetweenBoxesTest.Layout::class])
class WebPanelTypingUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val app = InterfaceBrowser(webPanels = FakeWebPanelStore(WebPanel("chat", "https://chat.example/", "Chat")))
    private val keys = BrowserKeys(app.browser, app.chrome)
    private lateinit var chat: TextBoxes
    private lateinit var page: TextBoxes

    /** The engine's end of a page with text boxes. It answers what it is given, but Tab only when it [leavesBox]. */
    private class TextBoxes(val view: PaneGeckoView) {
        /** All that was typed, whichever box it went to, with > for Tab. */
        val typed = StringBuilder()
        private var inBox = ""
        private var isAtTab = false
        private val session = GeckoSession()
        private val input: IGeckoEditableParent = ReflectionHelpers.getField(session.textInput, "mEditable")
        private val process = Handler(Looper.getMainLooper())
        private val token = Binder()
        private val box: IGeckoEditableChild = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGeckoEditableChild::class.java)) { _, method, arguments ->
            when (method.name) {
                "asBinder" -> return@newProxyInstance token
                // Made-up ones come with the text that follows them
                "onKeyEvent" -> if (arguments[0] == KeyEvent.ACTION_DOWN && arguments[9] == false) {
                    isAtTab = arguments[1] == KeyEvent.KEYCODE_TAB
                    typed.append(if (isAtTab) '>' else (arguments[6] as Int).toChar())
                }
                "onImeReplaceText" -> {
                    typed.append(arguments[2])
                    val before = inBox
                    inBox = before.replaceRange(arguments[0] as Int, arguments[1] as Int, arguments[2] as String)
                    process.post {
                        input.onTextChange(token, inBox, 0, before.length, false)
                        input.onSelectionChange(token, inBox.length, inBox.length, false)
                        answer(REPLY)
                    }
                }
                "onImeSynchronize" -> if (!isAtTab) process.post { answer(REPLY) }
            }
            null
        } as IGeckoEditableChild

        init {
            // As once the engine runs: before that, there is no connection for a keyboard app
            val queue: Any = ReflectionHelpers.getField(session.textInput, "mQueue")
            ReflectionHelpers.setField(queue, "mState", ReflectionHelpers.getField(queue, "mReadyState"))
            input.setDefaultChild(box)
            view.setSession(session)
            entersBox()
        }

        /** A text box has the keyboard. */
        fun entersBox() {
            inBox = ""
            input.notifyIMEContext(token, 1, "", "", "", "", false, 0)
            answer(TOKEN)
            input.onTextChange(token, "", 0, Int.MAX_VALUE / 2, false)
            input.onSelectionChange(token, 0, 0, false)
            answer(FOCUS)
        }

        /** It is done with Tab, and the box that was pressed in lets go of the keyboard. */
        fun leavesBox() {
            isAtTab = false
            answer(REPLY)
            answer(BLUR)
        }

        private fun answer(what: Int) = input.notifyIME(box, what)
    }

    private fun after(ms: Long) {
        composeRule.runOnUiThread { shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS) }
        composeRule.waitForIdle()
    }

    @Before
    fun aPanelBesideAPage() {
        val tab = app.browser.uiState.value.activeTabId!!
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        composeRule.runOnIdle { app.inputModes.requestInputMode(InputMode.Keyboard) }
        composeRule.runOnIdle { WebPanelControls(app.browser, app.chrome).show("chat") }
        composeRule.runOnIdle {
            val context = app.window.activity.applicationContext
            GeckoAppShell.setApplicationContext(context)
            shadowOf(app.window.activity.getSystemService(InputMethodManager::class.java))
                .setCurrentInputMethodSubtype(InputMethodSubtype.InputMethodSubtypeBuilder().setLanguageTag("en-GB").build())
            page = TextBoxes(app.pages.last { it.first == tab }.second)
            chat = TextBoxes(app.pages.last { it.first == "chat" }.second)
        }
        // The keyboard app has long been there, and has shown that it types what the keys say
        after(1_000)
        composeRule.runOnIdle { assertSame(chat.view, focused()) }
        press(KeyEvent.KEYCODE_A)
        after(1_000)
        assertEquals("a", chat.typed.toString())
        chat.typed.clear()
    }

    @After
    fun tearDown() = app.close()

    private fun focused() = app.window.activity.window.decorView.findFocus()

    /** A key on its way through the window as in the app, with a keyboard app that leaves all of them alone. */
    private fun press(code: Int) = composeRule.runOnUiThread {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val now = SystemClock.uptimeMillis()
            val event = KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap.BUILT_IN_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
            val focus = focused()
            if (keys.beforeIme(event, focus) || keys.dispatch(event, focus)) continue
            if (action == KeyEvent.ACTION_DOWN) focus.onKeyDown(code, event) else focus.onKeyUp(code, event)
        }
    }

    @Test
    fun whatIsTypedRightAfterTab_waitsForThePanelsNextBox() {
        press(KeyEvent.KEYCODE_TAB)
        press(KeyEvent.KEYCODE_B)
        after(5)
        assertEquals("The letter waits", ">", chat.typed.toString())
        composeRule.runOnUiThread { chat.leavesBox() }
        after(5)
        press(KeyEvent.KEYCODE_E)
        after(5)
        assertEquals("And so does the next, between the two boxes", ">", chat.typed.toString())
        composeRule.runOnUiThread { chat.entersBox() }
        after(1_000)
        assertEquals(">be", chat.typed.toString())
        assertEquals("The page beside hears nothing of it", "", page.typed.toString())
    }

    @Test
    fun whatStillWaits_goesWithThePanel_andNotIntoThePageThatHasTheKeyboardThen() {
        press(KeyEvent.KEYCODE_TAB)
        press(KeyEvent.KEYCODE_B)
        composeRule.runOnUiThread { chat.leavesBox() }
        after(5)
        composeRule.runOnUiThread { WebPanelControls(app.browser, app.chrome).hide() }
        composeRule.waitForIdle()
        after(1_000)
        composeRule.runOnIdle { assertSame("The page has the keyboard", page.view, focused()) }
        assertEquals("", page.typed.toString())
        press(KeyEvent.KEYCODE_C)
        after(1_000)
        assertEquals("c", page.typed.toString())
        assertEquals(">", chat.typed.toString())
    }

    private companion object {
        // What the engine calls these, in SessionTextInput.EditableListener
        const val TOKEN = -3
        const val REPLY = -1
        const val FOCUS = 1
        const val BLUR = 2
    }
}
