package com.rembrowser.rembrowse.fakes

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.BrowserKeys

/**
 * A physical keyboard whose keys go where Android sends them: to the window in front, the browser's
 * own through [keys] first. A menu or a dialog that opens while a key is held gets the rest of that
 * press, its repeats and its release. Without [keys] the window is any other. To be made before
 * anything is shown, so that the window starts as one used by keyboard.
 */
internal class PhysicalKeyboard(
    private val composeRule: AndroidComposeTestRule<*, out ComponentActivity>,
    private val keys: BrowserKeys? = null
) {
    /** What the browser's own window handed on to what has the focus in it: the page, most of the time. */
    val passedOn = mutableListOf<String>()

    init {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    fun press(keyCode: Int) = hold(keyCode, repeats = 0)

    /** Held until it has come [repeats] times more, one every 50 ms after the first 400, as Android repeats it. */
    fun hold(keyCode: Int, repeats: Int = 12) {
        send(keyCode, KeyEvent.ACTION_DOWN)
        if (repeats > 0) composeRule.mainClock.advanceTimeBy(350)
        for (repeat in 1..repeats) {
            composeRule.mainClock.advanceTimeBy(50)
            send(keyCode, KeyEvent.ACTION_DOWN, repeat)
        }
        send(keyCode, KeyEvent.ACTION_UP)
    }

    private fun send(keyCode: Int, action: Int, repeat: Int = 0) {
        composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            val event = KeyEvent(now, now, action, keyCode, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
            val inFront: View = WindowInspector.getGlobalWindowViews().last()
            if (inFront === composeRule.activity.window.decorView) {
                val focus = inFront.findFocus()
                if (keys != null && (keys.beforeIme(event, focus) || keys.dispatch(event, focus))) return@runOnUiThread
                passedOn += (if (action == KeyEvent.ACTION_DOWN) "down" else "up") + if (repeat > 0) " again" else ""
            }
            inFront.dispatchKeyEvent(event)
        }
        composeRule.waitForIdle()
    }
}
