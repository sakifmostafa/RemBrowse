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
        // Not even an answer
        translator.answersTranslate = false
        model.showOriginal("a")
        model.openDialog(tab)
        model.setTo("fr")
        model.translate()
        advanceTimeBy(TranslationViewModel.START_MILLIS - 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(2)
        assertEquals(listOf("a"), translator.cancelled)
        assertNotNull(model.state.dialog!!.error)
        assertEquals("Still in the other language", TranslateButton.TRANSLATED, model.button())
    }

    @Test
    fun aTranslationThatIsOffIsNotWaitedFor() = runTest {
        val model = model()
        translator.say("a", done())
        model.openDialog(tab)
        model.setTo("fr")
        model.translate()
        // The user stays on the page
        translator.onTranslationOff("a", false)
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertNull(model.state.dialog)
        advanceTimeBy(TranslationViewModel.START_MILLIS + 1)
        assertNull(model.state.notice)
        model.openDialog(tab)
        translator.onTranslationOff("a", false)
        assertNotNull("Nothing was waited for", model.state.dialog)
    }

    @Test
    fun goingToAnotherPageResetsIt() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", working())
        translator.say("a", PageLanguage())
        translator.onTranslationOff("a", false)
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

    // Offering turned off: nothing is fetched before Translate page is opened

    @Test
    fun turnedOff_theEngineStaysOffUntilTranslatePageIsOpened() = runTest {
        store.save(TranslationSettings(offer = false))
        val model = model()
        model.loadDownloaded()
        assertEquals(DownloadedLanguages.NotAsked, model.state.downloaded)
        assertNull("The engine says nothing of pages, so the row isn't grey", model.state.unavailableReason(tab))
        assertEquals(listOf(false), translator.switches)
        assertEquals(0, translator.listCalls)

        translator.wakesTo = german
        model.openDialog(tab)
        assertEquals(listOf("a"), translator.woken)
        assertEquals(deEn, model.state.dialog!!.pair)
        model.translate()
        assertEquals(1, translator.translations.size)
        model.loadDownloaded()
        assertTrue(model.state.downloaded is DownloadedLanguages.Ready)
    }

    @Test
    fun turnedOff_aPageThatCantBeTranslatedSaysSoWhenAsked() = runTest {
        store.save(TranslationSettings(offer = false))
        translator.wakesTo = null
        val model = model()
        model.openDialog(tab)
        assertNull(model.state.dialog)
        assertEquals("This page can't be translated.", model.state.notice)
        assertEquals(0, translator.listCalls)
        // The engine is on now, but another tab's page came before that
        model.openDialog(tab.copy(id = "b"))
        assertEquals(listOf("a", "b"), translator.woken)
    }

    @Test
    fun turningItOffAndOnSwitchesTheEngine_exceptUnderATranslatedPage() = runTest {
        val model = model()
        assertTrue(translator.switches.isEmpty())
        model.setOffer(false)
        model.setOffer(true)
        assertEquals(listOf(false, true), translator.switches)
        translator.say("a", done())
        model.setOffer(false)
        assertEquals(listOf(false, true), translator.switches)
        assertFalse("Off from the next start", store.load().offer)
        model.showOriginal("a")
        assertEquals(listOf("a"), translator.originals)
    }

    @Test
    fun turnedOff_settingsListTheLanguagesWhenAskedTo_orOnceAPageWasTranslated() = runTest {
        store.save(TranslationSettings(offer = false))
        val model = model()
        model.loadDownloaded(evenIfFetched = true)
        assertEquals(DownloadedLanguages.Ready(emptyList()), model.state.downloaded)
        store.save(TranslationSettings(offer = false, target = "en"))
        val later = model()
        later.loadDownloaded()
        assertTrue(later.state.downloaded is DownloadedLanguages.Ready)
    }

    // Nothing to translate

    private fun ready(pair: LanguagePair = deEn) = working(pair).copy(isEngineReady = true)

    @Test
    fun aPageWithNothingToTranslateEndsWithAMessage() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS - 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(2)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
        assertTrue(model.state.tabs["a"]!!.foundNothing)
        assertNotNull("The open dialog says it", model.state.dialog)
        assertNull(model.state.notice)
        assertEquals(TranslateButton.OFFER, model.button())
    }

    /** The engine puts what it has in its cache on the page without a word. */
    @Test
    fun aPageTranslatedAgainCountsAsTranslated_thoughTheEngineDoesntSaySo() = runTest {
        val model = model()
        translator.say("a", done())
        model.showOriginal("a")
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", ready())
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(TranslationViewModel.CACHED_MILLIS + 1)
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertNull(model.state.dialog)
        translator.say("a", ready().copy(isForeign = false))
        assertEquals("What it says later changes nothing", TranslateButton.TRANSLATED, model.button())

        advanceTimeBy(TranslationViewModel.QUIET_MILLIS + 1)
        assertNull(model.state.notice)
        translator.say("a", german)
        assertEquals("Shown as it was", TranslateButton.OFFER, model.button())
        translator.say("a", ready(LanguagePair("de", "fr")))
        advanceTimeBy(TranslationViewModel.CACHED_MILLIS + 1)
        assertTrue("Never seen to work", model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS)
        assertEquals(TranslationViewModel.NOTHING_TO_TRANSLATE, model.state.notice)
    }

    /** Its text can't come from the cache, so it isn't called translated before anything shows. */
    @Test
    fun anotherPageInTheSameLanguages_isWaitedForLikeTheFirst() = runTest {
        var page = "https://www.example.de/seite"
        val model = TranslationViewModel(
            translator, store, listOf("en-GB"), { network }, this, pageIn = { _, pair -> TranslatedPage(page, pair) }
        )
        translator.say("a", done())

        page = "https://www.example.de/andere"
        translator.say("a", PageLanguage())
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS - 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(2)
        assertEquals(TranslationViewModel.NOTHING_TO_TRANSLATE, model.state.notice)

        // The first one again, in another tab
        page = "https://www.example.de/seite"
        translator.say("b", ready())
        advanceTimeBy(TranslationViewModel.CACHED_MILLIS + 1)
        assertFalse(model.state.tabs["b"]!!.isTranslating)
        assertTrue(model.state.tabs["b"]!!.isFromCache)
    }

    /** A page can give itself another address without the engine saying anything new of it. */
    @Test
    fun aPageWhoseAddressChangedWhileTranslated_isKnownWhenTranslatedAgain() = runTest {
        var page = "https://www.example.de/seite"
        val model = TranslationViewModel(
            translator, store, listOf("en-GB"), { network }, this, pageIn = { _, pair -> TranslatedPage(page, pair) }
        )
        translator.say("a", done())
        page = "https://www.example.de/seite/2"
        translator.onAddressChanged("a")
        // Loaded again, by the user or for the original
        translator.say("a", german)
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.CACHED_MILLIS + 1)
        assertEquals(TranslateButton.TRANSLATED, model.button())

        // The same once more, now that the engine has all of it in its cache and reports no change
        page = "https://www.example.de/seite/3"
        translator.onAddressChanged("a")
        translator.say("a", german)
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.CACHED_MILLIS + 1)
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertNull(model.state.notice)
    }

    @Test
    fun aPrivatePageIsForgottenWithItsTab() = runTest {
        val pages = mutableSetOf<TranslatedPage>()
        val model = TranslationViewModel(
            translator, store, listOf("en-GB"), { network }, this, translatedPages = pages,
            pageIn = { tabId, pair -> TranslatedPage("https://www.example.de/$tabId", pair, tabId.takeIf { it == "private" }) }
        )
        translator.say("a", done())
        translator.say("private", done())
        assertEquals(2, pages.size)
        translator.onPageChanged("private", null)
        assertEquals("Another page is in the tab, a PDF for one: Back may lead to this one", 2, pages.size)
        translator.onSessionEnded("private")
        assertEquals(listOf("https://www.example.de/a"), pages.map { it.address })
        translator.onSessionEnded("a")
        assertEquals("Its text can still be in the engine's cache", 1, pages.size)
        assertNull(model.state.notice)
    }

    @Test
    fun aPageTranslatedAgainOffScreen_isWaitedForUntilItIsSeen() = runTest {
        var shown = true
        val model = TranslationViewModel(translator, store, listOf("en-GB"), { network }, this) { shown }
        translator.say("a", done())
        translator.say("a", PageLanguage())
        shown = false
        translator.say("a", ready())
        advanceTimeBy(5 * TranslationViewModel.CACHED_MILLIS + 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        shown = true
        advanceTimeBy(2 * TranslationViewModel.CACHED_MILLIS)
        assertEquals(TranslateButton.TRANSLATED, model.button())
    }

    @Test
    fun aSlowTranslationStillShows() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", working())
        // A download that moves takes as long as it takes
        repeat(5) {
            translator.sizes[deEn] = size - it
            advanceTimeBy(TranslationViewModel.DOWNLOAD_MILLIS - 2 * TranslationViewModel.STEP_MILLIS)
        }
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        model.closeDialog()
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS + 1)
        assertEquals(TranslationViewModel.NOTHING_TO_TRANSLATE, model.state.notice)
        translator.say("a", done())
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertNull(model.state.notice)
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS + 1)
        assertNull(model.state.notice)
    }

    @Test
    fun aPageOffScreenIsNotJudged_norTheNextOneByTheTimeOfTheLast() = runTest {
        var shown = false
        val model = TranslationViewModel(translator, store, listOf("en-GB"), { network }, this) { shown }
        translator.say("a", ready())
        advanceTimeBy(3 * TranslationViewModel.QUIET_MILLIS + 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        shown = true
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS - 2)
        assertTrue("Only just on screen", model.state.tabs["a"]!!.isTranslating)

        translator.say("a", PageLanguage())
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS - 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(2)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
    }

    @Test
    fun anEngineThatNeverGetsReadyIsGivenUp_butMayStillCome() = runTest {
        translator.sizes[deEn] = size
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.translate()
        translator.say("a", working())
        advanceTimeBy(TranslationViewModel.READY_MILLIS * 2)
        assertTrue("Still downloading", model.state.tabs["a"]!!.isTranslating)
        translator.sizes[deEn] = 0
        advanceTimeBy(TranslationViewModel.READY_MILLIS + 2 * TranslationViewModel.STEP_MILLIS)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
        assertTrue(model.state.tabs["a"]!!.neverReady)

        model.translate()
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        model.closeDialog()
        translator.say("a", PageLanguage())
        translator.say("a", working())
        advanceTimeBy(TranslationViewModel.READY_MILLIS + 2 * TranslationViewModel.STEP_MILLIS)
        assertEquals(TranslationViewModel.NEVER_READY, model.state.notice)
        translator.say("a", ready())
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        translator.say("a", done())
        assertEquals(TranslateButton.TRANSLATED, model.button())
        assertNull(model.state.notice)
    }

    @Test
    fun aSlowDownloadIsMentionedOnce_andWaitedFor() = runTest {
        translator.sizes[deEn] = size
        val model = model()
        translator.say("a", working())
        advanceTimeBy(TranslationViewModel.DOWNLOAD_MILLIS)
        assertNull(model.state.notice)
        advanceTimeBy(2 * TranslationViewModel.STEP_MILLIS)
        assertEquals(TranslationViewModel.SLOW_DOWNLOAD, model.state.notice)
        assertTrue(model.state.tabs["a"]!!.isSlow)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        model.dismissNotice()
        advanceTimeBy(5 * TranslationViewModel.DOWNLOAD_MILLIS)
        assertNull(model.state.notice)
        assertTrue(model.state.tabs["a"]!!.isTranslating)

        translator.sizes[deEn] = 0
        translator.say("a", ready())
        assertFalse(model.state.tabs["a"]!!.isSlow)
        translator.say("a", done())
        assertEquals(TranslateButton.TRANSLATED, model.button())
    }

    @Test
    fun aSizeThatCantBeFoundOutIsNotWaitedForForever() = runTest {
        translator.sizes[deEn] = null
        val model = model()
        translator.say("a", working())
        advanceTimeBy(TranslationViewModel.DOWNLOAD_MILLIS + TranslationViewModel.STEP_MILLIS)
        assertFalse(model.state.tabs["a"]!!.isTranslating)
        assertEquals(TranslationViewModel.NEVER_READY, model.state.notice)
    }

    @Test
    fun theSizeIsNotAskedForWhileHidden_andIsAgainAfterwards() = runTest {
        translator.sizes[deEn] = size
        var shown = true
        val model = TranslationViewModel(translator, store, listOf("en-GB"), { network }, this) { shown }
        translator.say("a", working())
        advanceTimeBy(3 * TranslationViewModel.STEP_MILLIS + 1)
        assertEquals(3, translator.sizeCalls)
        model.setWindowShown(false)
        advanceTimeBy(2 * TranslationViewModel.DOWNLOAD_MILLIS)
        model.setWindowShown(true)
        shown = false
        advanceTimeBy(2 * TranslationViewModel.DOWNLOAD_MILLIS)
        assertEquals(3, translator.sizeCalls)
        assertNull(model.state.notice)

        shown = true
        translator.sizes[deEn] = 0
        advanceTimeBy(2 * TranslationViewModel.STEP_MILLIS)
        assertTrue(translator.sizeCalls > 3)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(TranslationViewModel.READY_MILLIS + TranslationViewModel.STEP_MILLIS)
        assertTrue(model.state.tabs["a"]!!.neverReady)
    }

    @Test
    fun aPageThatMovedWhenLoadedAgainSaysSo_andIsOffered() = runTest {
        val model = model()
        translator.say("a", done())
        model.openDialog(tab)
        model.setTo("fr")
        model.translate()
        translator.say("a", PageLanguage())
        translator.onTranslationOff("a", true)
        assertEquals(TranslationViewModel.PAGE_MOVED, model.state.notice)
        assertNull(model.state.dialog)
        translator.say("a", german)
        assertEquals(TranslateButton.OFFER, model.button())
    }

    @Test
    fun aPageIsNotJudgedWhileTheWindowIsAway() = runTest {
        val model = model()
        translator.say("a", ready())
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS / 2)
        model.setWindowShown(false)
        advanceTimeBy(5 * TranslationViewModel.QUIET_MILLIS)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        assertNull(model.state.notice)
        model.setWindowShown(true)
        advanceTimeBy(TranslationViewModel.QUIET_MILLIS - 1)
        assertTrue(model.state.tabs["a"]!!.isTranslating)
        advanceTimeBy(TranslationViewModel.STEP_MILLIS + 1)
        assertEquals(TranslationViewModel.NOTHING_TO_TRANSLATE, model.state.notice)
    }

    @Test
    fun tryingAgainKeepsTheLanguagesChosen() = runTest {
        val frEn = LanguagePair("fr", "en")
        translator.sizes[frEn] = null
        val model = model()
        translator.say("a", german)
        model.openDialog(tab)
        model.setFrom("fr")
        assertNotNull(model.state.dialog!!.error)
        translator.sizes[frEn] = size
        model.retry()
        assertEquals(frEn, model.state.dialog!!.pair)
        assertEquals(size, model.state.dialog!!.downloadBytes)
        assertNull(model.state.dialog!!.error)
    }

    @Test
    fun noAnswerAboutTheLanguagesOnTheDevice_endsWithAWayToTryAgain() = runTest {
        translator.downloaded += "fr" to 7L
        translator.answers = false
        val model = model()
        model.loadDownloaded()
        assertEquals(DownloadedLanguages.Loading, model.state.downloaded)
        advanceTimeBy(TranslationViewModel.LIST_MILLIS + 1)
        assertTrue(model.state.downloaded is DownloadedLanguages.Failed)
        translator.answers = true
        model.loadDownloaded(evenIfFetched = true)
        assertTrue(model.state.downloaded is DownloadedLanguages.Ready)

        translator.answers = false
        model.removeDownloaded("fr")
        assertTrue(model.state.isRemoving)
        advanceTimeBy(TranslationViewModel.LIST_MILLIS + 1)
        assertEquals("That couldn't be removed. Try again.", model.state.notice)
        advanceTimeBy(TranslationViewModel.LIST_MILLIS + 1)
        assertFalse(model.state.isRemoving)
        assertTrue(model.state.downloaded is DownloadedLanguages.Failed)
    }

    // Private tabs

    @Test
    fun nothingAboutAPrivatePageIsKept() = runTest {
        val model = model()
        translator.say("a", german)
        model.openDialog(tab, isPrivate = true)
        assertNull("No Never translate this site", model.state.dialog!!.site)
        model.setNeverSite("www.example.de", true)
        model.setNeverLanguage("de", true)
        model.setTo("fr")
        model.translate()
        assertEquals("It is translated all the same", 1, translator.translations.size)
        assertEquals("Nor kept by the engine", listOf("a"), translator.unremembered)
        assertEquals(TranslationSettings(), store.load())
        assertEquals(TranslationSettings(), model.state.settings)

        model.closeDialog()
        model.setNeverLanguage("de", true)
        assertEquals("From Settings, or another page", setOf("de"), store.load().neverLanguages)
    }
}
