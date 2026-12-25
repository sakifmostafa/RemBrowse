package com.rembrowser.rembrowse.engine

import kotlinx.coroutines.flow.Flow

/** A page's video shown by itself, apart from its page (see [GeckoVideoWindow]). */
interface OwnVideo {
    /** The tab whose video is, or null. */
    val ownVideoTab: Flow<String?>

    /** Shows the video playing in [tabId]'s page; [onNothing] when none is. */
    fun showVideoOnItsOwn(tabId: String, onNothing: () -> Unit)

    /** Ends it; the video goes on in its page. */
    fun closeOwnVideo()
}
