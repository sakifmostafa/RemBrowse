package com.rembrowser.rembrowse

import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import com.rembrowser.rembrowse.engine.OwnVideo
import com.rembrowser.rembrowse.model.ShrinkableVideo
import com.rembrowser.rembrowse.model.VideoNotice
import com.rembrowser.rembrowse.service.MediaActionReceiver
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The activity as [PictureInPicture] uses it, behind an interface for the tests. */
internal interface PictureInPictureWindow {
    /** Whether the device has such windows. */
    val isSupported: Boolean
    val isSmall: Boolean

    /** Whether the activity has left the screen. */
    val isStopped: Boolean

    /** False when Android refuses, as when the user turned it off for RemBrowse. */
    fun enter(video: ShrinkableVideo): Boolean

    /** What the window will show, or shows; null for nothing. */
    fun prepare(video: ShrinkableVideo?)

    /** Puts the small window away. */
    fun dismiss()
}

/**
 * Android's picture-in-picture window: the activity itself, shrunk to a video. Two ways in:
 *
 * - A video that fills the screen and plays goes in by itself when the user leaves RemBrowse.
 *   Its page already has the whole window, so there is nothing else to hide.
 * - "Picture-in-picture" in a video's menu. Its page isn't fullscreen, so the engine draws the
 *   video a second time, alone ([com.rembrowser.rembrowse.engine.GeckoVideoWindow]), over
 *   everything else.
 *
 * Nothing about the tabs or panes changes meanwhile, so the window comes back as it was.
 */
internal class PictureInPicture(
    private val window: PictureInPictureWindow,
    private val ownVideo: OwnVideo,
    private val browser: BrowserViewModel,
    private val pause: (tabId: String) -> Unit
) {
    val isSupported = window.isSupported

    /** Whether the activity is the small window now. */
    var isShowing by mutableStateOf(false)
        private set

    private var video: ShrinkableVideo? = null

    /** Follows the videos in [scope], which lasts as long as the activity. */
    fun start(scope: CoroutineScope) {
        if (!isSupported) return
        // A re-created activity may be the small window already
        isShowing = window.isSmall
        scope.launch {
            combine(
                browser.uiState.map { it.fullscreenTabId }.distinctUntilChanged(),
                ownVideo.ownVideoTab,
                browser.tabMedia
            ) { fullscreen, own, media -> ShrinkableVideo.of(fullscreen, own, media) }
                .distinctUntilChanged()
                .collect(::follow)
        }
        scope.launch {
            ownVideo.ownVideoTab.collect { tabId -> if (tabId != null && !isShowing) enterWithOwnVideo(tabId) }
        }
    }

    /** The user chose it for a video in [tabId]'s page. */
    fun request(tabId: String) {
        val fullscreen = video?.takeIf { it.tabId == tabId }
        if (fullscreen != null) {
            if (!window.enter(fullscreen)) browser.showVideoNotice(VideoNotice.NOT_ALLOWED)
        } else {
            ownVideo.showVideoOnItsOwn(tabId) { browser.showVideoNotice(VideoNotice.NOTHING_PLAYS) }
        }
    }

    private fun follow(now: ShrinkableVideo?) {
        video = now
        // A video that ended in fullscreen is still there: a playlist's next one follows in its
        // place. Gone means that its page left fullscreen or went away: nothing to show small.
        if (now == null && isShowing) window.dismiss() else window.prepare(now)
    }

    private fun enterWithOwnVideo(tabId: String) {
        if (window.enter(ShrinkableVideo(tabId, playing = true, size = null))) return
        ownVideo.closeOwnVideo()
        browser.showVideoNotice(VideoNotice.NOT_ALLOWED)
    }

    fun onModeChanged(showing: Boolean) {
        if (isShowing == showing) return
        isShowing = showing
        val tabId = video?.tabId
        if (showing) {
            browser.setPictureInPicture(tabId)
            return
        }
        // Closed with its X rather than opened up: the activity has stopped already
        if (window.isStopped && tabId != null) pause(tabId)
        browser.setPictureInPicture(null)
        ownVideo.closeOwnVideo()
    }
}

/** [PictureInPictureWindow] for the real [activity]. */
internal class ActivityPictureInPictureWindow(private val activity: ComponentActivity) : PictureInPictureWindow {

    override val isSupported = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    override val isSmall: Boolean get() = activity.isInPictureInPictureMode
    override val isStopped: Boolean get() = !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    override fun enter(video: ShrinkableVideo): Boolean = runCatching {
        activity.enterPictureInPictureMode(paramsFor(video))
    }.onFailure { Log.w(TAG, "Couldn't open the small window", it) }.getOrDefault(false)

    override fun prepare(video: ShrinkableVideo?) {
        runCatching { activity.setPictureInPictureParams(paramsFor(video)) }
            .onFailure { Log.w(TAG, "Couldn't prepare the small window", it) }
    }

    override fun dismiss() {
        activity.moveTaskToBack(false)
    }

    internal fun paramsFor(video: ShrinkableVideo?): PictureInPictureParams {
        val params = PictureInPictureParams.Builder()
            // Only what plays: a paused video is left behind, as in other apps
            .setAutoEnterEnabled(video?.playing == true)
        if (video != null) {
            val (width, height) = video.shape
            params.setAspectRatio(Rational(width, height)).setActions(if (video.ended) emptyList() else listOf(playOrPause(video)))
        }
        return params.build()
    }

    private fun playOrPause(video: ShrinkableVideo): RemoteAction {
        val icon = if (video.playing) R.drawable.ic_media_pause else R.drawable.ic_media_play
        val label = if (video.playing) "Pause" else "Play"
        return RemoteAction(
            Icon.createWithResource(activity, icon),
            label,
            label,
            MediaActionReceiver.toggle(activity, video.tabId)
        )
    }

    private companion object {
        const val TAG = "PictureInPicture"
    }
}
