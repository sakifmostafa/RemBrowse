package com.rembrowser.rembrowse.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import com.rembrowser.rembrowse.ui.typesWithRightAlt
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.PhysicalTyping
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.TakenKeys
import com.rembrowser.rembrowse.util.modifierWords
import com.rembrowser.rembrowse.util.whyNotChosen

/**
 * Keys that were pressed to be chosen, the [problem] with them, if any, and whether programs in a
 * terminal have a use for them that they [wouldMiss]. The same keys once more are news again.
 */
internal class PressedKeys(val keys: ShortcutKeys, val problem: String?, val wouldMiss: Boolean)

/**
 * The keys pressed while the dialog for [shortcut] asks for new ones. It is given every key before
 * the keyboard app and before anything in the dialog, and takes all that could be keys for a
 * command, with their repeats and their release. What is left to the dialog: Tab, which goes on to
 * its buttons as in any other, and, once one of those has the focus, whatever is pressed without
 * Ctrl and Alt.
 *
 * Enter and Esc answer the dialog as they are let go, so that no half of them reaches the window
 * behind it.
 */
@Stable
internal class KeyRecorder(
    private val shortcut: BrowserShortcut,
    /** Enter, once keys were pressed that can be chosen. */
    private val onUse: (ShortcutKeys) -> Unit,
    private val onLeave: () -> Unit
) {
    var pressed by mutableStateOf<PressedKeys?>(null)
        private set

    /** Ctrl, Alt and Shift as they go down, until the key comes that they are held for. */
    var held by mutableStateOf(emptyList<String>())
        private set

    private val taken = TakenKeys()

    /** The keys that were pressed last, if they can be chosen. */
    val usable: ShortcutKeys?
        get() = pressed?.takeIf { it.problem == null }?.keys

    /** As if [keys] had been pressed, or as they were with [press]. */
    fun show(keys: ShortcutKeys, press: KeyEvent? = null) {
        held = emptyList()
        pressed = PressedKeys(
            keys,
            problem = whyNotChosen(keys, shortcut, press?.isMetaPressed == true, press?.typesWithRightAlt == true),
            wouldMiss = press != null && TerminalScreenView.programsWouldMiss(press)
        )
    }

    /**
     * What is held is no longer known, nor whether it is meant for this dialog: another window has
     * the keyboard. The keys that were pressed stay.
     */
    fun forgetHeld() {
        held = emptyList()
        answer = null
    }

    /** Whether [event] was taken here. [fieldHasFocus]: the keyboard is with the field that shows the keys, not with a button. */
    fun onKey(event: KeyEvent, fieldHasFocus: Boolean): Boolean {
        // Not let go by anybody: Android ends the press for a window that loses the keyboard, and
        // says of Alt that it is still held
        if (event.isCanceled) forgetHeld()
        val code = event.keyCode
        if (KeyEvent.isModifierKey(code)) {
            if (event.action == KeyEvent.ACTION_DOWN || held.isNotEmpty()) {
                held = modifierWords(event.isCtrlPressed, event.isAltPressed, event.isShiftPressed)
            }
            return false
        }
        if (taken.takesFollowUp(event.action, code, event.repeatCount)) {
            if (event.action == KeyEvent.ACTION_UP) letGo(code)
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0 || event.isSystem) return false
        val keys = ShortcutKeys.pressed(code, event.isCtrlPressed, event.isAltPressed, event.isShiftPressed)
        val alone = !keys.ctrl && !keys.alt && !event.isMetaPressed
        when {
            alone && code == KeyEvent.KEYCODE_ESCAPE && !keys.shift -> Unit
            alone && code == KeyEvent.KEYCODE_TAB -> return false
            alone && !fieldHasFocus && code !in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> return false
            alone && PhysicalTyping.isEnter(code) && !keys.shift && usable != null -> Unit
            else -> show(keys, event)
        }
        answer = code.takeIf { alone && !keys.shift && (it == KeyEvent.KEYCODE_ESCAPE || PhysicalTyping.isEnter(it) && usable != null) }
        taken.take(code)
        return true
    }

    /** The key going down that answers the dialog when it is let go. */
    private var answer: Int? = null

    private fun letGo(code: Int) {
        if (code != answer) return
        answer = null
        if (code == KeyEvent.KEYCODE_ESCAPE) onLeave() else usable?.let(onUse)
    }
}
