package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.InMemoryTranslationStore
import com.rembrowser.rembrowse.fakes.FakePageTranslator
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.TranslationSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On Robolectric for Android's language data (ULocale). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TranslationViewModelTest {
    private val translator = FakePageTranslator()
    private val store = InMemoryTranslationStore()
    private var network = NetworkKind.UNMETERED
    private val tab = BrowserTab(id = "a", url = "https://www.example.de/seite")
    private val german = PageLanguage(language = "de", isSupported = true, isForeign = true)
    private val deEn = LanguagePair("de", "en")
    private val size = 23L * 1024 * 1024

    private fun TestScope.model(deviceLanguages: List<String> = listOf("en-GB")) =
        TranslationViewModel(translator, store, deviceLanguages, { network }, this)

    private val TranslationViewModel.state get() = uiState.value
    private fun TranslationViewModel.button(tab: BrowserTab = this@TranslationViewModelTest.tab) = state.buttonFor(tab)

    /** The engine at work on [pair], before anything of it shows. */
    private fun working(pair: LanguagePair = deEn) = german.copy(requested = pair)
    private fun done(pair: LanguagePair = deEn) = german.copy(requested = pair, hasVisibleChange = true, isEngineReady = true)

    @Test
    fun aPageInAnotherLanguageIsOffered_andNothingOpensOrLoads() = runTest {
        val model = model()
        translator.say("a", PageLanguage())
        assertEquals(TranslateButton.HIDDEN, model.button())
        translator.say("a", german)
        assertEquals(TranslateButton.OFFER, model.button())
        assertNull(model.state.dialog)
        assertTrue(translator.translations.isEmpty())
    }

    @Test
    fun noOfferForALanguageTheUserReads_orTheEngineCant() = runTest {
        val model = model(listOf("en-GB", "de-AT"))
        translator.say("a", german)
        assertEquals("A second language of the device", TranslateButton.HIDDEN, model.button())
        translator.say("a", german.copy(language = "xx", isSupported = false))
        assertEquals(TranslateButton.HIDDEN, model.button())
        translator.say("a", german.copy(language = "fr"))
        assertEquals(TranslateButton.OFFER, model.button())
        assertEquals("RemBrowse's own pages", TranslateButton.HIDDEN, model.button(tab.copy(url = "rem://settings")))
    }

    @Test
    fun theLanguageLastTranslatedIntoIsNotOffered() = runTest {
        store.save(TranslationSettings(target = "de"))
        val model = model()
        translator.say("a", german)
        assertEquals(TranslateButton.HIDDEN, model.button())
    }

    @Test
    fun neverListsAndTheSwitchHideTheOffer_andAreKept() = runTest {
        val model = model()
        translator.say("a", german)
        model.setNeverSite("www.example.de", true)
        assertEquals(TranslateButton.HIDDEN, model.button())
        assertEquals("Another site", TranslateButton.OFFER, model.button(tab.copy(url = "https://andere.de/")))
        model.setNeverSite("www.example.de", false)
        model.setNeverLanguage("de", true)
        assertEquals(TranslateButton.HIDDEN, model.button())
        assertEquals(setOf("de"), store.load().neverLanguages)
        model.setNeverLanguage("de-DE", false)
        assertEquals(TranslateButton.OFFER, model.button())
        model.setOffer(false)
        assertEquals(TranslateButton.HIDDEN, model.button())
        assertFalse(store.load().offer)
        assertNull("Still there from the menu", model.state.unavailableReason(tab))
    }

    @Test
    fun theMenuSaysWhyNot() = runTest {
        translator.isSupported = false
        val unsupported = model()
        translator.say("a", german)
        assertEquals("This device can't translate pages", unsupported.state.unavailableReason(tab))
        assertEquals("Only for web pages", unsupported.state.unavailableReason(null))
        translator.isSupported = true
        val model = model()
        assertEquals("A PDF, say", "This page can't be translated", model.state.unavailableReason(tab))
        assertNull("Still arriving", model.state.unavailableReason(tab.copy(isLoading = true)))
        model.openDialog(tab)
        assertNull(model.state.dialog)
    }

    @Test
    fun theDialogStartsFromThePagesLanguageToTheDevices_andSaysTheSize() = runTest {
        translator.sizes[deEn] = size
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        assertEquals(deEn, model.state.dialog!!.pair)
        assertEquals(size, model.state.dialog!!.downloadBytes)
        assertEquals("www.example.de", model.state.dialog!!.site)
        assertEquals("about 23 MB", TranslationViewModel.sizeLabel(size))
    }

    @Test
    fun translating_closesTheDialogWhenItShows_andRemembersTheLanguage() = runTest {
        translator.sizes[LanguagePair("de", "fr")] = size
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.setTo("fr")
        model.translate()
        val pair = LanguagePair("de", "fr")
        assertEquals(listOf("a" to pair), translator.translations)
        assertEquals("fr", store.load().target)
        assertTrue(model.state.tabs["a"]!!.downloads)
        translator.say("a", working(pair))
        assertEquals(TranslateButton.TRANSLATING, model.button())
        assertNotNull(model.state.dialog)
        translator.say("a", done(pair))
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertNull(model.state.dialog)
        advanceTimeBy(TranslationViewModel.SILENCE_MILLIS + 1)
        assertNull(model.state.notice)
    }

    @Test
    fun choosingTheSameLanguageTwiceSwapsThem() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.setTo("de")
        assertEquals(LanguagePair("en", "de"), model.state.dialog!!.pair)
        model.setTo("en")
        assertEquals(deEn, model.state.dialog!!.pair)
    }

    @Test
    fun aMeteredConnectionIsAskedAbout_onlyForADownload() = runTest {
        network = NetworkKind.METERED
        translator.sizes[deEn] = size
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        assertTrue(model.state.dialog!!.asksAboutMetered)
        assertTrue(translator.translations.isEmpty())
        model.declineMetered()
        assertFalse(model.state.dialog!!.asksAboutMetered)
        model.translate()
        model.translate(meteredIsFine = true)
        assertEquals(1, translator.translations.size)

        translator.translations.clear()
        translator.sizes[deEn] = 0
        translator.say("b", german)
        model.openDialog(tab.copy(id = "b"))
        model.translate()
        assertEquals(1, translator.translations.size)
    }

    @Test
    fun offline_onlyWhatIsHereCanBeTranslated() = runTest {
        network = NetworkKind.OFFLINE
        translator.sizes[deEn] = size
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        assertTrue(model.state.dialog!!.error!!.startsWith("You're offline"))
        assertTrue(translator.translations.isEmpty())
        translator.sizes[deEn] = 0
        model.setTo("fr")
        model.setTo("en")
        model.translate()
        assertEquals(1, translator.translations.size)
    }

    @Test
    fun aDownloadLargerThanAnnouncedIsNotStarted() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        assertEquals(0L, model.state.dialog!!.downloadBytes)
        translator.sizes[deEn] = size
        model.translate()
        assertTrue(translator.translations.isEmpty())
        assertEquals(size, model.state.dialog!!.downloadBytes)
        model.translate()
        assertEquals(1, translator.translations.size)
    }

    @Test
    fun aLateSizeForOtherLanguagesIsIgnored() = runTest {
        translator.sizes[deEn] = 1
        translator.sizes[LanguagePair("de", "fr")] = 2
        val held = mutableListOf<() -> Unit>()
        translator.heldSizes = held
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.setTo("fr")
        held[1]()
        held[0]()
        assertEquals(2L, model.state.dialog!!.downloadBytes)
    }

    @Test
    fun noListOfLanguages_saysSo_andTriesAgain() = runTest {
        val languages = translator.languages
        translator.languages = null
        network = NetworkKind.OFFLINE
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        assertEquals("The list of languages couldn't be loaded. You're offline.", model.state.dialog!!.error)
        translator.languages = languages
        model.retry()
        assertNull(model.state.dialog!!.error)
        assertEquals(deEn, model.state.dialog!!.pair)
    }

    @Test
    fun noSize_keepsTranslateFromStarting() = runTest {
        translator.sizes[deEn] = null
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        assertNotNull(model.state.dialog!!.error)
        model.translate()
        assertTrue(translator.translations.isEmpty())
    }

    @Test
    fun aFailedDownloadIsSaid_inTheDialogOrAfterIt() = runTest {
        translator.sizes[deEn] = size
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", working())
        translator.say("a", german.copy(hasFailed = true))
        assertEquals("The languages couldn't be downloaded. Try again.", model.state.dialog!!.error)
        assertFalse(model.state.tabs["a"]!!.isTranslating)

        model.translate()
        model.closeDialog()
        translator.say("a", german.copy(hasFailed = true))
        assertEquals("The languages couldn't be downloaded. Try again.", model.state.notice)
        model.dismissNotice()
        assertNull(model.state.notice)
    }

    @Test
    fun anEngineThatRefusesOrStaysSilentIsNotWaitedForForever() = runTest {
        translator.accepts = false
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        assertEquals("This page couldn't be translated.", model.state.dialog!!.error)

        translator.accepts = true
        model.translate()
        assertNull(model.state.dialog!!.error)
        advanceTimeBy(TranslationViewModel.SILENCE_MILLIS + 1)
        assertEquals("This page couldn't be translated.", model.state.dialog!!.error)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
    }

    @Test
    fun anotherLanguageForATranslatedPage_survivesItsReload() = runTest {
        val model = model()
        translator.say("a", done())
        model.openDialog(tab)
        assertEquals(deEn, model.state.dialog!!.pair)
        model.setTo("fr")
        val pair = LanguagePair("de", "fr")
        model.translate()
        // The page as it comes back, before the engine takes the translation up
        repeat(2) { translator.say("a", PageLanguage()) }
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        assertNotNull(model.state.dialog)
        translator.say("a", working(pair))
        translator.say("a", done(pair))
        assertEquals(pair, model.state.tabs["a"]!!.page.shown)
        assertNull(model.state.dialog)
    }

    @Test
    fun aReloadThatLeadsNowhereIsGivenUp() = runTest {
        val model = model()
        translator.say("a", done())
        model.openDialog(tab)
        model.setTo("fr")
        model.translate()
        translator.say("a", PageLanguage())
        advanceTimeBy(TranslationViewModel.RELOAD_MILLIS + 1)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
        assertNotNull(model.state.dialog!!.error)

        translator.say("a", done())
        model.setTo("en")
        model.setTo("fr")
        model.translate()
        model.closeDialog()
        translator.say("a", PageLanguage())
        advanceTimeBy(TranslationViewModel.RELOAD_MILLIS + 1)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
        assertNull("It may be another page by now", model.state.notice)
    }

    @Test
    fun goingToAnotherPageResetsIt() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", working())
        translator.say("a", PageLanguage())
        assertEquals(TranslateButton.HIDDEN, model.button())
        assertNull(model.state.dialog)
        advanceTimeBy(TranslationViewModel.SILENCE_MILLIS + 1)
        assertNull("The page left is not reported on", model.state.notice)

        translator.say("a", done())
        translator.say("a", null)
        assertEquals("To a PDF, or the tab closed", TranslateButton.HIDDEN, model.button())
        assertTrue(model.state.tabs.isEmpty())
    }

    @Test
    fun showOriginal_andStop() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        model.showOriginal("a")
        assertNull(model.state.dialog)
        assertNull(model.state.tabs["a"]!!.pending)
        assertEquals(listOf("a"), translator.originals)
    }

    @Test
    fun tabsAreTranslatedOnTheirOwn() = runTest {
        val model = model()
        translator.say("a", done())
        translator.say("b", german)
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertEquals(TranslateButton.OFFER, model.button(tab.copy(id = "b")))
        translator.say("b", null)
        assertEquals(TranslateButton.TRANSLATED, model.button())
    }

    @Test
    fun aLanguageFoundOutLaterFillsTheDialog() = runTest {
        val model = model()
        translator.say("a", PageLanguage())
        model.openDialog(tab)
        assertNull(model.state.dialog!!.from)
        translator.say("a", german)
        assertEquals(deEn, model.state.dialog!!.pair)
    }

    @Test
    fun downloadedLanguagesAreListedAndRemoved() = runTest {
        translator.downloaded += mapOf("ja" to 5L, "fr" to 7L)
        val model = model()
        model.loadDownloaded()
        assertEquals(
            DownloadedLanguages.Ready(listOf(DownloadedLanguage("fr", 7), DownloadedLanguage("ja", 5))),
            model.state.downloaded
        )
        model.removeDownloaded("fr")
        assertEquals(DownloadedLanguages.Ready(listOf(DownloadedLanguage("ja", 5))), model.state.downloaded)
        translator.removes = false
        model.removeAllDownloaded()
        assertEquals("That couldn't be removed. Try again.", model.state.notice)
        assertFalse(model.state.isRemoving)
        translator.listsDownloaded = false
        model.loadDownloaded()
        assertTrue(model.state.downloaded is DownloadedLanguages.Failed)
    }
}
