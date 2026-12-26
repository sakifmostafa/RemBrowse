// In GeckoView's package on purpose: only its own classes know whether a page's text box can hear what
// is typed, and what it noted of Shift and Alt, and only they can hand a key to the page's window
// instead. Nothing else belongs here. A GeckoView update that changes these names fails the build, and
// PageKeysTest for the three private ones.
package org.mozilla.geckoview

import android.graphics.RectF
import android.text.method.MetaKeyKeyListener
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.annotation.UiThread
import java.lang.reflect.Field
import java.util.Queue

private val editableOfInput = privateField(SessionTextInput::class.java, "mEditable")
private val stateOfEditable = privateField(GeckoEditable::class.java, "mIMEState")
private val unansweredOfEditable = privateField(GeckoEditable::class.java, "mActions")

private fun privateField(owner: Class<*>, name: String): Field? =
    runCatching { owner.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()

private val GeckoSession.editable: GeckoEditable?
    get() = editableOfInput?.get(textInput) as? GeckoEditable

/**
 * Whether the page's text box is cut off from the keyboard, though the page has it. The engine has one
 * window in front, and brings another one there for a mouse moved over the page beside, or for a tab
 * that opens. The text box of the window left behind lets go of the keyboard, but GeckoView still
 * takes what is typed for that box, and drops it.
 */
@get:UiThread
val GeckoSession.isTextBoxCutOff: Boolean
    get() {
        val editable = editable ?: return false
        val state = stateOfEditable?.getInt(editable) ?: return false
        return editable.mFocusedChild == null && state != SessionTextInput.EditableListener.IME_STATE_DISABLED
    }

/**
 * Whether a text box of the page has the keyboard. What is typed then goes to the page's own process, by
 * the same way as Tab, instead of to the page's window.
 */
@get:UiThread
val GeckoSession.hasTextBox: Boolean
    get() = editable?.mFocusedChild != null

/**
 * Whether that text box is one GeckoView starts no keyboard app for, as its page shows keys of its own
 * (`inputmode="none"`). The one that was there for the box before may still type into it.
 */
@get:UiThread
val GeckoSession.wantsNoKeyboardApp: Boolean
    get() {
        val state = editable?.let { stateOfEditable?.getInt(it) }
        return hasTextBox && (state == SessionTextInput.EditableListener.IME_STATE_DISABLED ||
            state == SessionTextInput.EditableListener.IME_STATE_UNKNOWN)
    }

/**
 * Whether GeckoView takes what is typed on this thread, as it does while there is a physical keyboard. Only then
 * is what it knows of the text box the state of right now.
 */
@get:UiThread
val GeckoSession.isTypedInHere: Boolean
    get() = editable?.editable != null

/**
 * Of what the page's text box was sent, the first thing that the page's process hasn't answered yet; null if
 * there is none. GeckoView notes each key and each change of the text until then, one after the other.
 */
@get:UiThread
val GeckoSession.unanswered: Any?
    get() = (editable?.let { unansweredOfEditable?.get(it) } as? Queue<*>)?.peek()

/**
 * Calls [then] once the page's process has dealt with all that its text box was sent so far. It is asked where
 * the caret is, as keyboard apps do. That goes the way of the keys and is answered in its turn, even while the
 * engine keeps back the answers to keys. Not called if the text box loses the keyboard first, which is told anyway.
 *
 * A keyboard app may have asked the same shortly before: then its answer is taken for this one, and it gets
 * this one instead.
 */
@UiThread
fun GeckoSession.whenTextBoxIsDone(then: () -> Unit) {
    val editable = editable ?: return
    val answers = editable.answers ?: return
    answers.whenCaretIsTold = then
    editable.requestCursorUpdates(SessionTextInput.EditableClient.ONE_SHOT)
}

/**
 * Calls [then] when the page's text box next tells of a change in it, of its text or its caret, but not once it has
 * lost the keyboard; null to hear no more of it. The engine tells of one with the page's next frame, and only while
 * the box still has the caret then. GeckoView passes it on once all is answered that the box was sent ([unanswered]).
 */
@UiThread
fun GeckoSession.whenTextBoxChanges(then: (() -> Unit)?) {
    editable?.answers?.whenChanged = then
}

private val GeckoEditable.answers: PageAnswers?
    get() = mListener?.let { own -> own as? PageAnswers ?: PageAnswers(own).also { mListener = it } }

/** Hears the page's answers before [own] does, and keeps those from it that it didn't ask for. */
private class PageAnswers(private val own: SessionTextInput.EditableListener) : SessionTextInput.EditableListener by own {

    var whenCaretIsTold: (() -> Unit)? = null

    var whenKeyIsDone: ((KeyEvent) -> Unit)? = null

    var whenChanged: (() -> Unit)? = null

    override fun onTextChange() {
        own.onTextChange()
        hasChanged()
    }

    override fun onSelectionChange() {
        own.onSelectionChange()
        hasChanged()
    }

    private fun hasChanged() {
        val then = whenChanged
        whenChanged = null
        then?.invoke()
    }

    /** GeckoView has no use for it but while a word is being composed. */
    override fun updateCompositionRects(rects: Array<RectF>, caretRect: RectF) {
        val asked = whenCaretIsTold ?: return own.updateCompositionRects(rects, caretRect)
        whenCaretIsTold = null
        asked()
    }

    /** GeckoView asks for it only with a headset's keys, and has no use for others. */
    override fun onDefaultKeyEvent(event: KeyEvent) {
        own.onDefaultKeyEvent(event)
        whenKeyIsDone?.invoke(event)
    }

    override fun notifyIME(type: Int) {
        // The text box has lost the keyboard, or another one has it: what wasn't answered by now won't be
        whenCaretIsTold = null
        whenChanged = null
        own.notifyIME(type)
    }
}

/**
 * Drops what the page's text box noted of Shift and Alt when this key, about to be pressed, comes
 * without them. GeckoView notes that they go down there, but not that they are let go once no text box
 * has the keyboard, and adds what it noted to every key: after Shift+Tab from a text box to a link,
 * Tab went on backwards and Enter was Shift+Enter, until Shift was pressed in a text box again.
 *
 * Android's own text fields type by the key alone, too, but on small keyboards where Shift can be
 * pressed before the letter instead of with it: there it counts for the next key although it was let go.
 */
@UiThread
fun GeckoSession.forgetModifiersLetGo(key: KeyEvent) {
    val textBox = editable?.editable ?: return
    val noted = MetaKeyKeyListener.getMetaState(textBox) and (KeyEvent.META_SHIFT_ON or KeyEvent.META_ALT_ON)
    if (noted and key.metaState.inv() == 0) return
    if (key.keyCharacterMap.modifierBehavior != KeyCharacterMap.MODIFIER_BEHAVIOR_CHORDED) return
    MetaKeyKeyListener.resetMetaState(textBox)
}

/**
 * Hands a key to the page's window, as GeckoView does itself where no text box has the keyboard: the
 * engine brings that window to the front, and the page gets the key where its focus is. So a letter
 * is typed in a text box that was cut off, and the box isn't any more for the next one.
 *
 * [whenDone] is called with the key once the page has come to it, and so to all that its window was given before.
 * It may never be: not while a text box has the keyboard, not from a frame of another site, and not if the page
 * keeps the key for itself. And the engine holds on to the key until it hears of that or a later one, so it isn't
 * to be asked about each. Meant for a key that is let go: the page may still have to do what pressing it does.
 *
 * False if it couldn't. What is told of the key is worked out as in `GeckoEditable.onKeyEvent`.
 */
@UiThread
fun GeckoSession.sendKeyToWindow(event: KeyEvent, whenDone: ((KeyEvent) -> Unit)? = null): Boolean {
    val editable = editable
    val window = editable?.mDefaultChild ?: return false
    if (whenDone != null) editable.answers?.whenKeyIsDone = whenDone
    val held = event.metaState
    val shiftOnly = held and (KeyEvent.META_ALT_MASK or KeyEvent.META_CTRL_MASK or KeyEvent.META_META_MASK).inv()
    val typed = event.getUnicodeChar(held)
    val typedPlain = event.getUnicodeChar(shiftOnly)
    val types = typed >= ' '.code
    return runCatching {
        window.onKeyEvent(
            event.action,
            event.keyCode,
            event.scanCode,
            held,
            // A key that types something else because Alt is held types it without Alt
            if (types && typed != typedPlain) shiftOnly else held,
            event.eventTime,
            if (types) typed else if (shiftOnly != held) typedPlain else 0,
            event.repeatCount,
            event.flags,
            /* isSynthesizedImeKey = */ false,
            /* waitingReply = */ whenDone != null,
            // Input events are recycled once handled; the engine reads this one on its own thread
            KeyEvent(event)
        )
    }.isSuccess
}
