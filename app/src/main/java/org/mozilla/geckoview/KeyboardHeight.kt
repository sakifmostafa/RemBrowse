// In GeckoView's package on purpose: only its own classes can tell a page of the on-screen
// keyboard. Nothing else belongs here. A GeckoView update that changes these names fails the
// build, not the app.
package org.mozilla.geckoview

import androidx.annotation.UiThread
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type
import kotlin.math.roundToInt

/**
 * Tells the page in this view how much of its height the view has lost to the on-screen keyboard:
 * [share] of what the keyboard takes from the window. The engine lays the page out for that much
 * more than the view has, and takes it in when the size of the view next changes.
 */
@UiThread
fun GeckoView.tellKeyboardHeight(share: Float) {
    val insets = ViewCompat.getRootWindowInsets(this) ?: return
    // Behind the keyboard are Android's own bars, which the window keeps clear of anyway
    val bars = insets.getInsets(Type.systemBars() or Type.displayCutout()).bottom
    val taken = (insets.getInsets(Type.ime()).bottom - bars).coerceAtLeast(0)
    session?.onKeyboardHeight((taken * share).roundToInt())
}

/** Tells the page in this session that no on-screen keyboard is up. */
@UiThread
fun GeckoSession.tellNoKeyboard() = onKeyboardHeight(0)
