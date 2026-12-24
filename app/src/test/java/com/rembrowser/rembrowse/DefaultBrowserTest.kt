package com.rembrowser.rembrowse

import android.app.role.RoleManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DefaultBrowserTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val roles = shadowOf(context.getSystemService(RoleManager::class.java))
    private val defaultBrowser = DefaultBrowser(context)

    @Test
    fun itIsRemBrowse_onceAndroidSaysSo() {
        roles.addAvailableRole(RoleManager.ROLE_BROWSER)
        assertEquals(false, defaultBrowser.isRemBrowse())
        roles.addHeldRole(RoleManager.ROLE_BROWSER)
        assertEquals(true, defaultBrowser.isRemBrowse())
    }

    @Test
    fun aDeviceWithoutTheChoice_isNotAskedAboutIt() {
        assertNull(defaultBrowser.isRemBrowse())
    }

    @Test
    fun theQuestionIsAndroids_andSoIsTheListOfDefaultApps() {
        assertNotNull(defaultBrowser.question())
        assertEquals(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, defaultBrowser.settings().action)
    }
}
