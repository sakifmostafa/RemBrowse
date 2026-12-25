package com.rembrowser.rembrowse.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebRequestError
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HttpsUpgradesTest {

    private val prefs = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("https_upgrades_test", Context.MODE_PRIVATE)
    private val upgrades = HttpsUpgrades(prefs)

    @Test
    fun anUpgradedAddressIsRememberedForItsTab_afterARestartToo() {
        upgrades.upgraded("a", "https://old.example/page")

        val restarted = HttpsUpgrades(prefs)
        assertTrue(restarted.wasUpgraded("a", "https://old.example/page"))
        assertTrue(restarted.wasUpgraded("a", "https://OLD.example:443/page#part"))
        assertFalse(restarted.wasUpgraded("b", "https://old.example/page"))
        assertFalse(restarted.wasUpgraded("a", "https://old.example/other"))
        assertFalse(prefs.all.values.joinToString().contains("old.example"))
    }

    @Test
    fun tabsNotReopenedLeaveNothing() {
        upgrades.upgraded("a", "https://old.example/")
        upgrades.upgraded("b", "https://old.example/")
        upgrades.keepOnly(setOf("a", "c"))
        assertTrue(upgrades.wasUpgraded("a", "https://old.example/"))
        assertEquals(setOf("a"), prefs.all.keys)
    }

    @Test
    fun aPrivateTabsAddressesNeverReachTheDisk() {
        upgrades.upgraded("p", "https://old.example/page", isPrivate = true)

        assertTrue(upgrades.wasUpgraded("p", "https://old.example/page"))
        assertTrue(prefs.all.isEmpty())
        assertFalse(HttpsUpgrades(prefs).wasUpgraded("p", "https://old.example/page"))

        upgrades.loadedSecurely("p", "https://old.example")
        assertFalse(upgrades.wasUpgraded("p", "https://old.example/page"))
        upgrades.upgraded("p", "https://old.example/page", isPrivate = true)
        upgrades.forgetTab("p")
        assertFalse(upgrades.wasUpgraded("p", "https://old.example/page"))
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun anAddressTheUserAsksForAsHttpsIsForgotten() {
        upgrades.upgraded("a", "https://old.example/")
        upgrades.askedFor("a", "https://old.example")
        assertFalse(upgrades.wasUpgraded("a", "https://old.example/"))
    }

    @Test
    fun aServerThatAnswersSecurelyIsForgotten_andSoIsAClosedTab() {
        upgrades.upgraded("a", "https://old.example/one")
        upgrades.upgraded("a", "https://other.example/")
        upgrades.loadedSecurely("a", "https://old.example")
        assertFalse(upgrades.wasUpgraded("a", "https://old.example/one"))
        assertTrue(upgrades.wasUpgraded("a", "https://other.example/"))
        upgrades.forgetTab("a")
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun onlyFailuresThatAServerWithoutHttpsGivesCount() {
        assertTrue(HttpsUpgrades.couldBeForWantOfHttps(WebRequestError.ERROR_CONNECTION_REFUSED))
        assertTrue(HttpsUpgrades.couldBeForWantOfHttps(WebRequestError.ERROR_NET_TIMEOUT))
        assertFalse(HttpsUpgrades.couldBeForWantOfHttps(WebRequestError.ERROR_OFFLINE))
        assertFalse(HttpsUpgrades.couldBeForWantOfHttps(WebRequestError.ERROR_UNKNOWN_HOST))
    }

    @Test
    fun theAddressAskedFor_isTheHttpOneOfAnUpgrade() {
        upgrades.upgraded("a", "https://old.example/page?q=1#part")
        assertEquals("http://old.example/page?q=1#part", upgrades.addressAskedFor("a", "https://old.example/page?q=1#part"))
        assertEquals("https://old.example/other", upgrades.addressAskedFor("a", "https://old.example/other"))
        assertEquals("https://old.example/page?q=1", upgrades.addressAskedFor("b", "https://old.example/page?q=1"))
        assertEquals("rem://settings", upgrades.addressAskedFor("a", "rem://settings"))
    }
}
