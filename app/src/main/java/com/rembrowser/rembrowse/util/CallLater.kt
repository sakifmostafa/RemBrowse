package com.rembrowser.rembrowse.util

import android.os.Handler

/** Runs [block] after [millis], unless what this returns is called before. */
internal fun Handler.callLater(millis: Long, block: () -> Unit): () -> Unit {
    // One object for both: handed over as a function, each call would wrap it in a Runnable of its
    // own, and the handler finds what to remove by identity
    val task = Runnable(block)
    postDelayed(task, millis)
    return { removeCallbacks(task) }
}
