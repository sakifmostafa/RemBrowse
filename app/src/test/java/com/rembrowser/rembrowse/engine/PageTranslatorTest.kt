package com.rembrowser.rembrowse.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.data.SharedPrefsTranslationStore
import com.rembrowser.rembrowse.engine.GeckoPageTranslator.Companion.appLanguageOf
import com.rembrowser.rembrowse.engine.GeckoPageTranslator.Companion.downloadedLanguages
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.Languages
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.TranslationSettings
import com.rembrowser.rembrowse.model.translationSiteOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageTranslatorTest {
    private class Commands : TranslationCommands {
        val calls = mutableListOf<String>()
        override fun translate(session: GeckoSession, pair: LanguagePair): GeckoResult<Void> {
            calls += "${pair.from}-${pair.to}"
            return GeckoResult.fromValue(null)
        }
        override fun restore(session: GeckoSession): GeckoResult<Void>? {
            calls += "restore"
            return GeckoResult.fromValue(null)
        }
        override fun forgetLanguages() {
            calls += "forget"
        }
    }

    private val commands = Commands()
    private val told = mutableListOf<PageLanguage?>()
    private var off = 0
    private var moved = 0
    private val renamed = mutableListOf<String>()
    private val ended = mutableListOf<String>()
    private val session = GeckoSession()
    private val translator = GeckoPageTranslator(commands).apply {
        onPageChanged = { _, page -> told += page }
        onTranslationOff = { _, hasMoved ->
            off++
            if (hasMoved) moved++
        }
        onAddressChanged = { renamed += it }
        onSessionEnded = { ended += it }
        watch("a", session)
    }
    private val deEn = LanguagePair("de", "en")
    private val deFr = LanguagePair("de", "fr")
    private val german = PageLanguage(language = "de", isSupported = true, isForeign = true)
    private fun done(pair: LanguagePair = deEn) = german.copy(requested = pair, hasVisibleChange = true, isEngineReady = true)

    private fun arrive(url: String, state: PageLanguage? = PageLanguage(), from: String = url) {
        translator.onPageStart("a", from)
        state?.let { translator.onState("a", it) }
        translator.onLocationChange("a", url)
    }

    private fun translate(pair: LanguagePair, keepsLanguage: Boolean = true) {
        translator.translate("a", pair, keepsLanguage) { }
        ShadowLooper.idleMainLooper()
    }

    /** The page at [ONE] translated, and the engine told to load it again, which it calls untouched at once. */
    private fun translated() {
        arrive(ONE)
        translator.onState("a", german)
        translate(deEn)
        translator.onState("a", done())
    }

    private fun restored() {
        translator.onState("a", done().copy(hasVisibleChange = false))
        translator.onState("a", german.copy(isEngineReady = true))
    }

    @Test
    fun whatIsKnownOfAPageGoesWithIt_unlessTheEngineSpeaksOfTheNext() {
        arrive(ONE)
        assertEquals(listOf<PageLanguage?>(PageLanguage()), told)

        // An address changed without a new page (a hash)
        translator.onLocationChange("a", "$ONE#x")
        assertEquals(1, told.size)

        // A page it says nothing of
        translator.onPageStart("a", TWO)
        assertEquals("The old page is still there", 1, told.size)
        translator.onLocationChange("a", TWO)
        assertEquals(listOf(PageLanguage(), null), told)

        assertTrue("Only the session's end is one", ended.isEmpty())
        translator.forget("a")
        assertNull(session.translationsSessionDelegate)
        assertEquals(listOf("a"), ended)
    }

    @Test
    fun aTranslatedPageThatGivesItselfAnotherAddress_isReported() {
        arrive(ONE)
        translator.onState("a", german)
        translator.onLocationChange("a", "$ONE/2")
        assertTrue("Not translated yet", renamed.isEmpty())

        translate(deEn)
        translator.onState("a", done())
        translator.onLocationChange("a", "$ONE/2#part")
        assertTrue("The same but for the hash", renamed.isEmpty())
        // The engine says the same again just before it
        translator.onState("a", done())
        translator.onLocationChange("a", "$ONE/3")
        assertEquals(listOf("a"), renamed)

        arrive(TWO, german)
        assertEquals("A page that has loaded is another one", listOf("a"), renamed)
        // All of it from the engine's cache: it never says that anything has changed
        translate(deEn)
        translator.onState("a", done().copy(hasVisibleChange = false))
        translator.onLocationChange("a", "$TWO/2")
        assertEquals(listOf("a", "a"), renamed)
    }

    @Test
    fun aPageLeftDoesntSpeakForTheNext_untilItIsBack() {
        arrive(ONE)
        translate(deEn)
        translator.onState("a", german.copy(requested = deEn))
        arrive(TWO)
        assertEquals(PageLanguage(), told.last())
        val count = told.size
        translator.onState("a", german.copy(requested = deEn, isEngineReady = true))
        translator.onState("a", german.copy(hasFailed = true))
        assertEquals(count, told.size)

        arrive(ONE, done())
        assertEquals(done(), told.last())
        translator.onState("a", done().copy(language = "nl"))
        assertEquals("It is that page's own again", "nl", told.last()!!.language)
    }

    @Test
    fun showOriginalThenStay_isStillTranslated_andBothWaysOutLoadItAgain() {
        translated()
        translator.showOriginal("a")
        restored()
        translator.onStayed("a")
        assertEquals(done(), told.last())

        commands.calls.clear()
        translator.showOriginal("a")
        translate(deFr)
        assertEquals("Not asked for before the page has loaded", listOf("restore", "restore"), commands.calls)
        arrive(ONE)
        ShadowLooper.idleMainLooper()
        assertEquals("de-fr", commands.calls.last())
        assertEquals(PageLanguage(), told.last())
        translator.onState("a", done(deFr))
        assertEquals(deFr, told.last()!!.shown)
    }

    @Test
    fun anotherLanguageThenStay_translatesNoLaterPage() {
        translated()
        translate(deFr)
        restored()
        val before = off
        translator.onStayed("a")
        assertEquals(before + 1, off)
        assertEquals(done(), told.last())
        arrive(TWO)
        arrive(ONE)
        assertEquals(listOf("de-en", "restore"), commands.calls)
    }

    @Test
    fun anotherLanguage_isDroppedWhenAnotherPageComes_orWhenGivenUp() {
        translated()
        translate(deFr)
        restored()
        val before = off
        arrive(TWO)
        assertEquals(before + 1, off)

        translate(deEn)
        translator.onState("a", done())
        translate(deFr)
        restored()
        translator.cancel("a")
        assertEquals(done(), told.last())
        arrive(TWO)
        assertFalse("de-fr" in commands.calls)
        assertEquals(PageLanguage(), told.last())
    }

    @Test
    fun aReloadThatLeadsElsewhereSaysSo_unlikeALinkFollowedMeanwhile() {
        translated()
        translate(deFr)
        restored()
        arrive(TWO)
        assertEquals("The user went there", 0, moved)

        translate(deEn)
        translator.onState("a", done())
        translate(deFr)
        arrive(ONE, from = TWO)
        assertEquals(1, moved)
        assertFalse("de-fr" in commands.calls)
        assertEquals(PageLanguage(), told.last())
        arrive(TWO, from = ONE)
        assertEquals("Nothing was asked for", 1, moved)
    }

    @Test
    fun theEngineForgetsTheLanguageOfAPrivatePage_alsoAfterAReload() {
        arrive(ONE)
        translate(deEn, keepsLanguage = false)
        assertEquals(listOf("de-en", "forget"), commands.calls)
        translator.onState("a", done())
        translate(deFr, keepsLanguage = false)
        arrive(ONE)
        ShadowLooper.idleMainLooper()
        assertEquals(listOf("restore", "de-fr", "forget"), commands.calls.drop(2))
    }

    @Test
    fun downloadedSizes_countOneDirectionAndNoneTwice() {
        // English is the engine's language: German both ways, French one way, Japanese not at all
        assertEquals(
            listOf(DownloadedLanguage("de", 40), DownloadedLanguage("fr", 21)),
            downloadedLanguages(mapOf("de" to 40L, "fr" to 41L, "ja" to 60L), mapOf("de" to 0L, "fr" to 20L, "ja" to 60L))
        )
    }

    @Test
    fun downloadedSizes_whereTheEngineSpeaksAnotherLanguage() {
        val listed = setOf("en", "fr", "ja")
        assertEquals("de", appLanguageOf(listed, listOf("de", "en", "fr", "ja")))
        assertEquals("en", appLanguageOf(setOf("de", "fr"), listOf("de", "en", "fr")))
        // The files between English and German (40, one way of them here) are counted in each language's size
        assertEquals(
            listOf(DownloadedLanguage("en", 20), DownloadedLanguage("fr", 21)),
            downloadedLanguages(mapOf("en" to 40L, "fr" to 81L, "ja" to 100L), mapOf("en" to 20L, "fr" to 20L, "ja" to 60L))
        )
    }

    @Test
    fun languagesAreComparedByWhatTheyMean() {
        assertTrue(Languages.same("en", "en-GB"))
        assertTrue(Languages.same("nb", "no"))
        assertTrue(Languages.same("zh-Hans", "zh-CN"))
        assertTrue(Languages.same("zh-Hant", "zh-TW"))
        assertFalse(Languages.same("zh-Hans", "zh-TW"))
        assertFalse(Languages.same("pt", "es"))
        assertFalse(Languages.same(null, "de"))
        assertEquals("German", Languages.name("de"))
        assertEquals("Simplified Chinese", Languages.name("zh-Hans"))
    }

    @Test
    fun aSiteIsItsHost() {
        assertEquals("www.example.de", translationSiteOf("https://www.example.de/a?b"))
        assertEquals("example.de:8080", translationSiteOf("http://example.de:8080/"))
        assertNull(translationSiteOf("file:///sdcard/a.html"))
    }

    @Test
    fun settingsAreKept() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(TranslationSettings(), SharedPrefsTranslationStore(context).load())
        val settings = TranslationSettings(offer = false, target = "fr", neverLanguages = setOf("de"), neverSites = setOf("example.de"))
        SharedPrefsTranslationStore(context).save(settings)
        assertEquals(settings, SharedPrefsTranslationStore(context).load())
    }

    private companion object {
        const val ONE = "https://www.example.de/"
        const val TWO = "https://www.example.de/zwei"
    }
}
