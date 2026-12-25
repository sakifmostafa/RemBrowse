package com.rembrowser.rembrowse.data

import android.util.Log

/**
 * Notes in Android's log that [what] was saved here can't be read, and what kind of failure it was.
 * Not the failure's own words: of a text that isn't valid JSON, Android says all of it, and in
 * there are the addresses and titles of the user's pages, or the commands run in a terminal.
 */
internal fun logUnreadable(tag: String, what: String, failure: Throwable) {
    Log.w(tag, "Ignoring $what that can't be read (${failure.javaClass.simpleName})")
}
