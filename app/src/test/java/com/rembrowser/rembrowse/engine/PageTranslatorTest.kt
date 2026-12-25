package com.rembrowser.rembrowse.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.data.SharedPrefsTranslationStore
import com.rembrowser.rembrowse.engine.GeckoPageTranslator.Companion.appLanguageOf
import com.rembrowser.rembrowse.engine.GeckoPageTranslator.Companion.downloadedLanguages
import com.rembrowser.rembrowse.model.DownloadedLanguage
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
import org.mozilla.geckoview.GeckoSession
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageTranslatorTest {
    @Test
    fun whatIsKnownOfAPageGoesWithIt_unlessTheEngineSpeaksOfTheNext() {
        val translator = GeckoPageTranslator()
        val told = mutableListOf<PageLanguage?>()
        translator.onPageChanged = { _, page -> told += page }
        val session = GeckoSession()
        translator.watch("a", session)
        val engine = session.translationsSessionDelegate!!

        // A page it can translate: it speaks just before the address changes
        translator.onPageStart("a")
        engine.onTranslationStateChange(session, null)
        translator.onLocationChange("a")
        assertEquals(1, told.size)

        // An address changed without a new page (a hash)
        translator.onLocationChange("a")
        assertEquals(1, told.size)

        // A page it says nothing of
        translator.onPageStart("a")
        assertEquals("The old page is still there", 1, told.size)
        translator.onLocationChange("a")
        assertEquals(listOf(null, null), told)

        translator.forget("a")
        assertNull(session.translationsSessionDelegate)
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
}
