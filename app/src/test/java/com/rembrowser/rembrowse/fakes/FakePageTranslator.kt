package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.engine.PageTranslator
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.TranslationLanguages

/** Answers at once, and leaves what becomes of a page to the test ([say]). */
class FakePageTranslator : PageTranslator {
    override var onPageChanged: (tabId: String, page: PageLanguage?) -> Unit = { _, _ -> }

    var isSupported = true
    var languages: TranslationLanguages? = TranslationLanguages(
        from = listOf("de", "en", "fr", "ja", "zh-Hans"),
        to = listOf("de", "en", "fr", "ja", "zh-Hans")
    )

    /** What a pair downloads; null: it can't be found out. Pairs not named download nothing. */
    val sizes = mutableMapOf<LanguagePair, Long?>()
    var accepts = true
    val downloaded = mutableMapOf<String, Long>()
    var listsDownloaded = true
    var removes = true

    val translations = mutableListOf<Pair<String, LanguagePair>>()
    val originals = mutableListOf<String>()

    /** Set to hold back the answers about sizes until the test gives them. */
    var heldSizes: MutableList<() -> Unit>? = null

    fun say(tabId: String, page: PageLanguage?) = onPageChanged(tabId, page)

    override fun checkSupport(onResult: (Boolean) -> Unit) = onResult(isSupported)

    override fun loadLanguages(onResult: (TranslationLanguages?) -> Unit) = onResult(languages)

    override fun downloadSize(pair: LanguagePair, onResult: (Long?) -> Unit) {
        val answer = { onResult(if (pair in sizes) sizes[pair] else 0L) }
        heldSizes?.add(answer) ?: answer()
    }

    override fun translate(tabId: String, pair: LanguagePair, onResult: (Boolean) -> Unit) {
        translations += tabId to pair
        onResult(accepts)
    }

    override fun showOriginal(tabId: String) {
        originals += tabId
    }

    override fun loadDownloaded(onResult: (List<DownloadedLanguage>?) -> Unit) =
        onResult(if (listsDownloaded) downloaded.map { DownloadedLanguage(it.key, it.value) } else null)

    override fun removeDownloaded(code: String, onResult: (Boolean) -> Unit) {
        if (removes) downloaded -= code
        onResult(removes)
    }

    override fun removeAllDownloaded(onResult: (Boolean) -> Unit) {
        if (removes) downloaded.clear()
        onResult(removes)
    }
}
