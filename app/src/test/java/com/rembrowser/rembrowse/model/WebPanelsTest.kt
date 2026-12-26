package com.rembrowser.rembrowse.model

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.OkHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WebPanelsTest {

    private val chat = WebPanel("a", "https://chat.example/", "Chat", width = 400)
    private val music = WebPanel("b", "https://music.example/", "Music", desktopMode = true)
    private val both = WebPanels(all = listOf(chat, music))

    @Before
    fun giveOkHttpTheContext() {
        OkHttp.initialize(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun oneIsShownAtATime_andItsPageStaysAsItWasLeft() {
        val first = both.showing("a")
        assertEquals(chat, first.shown)
        assertEquals(BrowserTab(id = "a", url = "https://chat.example/", title = "Chat", desktopMode = false), first.shownPage)

        val movedOn = first.copy(pages = mapOf("a" to first.shownPage!!.copy(url = "https://chat.example/friends", title = "(2) Chat")))
        val second = movedOn.showing("b")
        assertEquals(music, second.shown)
        assertTrue("Asks for the desktop version", second.shownPage!!.desktopMode)
        assertEquals("https://chat.example/friends", second.showing("a").shownPage?.url)
        assertSame("There is no such panel", second, second.showing("c"))
    }

    @Test
    fun theCommandShowsTheLastOneShown_orTheFirst() {
        assertNull(WebPanels().next)
        assertEquals(chat, both.next)
        val hidden = both.showing("b").hiding()
        assertNull(hidden.shown)
        assertEquals(music, hidden.next)
        assertEquals("The last one is gone", chat, hidden.removing("b").next)
    }

    @Test
    fun removingTheOneShown_leavesNoneOnShow_andNothingOfItsPage() {
        val removed = both.showing("a").removing("a")
        assertEquals(WebPanels(all = listOf(music)), removed)
        assertEquals("Its neighbour stays", music, both.showing("b").removing("a").shown)
    }

    @Test
    fun thereIsRoomForEight_andAPanelComesBackToItsPlace() {
        val full = (1..WebPanels.MAX_PANELS + 2).fold(WebPanels()) { panels, i -> panels.adding(chat.copy(id = "$i")) }
        assertEquals((1..8).map { "$it" }, full.all.map { it.id })
        assertFalse(full.hasRoom)
        assertEquals(both, both.removing("a").adding(chat, index = 0))
        assertEquals("Only once", both, both.adding(chat))
        assertEquals("Fewer than there were", listOf("b", "a"), WebPanels(all = listOf(music)).adding(chat, index = 5).all.map { it.id })
    }

    @Test
    fun aPageIsFoundByItsId_inATabOrAPanel_butNeverAmongTheTabs() {
        val tab = BrowserTab("t", "https://one.example/")
        val state = BrowserUiState(layout = PaneNode.Leaf("t"), tabs = listOf(tab), panels = both.showing("a"))
        assertEquals(tab, state.page("t"))
        assertEquals("https://chat.example/", state.page("a")?.url)
        assertNull("Not opened yet", state.page("b"))
        assertNull(state.page(null))
        assertEquals(listOf("t", "a"), state.visiblePageIds)
        assertEquals(listOf("t"), state.copy(panels = state.panels.hiding()).visiblePageIds)

        val changed = state.withPage("a") { it.copy(title = "Hello") }.withPage("t") { it.copy(title = "One") }
        assertEquals("Hello", changed.panels.shownPage?.title)
        assertEquals(listOf(tab.copy(title = "One")), changed.tabs)
        assertEquals(state, state.withPage("gone") { it.copy(title = "?") })
    }

    @Test
    fun aQuestionOfAPanelsPage_waitsWhileItIsHidden() {
        val asked = PagePrompt.Alert(id = "q", tabId = "a", title = null, message = "Hello", onDismiss = {})
        val state = BrowserUiState(layout = PaneNode.Leaf("t"), tabs = listOf(BrowserTab("t")), pendingPrompts = listOf(asked), panels = both.showing("a"))
        assertEquals(asked, state.visiblePrompt)
        assertNull(state.copy(panels = state.panels.showing("b")).visiblePrompt)
    }

    @Test
    fun aPageOnTheWebCanBecomeAPanel_aPrivateOneNever() {
        assertTrue(WebPanels.canHold(BrowserTab("t", "https://one.example/")))
        assertFalse(WebPanels.canHold(BrowserTab("t", "https://one.example/", isPrivate = true)))
        for (url in listOf("", "about:blank", "rem://settings", "rem://terminal", "file:///sdcard/a.html", "data:text/html,hi")) {
            assertFalse(url, WebPanels.canHold(BrowserTab("t", url)))
        }
        assertFalse(WebPanels.canHold(null))
    }

    @Test
    fun aPanelIsNamedAfterItsSite_notAfterTheConversationInItsTitle() {
        fun name(title: String, url: String) = WebPanels.nameFor(title, url)
        assertEquals("WhatsApp", name("(2) WhatsApp", "https://web.whatsapp.com/"))
        assertEquals("Telegram Web", name("Telegram Web", "https://web.telegram.org/k/#@someone"))
        assertEquals("YouTube Music", name("Some Song - YouTube Music", "https://music.youtube.com/watch?v=1"))
        assertEquals("Discord", name("Discord | #general | Friends", "https://discord.com/channels/1/2"))
        assertEquals("DeepL Translate", name("DeepL Translate: The world's most accurate translator", "https://www.deepl.com/translator"))
        assertEquals("Nobody's name or address", "mail.google.com", name("Inbox (3) - someone@example.com - Mail", "https://mail.google.com/mail/u/0/"))
        assertEquals("notes.example", name("", "https://www.notes.example/"))
        assertEquals("192.168.1.5:8123", name("Overview 192", "http://192.168.1.5:8123/"))
    }

    @Test
    fun theNumberATitleStartsWith_isWhatIsNew() {
        assertEquals(3, WebPanels.newIn("(3) Chat"))
        assertEquals(12, WebPanels.newIn("[12] Mail"))
        assertEquals(99, WebPanels.newIn("(99+) Chat"))
        for (title in listOf("Chat", "Chat (3)", "(0) Chat", "(new) Chat", "3 Chat", "")) assertNull(title, WebPanels.newIn(title))
    }

    @Test
    fun theIcons_areOnlyToldOfTheNumber() {
        val playing = both.showing("b").let { it.copy(pages = mapOf("b" to it.shownPage!!.copy(title = "Song one", progress = 30, isLoading = true))) }
        val next = playing.copy(pages = mapOf("b" to playing.shownPage!!.copy(title = "Song two", progress = 60)))
        assertEquals(playing.forIcons(), next.forIcons())
        assertNotNull(playing.forIcons().shownPage)
        val asked = playing.copy(pages = mapOf("b" to playing.shownPage!!.copy(title = "(1) Song")))
        assertEquals(1, WebPanels.newIn(asked.forIcons().shownPage!!.title))
    }

    @Test
    fun aPanelStandsBesideThePages_whileTheyKeepEnoughRoom() {
        fun place(width: Int, room: Int, phone: Boolean = false) = PanelPlace.of(width.toFloat(), room.toFloat(), phone)
        assertEquals(PanelPlace.BESIDE, place(400, 880))
        assertEquals(PanelPlace.OVER, place(400, 879))
        assertEquals(PanelPlace.COVER, place(400, 360, phone = true))
        assertFalse(PanelPlace.BESIDE.isOverPages)
        assertTrue(PanelPlace.OVER.isOverPages && PanelPlace.COVER.isOverPages)

        assertEquals(400f, PanelPlace.widthIn(400, 1200f))
        assertEquals(320f, PanelPlace.widthIn(100, 1200f))
        assertEquals(600f, PanelPlace.widthIn(900, 1200f))
        assertEquals("Something of the page is always in sight", 552f, PanelPlace.widthIn(600, 600f))
    }
}
