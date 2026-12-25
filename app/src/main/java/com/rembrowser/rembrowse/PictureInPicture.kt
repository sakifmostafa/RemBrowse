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
import androidx.lifecycle.lifecycleScope
import com.rembrowser.rembrowse.engine.GeckoBrowserEngine
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.ShrinkableVideo
import com.rembrowser.rembrowse.model.VideoNotice
import com.rembrowser.rembrowse.service.MediaActionReceiver
import com.rembrowser.rembrowse.service.MediaPlayback
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
    private val activity: ComponentActivity,
    private val engine: GeckoBrowserEngine,
    private val browser: BrowserViewModel,
    private val playback: MediaPlayback
) {
    val isSupported = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Whether the activity is the small window now. */
    var isShowing by mutableStateOf(false)
        private set

    private var video: ShrinkableVideo? = null

    /** Follows the videos for as long as the activity lives. */
    fun start() {
        if (!isSupported) return
        // A re-created activity may be the small window already
        isShowing = activity.isInPictureInPictureMode
        activity.lifecycleScope.launch {
            combine(
                browser.uiState.map { it.fullscreenTabId }.distinctUntilChanged(),
                engine.videoWindow.player,
                browser.tabMedia
            ) { fullscreen, player, media -> ShrinkableVideo.of(fullscreen, player?.tabId, media) }
                .distinctUntilChanged()
                .collect(::follow)
        }
        activity.lifecycleScope.launch {
            engine.videoWindow.player.collect { player -> if (player != null && !isShowing) enterWithOwnWindow() }
        }
    }

    /** The user chose it for a video in [tabId]'s page. */
    fun request(tabId: String) {
        val fullscreen = video?.takeIf { it.tabId == tabId }
        if (fullscreen != null) {
            if (!enter(fullscreen)) browser.showVideoNotice(VideoNotice.NOT_ALLOWED)
        } else {
            engine.showVideoOnItsOwn(tabId) { browser.showVideoNotice(VideoNotice.NOTHING_PLAYS) }
        }
    }

    private fun follow(now: ShrinkableVideo?) {
        video = now
        when {
            now != null -> setParams(now)
            // The video ended with its page, or its page left fullscreen: nothing to show small
            isShowing -> activity.moveTaskToBack(false)
            else -> setParams(null)
        }
    }

    private fun enterWithOwnWindow() {
        val player = engine.videoWindow.player.value ?: return
        if (enter(ShrinkableVideo(player.tabId, playing = true, size = null))) return
        engine.videoWindow.close()
        browser.showVideoNotice(VideoNotice.NOT_ALLOWED)
    }

    /** False when Android refuses, as when the user turned it off for RemBrowse. */
    private fun enter(video: ShrinkableVideo): Boolean = runCatching {
        activity.enterPictureInPictureMode(paramsFor(video))
    }.onFailure { Log.w(TAG, "Couldn't open the small window", it) }.getOrDefault(false)

    private fun setParams(video: ShrinkableVideo?) {
        runCatching { activity.setPictureInPictureParams(paramsFor(video)) }
            .onFailure { Log.w(TAG, "Couldn't prepare the small window", it) }
    }

    private fun paramsFor(video: ShrinkableVideo?): PictureInPictureParams {
        val params = PictureInPictureParams.Builder()
            // Only what plays: a paused video is left behind, as in other apps
            .setAutoEnterEnabled(video?.playing == true)
        if (video != null) {
            val (width, height) = video.shape
            params.setAspectRatio(Rational(width, height)).setActions(listOf(playOrPause(video)))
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

    fun onModeChanged(showing: Boolean) {
        if (isShowing == showing) return
        isShowing = showing
        val tabId = video?.tabId
        if (showing) {
            browser.setPictureInPicture(tabId)
            return
        }
        // Closed with its X rather than opened up: the activity has stopped already
        val closed = !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (closed && tabId != null) playback.command(tabId, MediaCommand.Pause)
        browser.setPictureInPicture(null)
        engine.videoWindow.close()
    }

    private companion object {
        const val TAG = "PictureInPicture"
    }
}
