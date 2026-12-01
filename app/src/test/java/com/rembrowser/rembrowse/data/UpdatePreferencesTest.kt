package com.rembrowser.rembrowse.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The update channel setting, kept with the other update preferences. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UpdatePreferencesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SharedPrefsUpdatePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun untilChosen_theChannelIsTheInstalledBuilds() {
        assertEquals(UpdateChannel.STABLE, SharedPrefsUpdatePreferences(context).channel)
        assertEquals(UpdateChannel.STABLE, SharedPrefsUpdatePreferences(context, UpdateChannel.STABLE).channel)
        assertEquals(UpdateChannel.NIGHTLY, SharedPrefsUpdatePreferences(context, UpdateChannel.NIGHTLY).channel)
    }

    @Test
    fun aChosenChannel_isReadBackByTheNextLaunch_whateverTheBuild() {
        SharedPrefsUpdatePreferences(context, UpdateChannel.NIGHTLY).channel = UpdateChannel.STABLE
        assertEquals(UpdateChannel.STABLE, SharedPrefsUpdatePreferences(context, UpdateChannel.NIGHTLY).channel)

        SharedPrefsUpdatePreferences(context, UpdateChannel.STABLE).channel = UpdateChannel.NIGHTLY
        assertEquals(UpdateChannel.NIGHTLY, SharedPrefsUpdatePreferences(context, UpdateChannel.STABLE).channel)
        assertEquals(
            "Stored beside the other update settings",
            "nightly",
            context.getSharedPreferences(SharedPrefsUpdatePreferences.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(SharedPrefsUpdatePreferences.KEY_CHANNEL, null)
        )
    }

    @Test
    fun anUnknownStoredChannel_fallsBackToTheInstalledBuilds() {
        context.getSharedPreferences(SharedPrefsUpdatePreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(SharedPrefsUpdatePreferences.KEY_CHANNEL, "beta").commit()
        assertEquals(UpdateChannel.NIGHTLY, SharedPrefsUpdatePreferences(context, UpdateChannel.NIGHTLY).channel)
    }

    @Test
    fun theVersionLabel_namesTheChannel() {
        assertEquals("0.16.3-nightly.4 · Nightly", versionLabel("0.16.3-nightly.4", UpdateChannel.NIGHTLY))
        assertEquals("0.16.3 · Stable", versionLabel("0.16.3", UpdateChannel.fromId("stable")))
        assertEquals(UpdateChannel.NIGHTLY, UpdateChannel.fromId("nightly"))
    }
}
