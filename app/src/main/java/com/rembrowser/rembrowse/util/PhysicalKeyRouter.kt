package com.rembrowser.rembrowse.util

import android.view.KeyEvent

/** A web page view that can take keys past the keyboard app (PaneGeckoView). */
interface PageKeyTarget {
    /** Whether a key can go past the keyboard app right now (see PaneGeckoView). */
    fun takesKeysPastKeyboardApp(enter: Boolean): Boolean

    /** Sends the key to the page; false if it couldn't. */
    fun sendKeyPastKeyboardApp(event: KeyEvent): Boolean

    /** Whether what the keyboard app types doesn't reach the text box right now, so the key itself has to. */
    val losesWhatKeyboardAppTypes: Boolean
        get() = false

    /** Before each key pressed on the page: a Shift or an Alt it comes without isn't held any more, whatever the page noted. */
    fun forgetModifiersLetGo(key: KeyEvent) = Unit

    /** An accent typed with a dead key waits in the keyboard app for its letter, so that one has to go there, too. */
    fun accentWaitsInKeyboardApp() = Unit

    /** Whether the page keeps an accent for its letter itself right now, so that it goes there like the letter. */
    val keepsAccents: Boolean
        get() = false

    /** A key was pressed on the page and goes to the keyboard app. */
    fun onLeftToKeyboardApp(key: KeyEvent) = Unit

    /**
     * What stays the same for this page when its view is made anew, as switching tabs and back
     * does: the engine's session, for PaneGeckoView. Null without a page.
     */
    val pageIdentity: Any?
        get() = this
}

/**
 * Routes a physical keyboard's keys to the focused web page before the keyboard app sees it (see
 * [PhysicalTyping] for which: Enter, and what is typed while the keyboard app can't type it). A key taken
 * on its press is followed by its repeats and its release, to the same page even if focus has moved
 * since; a key not taken is left alone throughout, so a page never gets half a key press.
 *
 * Used on the main thread only, from MainActivity's pre-keyboard-app layer.
 */
class PhysicalKeyRouter {
    private val taken = HashMap<Int, PageKeyTarget>()

    /**
     * Handles [event]; true if it was taken. [focusedPage] is the web page with the focus, if any.
     * [swallowEnterRelease] is asked once for an Enter release: true when that Enter submitted the
     * address bar or a popup and its release must reach nothing (focus has moved to the page).
     * [isShortcut] is asked for a key that would do something in a text box: true when the browser wants it.
     */
    fun route(
        event: KeyEvent,
        focusedPage: PageKeyTarget?,
        isShortcut: () -> Boolean = { false },
        swallowEnterRelease: () -> Boolean
    ): Boolean {
        if (event.action == KeyEvent.ACTION_UP && PhysicalTyping.isEnter(event.keyCode) && swallowEnterRelease()) {
            taken.remove(event.keyCode)
            return true
        }
        when (event.action) {
            KeyEvent.ACTION_UP -> {
                val target = taken.remove(event.keyCode) ?: return false
                target.sendKeyPastKeyboardApp(event)
                return true
            }
            KeyEvent.ACTION_DOWN -> Unit
            else -> return false
        }
        if (event.repeatCount > 0) return taken[event.keyCode]?.sendKeyPastKeyboardApp(event) ?: false
        // Its last release went missing, to another window perhaps; the next one belongs to this press
        taken.remove(event.keyCode)
        val page = focusedPage ?: return false
        if (!PhysicalTyping.isOfKeyboard(event)) return false
        page.forgetModifiersLetGo(event)
        val isAccent = PhysicalTyping.isAccent(event.unicodeChar)
        if (isAccent && !page.keepsAccents) page.accentWaitsInKeyboardApp()
        val goesThere = if (PhysicalTyping.goesStraightToPage(event.keyCode, event.unicodeChar, event.isCtrlPressed, event.isMetaPressed)) {
            page.takesKeysPastKeyboardApp(enter = PhysicalTyping.isEnter(event.keyCode))
        } else {
            (isAccent && page.keepsAccents ||
                PhysicalTyping.worksInTextBox(event.keyCode, event.unicodeChar, event.isCtrlPressed, event.isMetaPressed)) &&
                page.losesWhatKeyboardAppTypes && !isShortcut()
        }
        if (!goesThere || !page.sendKeyPastKeyboardApp(event)) {
            page.onLeftToKeyboardApp(event)
            return false
        }
        taken[event.keyCode] = page
        return true
    }
}
