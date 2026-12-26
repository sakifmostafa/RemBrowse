// In GeckoView's package on purpose: only its own classes know whether a page's text box can hear what
// is typed, and what it noted of Shift and Alt, and only they can hand a key to the page's window
// instead. Nothing else belongs here. A GeckoView update that changes these names fails the build, and
// PageKeysTest for the two private ones.
package org.mozilla.geckoview

import android.text.method.MetaKeyKeyListener
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.annotation.UiThread
import java.lang.reflect.Field

private val editableOfInput = privateField(SessionTextInput::class.java, "mEditable")
private val stateOfEditable = privateField(GeckoEditable::class.java, "mIMEState")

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
 * False if it couldn't. What is told of the key is worked out as in `GeckoEditable.onKeyEvent`.
 */
@UiThread
fun GeckoSession.sendKeyToWindow(event: KeyEvent): Boolean {
    val window = editable?.mDefaultChild ?: return false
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
            /* waitingReply = */ false,
            // Input events are recycled once handled; the engine reads this one on its own thread
            KeyEvent(event)
        )
    }.isSuccess
}
