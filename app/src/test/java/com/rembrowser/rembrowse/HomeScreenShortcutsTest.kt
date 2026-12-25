package com.rembrowser.rembrowse

import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Binder
import android.os.Bundle
import android.os.Parcelable
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.HomeScreenResult
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowShortcutManager
import org.robolectric.util.ReflectionHelpers

/** Adding a page to the Home screen, renaming it there, and what opening it does. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], shadows = [HomeScreenShortcutsTest.Launcher::class])
class HomeScreenShortcutsTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(ShortcutManager::class.java)
    private val homeScreen = HomeScreenShortcuts(app) { emptyMap() }

    private var ids = 0
    private val engine = FakeBrowserEngine()
    private val browser = BrowserViewModel(engine, FakeBrowserStateRepository(), idGenerator = { "tab-${++ids}" })
    private val state get() = browser.uiState.value

    @After
    fun tearDown() = Launcher.reset()

    private fun page(url: String = PAGE) = HomeScreenPage(url, "Story")
    private fun picture(isLetter: Boolean = false) = HomeScreenIcon(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888), isLetter)
    private fun put(name: String, page: HomeScreenPage = page(), isLetter: Boolean = false) = homeScreen.put(page, name, picture(isLetter))
    private fun iconOf(shortcut: ShortcutInfo): Icon? = ReflectionHelpers.callInstanceMethod(shortcut, "getIcon")

    // --- On the Home screen ---

    @Test
    fun aPage_isAskedForUnderItsName_asALinkIntoRemBrowse() {
        assertNull(homeScreen.nameOf(page()))
        assertEquals(HomeScreenResult.ASKED, put("Tides"))

        val shortcut = Launcher.asked.single()
        assertEquals("Tides", shortcut.shortLabel)
        assertEquals(page().shortcutId, shortcut.id)
        assertEquals(Icon.TYPE_ADAPTIVE_BITMAP, iconOf(shortcut)?.type)
        val intent = shortcut.intent!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(PAGE, intent.dataString)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("Tides", homeScreen.nameOf(page()))
    }

    @Test
    fun thePageAgain_isRenamed_notAddedAgain() {
        put("Tides")
        assertEquals(HomeScreenResult.RENAMED, put("High water", page("$PAGE?utm_source=mail")))

        assertEquals("Asked for once", 1, Launcher.asked.size)
        assertEquals("High water", manager.pinnedShortcuts.single().shortLabel)
        assertEquals("High water", homeScreen.nameOf(page()))
        assertEquals("Another page is another shortcut", HomeScreenResult.ASKED, put("Bees", page("https://example.com/bees")))
        assertEquals(2, manager.pinnedShortcuts.size)
    }

    @Test
    fun aRenamedPage_keepsItsIcon_whenThereIsOnlyALetterNow() {
        put("Tides")
        put("High water", isLetter = true)
        assertNull("Left as it is", iconOf(manager.pinnedShortcuts.single()))
        put("Low water")
        assertEquals(Icon.TYPE_ADAPTIVE_BITMAP, iconOf(manager.pinnedShortcuts.single())?.type)
    }

    @Test
    fun aPageThatOnlyAnotherLauncherHas_isAskedFor() {
        put("Tides")
        Launcher.inUseHasIt = false
        assertNull(homeScreen.nameOf(page()))
        assertEquals(HomeScreenResult.ASKED, put("High water"))
        assertEquals(2, Launcher.asked.size)
        // Android shows the shortcut it knows, which has the new name by then
        assertEquals("High water", manager.pinnedShortcuts.single().shortLabel)

        Launcher.inUseHasIt = true
        assertEquals("High water", homeScreen.nameOf(page()))
        assertEquals(HomeScreenResult.RENAMED, put("Tides"))
    }

    @Test
    fun aLauncherThatTakesNone_isNoticed() {
        assertTrue(homeScreen.isSupported)
        shadowOf(manager).setIsRequestPinShortcutSupported(false)
        assertFalse(homeScreen.isSupported)
    }

    @Test
    fun whenAndroidRefuses_itFails_andNothingElseHappens() {
        Launcher.answer = { false }
        assertEquals(HomeScreenResult.FAILED, put("Tides"))
        Launcher.answer = { throw IllegalStateException("Calling application must have a foreground activity") }
        assertEquals(HomeScreenResult.FAILED, put("Tides"))
        assertNull(homeScreen.nameOf(page()))
    }

    // --- The page to put there ---

    @Test
    fun aPageWithoutATitleOfItsOwnYet_isNamedAfterItsSite() {
        val tab = browser.openNewTab(PAGE)
        val session = engine.sessions.getValue(tab)
        session.simulatePageLoad(PAGE, "The tides")
        assertEquals(HomeScreenPage(PAGE, "The tides"), browser.pageForHomeScreen(tab))

        // The last page's title stays until the page typed comes
        val typed = "https://bank.example/login"
        session.holdLoads = true
        browser.navigatePane(0, typed)
        assertEquals("The tides", state.activeTab?.title)
        assertEquals(HomeScreenPage(typed, "bank.example"), browser.pageForHomeScreen(tab))
        session.simulatePageLoad(typed, "Sign in")
        assertEquals(HomeScreenPage(typed, "Sign in"), browser.pageForHomeScreen(tab))

        session.simulateErrorPage(typed)
        assertEquals("Its own title is known", HomeScreenPage(typed, "Sign in"), browser.pageForHomeScreen(tab))
        session.simulateErrorPage("$typed/2")
        assertEquals(HomeScreenPage("$typed/2", "bank.example"), browser.pageForHomeScreen(tab))
    }

    @Test
    fun aPrivateTab_andOneThatIsGone_haveNone() {
        assertNull(browser.pageForHomeScreen(browser.openNewTab(PAGE, isPrivate = true)))
        assertNull(browser.pageForHomeScreen("gone"))
    }

    // --- Opened from there ---

    /** What the activity does with [intent], or false when it is not a shortcut's. */
    private fun open(intent: Intent?): Boolean {
        browser.showTabForPage(HomeScreenShortcuts.urlIn(intent) ?: return false)
        return true
    }

    private fun shortcutTo(url: String): Intent {
        put("Page", page(url))
        return Launcher.asked.last().intent!!
    }

    @Test
    fun aShortcut_showsTheTabThatHasItsAddress() {
        val tab = browser.openNewTab("$PAGE?utm_source=mail")
        browser.openNewTab("https://example.com/")
        val tabs = state.tabs
        assertTrue(open(shortcutTo(PAGE)))
        assertEquals(tab, state.activeTabId)
        assertEquals(tabs, state.tabs)
    }

    @Test
    fun aPageThatCouldNotBeLoaded_isLoadedAgain_andOneThatCameIsNot() {
        val tab = browser.openNewTab(PAGE)
        val session = engine.sessions.getValue(tab)
        session.simulateErrorPage(PAGE)
        browser.openNewTab("https://example.com/")
        val shortcut = shortcutTo(PAGE)
        val tabs = state.tabs.size
        open(shortcut)
        assertEquals(tab, state.activeTabId)
        assertEquals(1, session.reloadCount)

        session.simulatePageLoad(PAGE, "The tides")
        open(shortcut)
        assertEquals("It may have something typed on it", 1, session.reloadCount)
        assertEquals(tabs, state.tabs.size)
    }

    /** Typed with https, say, on a site that has none: loading that again would fail with every tap. */
    @Test
    fun whereHttpsFailed_theShortcutsOwnAddressIsLoaded() {
        val plain = "http://plain.example/tides"
        val tab = browser.openNewTab("https://plain.example/tides")
        val session = engine.sessions.getValue(tab)
        session.simulateErrorPage("https://plain.example/tides")
        browser.openNewTab("https://example.com/")
        val tabs = state.tabs.size
        open(shortcutTo(plain))
        assertEquals(tab, state.activeTabId)
        assertEquals(plain, session.loadedUrls.last())
        assertEquals(plain, state.activeTab?.url)
        assertEquals(0, session.reloadCount)
        assertEquals(tabs, state.tabs.size)
    }

    @Test
    fun aTabAtTheVeryAddress_goesBeforeOneThatIsThereOverHttps() {
        val plain = browser.openNewTab("http://router.example/")
        val secure = browser.openNewTab("https://router.example/")
        open(shortcutTo("http://router.example/"))
        assertEquals("The site can have another page there", plain, state.activeTabId)
        browser.closeTab(plain)
        browser.openNewTab("https://example.com/")
        open(shortcutTo("http://router.example/"))
        assertEquals(secure, state.activeTabId)
    }

    @Test
    fun ofSeveralTabs_theOneUsedLastIsShown() {
        browser.openNewTab(PAGE)
        val second = browser.openNewTab(PAGE)
        browser.openNewTab("https://example.com/")
        open(shortcutTo(PAGE))
        assertEquals(second, state.activeTabId)
    }

    @Test
    fun withoutSuchATab_theShortcutOpensAnOrdinaryOne() {
        browser.openNewTab("https://example.com/")
        // On another page of the same site
        browser.openNewTab("$PAGE/2")
        val before = state.tabs
        open(shortcutTo(PAGE))
        assertEquals(before, state.tabs.dropLast(1))
        val opened = state.tabs.last()
        assertEquals(PAGE, opened.url)
        assertFalse(opened.isPrivate)
        assertEquals(opened.id, state.activeTabId)
    }

    @Test
    fun aPrivateTabAtTheAddress_isNotTheOne() {
        val secret = browser.openNewTab(PAGE, isPrivate = true)
        open(shortcutTo(PAGE))
        assertNotEquals(secret, state.activeTabId)
        assertEquals(PAGE, state.activeTab?.url)
        assertEquals(false, state.activeTab?.isPrivate)
    }

    @Test
    fun aPageFullscreenInAnotherTab_givesWay() {
        val page = browser.openNewTab(PAGE)
        val video = browser.openNewTab("https://video.example/")
        engine.sessions.getValue(video).simulateFullScreen(true)
        assertEquals(video, state.fullscreenTabId)
        browser.showTabForPage(PAGE)
        assertEquals(page, state.activeTabId)
        assertNull(state.fullscreenTabId)
    }

    /** It keeps a shortcut's intent as text, with the extras beside it. */
    @Test
    fun anyAddress_comesBackAsItWas_fromWhatAndroidKeeps() {
        listOf(
            "$PAGE#part", "$PAGE#Intent;action=x;S.y=1;end", "$PAGE;b=1?x=1#Intent;end", "$PAGE?u=https://b.example/#x#y",
            "$PAGE?q=%23Intent%3B&z=a|b", "https://b\u00fccher.example/caf\u00e9#\u00fc"
        ).forEach {
            val intent = HomeScreenShortcuts.intentFor(app, it)
            val kept = Intent.parseUri(Intent(intent).replaceExtras(null as Bundle?).toUri(0), 0).putExtras(intent.extras!!)
            assertEquals(it, HomeScreenShortcuts.urlIn(kept))
        }
    }

    @Test
    fun theIntentOfAWindowOpenedFromRecents_isKnownAsAnOldOne() {
        val shortcut = shortcutTo(PAGE)
        assertFalse(shortcut.isSentAgain)
        assertTrue(Intent(shortcut).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY).isSentAgain)
        assertFalse(null.isSentAgain)
    }

    @Test
    fun anotherAppsIntent_opensNoMoreThanALinkDoes() {
        val before = state
        val marked = shortcutTo(PAGE)
        listOf("javascript:alert(1)", "file:///data/data/a.html", "rem://settings/privacy", "about:config", "content://a/1", "https://", "").forEach {
            assertFalse(it, open(Intent(marked).setData(it.toUri())))
            assertNull(it, browser.showTabForPage(it))
        }
        assertFalse("No address", open(Intent(marked).setData(null)))
        assertFalse("Another action", open(Intent(marked).setAction(Intent.ACTION_SEND)))
        assertFalse(open(null))
        assertEquals(before, state)
    }

    @Test
    fun anOrdinaryLink_isNoShortcut() {
        assertNull(HomeScreenShortcuts.urlIn(Intent(Intent.ACTION_VIEW, PAGE.toUri())))
        assertNull(HomeScreenShortcuts.urlIn(Intent(Intent.ACTION_MAIN)))
    }

    /** Android's shortcuts, with a launcher that may refuse and may not be the one a shortcut is on. */
    @Implements(ShortcutManager::class)
    class Launcher : ShadowShortcutManager() {
        @Implementation
        override fun requestPinShortcut(shortcut: ShortcutInfo, resultIntent: IntentSender?): Boolean {
            asked += shortcut
            return answer() && super.requestPinShortcut(shortcut, resultIntent)
        }

        /** What Android would give the launcher in use: the shortcut, marked as pinned if it is by this one. */
        @Implementation
        override fun createShortcutResultIntent(shortcut: ShortcutInfo): Intent {
            val shown = ShortcutInfo.Builder(ApplicationProvider.getApplicationContext(), shortcut.id).setShortLabel("Any").build()
            if (inUseHasIt) ReflectionHelpers.callInstanceMethod<Unit>(shown, "addFlags", ReflectionHelpers.ClassParameter.from(Int::class.java, FLAG_PINNED))
            val inner = Class.forName("android.content.pm.IPinItemRequest")
            val answering = Proxy.newProxyInstance(inner.classLoader, arrayOf(inner)) { _, method, _ ->
                when (method.name) {
                    "getShortcutInfo" -> shown
                    "isValid" -> true
                    "asBinder" -> Binder()
                    else -> null
                }
            }
            val offer = LauncherApps.PinItemRequest::class.java.getDeclaredConstructor(inner, Int::class.java)
                .newInstance(answering, LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) as Parcelable
            return Intent().putExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST, offer)
        }

        companion object {
            private const val FLAG_PINNED = 1 shl 1

            val asked = mutableListOf<ShortcutInfo>()
            var answer: () -> Boolean = { true }
            var inUseHasIt = true

            fun reset() {
                asked.clear()
                answer = { true }
                inUseHasIt = true
            }
        }
    }

    private companion object {
        const val PAGE = "https://example.com/story"
    }
}
