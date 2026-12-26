package com.rembrowser.rembrowse.engine

import android.app.Activity
import android.app.Application
import android.graphics.Insets
import android.graphics.PointF
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.TouchpadGestures
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.IGeckoEditableChild
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * Android asks the innermost view under the mouse for the cursor. A web view always has the one
 * its page asked for, so it has to step aside while the browser's chrome has the pointer.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaneGeckoViewTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val pageCursor = PointerIcon.getSystemIcon(context, PointerIcon.TYPE_TEXT)
    private val chromeCursor = PointerIcon.getSystemIcon(context, PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)
    private var chromeHasPointer = false

    // The screen, with a pane's web view filling it: the same nesting as in the app
    private val view = PaneGeckoView(context, chromeHasPointer = { chromeHasPointer }).apply { pointerIcon = pageCursor }
    private val screen = FrameLayout(context).apply {
        pointerIcon = chromeCursor
        addView(view, FrameLayout.LayoutParams(400, 300))
        measure(400, 300)
        layout(0, 0, 400, 300)
    }

    private fun cursorAt(x: Float, y: Float): PointerIcon? {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, x, y, 0)
        event.source = InputDevice.SOURCE_MOUSE
        return try {
            screen.onResolvePointerIcon(event, 0)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun thePageChoosesTheCursorOverItsView() {
        assertEquals(pageCursor, cursorAt(200f, 150f))
    }

    @Test
    fun theChromeChoosesTheCursorWhileItHasThePointer() {
        chromeHasPointer = true
        assertNull(view.onResolvePointerIcon(MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_MOVE, 2f, 150f, 0), 0))
        assertEquals("The screen's cursor shows through", chromeCursor, cursorAt(2f, 150f))

        chromeHasPointer = false
        assertEquals(pageCursor, cursorAt(2f, 150f))
    }

    @Test
    fun aPaneThatMoves_isNoticed_withItsViewAlreadyThere_untilItGoes() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val inPane = View(activity)
        val seen = mutableListOf<List<Int>>()
        inPane.addOnAttachStateChangeListener(PlaceWatcher { seen += IntArray(2).also(inPane::getLocationOnScreen).toList() })
        val pane = FrameLayout(activity).apply { addView(inPane, FrameLayout.LayoutParams(400, 300)) }
        val content = FrameLayout(activity).apply { addView(pane, FrameLayout.LayoutParams(400, 300)) }
        activity.setContentView(content)
        shadowOf(Looper.getMainLooper()).idle()
        val (left, top) = IntArray(2).also(content::getLocationOnScreen)
        seen.clear()

        pane.layout(57, 77, 457, 377)
        pane.layout(257, 77, 657, 377)
        assertEquals(listOf(listOf(left + 57, top + 77), listOf(left + 257, top + 77)), seen)

        content.removeView(pane)
        pane.layout(0, 0, 400, 300)
        assertEquals("Not once it has left the window", 2, seen.size)
    }

    /** Nothing in the window is pressed by it, so its pane couldn't tell that the page is in use. */
    @Test
    fun aScreenReadersClick_isToldOf_beforeThePageHearsIt() {
        val heard = mutableListOf<String>()
        val ofPage = object : AccessibilityNodeProvider() {
            override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
                heard += "$action at $virtualViewId"
                return true
            }
        }
        view.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
            override fun getAccessibilityNodeProvider(host: View): AccessibilityNodeProvider = ofPage
        })
        view.onAccessibilityClick = { heard += "told" }

        val nodes = view.accessibilityNodeProvider!!
        assertTrue(nodes.performAction(7, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null))
        assertTrue(nodes.performAction(7, AccessibilityNodeInfo.ACTION_CLICK, null))

        assertEquals(listOf("64 at 7", "told", "16 at 7"), heard)
        assertSame("Android asks for it anew each time", nodes, view.accessibilityNodeProvider)
    }

    /** The engine lays a page out for its view and what the page was last told, once the view's size changes. */
    @Test
    fun aTextBoxCutOffFromTheKeyboard_getsLettersThroughThePagesWindow_untilTheKeyboardAppHasStartedAnew() {
        GeckoAppShell.setApplicationContext(context)
        val session = GeckoSession()
        val input: Any = ReflectionHelpers.getField(session.textInput, "mEditable")
        val sent = mutableListOf<Pair<Any?, Any?>>()
        fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
        fun engine(noted: MutableList<Pair<Any?, Any?>>) =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGeckoEditableChild::class.java)) { _, method, arguments ->
                if (method.name == "onKeyEvent") noted += arguments[0] to arguments[1]
                null
            }
        fun key(action: Int, code: Int) = KeyEvent(0, 0, action, code, 0, 0, 3, 0, 0, InputDevice.SOURCE_KEYBOARD)
        view.setSession(session)
        ReflectionHelpers.setField(input, "mDefaultChild", engine(sent))
        ReflectionHelpers.setField(input, "mIMEState", 1)
        assertTrue(view.losesWhatKeyboardAppTypes)

        val a = KeyEvent.KEYCODE_A
        assertTrue(view.sendKeyPastKeyboardApp(key(KeyEvent.ACTION_DOWN, a)))
        assertEquals(listOf<Pair<Any?, Any?>>(KeyEvent.ACTION_DOWN to a), sent)

        // The page's window is in front again, and the keyboard app starts anew with its text box
        ReflectionHelpers.setField(input, "mFocusedChild", engine(mutableListOf()))
        after(400)
        assertTrue("It may not be there yet", view.losesWhatKeyboardAppTypes)
        view.onCreateInputConnection(EditorInfo())
        after(400)
        assertTrue("Still", view.losesWhatKeyboardAppTypes)
        after(101)
        assertFalse(view.losesWhatKeyboardAppTypes)
        view.onCreateInputConnection(EditorInfo())
        assertFalse("Started anew for another reason", view.losesWhatKeyboardAppTypes)

        // As long as the typing goes on, in the same way: the text box would have a letter by its own way sooner
        ReflectionHelpers.setField(input, "mFocusedChild", null)
        assertTrue(view.losesWhatKeyboardAppTypes)
        ReflectionHelpers.setField(input, "mFocusedChild", engine(mutableListOf()))
        for (code in listOf(KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER)) {
            after(400)
            assertTrue(view.sendKeyPastKeyboardApp(key(KeyEvent.ACTION_DOWN, code)))
            assertTrue(view.sendKeyPastKeyboardApp(key(KeyEvent.ACTION_UP, code)))
            assertEquals(listOf<Pair<Any?, Any?>>(KeyEvent.ACTION_DOWN to code, KeyEvent.ACTION_UP to code), sent.takeLast(2))
        }
        assertEquals(7, sent.size)
        after(501)
        assertFalse(view.losesWhatKeyboardAppTypes)
        while (sent.size > 1) sent.removeAt(sent.lastIndex)

        // The letter pressed before ends where it began, and the next one is the text box's own
        assertTrue(view.sendKeyPastKeyboardApp(key(KeyEvent.ACTION_UP, a)))
        assertEquals(listOf<Pair<Any?, Any?>>(KeyEvent.ACTION_DOWN to a, KeyEvent.ACTION_UP to a), sent)
        assertTrue(view.onKeyDown(KeyEvent.KEYCODE_B, key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_B)))
        assertTrue(view.onKeyUp(KeyEvent.KEYCODE_B, key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_B)))
        after(0)
        assertEquals("Only the letter that had to", 2, sent.size)

        // What comes without the keyboard app, as from a remote control of the device
        ReflectionHelpers.setField(input, "mFocusedChild", null)
        assertTrue(view.onKeyDown(a, key(KeyEvent.ACTION_DOWN, a)))
        assertTrue(view.onKeyUp(a, key(KeyEvent.ACTION_UP, a)))
        assertEquals(4, sent.size)

        // An accent waits in the keyboard app: the letter it belongs to has to go there
        ReflectionHelpers.setField(input, "mFocusedChild", engine(mutableListOf()))
        assertTrue(view.losesWhatKeyboardAppTypes)
        view.accentWaitsInKeyboardApp()
        assertFalse(view.losesWhatKeyboardAppTypes)

        // From one text box to the next, neither has the keyboard for a moment. Nothing pressed in it, nothing lost
        ReflectionHelpers.setField(input, "mFocusedChild", null)
        view.onCreateInputConnection(EditorInfo())
        ReflectionHelpers.setField(input, "mFocusedChild", engine(mutableListOf()))
        view.onCreateInputConnection(EditorInfo())
        assertFalse(view.losesWhatKeyboardAppTypes)

        // One that builds characters gets the letters as soon as the text box is back
        ReflectionHelpers.setField(input, "mFocusedChild", null)
        assertTrue(view.losesWhatKeyboardAppTypes)
        ReflectionHelpers.setField(input, "mFocusedChild", engine(mutableListOf()))
        assertTrue(view.losesWhatKeyboardAppTypes)
        val keyboards = context.getSystemService(InputMethodManager::class.java)
        shadowOf(keyboards).setCurrentInputMethodSubtype(InputMethodSubtype.InputMethodSubtypeBuilder().setLanguageTag("ja").build())
        assertFalse(view.losesWhatKeyboardAppTypes)
        ReflectionHelpers.setField(input, "mFocusedChild", null)
        assertTrue(view.losesWhatKeyboardAppTypes)
        view.releaseSession()
    }

    /** Android connects the keyboard app to the page by itself as well, as each time a menu has closed. */
    @Test
    fun theOnScreenKeyboard_comesUpForATextBox_notAgainWhenTheWindowIsBack() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        GeckoAppShell.setApplicationContext(context)
        val session = GeckoSession()
        val view = PaneGeckoView(activity)
        var asked = 0
        session.textInput.setDelegate(object : GeckoSession.TextInputDelegate {
            // At once, as Android does it for the view that has the focus
            override fun restartInput(session: GeckoSession, reason: Int) {
                view.onCreateInputConnection(EditorInfo())
            }

            override fun showSoftInput(session: GeckoSession) {
                asked++
            }
        })
        activity.setContentView(view)
        shadowOf(Looper.getMainLooper()).idle()
        view.setSession(session)
        view.requestFocus()

        // A finger has put the page's focus in a text box
        val input: Any = ReflectionHelpers.getField(session.textInput, "mEditable")
        val hasFocus = 1
        val byTheUser = 1 shl 1
        ReflectionHelpers.setField(input, "mIMEState", hasFocus)
        ReflectionHelpers.setField(input, "mIMEFlags", byTheUser)
        session.textInput.delegate.restartInput(session, GeckoSession.TextInputDelegate.RESTART_REASON_FOCUS)
        assertEquals(1, asked)

        // The user has put the keyboard away, and opens and closes a menu
        fun whileAnotherWindowIsInFront(action: () -> Unit) {
            view.onWindowFocusChanged(false)
            action()
            view.onWindowFocusChanged(true)
            view.onCreateInputConnection(EditorInfo())
        }
        whileAnotherWindowIsInFront {}
        assertEquals("Nobody asked for it", 1, asked)

        // Android's list of keyboard apps is such a window as well, and nobody else brings up the one chosen there
        whileAnotherWindowIsInFront { chooseKeyboardApp("another.keyboard/.Keys") }
        assertEquals(2, asked)
        whileAnotherWindowIsInFront {}
        assertEquals("Nobody asked for the new one either", 2, asked)

        // It crashes while the user is typing, and Android starts it anew
        SystemClock.sleep(2_000)
        view.onCreateInputConnection(EditorInfo())
        assertEquals(3, asked)

        // The focus was in the address bar for a moment
        view.clearFocus()
        view.requestFocus()
        view.onCreateInputConnection(EditorInfo())
        assertEquals("Nobody asked for it there", 3, asked)

        // The same box is tapped once more: it has the page's focus already, so the keyboard app isn't started anew
        ReflectionHelpers.callInstanceMethod<Unit>(
            input,
            "toggleSoftInput",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType!!, true),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType!!, hasFocus)
        )
        assertEquals(4, asked)

        // Up already, it stays, as when the device is turned
        val up = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 300))
            .setVisible(WindowInsets.Type.ime(), true)
            .build()
        ReflectionHelpers.setField(view.rootView.parent, "mLastWindowInsets", up)
        whileAnotherWindowIsInFront {}
        assertEquals(5, asked)
        view.releaseSession()
    }

    private fun chooseKeyboardApp(name: String) {
        Settings.Secure.putString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, name)
    }

    /** What is shown to a hardware keyboard's user is the keyboard app's own business. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun withAHardwareKeyboard_theKeyboardAppIsAskedEachTime() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        GeckoAppShell.setApplicationContext(context)
        val session = GeckoSession()
        var asked = 0
        session.textInput.setDelegate(object : GeckoSession.TextInputDelegate {
            override fun showSoftInput(session: GeckoSession) {
                asked++
            }
        })
        val view = PaneGeckoView(activity)
        activity.setContentView(view)
        shadowOf(Looper.getMainLooper()).idle()
        view.setSession(session)
        view.requestFocus()
        val input: Any = ReflectionHelpers.getField(session.textInput, "mEditable")
        ReflectionHelpers.setField(input, "mIMEState", 1)
        ReflectionHelpers.setField(input, "mIMEFlags", 1 shl 1)
        view.onCreateInputConnection(EditorInfo())
        assertEquals(1, asked)
        view.releaseSession()
    }

    /**
     * A text box notes that Shift went down, and a shortcut takes the keyboard away before it is let
     * go. Back in the page, Enter was Shift+Enter, and the arrows selected.
     */
    @Test
    fun aTextBoxLeftByAShortcut_doesNotGoOnHoldingShift() {
        GeckoAppShell.setApplicationContext(context)
        val session = GeckoSession()
        val input: Any = ReflectionHelpers.getField(session.textInput, "mEditable")
        val heard = mutableListOf<Pair<Any?, Boolean>>()
        val engine = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGeckoEditableChild::class.java)) { _, method, arguments ->
            if (method.name == "onKeyEvent" && arguments[0] == KeyEvent.ACTION_DOWN) {
                heard += arguments[1] to ((arguments[3] as Int) and KeyEvent.META_SHIFT_ON != 0)
            }
            null
        }
        view.setSession(session)
        for (child in listOf("mDefaultChild", "mFocusedChild")) ReflectionHelpers.setField(input, child, engine)
        ReflectionHelpers.setField(input, "mIMEState", 1)
        val keys = BrowserKeys(BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository()), BrowserChromeState())
        fun press(code: Int, meta: Int = 0): Boolean {
            val event = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
            val taken = keys.dispatch(event, view)
            if (!taken) view.onKeyDown(code, event)
            shadowOf(Looper.getMainLooper()).idle()
            return taken
        }
        val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON

        press(KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals("As long as nobody lets go of it", listOf<Pair<Any?, Boolean>>(KeyEvent.KEYCODE_ENTER to true), heard)

        press(KeyEvent.KEYCODE_CTRL_LEFT, shift or ctrl)
        assertTrue(press(KeyEvent.KEYCODE_TAB, shift or ctrl))
        // Shift is let go in the tab before. Back here:
        heard.clear()
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf<Pair<Any?, Boolean>>(KeyEvent.KEYCODE_ENTER to false), heard)

        // Shift+Tab goes from the text box to a link, and Shift is let go there
        fun physical(action: Int, code: Int, meta: Int = 0) {
            val event = KeyEvent(0, 0, action, code, 0, meta, KeyCharacterMap.BUILT_IN_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
            if (!keys.beforeIme(event, view)) {
                if (action == KeyEvent.ACTION_DOWN) view.onKeyDown(code, event) else view.onKeyUp(code, event)
            }
            shadowOf(Looper.getMainLooper()).idle()
        }
        physical(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        physical(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, shift)
        ReflectionHelpers.setField(input, "mFocusedChild", null)
        ReflectionHelpers.setField(input, "mIMEState", 0)
        physical(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, shift)
        physical(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        heard.clear()
        physical(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)
        physical(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf<Pair<Any?, Boolean>>(KeyEvent.KEYCODE_TAB to false, KeyEvent.KEYCODE_ENTER to false), heard)
        view.releaseSession()
    }

    @Test
    fun aPage_hearsWhatItsViewLosesToTheOnScreenKeyboard_withEachNewSize() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        GeckoAppShell.setApplicationContext(context)
        val session = GeckoSession()
        fun told(): Int = ReflectionHelpers.getField(session, "mKeyboardHeight")
        val view = PaneGeckoView(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(view, FrameLayout.LayoutParams(400, 600)) })
        shadowOf(Looper.getMainLooper()).idle()
        view.setSession(session)

        // The keyboard covers Android's own bar, which the window's content keeps clear of anyway
        fun keyboard(height: Int) {
            val insets = WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
                .build()
            ReflectionHelpers.setField(view.rootView.parent, "mLastWindowInsets", insets)
            activity.window.decorView.dispatchApplyWindowInsets(insets)
        }
        keyboard(324)
        view.layout(0, 0, 400, 300)
        assertEquals("Nobody says that the view loses anything to it", 0, told())

        var share = 1f
        view.keyboardShare = { share }
        view.layout(0, 0, 400, 310)
        assertEquals(300, told())
        share = 0.25f
        view.layout(0, 0, 400, 320)
        assertEquals(75, told())

        keyboard(0)
        assertEquals("Only with a new size", 75, told())
        view.layout(0, 0, 400, 600)
        assertEquals(0, told())
    }

    @Test
    fun enterPastTheKeyboardApp_isLeftToTheKeyboardAppWithoutAPage() {
        // No GeckoSession is attached, so there is no key path to send it through
        assertEquals(false, view.sendKeyPastKeyboardApp(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
        assertEquals(false, view.sendKeyPastKeyboardApp(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)))
    }

    @Test
    fun theBackKey_stopsAtThePage_soItKeepsTheFocus() {
        // Android has already given it to the window's Back handlers
        assertEquals(true, view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertEquals(true, view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertEquals("Other keys go on as before", false, view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)))
    }

    @Test
    fun takesKeysPastTheKeyboardApp_isFalseWithoutAPage() {
        assertEquals(false, view.takesKeysPastKeyboardApp(enter = false))
        assertEquals(false, view.takesKeysPastKeyboardApp(enter = true))
    }

    /** A page's own fields say it themselves, through the engine, when their tab is private. */
    @Test
    fun theDeveloperToolsOfAPrivatePage_askTheKeyboardAppNotToLearn() {
        GeckoAppShell.setApplicationContext(context)
        for (isPrivate in listOf(false, true)) {
            val tools = PaneGeckoView(context).apply {
                takesCode = true
                setSession(GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(isPrivate).build()))
            }
            val told = EditorInfo()
            tools.onCreateInputConnection(told)
            assertEquals(isPrivate, told.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        }
    }

    // A web view keeps Compose's made-up hover moves from the page only during a two-finger
    // scroll it took (TouchpadGestureHoverGuardTest drives that through Compose). Without a page
    // it declines the press and is handed nothing more of the gesture, the lift included, so it
    // must not wait for one: hover goes on reaching it. lastPointerPosition shows what reached it.
    @Test
    fun withoutAPage_aTouchpadScrollIsDeclined_andHoverGoesOnReachingTheView() {
        val gestures = TouchpadGestures()
        try {
            screen.dispatchGenericMotionEvent(gestures.hover(100f, 100f, eventTime = 900L))
            assertEquals(PointF(100f, 100f), view.lastPointerPosition)

            val swipe = gestures.swipe(100f, 100f, steps = List(4) { 0f to 15f })
            assertFalse(screen.dispatchTouchEvent(swipe.first()))
            swipe.drop(1).forEach { screen.dispatchTouchEvent(it) }

            screen.dispatchGenericMotionEvent(gestures.hover(120f, 110f, eventTime = 1_200L))
            assertEquals(PointF(120f, 110f), view.lastPointerPosition)
        } finally {
            gestures.recycle()
        }
    }
}
