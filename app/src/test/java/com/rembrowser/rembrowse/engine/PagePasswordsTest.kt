package com.rembrowser.rembrowse.engine

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.LoginWithPassword
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ArrivedPage
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.Autocomplete.LoginEntry
import org.mozilla.geckoview.Autocomplete.LoginSaveOption
import org.mozilla.geckoview.Autocomplete.LoginSelectOption
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AutocompleteRequest
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * What the engine and pages get to know of saved passwords, and when. The engine's part is played
 * the way its scripts do it: a login it was given for a site comes back with the field.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PagePasswordsTest {

    private var now = 1_000_000L
    private val entered = mutableListOf<LoginField>()
    private val left = mutableListOf<LoginField>()
    private val signedIn = mutableListOf<LoginWithPassword>()
    private var isChange = false
    private val closedTabs = mutableListOf<String>()
    private val passwords = GeckoPagePasswords { now }.apply {
        isOn = true
        onFieldEntered = { entered += it }
        onFieldLeft = { left += it }
        onSignedIn = { _, login, change ->
            signedIn += login
            isChange = change
        }
        onTabClosed = { closedTabs += it }
    }
    private val pages = HashMap<String, TabPage>()

    private val shop = "https://shop.example"
    private val alice = LoginWithPassword(shop, "alice", "hunter2")

    private fun page(tabId: String) = pages.getOrPut(tabId) { TabPage { now } }

    /** The tab is on the page at [url], as the engine reports it. */
    private fun visit(url: String, tabId: String = "a") {
        page(tabId).arrived(url, ArrivedPage.NEW)
        passwords.onLocationChange(tabId, url)
    }

    private fun <T> GeckoResult<T>.now(): T? {
        var value: T? = null
        accept { value = it }
        ShadowLooper.idleMainLooper()
        return value
    }

    private fun fetch(domain: String): List<LoginEntry> = passwords.onLoginFetch(domain).now()!!.toList()

    /** What the engine holds for [origin], the way it looks for it: by the domain, then by the exact origin. */
    private fun held(origin: String, domain: String = origin.substringAfter("://").substringBefore(":")): LoginEntry =
        fetch(domain).single { it.origin == origin }

    private class Select(vararg logins: LoginEntry, hint: Int = Autocomplete.SelectOption.Hint.MATCHING_ORIGIN) :
        AutocompleteRequest<LoginSelectOption>("1", logins.map { LoginSelectOption(it, hint) }.toTypedArray(), null) {
        var chosen: LoginEntry? = null

        override fun confirm(selection: Autocomplete.Option<*>): PromptDelegate.PromptResponse {
            chosen = selection.value as LoginEntry
            return super.confirm(selection)
        }

        val isDismissed get() = isComplete && chosen == null

        /** The engine calls the question off. */
        fun callOff() = delegate!!.onPromptDismiss(this)
    }

    private fun enter(request: Select, tabId: String = "a") = passwords.onLoginSelect(tabId, page(tabId), request)

    private fun login(origin: String, username: String = "", password: String = "") =
        LoginEntry.Builder().origin(origin).formActionOrigin("").username(username).password(password).build()

    @Test
    fun theEngineGetsAPlaceholder_forEachOpenSiteOfTheDomain() {
        visit("https://shop.example/login")
        visit("https://accounts.shop.example/", tabId = "b")
        visit("http://shop.example:8080/", tabId = "c")
        visit("https://notshop.example/", tabId = "d")
        visit("https://shop.example.evil.example/", tabId = "e")
        visit("about:blank", tabId = "f")

        val held = fetch("shop.example")
        assertEquals(
            setOf("https://shop.example", "https://accounts.shop.example", "http://shop.example:8080"),
            held.map { it.origin }.toSet()
        )
        for (login in held) {
            // Or the engine wouldn't take it for one of any form on the site, or would for a server's own sign-in
            assertEquals("", login.formActionOrigin)
            assertNull(login.httpRealm)
            assertTrue("Without a user name it isn't offered in the field for it", login.username.isNotEmpty())
            assertEquals(32, login.password.length)
        }
        assertEquals("No two sites have the same", 3, held.map { it.password }.toSet().size)
        assertEquals("nor does it tell of the site", 0, held.count { "shop" in it.username + it.password + it.guid })
        assertEquals(held.map { it.password }, fetch("shop.example").map { it.password })
        assertEquals(emptyList<LoginEntry>(), fetch("else.example"))
    }

    @Test
    fun aPlaceholder_isAnotherOneInEachRun() {
        visit(shop)
        val later = GeckoPagePasswords { now }.apply {
            isOn = true
            onLocationChange("a", shop)
        }
        assertNotEquals(held(shop).password, later.onLoginFetch("shop.example").now()!!.single().password)
    }

    @Test
    fun addressesWithoutADomain_workToo() {
        visit("http://192.168.1.1/")
        visit("http://nas:5000/", tabId = "b")
        visit("http://[::1]:3000/", tabId = "c")
        assertEquals("http://192.168.1.1", fetch("192.168.1.1").single().origin)
        assertEquals("http://nas:5000", fetch("nas").single().origin)
        assertEquals("http://[::1]:3000", fetch("[::1]").single().origin)
        assertEquals("Not an address that only ends the same", 0, fetch("1.1").count { it.origin == "http://192.168.1.10" })
    }

    @Test
    fun askedForEverythingThereIs_orTurnedOff_itHoldsNothing() {
        visit(shop)
        assertEquals(0, passwords.onLoginFetch().now()!!.size)
        passwords.isOn = false
        assertEquals(emptyList<LoginEntry>(), fetch("shop.example"))
        // The engine may still have what it was given before
        passwords.isOn = true
        val request = Select(held(shop))
        passwords.isOn = false
        enter(request)
        assertTrue(request.isDismissed)
        assertEquals(0, entered.size)
    }

    @Test
    fun aFieldOnThePage_getsTheLoginChosen_andNothingBefore() {
        visit("$shop/login?next=/")
        val request = Select(held(shop))
        enter(request)
        assertEquals(shop, entered.single().origin)
        assertFalse(request.isComplete)

        assertTrue(passwords.fillIn(entered.single(), alice))
        assertEquals("alice", request.chosen!!.username)
        assertEquals("hunter2", request.chosen!!.password)
        assertEquals(shop, request.chosen!!.origin)
        assertFalse("It can be chosen once", passwords.fillIn(entered.single(), alice))
    }

    @Test
    fun aFrameOfAnotherSite_getsNothing() {
        // The frame's own site may be open in another tab, and so have a placeholder
        visit("https://blog.example/")
        visit("https://shop.example/", tabId = "b")
        val request = Select(held(shop))
        enter(request)
        assertTrue(request.isDismissed)
        assertEquals("Nobody is even told of it", 0, entered.size)
    }

    @Test
    fun aFrameThatSaysItIsThePage_getsNothing() {
        visit("$shop/")
        visit("https://evil.example/", tabId = "b")
        // As from a page process that was taken over: all it can't know is the placeholder
        val own = held("https://evil.example")
        for (forged in listOf(login(shop), login(shop, "alice", "x"), login(shop, own.username, own.password))) {
            val request = Select(forged)
            enter(request)
            assertTrue(request.isDismissed)
        }
        assertEquals(0, entered.size)
        // Nor does the right placeholder help with another site's name on it
        val request = Select(login("https://evil.example", held(shop).username, held(shop).password))
        enter(request)
        assertTrue(request.isDismissed)
    }

    @Test
    fun theSiteIsTheExactOne_byScheme_port_subdomain_andTrailingDot() {
        val others = listOf(
            "http://shop.example", "https://shop.example:8443", "https://www.shop.example",
            "https://shop.example.", "https://example", "https://shop.example.evil.example"
        )
        others.forEachIndexed { i, other -> visit(other, tabId = "other$i") }
        visit(shop)
        val held = others.associateWith { held(it) } + (shop to held(shop))
        for ((origin, placeholder) in held) {
            entered.clear()
            val request = Select(placeholder)
            enter(request)
            assertEquals("$origin on $shop", origin == shop, entered.isNotEmpty())
            if (origin != shop) assertTrue(request.isDismissed)
        }
        // And what is filled in goes by the same rule, whatever the app offered
        visit(shop)
        for (other in others) {
            entered.clear()
            val request = Select(held.getValue(shop))
            enter(request)
            assertFalse(other, passwords.fillIn(entered.single(), alice.copy(origin = other)))
            assertTrue(request.isDismissed)
        }
    }

    @Test
    fun aSiteWithAUnicodeName_isOneSite_howeverItIsWritten() {
        visit("https://b\u00FCcher.example/")
        val held = fetch("xn--bcher-kva.example").single()
        assertEquals("https://xn--bcher-kva.example", held.origin)
        enter(Select(held))
        assertEquals("https://xn--bcher-kva.example", entered.single().origin)
        // A look-alike, with a Cyrillic letter, is another
        visit("https://sh\u043Ep.example/", tabId = "b")
        val lookAlike = Select(login(shop, "x", fetch("xn--shp-hmc.example").firstOrNull()?.password ?: "none"))
        enter(lookAlike, tabId = "b")
        assertTrue(lookAlike.isDismissed)
    }

    @Test
    fun oncePageAndFieldAreGone_nothingIsFilledIn() {
        visit(shop)
        val placeholder = held(shop)

        val another = Select(placeholder)
        enter(another)
        visit("https://evil.example/")
        assertEquals(entered, left)
        assertFalse(passwords.fillIn(entered.last(), alice))
        assertTrue(another.isDismissed)

        // The app knows of the new page, the listener not yet: the page is asked at the choice, too
        visit(shop)
        val behind = Select(placeholder)
        enter(behind)
        page("a").arrived("https://evil.example/", ArrivedPage.NEW)
        assertFalse(passwords.fillIn(entered.last(), alice))
        assertTrue(behind.isDismissed)

        visit(shop)
        val crashed = Select(placeholder)
        enter(crashed)
        passwords.onPageGone("a")
        assertFalse(passwords.fillIn(entered.last(), alice))
        assertTrue(crashed.isDismissed)

        val closed = Select(placeholder)
        enter(closed)
        passwords.forget("a")
        assertFalse(passwords.fillIn(entered.last(), alice))
        assertEquals(listOf("a"), closedTabs)
        assertNull(listOf(another, behind, crashed, closed).firstNotNullOfOrNull { it.chosen })
    }

    @Test
    fun whileItIsUnclearWhichPageIsOnScreen_nothingIsFilledIn() {
        visit("https://evil.example/")
        visit(shop)
        val request = Select(held(shop))
        enter(request)
        // A page goes back by itself: the engine shows the other page before it says so
        page("a").started("https://evil.example/")
        assertNull(page("a").originOnScreen)
        assertFalse(passwords.fillIn(entered.single(), alice))
        assertTrue(request.isDismissed)
        val next = Select(held(shop))
        enter(next)
        assertTrue(next.isDismissed)
    }

    @Test
    fun anAddressTheTabIsOnlyOnItsWayTo_isNotThePage() {
        visit("https://evil.example/")
        page("a").sentTo(shop)
        assertEquals("https://evil.example", page("a").originOnScreen)
        val request = Select(login(shop, "x", "y"))
        enter(request)
        assertTrue(request.isDismissed)
    }

    @Test
    fun theEngineCallsItOff_orTheUserDoes() {
        visit(shop)
        val calledOff = Select(held(shop))
        enter(calledOff)
        calledOff.callOff()
        assertEquals(entered, left)
        assertFalse(passwords.fillIn(entered.single(), alice))
        passwords.close(entered.single())

        val closed = Select(held(shop))
        enter(closed)
        passwords.close(entered.last())
        assertTrue(closed.isDismissed)
        assertEquals("The one who closed it needs no telling", 1, left.size)

        // The next field in the same tab takes the place of the one before
        val first = Select(held(shop))
        val second = Select(held(shop))
        enter(first)
        enter(second)
        assertTrue(first.isDismissed)
        passwords.close(entered[2])
        assertFalse("Closing the first leaves the second", second.isComplete)
        assertTrue(passwords.fillIn(entered[3], alice))
    }

    private fun submit(
        origin: String = shop,
        username: String = "alice",
        password: String = "hunter2",
        isPrivate: Boolean = false,
        hint: Int = Autocomplete.SaveOption.Hint.NONE,
        realm: String? = null
    ): List<LoginWithPassword> {
        val entry = LoginEntry.Builder().origin(origin).formActionOrigin(origin).username(username).password(password)
        realm?.let(entry::httpRealm)
        val option = LoginSaveOption(entry.build())
        if (hint != 0) Autocomplete.Option::class.java.getField("hint").apply { isAccessible = true }.setInt(option, hint)
        val request = object : AutocompleteRequest<LoginSaveOption>("1", arrayOf(option), null) {}
        signedIn.clear()
        passwords.onLoginSave("a", isPrivate, request)
        assertTrue("The engine isn't kept waiting", request.isComplete)
        return signedIn.toList()
    }

    @Test
    fun whatTheUserSignedInWith_isTold_ofThePagesOwnForms() {
        visit(shop)
        assertEquals(listOf(alice), submit())
        assertEquals("Without a user name", listOf(alice.copy(username = "")), submit(username = ""))
        assertEquals("A frame of another site", emptyList<LoginWithPassword>(), submit(origin = "https://ads.example"))
        assertEquals(emptyList<LoginWithPassword>(), submit(origin = "https://www.shop.example"))
        assertEquals(emptyList<LoginWithPassword>(), submit(origin = "http://shop.example"))
        assertEquals("Never in a private tab", emptyList<LoginWithPassword>(), submit(isPrivate = true))
        assertEquals("Maybe a card's number", emptyList<LoginWithPassword>(), submit(hint = Autocomplete.SaveOption.Hint.LOW_CONFIDENCE))
        assertEquals(emptyList<LoginWithPassword>(), submit(hint = Autocomplete.SaveOption.Hint.GENERATED))
        assertEquals("A server's own sign-in", emptyList<LoginWithPassword>(), submit(realm = "Router"))
        assertEquals(emptyList<LoginWithPassword>(), submit(password = ""))
        assertEquals(emptyList<LoginWithPassword>(), submit(password = "x".repeat(5_000)))
        passwords.isOn = false
        assertEquals(emptyList<LoginWithPassword>(), submit())
    }

    @Test
    fun signingInOftenLeadsToAnotherSite() {
        visit("https://login.shop.example/")
        visit(shop)
        now += 9_000
        assertEquals(1, submit(origin = "https://login.shop.example").size)
        now += 2_000
        assertEquals("Too long ago", 0, submit(origin = "https://login.shop.example").size)
        assertEquals(1, submit().size)
        passwords.forget("a")
        assertEquals("The tab is closed", 0, submit().size)
    }

    @Test
    fun aPlaceholder_isNeverTakenForALogin() {
        visit(shop)
        val held = held(shop)
        assertEquals(listOf(alice.copy(username = "")), submit(username = ""))
        assertFalse(isChange)
        // The engine takes the only login it knows for the one whose password was changed
        assertEquals(listOf(alice.copy(username = "")), submit(username = held.username))
        assertTrue(isChange)
        assertEquals(0, submit(password = held.password).size)
    }

    @Test
    fun whatIsPrinted_tellsNothing() {
        visit(shop)
        enter(Select(held(shop)))
        assertEquals("LoginField", entered.single().toString())
    }
}
