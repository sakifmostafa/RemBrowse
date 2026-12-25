// In GeckoView's package on purpose: only its own classes can tell a page of the on-screen
// keyboard. Nothing else belongs here. A GeckoView update that changes these names fails the
// build, not the app.
package org.mozilla.geckoview

import androidx.annotation.UiThread
import androidx.core.view.OnApplyWindowInsetsListener
import androidx.core.view.ViewCompat

/**
 * Tells the page in this view how much of the window the on-screen keyboard has now. The page takes
 * it in when its size next changes.
 *
 * GeckoView does this itself when the window's insets change, but not for long: each puts its
 * listener on the window in the place of the last one's, and takes away whichever is there when it
 * goes, so after a change of tabs none is left.
 */
@UiThread
fun GeckoView.tellKeyboardHeight() {
    val listener: OnApplyWindowInsetsListener = mDisplay
    ViewCompat.getRootWindowInsets(this)?.let { listener.onApplyWindowInsets(this, it) }
}

/** Tells the page in this session that no on-screen keyboard is up. */
@UiThread
fun GeckoSession.tellNoKeyboard() = onKeyboardHeight(0)
