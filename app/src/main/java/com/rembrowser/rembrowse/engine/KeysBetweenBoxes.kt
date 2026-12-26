package com.rembrowser.rembrowse.engine

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.rembrowser.rembrowse.util.PhysicalTyping

/** How often the page is looked at while something waits for it. */
private const val LOOK_EVERY_MS = 8L

/** How long a page may take to come to a key, with all that it was given before. Only one that hangs takes longer. */
private const val HANGS_MS = 10_000L

/**
 * How long the next text box may take to have the keyboard, once the page is done with Tab or the last box
 * has let go. Within a page it takes a frame or two. A frame of another site is another process, which has
 * to be asked first, and until it answers nothing tells that the caret will move at all.
 */
private const val NEXT_BOX_TAKES_MS = 150L

/**
 * How long a page may say nothing of a Tab at its window before it is taken for one that never will. A text box
 * lets go of the keyboard, unless it is an editor that keeps Tab for itself. And where there is none, a page tells
 * when it has come to a key let go ([KeysBetweenBoxes.onAnswered]), unless it keeps its keys for itself.
 */
private const val SAYS_NOTHING_MS = 750L

/** How soon a held Tab may go on. It comes every 50 ms, and most often the next place has the caret by then. */
private const val HELD_TAB_AFTER_MS = 40L

/**
 * The same for any other key, in a box the caret has only just got to: a code's boxes move on by themselves. And for
 * an editor that has kept Tab, whose script might still do so.
 */
private const val ROW_TAKES_MS = 50L

/**
 * For how long after a key the page may still tell what it did: it has to come to the key, and tells with its next
 * frame. An answer that is owed doesn't always show it. GeckoView notes none before it has got to the key itself, and
 * the page answers keys such as Enter before it tells.
 */
private const val TELLS_WITHIN_MS = 100L

/**
 * Keeps what a physical keyboard types while the caret goes from one text box of a page to another, and types
 * it once the other box has the keyboard.
 *
 * Until then nothing hears it: GeckoView has let go of the first box, the keyboard app starts anew, and the
 * engine drops what still comes for a box that isn't there yet. After Tab that was the first letter of the
 * next box, for everybody who types a form at an ordinary pace.
 *
 * It goes the way Tab went ([Page.type]): the page's process takes both from one queue, one after the other, and
 * moves the caret while it handles Tab. So a letter behind Tab finds it moved. And no key goes out while one that
 * may move the caret is on its way, so that it is always known which box comes next.
 *
 * Where no text box has the keyboard, on a link or a button, keys go by the page's window instead (see
 * [sendKeyToWindow][org.mozilla.geckoview.sendKeyToWindow]). A busy page takes those and what its text box is sent
 * in turn, so one could overtake the other. What follows a Tab there therefore waits until the page has come to it,
 * and goes by the window, too, while keys may still be on their way there. Only a frame of another site never tells
 * how far it is: if the page is far behind, a letter there can still get lost or, rarely, into the box beside it.
 *
 * Used on the main thread only, but where it says otherwise.
 */
internal class KeysBetweenBoxes(private val page: Page) {

    /** The page and its text box, as far as the keyboard is concerned. */
    interface Page {
        /** Whether a text box has the keyboard. */
        val hasTextBox: Boolean

        /** Whether its page wants no keyboard app there. What one types all the same could get before keys sent earlier. */
        val wantsNoKeyboardApp: Boolean

        /** Of what its text box was sent, the first thing that the page hasn't answered yet; null if there is none. */
        val unanswered: Any?

        /** Whether the keyboard app would type just what the keys say, so that it can be passed over. */
        val canDoWithoutKeyboardApp: Boolean

        /** Gives the page [key], after everything that went the same way: to its window, or to its text box. */
        fun type(key: KeyEvent, byWindow: Boolean)

        /** Calls [then] once the page is done with all its text box was given, unless that loses the keyboard before. */
        fun whenDone(then: () -> Unit)

        /** Calls [then] once when its text box tells of a change in it, unless that loses the keyboard before; null for no more. */
        fun whenChanged(then: (() -> Unit)?)
    }

    private enum class Caret {
        /** It is in its text box, or wherever else keys go. Only now is something typed. */
        STAYS,

        /** The page was sent a key that may move it, and hasn't come to that key yet. */
        MAY_MOVE,

        /** The page is done with that key. If it has moved the caret, the text box loses the keyboard any moment. */
        MOVES_NOW,

        /** The text box has lost the keyboard, and the next one doesn't have it yet. */
        ON_ITS_WAY
    }

    private val main = Handler(Looper.getMainLooper())
    private val nextLook = Runnable { look() }
    private val waiting = ArrayDeque<KeyEvent>()
    private var caret = Caret.STAYS

    // When the caret is taken to stay after all, and how long that takes once the page is done with the key
    private var staysAt = 0L
    private var takesMs = 0L

    // When that key went out
    private var givenAt = 0L

    // When the last key was pressed that the page may still have to tell of
    private var pressedAt = 0L

    // Whether a text box has the keyboard, until the page says that it has left it
    private var isInBox = false

    // The page still owes this answer, and yet it is done with that key, as far as it was asked
    private var owed: Any? = null
    private var isDone = false

    // The next box is there, but the keyboard app is still starting anew: it types into nothing until then
    @Volatile
    private var keyboardAppBackAt = 0L

    // The caret moves on with what is typed. The keyboard app would start anew for each box, so it is passed
    // over until the typing pauses
    private var isRow = false
    private var hasTyped = false

    // The keys pressed for the page's window that the page may not have come to yet, and when it surely has
    private var atWindow = 0
    private var windowDoneAt = 0L

    // When the last Tab among them has moved the caret
    private var windowMovedAt = 0L

    // The last key let go at the window that the page was asked about and hasn't told of: when it was let go, 0 for
    // none; when the page was asked, and until when the window had something to do then; and when it was last heard of
    private var owedKeyAt = 0L
    private var askedAt = 0L
    private var askedWithWindowDoneAt = 0L
    private var heardAt = 0L

    // Whether the page tells at all where its focus is, going by the last time there
    private var isTelling = true

    // Of a dead key: it is typed with the letter that comes next
    private var accent = 0

    /**
     * Whether keys go to the page's window: no text box has the keyboard, or one got it while keys were on their
     * way there. The page takes those and what its text box is sent in turn, so a letter could overtake the Tab
     * before it, and nothing tells when the last of them is done.
     */
    private val goesByWindow: Boolean
        get() = !page.hasTextBox || atWindow > 0 && SystemClock.uptimeMillis() < windowDoneAt

    /** Whether what a physical keyboard types now has to come here instead of to the keyboard app. */
    val isOn: Boolean
        get() = waiting.isNotEmpty() || accent != 0 ||
            (SystemClock.uptimeMillis() < maxOf(staysAt, keyboardAppBackAt) || goesByWindow || page.wantsNoKeyboardApp) &&
            page.canDoWithoutKeyboardApp

    /** Takes [key], a press, a repeat or a release, if it has to come here: it is typed now or as soon as that is possible. */
    fun take(key: KeyEvent): Boolean {
        if (!isOn) return false
        // Held down, Tab goes no faster than the page. It would run on after it is let go
        if (isHeldTab(key) && waiting.isNotEmpty()) return true
        waiting += withAccent(key)
        typeWaiting()
        return true
    }

    /**
     * Takes a [key] that the keyboard app left alone if it would overtake one that waits or is at the window, or be
     * in the way of the page's word that the caret has gone, as the release of Tab would.
     */
    fun takeBehind(key: KeyEvent): Boolean {
        val isInTheWay = waiting.isNotEmpty() || caret != Caret.STAYS && key.action == KeyEvent.ACTION_UP ||
            goesByWindow && PhysicalTyping.isOfKeyboard(key)
        return isInTheWay && !key.isSystem && take(key)
    }

    /** The keyboard app gets [key], a press, and not the page. */
    fun onLeftToKeyboardApp(key: KeyEvent) {
        if (mayMoveCaret(key)) hasTyped = types(key)
        // It may leave any other key to the page after all, and then that one is given
        if (types(key)) pressedAt = SystemClock.uptimeMillis()
    }

    /** The page is given [key], by its window or the way to its text box, by this class or without it. */
    fun onGiven(key: KeyEvent, byWindow: Boolean) {
        if (key.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(key.keyCode)) return
        val now = SystemClock.uptimeMillis()
        val isAlone = now - pressedAt >= TELLS_WITHIN_MS
        pressedAt = now
        if (!mayMoveCaret(key)) return
        hasTyped = types(key)
        if (byWindow) {
            atWindow = if (now < windowDoneAt) atWindow + 1 else 1
            windowDoneAt = now + HANGS_MS
        }
        val isBoxNew = now < keyboardAppBackAt
        if (isBoxNew && isRow) keyboardAppBackAt = now + KEYBOARD_APP_STARTS_MS
        val isTab = isTab(key)
        isInBox = page.hasTextBox
        if (isTab && byWindow) windowMovedAt = now + NEXT_BOX_TAKES_MS
        // What goes by the window stays in order by itself. Only a frame of another site isn't there as fast
        val waits = isTab || isBoxNew && !byWindow
        if (!waits || !isInBox && (!byWindow || isHeldTab(key)) || !page.canDoWithoutKeyboardApp) return
        // Escape and the like go on behind Tab, which still has its time
        if (!isTab && caret != Caret.STAYS) return
        givenAt = now
        takesMs = if (!isTab) ROW_TAKES_MS else if (byWindow && isInBox) SAYS_NOTHING_MS else NEXT_BOX_TAKES_MS
        owed = null
        isDone = true
        // Else the change could be the work of a key before Tab
        page.whenChanged(if (isTab && !byWindow && isAlone && page.unanswered == null) ::onTabKept else null)
        if (byWindow) goes(Caret.MOVES_NOW, takesMs) else goes(Caret.MAY_MOVE, HANGS_MS)
        lookAgain()
    }

    /**
     * The text box tells of a change in it after Tab: it is an editor that has kept Tab, and the caret with it. A box
     * the caret has left says nothing any more. So what waits needn't do so for as long as another box might take.
     */
    private fun onTabKept() {
        if (caret != Caret.MAY_MOVE && caret != Caret.MOVES_NOW) return
        takesMs = ROW_TAKES_MS
        if (caret == Caret.MOVES_NOW) staysAt = minOf(staysAt, SystemClock.uptimeMillis() + ROW_TAKES_MS)
    }

    /**
     * [key] is let go at the page's window. Whether the page is to be asked to tell when it has come to that
     * ([onAnswered]). It can't while a text box has the keyboard.
     *
     * It may never do so: a game keeps its keys for itself, and nothing is heard of a frame of another site. The
     * engine holds on to each key it has asked about until it hears of that or a later one, so there it is asked
     * only now and then.
     */
    fun asksAbout(key: KeyEvent): Boolean {
        if (page.hasTextBox) return false
        val now = SystemClock.uptimeMillis()
        if (owedKeyAt == 0L) heardAt = now
        if (!isBehind() && !isTelling && now - askedAt < HANGS_MS) return false
        owedKeyAt = key.eventTime
        askedAt = now
        askedWithWindowDoneAt = windowDoneAt
        return true
    }

    /** The page has come to [key], which was let go at its window, and so to all that was pressed there before. */
    fun onAnswered(key: KeyEvent) {
        if (owedKeyAt == 0L) return
        val now = SystemClock.uptimeMillis()
        heardAt = now
        isTelling = true
        if (key.eventTime == owedKeyAt) {
            owedKeyAt = 0L
            // If nothing was pressed since. What the last one did shows with the page's next frame
            if (windowDoneAt == askedWithWindowDoneAt) windowDoneAt = minOf(windowDoneAt, now + ROW_TAKES_MS)
            // It was slow to come to Tab, too, which has all its time from now on
            if (caret == Caret.MOVES_NOW && now - askedAt > LOOK_EVERY_MS) staysAt = maxOf(staysAt, now + NEXT_BOX_TAKES_MS)
        }
        typeWaiting()
    }

    /** Whether the page hasn't come to all that was let go at its window, and will tell when it has. */
    private fun isBehind(): Boolean {
        if (owedKeyAt == 0L) return false
        if (SystemClock.uptimeMillis() - heardAt >= SAYS_NOTHING_MS) isTelling = false
        return isTelling
    }

    /** The page's text box has lost the keyboard. */
    fun onBoxLeft() {
        isRow = hasTyped
        isInBox = false
        // Whatever has the focus next is another place, which may tell though the last one didn't
        isTelling = true
        caretHasMoved()
        goes(Caret.ON_ITS_WAY, NEXT_BOX_TAKES_MS)
    }

    /** A text box of the page has the keyboard, and the keyboard app has been told to start anew. */
    fun onBoxThere() {
        keyboardAppBackAt = SystemClock.uptimeMillis() + KEYBOARD_APP_STARTS_MS
        // GeckoView may say so again once it knows of what kind the box is, and after one that wants no keyboard app
        // even while that still has the keyboard. One is always left before another is there. And a key that doesn't
        // wait, such as Escape, may have found the box first: what is behind it still has to be typed
        if (isInBox) return typeWaiting()
        if (caret != Caret.ON_ITS_WAY) caretHasMoved()
        isInBox = true
        owedKeyAt = 0L
        // With more keys at the window, this may be the work of an earlier one, and the last Tab moves the caret on
        val movesOnFor = if (atWindow > 0) windowMovedAt - SystemClock.uptimeMillis() else 0
        if (movesOnFor > 0) goes(Caret.MOVES_NOW, movesOnFor) else goes(Caret.STAYS, 0)
        typeWaiting()
    }

    /** By a key at the window, if there is one. The page takes them in their order, so it is done with the first at least. */
    private fun caretHasMoved() {
        if (atWindow > 0) atWindow--
    }

    /** The keyboard app has started anew: from now on it types into the box that is there. Called on any thread. */
    fun onKeyboardAppThere() {
        if (SystemClock.uptimeMillis() >= keyboardAppBackAt) return
        // Only with a physical keyboard does the keyboard app's connection run on the main thread
        if (!main.looper.isCurrentThread) main.post(::onKeyboardAppThere) else if (!isRow) keyboardAppBackAt = 0
    }

    /** Drops what waits: the caret goes somewhere else, by a click or with another page, or the page hangs. */
    fun forget() {
        main.removeCallbacks(nextLook)
        waiting.clear()
        accent = 0
        hasTyped = false
        isInBox = false
        owedKeyAt = 0L
        keyboardAppBackAt = 0
        goes(Caret.STAYS, 0)
    }

    private fun goes(next: Caret, forMs: Long) {
        caret = next
        staysAt = SystemClock.uptimeMillis() + forMs
    }

    private fun look() {
        if (caret == Caret.MAY_MOVE || caret == Caret.MOVES_NOW && owed != null) hearPage()
        when {
            caret == Caret.MAY_MOVE && isDone -> goes(Caret.MOVES_NOW, takesMs)
            // Sent now, the letters would be lost all the same, and an Enter behind them would not
            caret == Caret.MAY_MOVE && SystemClock.uptimeMillis() >= staysAt -> return forget()
            // If it wants no keyboard app, nobody says that it is there
            (caret == Caret.ON_ITS_WAY || caret == Caret.MOVES_NOW && !isInBox) && page.hasTextBox -> return onBoxThere()
        }
        typeWaiting()
    }

    /**
     * Looks how far the page is with the key. It answers one thing after another, so nothing owed is the best
     * sign. But the engine keeps back all answers from a letter that the page refused until its text changes, for
     * hours in a web terminal. So the page is asked as well, and believed unless one of those answers comes after all.
     */
    private fun hearPage() {
        val first = page.unanswered
        if (first === owed) return
        owed = first
        isDone = first == null
        goes(Caret.MAY_MOVE, HANGS_MS)
        if (!isDone) page.whenDone { isDone = true }
    }

    private fun lookAgain() {
        main.removeCallbacks(nextLook)
        main.postDelayed(nextLook, LOOK_EVERY_MS)
    }

    private fun typeWaiting() {
        val isSlow = caret == Caret.MOVES_NOW && goesByWindow && isBehind()
        if (caret != Caret.MAY_MOVE && !isSlow && SystemClock.uptimeMillis() >= staysAt) caret = Caret.STAYS
        // Tab let go moves nothing, and it is what the page tells of
        val tab = if (caret == Caret.MOVES_NOW && goesByWindow) waiting.firstOrNull { it.keyCode == KeyEvent.KEYCODE_TAB } else null
        if (tab?.action == KeyEvent.ACTION_UP && waiting.remove(tab)) page.type(tab, byWindow = true)
        // Any of them may move the caret again, and the next one waits for that
        while (waiting.isNotEmpty() && canGo(waiting.first())) page.type(waiting.removeFirst(), goesByWindow)
        if (waiting.isNotEmpty() || caret == Caret.MAY_MOVE || caret == Caret.MOVES_NOW) lookAgain()
    }

    /** Whether it is known where [key] goes, or doesn't matter much: a held Tab only goes on. */
    private fun canGo(key: KeyEvent): Boolean = when (caret) {
        // A Tab at the window comes after all else there, so that the next box to have the keyboard is its work
        Caret.STAYS -> !(key.action == KeyEvent.ACTION_DOWN && isTab(key) && goesByWindow && isBehind())
        Caret.MOVES_NOW -> isHeldTab(key) && SystemClock.uptimeMillis() >= givenAt + HELD_TAB_AFTER_MS
        else -> false
    }

    private fun isTab(key: KeyEvent): Boolean =
        key.keyCode == KeyEvent.KEYCODE_TAB && !key.isCtrlPressed && !key.isAltPressed && !key.isMetaPressed

    private fun isHeldTab(key: KeyEvent): Boolean =
        key.action == KeyEvent.ACTION_DOWN && key.keyCode == KeyEvent.KEYCODE_TAB && key.repeatCount > 0

    /** Whether it is a press. Held down, only Tab goes on to another box each time. */
    private fun mayMoveCaret(key: KeyEvent): Boolean = key.action == KeyEvent.ACTION_DOWN &&
        !KeyEvent.isModifierKey(key.keyCode) && (key.repeatCount == 0 || isHeldTab(key))

    private fun types(key: KeyEvent): Boolean = key.unicodeChar >= ' '.code

    /** What to type for [key]: with the accent that was typed before, or nothing yet for an accent. */
    private fun withAccent(key: KeyEvent): List<KeyEvent> {
        // Input events are recycled once handled
        val plain = listOf(KeyEvent(key))
        if (key.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(key.keyCode)) return plain
        val isAccent = PhysicalTyping.isAccent(key.unicodeChar)
        // Held down, a dead key is still one accent
        if (isAccent && key.repeatCount > 0) return emptyList()
        val character = key.unicodeChar and KeyCharacterMap.COMBINING_ACCENT_MASK
        val before = accent
        accent = if (isAccent && before == 0) character else 0
        return when {
            // Where there is no text box, the page gets the key as well: a game may use it. Behind a Tab that waits
            // it would come to the next box
            accent != 0 -> if (waiting.isEmpty() && caret == Caret.STAYS && !page.hasTextBox) plain else emptyList()
            before == 0 -> plain
            // Backspace takes back the accent, and a key that types nothing does without it
            Character.isISOControl(character) -> if (key.keyCode == KeyEvent.KEYCODE_DEL) emptyList() else plain
            else -> {
                val both = KeyCharacterMap.getDeadChar(before, character)
                if (both != 0) listOf(KeyTyping(key, both)) else listOf(KeyTyping(key, before), KeyTyping(key, character))
            }
        }
    }

    /** [key], but it types [character] whatever it says. */
    private class KeyTyping(key: KeyEvent, private val character: Int) : KeyEvent(key) {
        override fun getUnicodeChar(): Int = character
        override fun getUnicodeChar(metaState: Int): Int = character
    }
}
