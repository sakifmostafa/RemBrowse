package com.rembrowser.rembrowse.model

import android.icu.util.ULocale

/** A translation's languages, as the engine's language codes ("de", "zh-Hans"). */
data class LanguagePair(val from: String, val to: String)

/** The languages the engine can translate, by code. */
data class TranslationLanguages(val from: List<String>, val to: List<String>)

/** A language whose files are on the device, and the room they take. */
data class DownloadedLanguage(val code: String, val bytes: Long)

/** What the engine says of the page in a tab: its language, and how far its translation is. */
data class PageLanguage(
    /** The page's language, or null while (or because) the engine doesn't know it. */
    val language: String? = null,
    /** Whether the engine can translate from [language]. */
    val isSupported: Boolean = false,
    /** Whether the engine finds the page worth offering: it holds [language] against the device's own. */
    val isForeign: Boolean = false,
    /** The translation asked for, from when the engine starts on it until the page is left or shown as it was. */
    val requested: LanguagePair? = null,
    /** Some of the page has been replaced by its translation. */
    val hasVisibleChange: Boolean = false,
    /** Its files are here and it is at work. */
    val isEngineReady: Boolean = false,
    /** The engine could not be started: its files didn't arrive, say. */
    val hasFailed: Boolean = false
) {
    /** The translation the page is shown in. */
    val shown: LanguagePair? get() = requested?.takeIf { hasVisibleChange }

    /** Nothing known yet: a page that has just come. */
    val isBlank: Boolean get() = language == null && requested == null && !hasFailed
}

/** What the user chose about translation. */
data class TranslationSettings(
    /** Show the button in the address bar for a page in another language. */
    val offer: Boolean = true,
    /** The language last translated into; null until then, which means the device's own. */
    val target: String? = null,
    val neverLanguages: Set<String> = emptySet(),
    /** Hosts, with the port where it is not the usual one. */
    val neverSites: Set<String> = emptySet()
)

object Languages {
    /** Codes in use for a language that the engine knows by another one. */
    private val engineCodes = mapOf("no" to "nb", "fil" to "tl", "iw" to "he", "in" to "id")

    /** Whether two codes mean one language: regions don't matter, scripts do (Simplified and Traditional Chinese). */
    fun same(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return a == b || key(a) == key(b)
    }

    private fun key(code: String): Pair<String, String> {
        val locale = ULocale.addLikelySubtags(ULocale.forLanguageTag(code))
        return (engineCodes[locale.language] ?: locale.language) to locale.script
    }

    /** The one of [codes] that means the same language as [code]. */
    fun find(code: String?, codes: Collection<String>): String? = codes.firstOrNull { same(it, code) }

    /** "German" for "de", "Simplified Chinese" for "zh-Hans". */
    fun name(code: String): String =
        ULocale.forLanguageTag(code).getDisplayNameWithDialect(ULocale.ENGLISH).ifBlank { code }
}

/** The site "Never translate this site" is about: [url]'s host, http and https alike. Null for other pages. */
fun translationSiteOf(url: String?): String? = SiteOrigins.originOf(url)?.substringAfter("://")
