package com.rembrowser.rembrowse.engine

import android.app.Application
import android.graphics.Rect
import android.graphics.RectF
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.util.KeyboardAppHabits
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.IGeckoEditableChild
import org.mozilla.gecko.IGeckoEditableParent
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * What is typed right after the caret goes to another text box, over GeckoView's own text input. The page and the
 * keyboard app are stand-ins ([StandInPage], [StandInKeyboardApp]): they show that RemBrowse keeps to what was read
 * in the engine's sources, not that the engine does.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], shadows = [KeysBetweenBoxesTest.Layout::class])
class KeysBetweenBoxesTest {

    /** A keyboard whose keys say what is printed on them, with a dead ´ left of 1, and Shift. */
    @Implements(KeyCharacterMap::class)
    class Layout {
        companion object {
            @JvmStatic
            @Implementation
            fun load(deviceId: Int): KeyCharacterMap = Shadow.newInstanceOf(KeyCharacterMap::class.java)

            @JvmStatic
            @Implementation
            fun nativeGetKeyboardType(map: Long): Int = KeyCharacterMap.FULL

            @JvmStatic
            @Implementation
            fun nativeGetCharacter(map: Long, keyCode: Int, meta: Int): Char = when {
                meta and (KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON) != 0 -> '\u0000'
                keyCode == KeyEvent.KEYCODE_GRAVE -> '\u0301'
                keyCode == KeyEvent.KEYCODE_SPACE -> ' '
                keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (keyCode - KeyEvent.KEYCODE_0)
                keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z ->
                    (if (meta and KeyEvent.META_SHIFT_ON != 0) 'A' else 'a') + (keyCode - KeyEvent.KEYCODE_A)
                else -> '\u0000'
            }

            @JvmStatic
            @Implementation
            fun nativeGetEvents(map: Long, characters: CharArray): Array<KeyEvent>? {
                val code = codeOf(characters.single()) ?: return null
                return arrayOf(KeyEvent(KeyEvent.ACTION_DOWN, code), KeyEvent(KeyEvent.ACTION_UP, code))
            }

            fun codeOf(character: Char): Int? = when (character.lowercaseChar()) {
                in 'a'..'z' -> KeyEvent.KEYCODE_A + (character.lowercaseChar() - 'a')
                in '0'..'9' -> KeyEvent.KEYCODE_0 + (character - '0')
                ' ' -> KeyEvent.KEYCODE_SPACE
                '\t' -> KeyEvent.KEYCODE_TAB
                '\n' -> KeyEvent.KEYCODE_ENTER
                '\b' -> KeyEvent.KEYCODE_DEL
                '´' -> KeyEvent.KEYCODE_GRAVE
                else -> null
            }
        }
    }

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val clock = Handler(Looper.getMainLooper())
    private val habits = KeyboardAppHabits()
    private val view = PaneGeckoView(context, keyboardHabits = habits)
    private val session = GeckoSession()
    private val input: IGeckoEditableParent = ReflectionHelpers.getField(session.textInput, "mEditable")
    private val keys = BrowserKeys(BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository()), BrowserChromeState())
    private val page = StandInPage()
    private val keyboardApp = StandInKeyboardApp()

    private fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    @Before
    fun aPageWithAKeyboardApp() {
        GeckoAppShell.setApplicationContext(context)
        // As once the engine runs: before that, there is no connection for a keyboard app
        val queue: Any = ReflectionHelpers.getField(session.textInput, "mQueue")
        ReflectionHelpers.setField(queue, "mState", ReflectionHelpers.getField(queue, "mReadyState"))
        input.setDefaultChild(page.window)
        session.textInput.setDelegate(keyboardApp)
        view.setSession(session)
        speak("en-GB")
    }

    @After
    fun thePageCloses() {
        view.releaseSession()
    }

    private fun speak(language: String) = shadowOf(context.getSystemService(InputMethodManager::class.java))
        .setCurrentInputMethodSubtype(InputMethodSubtype.InputMethodSubtypeBuilder().setLanguageTag(language).build())

    /** Whether an add-on's popup shows the page. That is a window of its own, where only the page view sees the keys. */
    private var isInPopup = false

    /** A key of the physical keyboard, on its way through the window as in the app. */
    private fun key(action: Int, code: Int, meta: Int = 0, repeat: Int = 0, device: Int = KeyCharacterMap.BUILT_IN_KEYBOARD) {
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(now, now, action, code, repeat, meta, device, 0, 0, InputDevice.SOURCE_KEYBOARD)
        val window = keys.takeUnless { isInPopup }
        if (window?.beforeIme(event, view) == true || keyboardApp.uses(event) || window?.dispatch(event, view) == true) return
        if (action == KeyEvent.ACTION_DOWN) view.onKeyDown(code, event) else view.onKeyUp(code, event)
    }

    /** Presses the keys for [text] one after another, each [every] ms after the last and let go half-way. */
    private fun type(text: String, every: Long) {
        for (character in text) {
            val code = checkNotNull(Layout.codeOf(character)) { "No key for $character" }
            val meta = if (character.isUpperCase()) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
            key(KeyEvent.ACTION_DOWN, code, meta)
            after(every / 2)
            key(KeyEvent.ACTION_UP, code, meta)
            after(every - every / 2)
        }
    }

    private fun click() {
        val now = SystemClock.uptimeMillis()
        MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 5f, 5f, 0).let {
            view.onTouchEvent(it)
            it.recycle()
        }
    }

    private fun loseFocus() {
        ReflectionHelpers.callInstanceMethod<Unit>(
            view, "onFocusChanged",
            ClassParameter.from(Boolean::class.javaPrimitiveType, false),
            ClassParameter.from(Int::class.javaPrimitiveType, 0),
            ClassParameter.from(Rect::class.java, null)
        )
    }

    private fun goToAnotherTabAndBack() {
        view.releaseSession()
        view.setSession(session)
    }

    /** The tab that shows the page. Its runtime is never started, and can't be made any other way. */
    private val tab by lazy {
        val unsafe = Class.forName("sun.misc.Unsafe")
        val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        GeckoSessionHandle(
            tabId = "tab",
            runtime = unsafe.getMethod("allocateInstance", Class::class.java).invoke(instance, GeckoRuntime::class.java) as GeckoRuntime,
            session = session,
            mainHandler = clock,
            listener = object : SessionEventListener {
                override fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate) = Unit
                override fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean) = Unit
                override fun onPromptDismissed(promptId: String) = Unit
                override fun onCloseRequested(tabId: String) = Unit
            },
            onFocused = {},
            shownIn = { view }
        )
    }

    private fun beginToLeaveThePage() = tab.leavingPage()

    private fun arriveAtAnotherPage() = tab.atNewPage()

    /** The caret in the first box, the keyboard app there, and a name typed at leisure, before the page gets [busy]. */
    private fun begin(vararg places: Place, busy: Long = 1) {
        page.busyMs = 1
        page.show(places.toList())
        after(400)
        type("anna", every = 200)
        assertEquals("What everything here begins with", "anna", places[0].text)
        page.busyMs = busy
        keyboardApp.typed.clear()
    }

    /** The first box with [others] after it, once Tab was pressed in it [soon] ms ago. */
    private fun tabbed(vararg others: Place, soon: Long = 60, busy: Long = 1): Place {
        val first = Place()
        begin(first, *others, busy = busy)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)
        after(soon)
        return first
    }

    // ---- The fault

    @Test
    fun theFirstLetterAfterTab_getsToTheNextBox_howeverSoonItIsPressed() {
        for (soon in listOf(1L, 5, 10, 20, 30, 40, 60, 80, 100, 130, 160, 250, 400)) {
            val password = Place()
            val name = tabbed(password, soon = soon)
            type("berg", every = 200)
            assertEquals("Pressed $soon ms after Tab", listOf("anna", "berg"), listOf(name.text, password.text))
        }
    }

    /** As it was: the stand-ins lose the letters that were seen to be lost. */
    @Test
    fun withAKeyboardAppNobodyKnows_theLetterIsLost_asItAlwaysWas() {
        speak("")
        for ((soon, arrives) in listOf(40L to "erg", 60L to "erg", 100L to "erg", 160L to "berg")) {
            val password = Place()
            val name = tabbed(password, soon = soon)
            type("berg", every = 200)
            assertEquals("Pressed $soon ms after Tab", listOf("anna", arrives), listOf(name.text, password.text))
        }
    }

    @Test
    fun aWholeForm_typedInOneGo_isWhole_howeverBusyThePageIsWithEachKey() {
        for (busy in listOf(1L, 30, 130, 900)) {
            for (every in listOf(6L, 40, 70, 110, 170)) {
                val boxes = List(4) { Place() }
                begin(*boxes.toTypedArray(), busy = busy)
                type("\tbo\tc\tdora", every)
                after(60_000)
                assertEquals("A key every $every ms, each keeps the page for $busy", listOf("anna", "bo", "c", "dora"), boxes.map { it.text })
            }
        }
    }

    /** However fast one types, and whatever the page does meanwhile: at worst a letter is missing. */
    @Test
    fun noLetterEverGetsIntoAnotherBox() {
        for ((i, busy) in listOf(1L, 60, 130, 300, 900, 3_000, 1, 60, 130, 300).withIndex()) {
            page.framesComeFirst = i < 6
            for (every in 6L..150L step 9) {
                val boxes = List(4) { Place() }
                begin(*boxes.toTypedArray(), busy = busy)
                type("\tbbb\tccc\tddd", every)
                after(180_000)
                for ((box, own) in boxes.map { it.text } zip listOf("anna", "bbb", "ccc", "ddd")) {
                    assertTrue("$box for $own: a key every $every ms, each keeps the page for $busy", own.startsWith(box))
                }
            }
        }
    }

    @Test
    fun shiftAndTab_goBack_andTheLettersWithThem() {
        val (first, last) = List(2) { Place() }
        begin(first, last)
        type("\t", every = 400)
        type("berg", every = 200)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
        after(60)
        type("Otto", every = 90)
        after(500)
        // Tab selects what is in a box
        assertEquals(listOf("Otto", "berg"), listOf(first.text, last.text))
    }

    // ---- What isn't a text box, or doesn't let Tab go

    /** Long after Tab, too: the keyboard app is told to start anew as the box is left, and types into nothing then. */
    @Test
    fun aButtonAfterTheBox_getsWhatIsPressedOnIt() {
        for (soon in listOf(60L, 1_000)) {
            for ((pressed, key) in listOf(" " to "Space", "\n" to "Enter", "x" to "x")) {
                val button = Place(isBox = false)
                val name = tabbed(button, soon = soon)
                type(pressed, every = 60)
                after(100)
                assertEquals("$soon ms after Tab", listOf("↓$key", "↑$key"), button.heard)
                assertEquals("anna", name.text)
            }
        }
    }

    /** Tab goes on from there by the page's window, and so does what is typed until the box has the keyboard. */
    @Test
    fun aBoxAfterAButton_getsItsLetters_inOrder() {
        for (every in listOf(40L, 90, 160)) {
            for (busy in listOf(1L, 30, 130)) {
                val (name, city) = List(2) { Place() }
                begin(name, Place(isBox = false), city, busy = busy)
                type("\t\tulm", every)
                after(5_000)
                assertEquals("A key every $every ms, each keeps the page for $busy", listOf("anna", "ulm"), listOf(name.text, city.text))
            }
        }
    }

    /**
     * The page is far behind: keys for the button's side are still on their way to its window as the box gets the
     * keyboard. What is typed for the box follows them there, also after a pause, or it would be there before them.
     */
    @Test
    fun aBoxAfterAButton_getsItsLettersOnly_onAPageThatIsFarBehind() {
        for (kindMs in listOf(1L, 30)) {
            page.kindMs = kindMs
            for (busy in listOf(100L, 160, 230, 300)) {
                for (every in listOf(40L, 80)) {
                    val (name, city, last) = List(3) { Place() }
                    begin(name, Place(isBox = false), city, last, busy = busy)
                    type("\t\tulm\tabc", every)
                    after(600)
                    type("xyz", every)
                    after(20_000)
                    assertEquals("A key every $every ms, each keeps the page for $busy", listOf("anna", "ulm", "abcxyz"), listOf(name, city, last).map { it.text })
                }
            }
        }
    }

    /** Nor does anything typed for the next box get into the frame, once the page has caught up with its window. */
    @Test
    fun aFrameOfAnotherSite_andTheBoxesAroundIt_getTheirsOnly_onAPageThatIsFarBehind() {
        for (framesFirst in listOf(true, false)) {
            page.framesComeFirst = framesFirst
            for (busy in listOf(100L, 160, 250)) {
                for (every in listOf(40L, 80)) {
                    val (name, city, last) = List(3) { Place() }
                    val card = Place(process = Process())
                    begin(name, Place(isBox = false), city, card, last, busy = busy)
                    type("\t", every = 500)
                    type("\tulm\t42\tabc", every)
                    after(20_000)
                    assertEquals("A key every $every ms, each keeps the page for $busy", listOf("anna", "ulm", "42", "abc"), listOf(name, city, card, last).map { it.text })
                }
            }
        }
    }

    /** Links in a frame of another site never tell. The next page's button does, and is waited for all the same. */
    @Test
    fun aPageThatTells_isWaitedFor_thoughTheLastOneDidNot() {
        val links = Process().let { frame -> Array(2) { Place(process = frame, isBox = false) } }
        begin(Place(), *links)
        repeat(3) { type("\t", every = 2_000) }
        after(10_000)
        val (name, city, last) = List(3) { Place() }
        val card = Place(process = Process())
        begin(name, Place(isBox = false), city, card, last, busy = 160)
        type("\t", every = 500)
        type("\tulm\t42\tabc", every = 40)
        after(20_000)
        assertEquals(listOf("anna", "ulm", "42", "abc"), listOf(name, city, card, last).map { it.text })
    }

    /**
     * A game keeps every key for itself, so nothing is ever heard of them. That holds up what is pressed behind Tab
     * once. And the engine, which holds on to each key it was to tell of, is asked only now and then.
     */
    @Test
    fun aGame_isWaitedForOnce_andAskedNowAndThen() {
        val game = Place(isBox = false, keepsTab = true, tellsNothing = true)
        begin(Place(), game)
        type("\t", every = 1_000)
        for (waits in listOf(800L, 200, 200)) {
            game.heard.clear()
            type("\tw", every = 40)
            after(waits)
            assertEquals(listOf("↓Tab", "↑Tab", "↓w", "↑w"), game.heard)
            after(2_000)
        }
        page.asked = 0
        type("wasd".repeat(100), every = 100)
        assertTrue("Asked ${page.asked} times in 40 s", page.asked in 1..5)
    }

    /** An editor that writes a tab. Nothing says that the caret won't move, so the letters wait for a moment. */
    @Test
    fun anEditorThatKeepsTab_getsTheLettersInTheirOrder_andSoon() {
        val editor = Place(keepsTab = true)
        begin(editor, Place())
        type("\tif", every = 20)
        after(60)
        assertEquals("anna\tif", editor.text)
        assertEquals("They did without the keyboard app", "", keyboardApp.typed.toString())
        type("x", every = 60)
        assertEquals("anna\tifx", editor.text)
        assertEquals("And it has the keys again", "x", keyboardApp.typed.toString())
    }

    /**
     * It tells of the tab it has written, with the page's next frame, and only a box that has kept the caret can do
     * so. That shortens the wait: where nothing is told, the letter is there only after 0.16 s.
     */
    @Test
    fun anEditorThatTellsOfTheTabItWrote_hasTheNextLetterSooner() {
        for (busy in listOf(1L, 30)) for (shift in listOf(0, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)) {
            val editor = Place(keepsTab = true)
            begin(editor, Place(), busy = busy)
            if (shift != 0) key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, meta = shift)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, meta = shift)
            after(10)
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, meta = shift)
            if (shift != 0) key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
            after(10)
            type("i", every = 20)
            after(80 + 2 * busy)
            assertEquals("Each key keeps the page for $busy ms, shift $shift", "anna\ti", editor.text)
        }
    }

    /**
     * What the page tells of a key before Tab is no word of an editor that has kept Tab. Keys that waited together go
     * out together, and GeckoView gets to them only after that, so nothing shows yet that the first of them is owed.
     */
    @Test
    fun aLetterThatGoesOutTogetherWithTab_isNoSignThatTabWasKept() {
        page.hopMs = 40
        for (every in listOf(20L, 30, 40, 50, 60)) {
            val city = Place()
            val card = Place(process = Process())
            val name = Place()
            begin(name, city, card, busy = 60)
            type("\tbc\t42", every)
            after(2_000)
            assertEquals("A key every $every ms", listOf("anna", "bc", "42"), listOf(name.text, city.text, card.text))
        }
    }

    /** It has the letter ready, but GeckoView hasn't got to that yet as Tab goes out. */
    @Test
    fun aLetterOfTheKeyboardApp_rightBeforeTab_isNoSignThatTabWasKept() {
        assertEquals(listOf("annab", "42"), typedIntoASlowFrame { key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_B) })
    }

    /** The page answers it as soon as it has come to it, and tells of the new line only with its next frame. */
    @Test
    fun anEnter_rightBeforeTab_isNoSignThatTabWasKept() {
        assertEquals(listOf("anna\n", "42"), typedIntoASlowFrame(busy = 60) {
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
            after(75)
        })
    }

    /** What is in a box, and in the one behind it in a slow frame of another site, once [before] and then Tab and 42 are typed. */
    private fun typedIntoASlowFrame(busy: Long = 1, before: () -> Unit): List<String> {
        page.hopMs = 55
        val name = Place()
        val card = Place(process = Process())
        begin(name, card, busy = busy)
        after(600)
        before()
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)
        after(20)
        type("42", every = 30)
        after(1_000)
        return listOf(name.text, card.text)
    }

    /** First come the letters that waited, and then what the keyboard app types, which has the keys again by then. */
    @Test
    fun whatIsTypedOn_inAnEditorThatKeepsTab_staysInOrder() {
        for (every in listOf(30L, 45, 60, 90, 140)) for (busy in listOf(1L, 10, 20, 40, 60)) {
            val editor = Place(keepsTab = true)
            begin(editor, Place(), busy = busy)
            // The keyboard app has the keys again after a pause
            after(600)
            type("\tabcdefghij", every)
            // The page may still be busy with some of them
            after(520)
            type("klm", every)
            after(5_000)
            assertEquals("A key every $every ms, each keeps the page for $busy", "anna\tabcdefghijklm", editor.text)
        }
    }

    /**
     * A web terminal takes every key itself and leaves its hidden text box as it is. So the engine owes the answers to
     * all that was typed there, and RemBrowse mustn't wait for them.
     */
    @Test
    fun aWebTerminal_getsWhatIsTypedAfterTab_inItsOrder_andSoon() {
        val terminal = Place(keepsTab = true, refuses = { true })
        val name = Place()
        begin(name, terminal)
        type("\t", every = 1_000)
        for (every in listOf(30L, 70, 110)) {
            terminal.heard.clear()
            type("cd\tx\ty\n", every)
            after(250)
            assertEquals(
                "A key every $every ms", listOf("typed c", "typed d", "↓Tab", "typed x", "↓Tab", "typed y", "↓Enter"),
                terminal.heard.filterNot { it.startsWith("↑") }
            )
        }
        assertEquals(listOf("anna", ""), listOf(name.text, terminal.text))
    }

    /** By `maxlength`, or by a page that lets only digits in. */
    @Test
    fun aLetterThatABoxRefuses_holdsUpNothing() {
        for (busy in listOf(1L, 60)) {
            for (every in listOf(40L, 90, 200)) {
                val (first, code, last) = listOf(Place(refuses = { it == "x" }), Place(refuses = { it.any(Char::isLetter) }), Place())
                begin(first, code, last, busy = busy)
                type("x\t1a2b\tulm", every)
                after(1_500)
                assertEquals("A key every $every ms, each keeps the page for $busy", listOf("anna", "12", "ulm"), listOf(first, code, last).map { it.text })
            }
        }
    }

    /** `inputmode="none"`: the keyboard app isn't told to start, but goes on from the box before if it is let. */
    @Test
    fun aBoxThatWantsNoKeyboardApp_hasItsDigitsAtOnce_andAllOfThemInOrder() {
        for (kindMs in listOf(1L, 19, 40)) {
            page.kindMs = kindMs
            val pin = Place(mode = "none")
            val name = tabbed(pin)
            type("7", every = 40)
            assertEquals("7", pin.text)
            page.busyMs = 50
            type("193042", every = 35)
            after(2_000)
            assertEquals(listOf("anna", "7193042"), listOf(name.text, pin.text))
            assertEquals("", keyboardApp.typed.toString())
        }
    }

    /** The Enter would send the form without the password. */
    @Test
    fun whatIsTypedIntoAPageThatHangs_isDropped_andTheKeyboardWorksAgain() {
        for ((hangsMs, arrives) in listOf(4_500L to "berg\n", 30_000L to "")) {
            val password = Place()
            val name = tabbed(password, soon = 5, busy = hangsMs)
            type("berg\n", every = 60)
            page.busyMs = 1
            after(30_000)
            assertEquals("Hung for $hangsMs ms", listOf("anna", arrives), listOf(name.text, password.text))
            type("x", every = 60)
            assertEquals(arrives + "x", password.text)
        }
    }

    // ---- A frame of another site

    @Test
    fun aDigitBehindEscape_inABoxThatWantsNoKeyboardApp_waitsForNoOtherKey() {
        for (soon in 1L..160 step 6) {
            val pin = Place(mode = "none")
            tabbed(pin, soon = soon)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE)
            after(20)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_7)
            after(400)
            assertEquals("Escape $soon ms after Tab, and 7 is still held", "7", pin.text)
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_7)
            after(300)
        }
    }

    @Test
    fun aFrameOfAnotherSite_getsItsLetters_andLosesTheKeyboardAgain() {
        for (soon in listOf(5L, 20, 40, 60, 100)) {
            val (card, city) = listOf(Place(process = Process()), Place())
            val name = tabbed(card, city, soon = soon)
            type("42", every = 70)
            after(500)
            type("\tulm", every = 70)
            after(500)
            assertEquals("Pressed $soon ms after Tab", listOf("anna", "42", "ulm"), listOf(name.text, card.text, city.text))
        }
    }

    /** GeckoView tells of the next box as soon as it knows of what kind it is, while the last one still has the keyboard. */
    @Test
    fun aFrameOfAnotherSite_getsItsLetters_afterABoxThatWantsNoKeyboardApp() {
        for (every in listOf(25L, 40, 70)) {
            val (pin, card) = listOf(Place(mode = "none"), Place(process = Process()))
            begin(Place(), pin, card, busy = 10)
            type("\t7\t42", every)
            after(1_000)
            assertEquals("A key every $every ms", listOf("7", "42"), listOf(pin.text, card.text))
        }
    }

    /** Two Tabs are on their way to the page's window, and the first box to have the keyboard is the first one's work. */
    @Test
    fun aFrameOfAnotherSite_getsItsLetters_afterAButton() {
        for (busy in listOf(1L, 20, 40)) {
            for (every in listOf(30L, 60, 110)) {
                val (name, city, card, last) = listOf(Place(), Place(), Place(process = Process()), Place())
                begin(name, Place(isBox = false), city, card, last, busy = busy)
                type("\t\t\t42\tulm", every)
                after(3_000)
                assertEquals("A key every $every ms, each keeps the page for $busy", listOf("anna", "", "42", "ulm"), listOf(name, city, card, last).map { it.text })
            }
        }
    }

    /** It goes on at once, and what is typed behind it waits for Tab as before. */
    @Test
    fun escapeRightAfterTab_doesNotTakeAFramesTime() {
        page.hopMs = 40
        val card = Place(process = Process())
        val name = tabbed(card, soon = 20)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE)
        type("42", every = 40)
        after(500)
        assertEquals(listOf("anna", "42"), listOf(name.text, card.text))
    }

    // ---- Boxes that move on by themselves

    private fun aCode(typed: String, every: Long, busy: Long = 1, pause: Long = 900): List<String> {
        val boxes = List(6) { Place(holds = 1) } + Place()
        begin(Place(), *boxes.toTypedArray(), busy = busy)
        type("\t", every = pause)
        type(typed, every)
        after(10_000)
        return boxes.map { it.text }
    }

    @Test
    fun aCodesDigits_goIntoABoxEach() {
        val whole = listOf("3", "1", "4", "1", "5", "9", "")
        for (every in listOf(40L, 60, 90, 140, 200, 300)) {
            assertEquals("A digit every $every ms", whole, aCode("314159", every))
            assertEquals("And right after Tab", whole, aCode("314159", every, pause = every))
        }
    }

    /** Once the first digit has gone, the next one is only sent when the page has moved on. */
    @Test
    fun aCodesDigits_goIntoABoxEach_onAPageThatIsSlow() {
        for ((busy, every) in listOf(30L to 80L, 60L to 150L, 130L to 300L)) {
            assertEquals("A digit every $every ms, each keeps the page for $busy", listOf("3", "1", "4", "1", "5", "9", ""), aCode("314159", every, busy))
            assertEquals("And faster than the page, from Tab on", listOf("3", "1", "4", "1", "5", "9", ""), aCode("314159", every = 50, busy, pause = 50))
        }
    }

    /** The keyboard app would start anew six times. It has the keys again once the typing pauses. */
    @Test
    fun aCode_isTypedWithoutTheKeyboardApp_afterItsFirstDigit() {
        aCode("314159", every = 200)
        assertEquals("3", keyboardApp.typed.toString())
        type("x", every = 200)
        assertEquals("3x", keyboardApp.typed.toString())
    }

    /** After a click the next box isn't one of a row: the keyboard app has the keys as soon as it is there. */
    @Test
    fun aBoxThatIsClicked_isNoRow() {
        val (first, second) = List(2) { Place() }
        begin(first, second)
        click()
        page.moveOn(first, 1)
        after(200)
        type("berg", every = 200)
        assertEquals("berg", keyboardApp.typed.toString())
        assertEquals(listOf("anna", "berg"), listOf(first.text, second.text))
    }

    // ---- What a key does besides typing

    @Test
    fun thePageHearsAnOrdinaryKey() {
        val box = Place()
        tabbed(box)
        type("b", every = 60)
        after(200)
        // Its press is made up with the text, as always for a letter in a text box
        assertEquals(listOf("typed b", "↑b"), box.heard)
        val next = Place()
        tabbed(next)
        type("\n", every = 60)
        after(200)
        assertEquals(listOf("↓Enter", "↑Enter"), next.heard)
    }

    @Test
    fun aHeldKey_repeats_inOneBox() {
        val box = Place()
        val name = tabbed(box, soon = 5)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X)
        for (repeat in 1..5) {
            after(33)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X, repeat = repeat)
        }
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_X)
        after(200)
        assertEquals(listOf("anna", "xxxxxx"), listOf(name.text, box.text))
        assertEquals("↑x", box.heard.last())
    }

    /** Holds Tab down for its first press and [repeats] more, 50 ms apart as Android sends them. */
    private fun holdTab(repeats: Int, meanwhile: (Int) -> Unit = {}) {
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)
        after(400)
        for (repeat in 1..repeats) {
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, repeat = repeat)
            meanwhile(repeat)
            after(50)
        }
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB)
    }

    @Test
    fun aHeldTab_inAnEditorThatKeepsIt_goesAtItsPace() {
        val editor = Place(keepsTab = true)
        begin(editor)
        holdTab(repeats = 20)
        after(20)
        assertEquals("anna" + "\t".repeat(21), editor.text)
    }

    /** Through links and through text boxes, and no further after it is let go, on a slow page too. */
    @Test
    fun aHeldTab_goesAsFarAsItAlwaysDid() {
        for (busy in listOf(1L, 30, 45, 70, 120)) {
            for (isBox in listOf(true, false)) {
                val (before, now) = listOf("", "en-GB").map { language ->
                    speak(language)
                    val places = List(40) { Place(isBox = it == 0 || isBox) }
                    begin(*places.toTypedArray(), busy = busy)
                    holdTab(repeats = 30)
                    val stop = places.indexOf(page.itself.focused)
                    after(5_000)
                    stop to places.indexOf(page.itself.focused)
                }
                val what = "Before $before, now $now, through ${if (isBox) "text boxes" else "links"}, each keeps the page for $busy"
                assertTrue(what, now.first >= before.first - 2 && now.second <= before.second)
            }
        }
    }

    /**
     * GeckoView notes that Shift is held in a text box, but not that it is let go where there is none, and brings the
     * note back with each box that gets the caret.
     */
    @Test
    fun aHeldTab_goesForward_afterShiftAndTab() {
        for (popup in listOf(false, true)) {
            isInPopup = popup
            val places = List(6) { Place(isBox = it != 1) }
            begin(*places.toTypedArray())
            type("\t\t", every = 500)
            val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, meta = shift)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, meta = shift)
            after(60)
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, meta = shift)
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
            after(500)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)
            after(400)
            for (repeat in 1..3) {
                key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, repeat = repeat)
                after(50)
            }
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB)
            after(500)
            type("x", every = 100)
            val where = "From the button, four on" + if (popup) " in an add-on's popup" else ""
            assertEquals(where, listOf("anna", "", "", "", "", "x"), places.map { it.text })
        }
    }

    /** In a game it shows the score for as long as it is held, and the game goes on. */
    @Test
    fun aHeldTab_holdsUpNoOtherKey_whereThereIsNoTextBox() {
        val game = Place(isBox = false, keepsTab = true)
        begin(Place(), game)
        type("\t", every = 1_000)
        val late = mutableListOf<Int>()
        holdTab(repeats = 20) { repeat ->
            if (repeat % 4 != 1) return@holdTab
            game.heard.clear()
            type("w", every = 20)
            if ("↓w" !in game.heard) late += repeat
        }
        assertEquals("Not heard within 20 ms, by the repeat of Tab before it", emptyList<Int>(), late)
    }

    /** What the keyboard app leaves alone comes the long way, and would be there before the letter that waits. */
    @Test
    fun noKeyOvertakesALetterThatWaits() {
        val box = Place()
        tabbed(box, soon = 5)
        val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        type("b", every = 2)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, meta = shift)
        type("C", every = 2)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        type("\n", every = 2)
        after(300)
        // (Shift itself GeckoView keeps to itself in a text box)
        assertEquals(listOf("typed b", "↑b", "↓Esc", "↑Esc", "typed C", "↑c", "↓Enter", "↑Enter"), box.heard)
    }

    /** A Shift that was let go while no box heard it is still noted in the one that comes. */
    @Test
    fun aTabThatWaited_goesTheWayItWasPressed() {
        val (first, second, third) = List(3) { Place() }
        begin(first, second, third)
        type("\t", every = 500)
        val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, meta = shift)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, meta = shift)
        after(5)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, meta = shift)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        type("\t\tc", every = 6)
        after(500)
        assertEquals(listOf("anna", "", "c"), listOf(first.text, second.text, third.text))
    }

    // ---- The keyboard app

    @Test
    fun theKeyboardApp_hasTheKeysAgain_asSoonAsItIsThere() {
        val box = Place()
        tabbed(box)
        type("b", every = 80)
        assertEquals("", keyboardApp.typed.toString())
        type("erg", every = 80)
        assertEquals("erg", keyboardApp.typed.toString())
        assertEquals("berg", box.text)
    }

    /** What is pressed where no text box is goes another way. That way is left as soon as the page is done with it. */
    @Test
    fun theKeyboardApp_hasTheKeys_inABoxThatIsClickedAfterKeysOnThePage() {
        val (name, link, comment) = listOf(Place(), Place(isBox = false), Place())
        begin(name, link, comment)
        type("\t", every = 300)
        type("  jk  ", every = 80)
        after(200)
        click()
        page.moveOn(link, 1)
        after(200)
        type("berg", every = 120)
        assertEquals("berg", comment.text)
        assertEquals("berg", keyboardApp.typed.toString())
    }

    @Test
    fun theKeyboardApp_hasTheKeys_inABoxBehindSeveralLinks() {
        val comment = Place()
        val name = Place()
        begin(name, *Array(3) { Place(isBox = false) }, comment)
        type("\t\t\t\t", every = 260)
        type("berg", every = 120)
        assertEquals(listOf("anna", "berg"), listOf(name.text, comment.text))
        assertEquals("berg", keyboardApp.typed.toString())
    }

    @Test
    fun anAccent_isPutOnItsLetter_rightAfterTabToo() {
        for ((typed, meant) in listOf("´e" to "é", "´et" to "ét", "´x" to "´x", "´´" to "´", "´ " to "´", "´\bu" to "u", "e´e" to "eé")) {
            for (soon in listOf(5L, 40, 90)) {
                val box = Place()
                val name = tabbed(box, soon = soon)
                type(typed, every = 50)
                after(500)
                assertEquals("$typed, $soon ms after Tab", listOf("anna", meant), listOf(name.text, box.text))
            }
        }
        // By the window, too, once a slow page has let the time for the next box go by
        val box = Place()
        tabbed(box, soon = 5, busy = 300)
        type("´et", every = 50)
        after(3_000)
        assertEquals("ét", box.text)
    }

    /** Tab hasn't gone out yet, and everything behind it is for the next box: there the accent is no key of its own. */
    @Test
    fun anAccent_isPutOnItsLetter_behindAButtonThatKeepsThePage() {
        for (every in listOf(60L, 150)) for (keeps in listOf(100L, 200, 400, 600)) {
            val box = Place()
            begin(Place(), Place(isBox = false), box)
            type("\t", every = 500)
            page.busyMs = keeps
            type(" ", every)
            page.busyMs = 1
            type("\t´ec", every)
            after(3_000)
            assertEquals("A key every $every ms, and Space keeps the page for $keeps", "éc", box.text)
        }
    }

    /** A game may want the key for itself, like any other. */
    @Test
    fun aDeadKey_isHeardWhole_whereThereIsNoTextBox() {
        val game = Place(isBox = false, keepsTab = true)
        begin(Place(), game)
        type("\t", every = 500)
        game.heard.clear()
        type("´´", every = 200)
        after(500)
        assertEquals(listOf("↓key 68", "↑key 68", "↓key 68", "↑key 68"), game.heard)
    }

    /** A letter and what it is made of may wait for each other longer than the keyboard app takes. */
    @Test
    fun anAccentThatWaitsForItsLetter_hasItEvenIfTheKeyboardAppIsBackByThen() {
        val box = Place()
        tabbed(box)
        type("´", every = 600)
        type("et", every = 60)
        assertEquals("ét", box.text)
        assertEquals("Only the letter after them", "t", keyboardApp.typed.toString())
    }

    /** They build characters from the keys, so the keys are theirs: as before, in the new box, too. */
    @Test
    fun keyboardAppsThatBuildCharacters_haveEveryKeyTheyHadBefore() {
        for (language in listOf("zh-CN", "ja", "ko-KR", "vi", "hi-IN", "bn-BD", "ta-IN", "am", "")) {
            speak(language)
            val box = Place(keepsTab = true)
            begin(box)
            type("\tif", every = 20)
            after(200)
            assertEquals(language, "if", keyboardApp.typed.toString())
        }
    }

    @Test
    fun aKeyboardAppThatMadeSomethingElseOfALetter_hasEveryKeyFromThenOn() {
        val box = Place(keepsTab = true)
        begin(box)
        type("\tif", every = 20)
        after(200)
        assertEquals("", keyboardApp.typed.toString())
        keyboardApp.builds = true
        type("a", every = 200)
        keyboardApp.typed.clear()
        type("\tif", every = 20)
        after(200)
        assertEquals("字字", keyboardApp.typed.toString())
    }

    /** Remote controls, `adb shell input` and on-screen keyboards. */
    @Test
    fun whatDoesNotComeFromAKeyboard_doesNotWait() {
        val editor = Place(keepsTab = true)
        begin(editor)
        for (code in listOf(KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_X)) {
            key(KeyEvent.ACTION_DOWN, code, device = KeyCharacterMap.VIRTUAL_KEYBOARD)
            after(20)
        }
        assertEquals("anna\tx", editor.text)
    }

    // ---- When the keyboard is gone for a moment, without Tab

    /**
     * A page beside this one opens a tab, and for a moment the engine has that one in front: the text box loses the
     * keyboard, and has it back shortly after. One letter could still be lost here, if the page is given it just as
     * that happens.
     */
    @Test
    fun aBoxThatLosesTheKeyboardForAMoment_getsAllThatIsTypedMeanwhile() {
        for (every in listOf(60L, 90, 150)) for (goneMs in listOf(20L, 100)) {
            val box = Place()
            begin(box, Place())
            clock.postDelayed({ page.itself.leave() }, 2 * every - 10)
            clock.postDelayed({ page.itself.enter(box, isBack = true) }, 2 * every - 10 + goneMs)
            type("sdfgqwer", every)
            after(500)
            assertEquals("A letter every $every ms, the keyboard gone for $goneMs", "annasdfgqwer", box.text)
        }
    }

    /**
     * Android's list of logins for a password field is a window that takes the focus as Tab gets there, and hands back
     * the keys it has no use for. The page view has the focus all along.
     */
    @Test
    fun aWindowThatTakesTheFocusRightAfterTab_costsNoLetter() {
        for (every in listOf(30L, 70, 110)) for (comesAfter in listOf(1L, 20, 60, 100, 140)) {
            val password = Place()
            val name = tabbed(password, soon = 5)
            clock.postDelayed({ view.onWindowFocusChanged(false) }, comesAfter)
            type("berg", every)
            after(300)
            assertEquals("A key every $every ms, a window after $comesAfter", listOf("anna", "berg"), listOf(name.text, password.text))
            view.onWindowFocusChanged(true)
            after(600)
        }
    }

    // ---- When the caret goes somewhere else altogether

    @Test
    fun aClick_anotherPage_andLosingTheKeyboard_leaveNothingBehind() {
        for (goes in listOf(::click, ::loseFocus, ::goToAnotherTabAndBack, ::beginToLeaveThePage, ::arriveAtAnotherPage)) {
            val box = Place()
            val name = tabbed(box, soon = 5)
            type("b", every = 2)
            goes()
            after(500)
            assertEquals(goes.name, listOf("anna", ""), listOf(name.text, box.text))
            type("c", every = 100)
            assertEquals(goes.name, "c", box.text)
        }
    }

    // ---- All of it at once

    /**
     * Pages made up at random and typed through at an uneven pace, often with the next key down before the last one is
     * up. Each letter differs from those around it, so that none gets lost or into another place unnoticed.
     *
     * Each press and each release keeps these pages for up to 60 ms, and 6,000 of them came out whole. With up to
     * 120 ms 30 of 2,000 didn't, on 21 of which a letter got into the place beside its own: a frame of another site
     * never tells how far it is with the keys at its window. Without [KeysBetweenBoxes] it is 9 of 10 pages at any
     * speed, and at that one a letter in a wrong place on 1,292 of the 2,000.
     */
    @Test
    fun onAnyPage_everyLetterGetsToItsPlace() {
        for (seed in 1..200) {
            val random = Random(seed)
            page.takesTurns = random.nextBoolean()
            page.framesComeFirst = random.nextBoolean()
            page.hopMs = random.nextLong(2, 11)
            page.kindMs = random.nextLong(1, 31)
            val frame = Process()
            val places = listOf(Place()) + List(7) {
                when (random.nextInt(8)) {
                    0, 1 -> Place(isBox = false)
                    2, 3 -> Place(process = frame)
                    4 -> Place(mode = "none")
                    5 -> Place(refuses = { it in "aeiou" })
                    else -> Place()
                }
            } + Place(keepsTab = true)
            var letter = random.nextInt(26)
            val typed = places.map { place ->
                String(CharArray(random.nextInt(if (place.isBox) 6 else 2)) { if (place.keepsTab && random.nextInt(4) == 0) '\t' else 'a' + letter++ % 26 })
            }
            begin(*places.toTypedArray())
            typeUnevenly(typed.joinToString("\t"), random)
            after(20_000)
            val wanted = places.zip(typed) { place, text -> if (place.isBox) text.filterNot { place.refuses("$it") } else "" }
            assertEquals("Page $seed, typed $typed", listOf("anna" + wanted[0]) + wanted.drop(1), places.map { it.text })
        }
    }

    private fun typeUnevenly(text: String, random: Random) {
        val pace = random.nextLong(20, 171)
        var at = SystemClock.uptimeMillis()
        val presses = text.map { character ->
            at += if (random.nextInt(12) == 0) 600 else pace / 2 + random.nextLong(pace)
            at to checkNotNull(Layout.codeOf(character))
        }
        val changes = presses.flatMapIndexed { i, (time, code) ->
            val again = presses.drop(i + 1).firstOrNull { it.second == code }?.first ?: Long.MAX_VALUE
            listOf(
                Triple(time, KeyEvent.ACTION_DOWN, code),
                Triple(minOf(time + random.nextLong(25, 126), again - 1), KeyEvent.ACTION_UP, code)
            )
        }
        for ((time, action, code) in changes.sortedBy { it.first }) {
            after(time - SystemClock.uptimeMillis())
            page.busyMs = random.nextLong(1, 61)
            key(action, code)
        }
    }

    /** Somewhere on the page that Tab goes to: a text box, or a button. */
    private inner class Place(
        val process: Process = page.itself,
        val isBox: Boolean = true,
        val keepsTab: Boolean = false,
        val holds: Int = Int.MAX_VALUE,
        val mode: String = "",
        val tellsNothing: Boolean = false,
        val refuses: (String) -> Boolean = { false }
    ) {
        var text = ""
        val heard = mutableListOf<String>()

        /** Whether the engine knows of the caret in this box, which it does from its first frame on. */
        var isObserved = false
    }

    /**
     * A process of the page, with what GeckoEditableSupport.cpp and IMEContentObserver.cpp do there. Keys and text
     * are dealt with one after another. What comes through the page's window ([urgent]) and what its text box is
     * [sent] take turns, or the window's goes first, as nsBaseAppShell.cpp has it for a page that is slow or fast.
     */
    private inner class Process {
        private val sent = ArrayDeque<Pair<() -> Long, () -> Unit>>()
        private val urgent = ArrayDeque<Pair<() -> Long, () -> Unit>>()
        private var isBusy = false
        private var isWindowsTurn = true
        private val token = Binder()
        var focused: Place? = null
        private var visit: Any? = null
        private var masks = 1
        private var focuses = 0
        private var hasDispatcher = false
        private var keepsAnswers = false
        private var answersKept = 0
        private var told = ""

        fun post(takesMs: () -> Long = { 0 }, first: Boolean = false, work: () -> Unit) {
            (if (first) urgent else sent) += takesMs to work
            if (!isBusy) next()
        }

        private fun postFrame(work: () -> Unit) {
            if (page.framesComeFirst) urgent.addFirst({ 0L } to work) else sent.addLast({ 0L } to work)
            if (!isBusy) next()
        }

        private fun next() {
            val (takesMs, work) = (if (isWindowsTurn) urgent.removeFirstOrNull() else null)
                ?: sent.removeFirstOrNull() ?: urgent.removeFirstOrNull() ?: return
            isWindowsTurn = !isWindowsTurn || !page.takesTurns
            isBusy = true
            clock.postDelayed({
                work()
                isBusy = false
                next()
            }, takesMs())
        }

        private fun withNextFrame(work: () -> Unit) {
            clock.postDelayed({ postFrame(work) }, 16)
        }

        fun hears(action: Int, code: Int, meta: Int, character: Int) {
            val place = focused ?: return
            place.heard += (if (action == KeyEvent.ACTION_DOWN) "↓" else "↑") + nameOf(code)
            if (action != KeyEvent.ACTION_DOWN) return
            when {
                code == KeyEvent.KEYCODE_TAB && place.keepsTab -> put(place, "\t")
                code == KeyEvent.KEYCODE_TAB -> page.moveOn(place, if (meta and KeyEvent.META_SHIFT_ON != 0) -1 else 1)
                code == KeyEvent.KEYCODE_ENTER && place.isBox -> put(place, "\n")
                character >= ' '.code && place.isBox -> put(place, String(Character.toChars(character)))
            }
        }

        private fun put(place: Place, text: String, from: Int = place.text.length, to: Int = from) {
            if (place.refuses(text)) return
            val old = place.text
            place.text = old.replaceRange(from.coerceAtMost(old.length), to.coerceAtMost(old.length), text)
            if (place.text.length >= place.holds) page.moveOn(place, 1) else withNextFrame { if (place.isObserved) post { flush() } }
        }

        /** OnImeReplaceText: text that the box took, or refused, is answered when the box has changed. */
        private fun replaceText(from: Int, to: Int, text: String) {
            val place = focused
            if (masks == 0 && place?.isBox == true) {
                place.heard += "typed $text"
                keepsAnswers = true
                put(place, text, from, to)
            }
            synchronize()
        }

        /** OnImeSynchronize */
        private fun synchronize() {
            if (keepsAnswers) answersKept++ else input.notifyIME(child, REPLY)
        }

        /** FlushIMEChanges */
        private fun flush() {
            val text = focused?.text
            if (masks > 0 || text == null) return
            input.onTextChange(token, text, 0, told.length, false)
            told = text
            if (keepsAnswers) repeat(answersKept) { input.notifyIME(child, REPLY) }
            keepsAnswers = false
            answersKept = 0
            input.onSelectionChange(token, text.length, text.length, false)
        }

        /** NotifyIME, BLUR: GeckoView only hears of it if no other box has come by then. */
        fun leave() {
            val place = focused ?: return
            focused = null
            visit = null
            if (!place.isObserved) return
            place.isObserved = false
            focuses--
            post {
                if (focuses > 0) return@post
                keepsAnswers = false
                answersKept = 0
                input.notifyIME(child, BLUR)
                hasDispatcher = false
            }
            masks++
        }

        /** NotifyIME, FOCUS */
        fun enter(place: Place, isBack: Boolean = false) {
            if (focused === place) return
            leave()
            focused = place
            val visit = Any()
            this.visit = visit
            clock.postDelayed({ input.notifyIMEContext(page.window.asBinder(), if (place.isBox) 1 else 0, "", place.mode, "", "", false, 0) }, page.kindMs)
            if (place.isBox) withNextFrame {
                if (this.visit !== visit) return@withNextFrame
                place.isObserved = true
                focuses++
                post {
                    masks--
                    val now = focused
                    if (focuses == 0 || now == null) return@post
                    input.notifyIME(child, TOKEN)
                    hasDispatcher = true
                    keepsAnswers = false
                    answersKept = 0
                    told = now.text
                    input.onTextChange(token, told, 0, Int.MAX_VALUE / 2, false)
                    // Tab selects what is in the box. In one that is back the caret is where it was
                    input.onSelectionChange(token, if (isBack) told.length else 0, told.length, false)
                    input.notifyIME(child, FOCUS)
                }
            }
        }

        val child: IGeckoEditableChild = child(token) { method, arguments ->
            when (method) {
                // Made-up ones only come with the text that follows them
                "onKeyEvent" -> if (arguments[9] == false) {
                    post({ page.busyMs }) { hears(arguments[0] as Int, arguments[1] as Int, arguments[3] as Int, arguments[6] as Int) }
                }
                "onImeReplaceText" -> post({ if (masks == 0) page.busyMs else 0 }) {
                    replaceText(arguments[0] as Int, arguments[1] as Int, arguments[2] as String)
                }
                "onImeSynchronize" -> post { synchronize() }
                // UpdateCompositionRects: neither masked nor kept back
                "onImeRequestCursorUpdates" -> if (arguments[0] == ONE_SHOT) {
                    post { if (hasDispatcher) input.updateCompositionRects(token, emptyArray(), RectF()) }
                }
            }
        }
    }

    private fun child(token: IBinder, call: (String, Array<Any?>) -> Unit) = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(IGeckoEditableChild::class.java)
    ) { _, method, arguments ->
        if (method.name == "asBinder") token else call(method.name, arguments ?: emptyArray()).let { null }
    } as IGeckoEditableChild

    /** A page that moves the caret while it handles Tab. A frame of another site is a process of its own. */
    private inner class StandInPage {
        val itself = Process()
        private var places = emptyList<Place>()

        /** The process that gets what the window is sent. */
        private var front = itself

        /** How long the page takes over each key. */
        var busyMs = 1L

        /** How long one process takes to ask another. */
        var hopMs = 10L

        /** How long GeckoView takes to hear of what kind the place with the caret is, by way of the page's window. */
        var kindMs = 1L

        /** How many keys the engine was to tell of. */
        var asked = 0

        /** Whether the next frame is drawn before the keys that wait, or after all of them. */
        var framesComeFirst = true

        /** Whether what the window was sent and the rest take turns, or the window's always goes first. */
        var takesTurns = true

        val window = child(Binder()) { method, arguments ->
            if (method == "onKeyEvent") {
                clock.postDelayed({
                    // It stays with the process that has the focus now, even if another one has it by its turn
                    val process = front
                    process.post({ busyMs }, first = true) {
                        process.hears(arguments[0] as Int, arguments[1] as Int, arguments[3] as Int, arguments[6] as Int)
                        if (arguments[10] == true) asked++
                        // A frame of another site is never asked, and GeckoView passes it on only while no text box has the keyboard
                        if (arguments[10] == true && process === itself && process.focused?.tellsNothing != true) input.onDefaultKeyEvent(input.asBinder(), arguments[11] as KeyEvent)
                    }
                }, 1)
            }
        }

        fun show(places: List<Place>) {
            this.places.map { it.process }.distinct().forEach { it.leave() }
            this.places = places
            front = places[0].process
            front.enter(places[0])
        }

        fun moveOn(from: Place, by: Int) {
            val next = places[(places.indexOf(from) + by).mod(places.size)]
            if (next.process === from.process) {
                from.process.leave()
                from.process.enter(next)
                return
            }
            // The other process takes it when it gets to it, and only then does this one hear of it
            clock.postDelayed({
                next.process.post {
                    front = next.process
                    next.process.enter(next)
                    clock.postDelayed({ from.process.post { if (from.process.focused === from) from.process.leave() } }, hopMs)
                }
            }, hopMs)
        }
    }

    /**
     * Types each letter as the key says, as Gboard does, and into nothing until it has started on a text box. It
     * asks where the caret is, too, so that some of the answers are not RemBrowse's.
     */
    private inner class StandInKeyboardApp : GeckoSession.TextInputDelegate {
        private var connection: InputConnection? = null
        private var newest: InputConnection? = null
        val typed = StringBuilder()
        var builds = false
        private var accent = 0

        /** On the emulator what was typed up to 0.13 s after Tab was lost. */
        val startsMs = 100L

        override fun restartInput(session: GeckoSession, reason: Int) {
            val next = view.onCreateInputConnection(EditorInfo())
            newest = next
            clock.postDelayed({
                if (newest === next) {
                    connection = next
                    next?.getTextBeforeCursor(20, 0)
                    next?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE)
                }
            }, startsMs)
        }

        fun uses(event: KeyEvent): Boolean {
            val character = event.unicodeChar
            if (connection == null || event.action != KeyEvent.ACTION_DOWN) return false
            if (character and KeyCharacterMap.COMBINING_ACCENT != 0) {
                accent = character and KeyCharacterMap.COMBINING_ACCENT_MASK
                return true
            }
            if (character < ' '.code) return false
            val whole = if (accent == 0) character else KeyCharacterMap.getDeadChar(accent, character)
            accent = 0
            val text = if (builds) "字" else String(Character.toChars(whole))
            typed.append(text)
            // From its own process. Android cuts the old connection off as soon as there is a new one
            val current = connection
            clock.post { if (current === newest) current?.commitText(text, 1) }
            return true
        }
    }

    private companion object {
        fun nameOf(code: Int): String = when (code) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('a' + (code - KeyEvent.KEYCODE_A)).toString()
            KeyEvent.KEYCODE_SPACE -> "Space"
            KeyEvent.KEYCODE_ENTER -> "Enter"
            KeyEvent.KEYCODE_ESCAPE -> "Esc"
            KeyEvent.KEYCODE_TAB -> "Tab"
            else -> "key $code"
        }

        // What the engine calls these, in SessionTextInput.EditableListener
        const val TOKEN = -3
        const val REPLY = -1
        const val FOCUS = 1
        const val BLUR = 2

        // And in SessionTextInput.EditableClient
        const val ONE_SHOT = 1
    }
}
