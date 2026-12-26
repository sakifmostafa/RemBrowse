package com.rembrowser.rembrowse.model

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.OkHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Which links the user clicks in a web panel leave it. On Robolectric for the list of public suffixes ([SiteOriginsSiteTest]). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PanelLinksTest {

    private val chat = "https://web.chat.example/k/"

    @Before
    fun giveOkHttpTheContext() {
        OkHttp.initialize(ApplicationProvider.getApplicationContext())
    }

    private fun leaves(url: String, pageUrl: String? = chat, address: String = chat) = PanelLinks.leaves(url, pageUrl, address)

    @Test
    fun linksToThePanelsOwnSite_stay() {
        assertFalse(leaves("https://web.chat.example/k/#@friends"))
        assertFalse("Another host of the site", leaves("https://help.chat.example/faq"))
        assertFalse("Without https, or on another port", leaves("http://chat.example:8080/"))
        assertFalse("A device at home", leaves("http://192.168.1.5:8123/map", "http://192.168.1.5:8123/", "http://192.168.1.5:8123/"))
    }

    @Test
    fun linksToOtherSites_leave() {
        assertTrue(leaves("https://news.example.org/story"))
        assertTrue("Its name inside another one", leaves("https://chat.example.evil.example/"))
        assertTrue("Two people's sites on one host", leaves("https://b.github.io/", "https://a.github.io/", "https://a.github.io/"))
        assertTrue("Another device at home", leaves("http://192.168.1.6/", "http://192.168.1.5/", "http://192.168.1.5/"))
    }

    @Test
    fun whatIsNoWebAddress_isLeftToTheEngine() {
        for (url in listOf("mailto:someone@other.example", "tel:123", "about:blank", "blob:https://other.example/1", "javascript:void(0)", "")) {
            assertFalse(url, leaves(url))
        }
    }

    @Test
    fun onAnotherSite_itsOwnLinksStay_andItsLinksElsewhereLeave() {
        val signIn = "https://accounts.login.example/signin"
        assertFalse("Forgotten password", leaves("https://accounts.login.example/recover", signIn))
        assertFalse("Back to the panel's site", leaves(chat, signIn))
        assertTrue("Their terms", leaves("https://terms.other.example/", signIn))
    }

    @Test
    fun aLinkThatIsASignIn_stays() {
        val music = "https://music.tube.example/"
        fun stays(url: String) = assertFalse(url, leaves(url, music, music))
        // As the music sites have it: a plain link, with the way back in it
        stays("https://accounts.login.example/ServiceLogin?service=tube&continue=https%3A%2F%2Fwww.tube.example%2Fsignin%3Fnext%3Dhttps%253A%252F%252Fmusic.tube.example%252F")
        stays("https://login.example/?redirect_uri=https://music.tube.example/done")
        stays("https://login.example/?return-to=https%3A%2F%2Fmusic.tube.example%2F")
        stays("https://login.example/openid/login?openid.mode=checkid_setup&openid.return_to=https%3A%2F%2Fmusic.tube.example%2F")
        stays("https://login.example/cas/login?service=https%3A%2F%2Fmusic.tube.example%2F")
        // The way back may lead over a third site, or be registered with the other one
        stays("https://login.example/authorize?client_id=1&response_type=code&redirect_uri=https%3A%2F%2Fauth.third.example%2F")
        stays("https://login.example/oauth?client_id=1&response_type=code")
        stays("https://login.example/saml?SAMLRequest=fZJNT")
        // Or all of it, with only the path to say what it is
        stays("https://code.example/login/oauth/authorize?client_id=1&scope=user")
        stays("https://login.example/v2/Authorise?client-id=1")
    }

    @Test
    fun aLinkThatSharesThePage_orLeadsBackSomewhereElse_leaves() {
        assertTrue(leaves("https://social.example.org/share?url=https%3A%2F%2Fweb.chat.example%2Fk%2F"))
        assertTrue(leaves("https://social.example.org/sharer.php?u=https%3A%2F%2Fweb.chat.example%2Fk%2F"))
        assertTrue(leaves("https://social.example.org/share?text=https%3A%2F%2Fweb.chat.example%2Fk%2F"))
        assertTrue("Comes back to its own site", leaves("https://shop.example.org/?return=https%3A%2F%2Fshop.example.org%2Fcart"))
        assertTrue("Comes back to a page of its own", leaves("https://shop.example.org/?next=%2Fhome"))
        assertTrue("An id is no sign-in", leaves("https://shop.example.org/?client_id=1"))
        assertTrue("Nor is a page about them", leaves("https://help.example.org/oauth/authorize"))
    }

    @Test
    fun theBarNamesTheSite_whenItIsAnother() {
        assertFalse(PanelLinks.isElsewhere("https://help.chat.example/faq", chat))
        assertFalse("A page the site made", PanelLinks.isElsewhere("about:blank", chat))
        assertTrue(PanelLinks.isElsewhere("https://accounts.login.example/", chat))
        assertEquals(false, PanelLinks.isElsewhere("http://chat.example/", chat))
    }
}
