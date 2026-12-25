package com.rembrowser.rembrowse.service

import android.app.Notification
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.MainActivity
import com.rembrowser.rembrowse.RemBrowseApplication
import com.rembrowser.rembrowse.model.MediaAction
import com.rembrowser.rembrowse.model.MediaPosition
import com.rembrowser.rembrowse.model.TabMedia
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** The media controls as Android gets them: the service, its notification and the media session. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AndroidMediaOutputTest {

    private val app = ApplicationProvider.getApplicationContext<RemBrowseApplication>()
    private val loaded = mutableListOf<String>()
    private lateinit var playback: MediaPlayback
    private val output = AndroidMediaOutput(
        context = app,
        scope = CoroutineScope(Dispatchers.Unconfined),
        loadArtwork = { _, address ->
            loaded += address
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        },
        playback = { playback }
    )
    private val sent = mutableListOf<String>()
    private lateinit var window: MediaPlayback.Window
    private var service: ServiceController<MediaPlaybackService>? = null

    init {
        playback = MediaPlayback(output, after = { _, _ -> {} })
        window = playback.takeOver { tabId, command -> sent += "$tabId $command" }
    }

    @After
    fun tearDown() {
        window.setTabs(emptyList())
        service?.destroy()
    }

    private fun report(media: TabMedia) =
        window.setTabs(listOf(MediaTab("a", media, pageTitle = "Secret page", pageUrl = "https://music.example/")))

    /** Android starting the service that was asked for. */
    private fun startService() {
        assertEquals(MediaPlaybackService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
        val controller = Robolectric.buildService(MediaPlaybackService::class.java).create().startCommand(0, 1)
        service = controller
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, controller.get().foregroundServiceType)
    }

    private val notification: Notification get() = shadowOf(service!!.get()).lastForegroundNotification

    @Test
    fun playing_startsTheService_withANotificationThatOpensTheTab() {
        report(TabMedia(playing = true, title = "Song", artworkUrl = "https://cdn.example/a.png"))
        startService()
        assertEquals("Song", notification.extras.getString(Notification.EXTRA_TITLE))
        assertNotNull(notification.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java))
        assertNotNull(notification.getLargeIcon())
        assertEquals("Asked for once", listOf("https://cdn.example/a.png"), loaded)

        val tap = shadowOf(notification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, tap.component?.className)
        assertEquals("a", tap.getStringExtra(AndroidMediaOutput.EXTRA_TAB_ID))
    }

    @Test
    fun aPrivateTab_isNeitherNamedNorPictured() {
        report(TabMedia(playing = true, title = "Secret song", artworkUrl = "https://cdn.example/a.png", isPrivate = true))
        startService()
        assertEquals("Private tab", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("", notification.extras.getString(Notification.EXTRA_TEXT))
        assertNull(notification.getLargeIcon())
        assertTrue(loaded.isEmpty())
    }

    @Test
    fun stoppedBeforeTheServiceStarted_itStopsItself() {
        report(TabMedia(playing = true))
        window.setTabs(emptyList())
        startService()
        assertTrue(shadowOf(service!!.get()).isStoppedBySelf)
    }

    @Test
    fun theServiceEndsWithTheControls() {
        report(TabMedia(playing = true))
        startService()
        assertFalse(shadowOf(service!!.get()).isStoppedBySelf)
        window.setTabs(emptyList())
        assertTrue(shadowOf(service!!.get()).isStoppedBySelf)
        assertFalse("No controls, no use for a media key", output.mediaKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)))
    }

    @Test
    fun unpluggingHeadphones_reachesThePage() {
        report(TabMedia(playing = true))
        startService()
        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf("a Pause"), sent)
    }

    @Test
    fun theSessionOffersWhatThePageDoes_andWhereItIs() {
        val now = NowPlaying.of(
            MediaTab(
                "a",
                TabMedia(
                    playing = true,
                    title = "Song",
                    actions = setOf(MediaAction.NEXT, MediaAction.SEEK_TO),
                    position = MediaPosition(duration = 60.0, position = 5.0, rate = 1.0, atMillis = 10)
                ),
                "", "https://music.example/"
            )
        )
        val state = AndroidMediaOutput.stateOf(now)
        assertEquals(PlaybackState.STATE_PLAYING, state.state)
        assertEquals(5_000L, state.position)
        assertTrue(state.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L)
        assertTrue(state.actions and PlaybackState.ACTION_SEEK_TO != 0L)
        assertEquals(0L, state.actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS)
        assertEquals(60_000L, AndroidMediaOutput.metadataOf(now, null).getLong(MediaMetadata.METADATA_KEY_DURATION))

        // Once over there is nothing to play: the engine wouldn't answer
        val ended = AndroidMediaOutput.stateOf(now.copy(playing = false, ended = true))
        assertEquals(PlaybackState.ACTION_STOP, ended.actions)

        // A live stream has no end to show
        val live = now.copy(position = MediaPosition(Double.POSITIVE_INFINITY, 5.0, 1.0, 10))
        assertFalse(AndroidMediaOutput.metadataOf(live, null).containsKey(MediaMetadata.METADATA_KEY_DURATION))
    }
}
