package com.rembrowser.rembrowse.engine

import android.util.Log
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.TranslationLanguages
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.TranslationsController.RuntimeTranslation
import org.mozilla.geckoview.TranslationsController.RuntimeTranslation.ModelManagementOptions
import org.mozilla.geckoview.TranslationsController.SessionTranslation
import org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationOptions
import org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationState

private const val TAG = "PageTranslator"

/**
 * Translates pages on the device. Main thread only; every answer comes there too, null or false
 * when the engine could not give one.
 */
interface PageTranslator {
    /** Told of every change to the page in a tab; null when the tab has no page to translate any more. */
    var onPageChanged: (tabId: String, page: PageLanguage?) -> Unit

    /**
     * Turns the engine's translations on or off for the pages that load from now on. On, it finds
     * out every page's language, for which it fetches the list of languages if it isn't here yet;
     * off, it does nothing.
     */
    fun setEnabled(enabled: Boolean)

    /**
     * Turns them on and has the engine look at the page in [tabId], which loaded while they were
     * off; [onPageChanged] tells what it finds. False when it is no page to translate.
     */
    fun wake(tabId: String, onResult: (Boolean) -> Unit)

    /** Whether this device's processor can run the translations. */
    fun checkSupport(onResult: (Boolean) -> Unit)
    fun loadLanguages(onResult: (TranslationLanguages?) -> Unit)

    /** How much a translation has to download first: 0 once its files are here. */
    fun downloadSize(pair: LanguagePair, onResult: (Long?) -> Unit)

    /**
     * Translates the page in [tabId], downloading what is missing. True means that the engine took
     * it on, not that it worked: [onPageChanged] tells. A page already translated is loaded again.
     */
    fun translate(tabId: String, pair: LanguagePair, onResult: (Boolean) -> Unit)

    /** Loads the page again, as it was. */
    fun showOriginal(tabId: String)
    fun loadDownloaded(onResult: (List<DownloadedLanguage>?) -> Unit)
    fun removeDownloaded(code: String, onResult: (Boolean) -> Unit)
    fun removeAllDownloaded(onResult: (Boolean) -> Unit)
}

class GeckoPageTranslator : PageTranslator {
    override var onPageChanged: (tabId: String, page: PageLanguage?) -> Unit = { _, _ -> }

    private val sessions = mutableMapOf<String, GeckoSession>()

    /** Tabs a new document is on its way to; true once the engine has spoken of a page since. */
    private val arriving = mutableMapOf<String, Boolean>()

    fun watch(tabId: String, session: GeckoSession) {
        sessions[tabId] = session
        session.translationsSessionDelegate = object : SessionTranslation.Delegate {
            override fun onTranslationStateChange(session: GeckoSession, state: TranslationState?) {
                if (tabId in arriving) arriving[tabId] = true
                onPageChanged(tabId, state?.toPageLanguage())
            }
        }
    }

    fun onPageStart(tabId: String) {
        arriving[tabId] = false
    }

    /**
     * The engine speaks of every page it can translate just before it reports its address
     * (TranslationsParent.onLocationChange, called from GeckoViewNavigation), and says nothing of
     * the others: a PDF, about:, an error page. What was known of the page before goes then.
     */
    fun onLocationChange(tabId: String) {
        if (arriving.remove(tabId) == false) onPageChanged(tabId, null)
    }

    /** The page's process died, and its translation with it. */
    fun onPageGone(tabId: String) = onPageChanged(tabId, null)

    fun forget(tabId: String) {
        sessions.remove(tabId)?.translationsSessionDelegate = null
        arriving.remove(tabId)
        onPageChanged(tabId, null)
    }

    override fun setEnabled(enabled: Boolean) = setPref(enabled) { }

    // Kept as a default, which lasts until the engine stops: EngineConfig decides at the next start
    private fun setPref(enabled: Boolean, onResult: (Boolean) -> Unit) =
        GeckoPreferenceController.setGeckoPref(
            EngineConfig.TRANSLATIONS_PREF, enabled, GeckoPreferenceController.PREF_BRANCH_DEFAULT
        ).succeeded("turn translations on or off", onResult)

    override fun wake(tabId: String, onResult: (Boolean) -> Unit) = setPref(true) { isOn ->
        val translation = sessions[tabId]?.sessionTranslation
        if (!isOn || translation == null) return@setPref onResult(false)
        // The engine takes up a page when its address changes, or when anything is asked of its
        // translations: this question asks for nothing else, and fails where there are none
        translation.neverTranslateSiteSetting.answer("wake") { onResult(it != null) }
    }

    override fun checkSupport(onResult: (Boolean) -> Unit) =
        RuntimeTranslation.isTranslationsEngineSupported().answer("support") { onResult(it == true) }

    override fun loadLanguages(onResult: (TranslationLanguages?) -> Unit) =
        RuntimeTranslation.listSupportedLanguages().answer("languages") { support ->
            val from = support?.fromLanguages?.mapNotNull { it?.code }.orEmpty()
            val to = support?.toLanguages?.mapNotNull { it?.code }.orEmpty()
            onResult(if (from.isEmpty() || to.isEmpty()) null else TranslationLanguages(from, to))
        }

    override fun downloadSize(pair: LanguagePair, onResult: (Long?) -> Unit) =
        RuntimeTranslation.checkPairDownloadSize(pair.from, pair.to).answer("download size", onResult)

    override fun translate(tabId: String, pair: LanguagePair, onResult: (Boolean) -> Unit) {
        val translation = sessions[tabId]?.sessionTranslation ?: return onResult(false)
        translation.translate(pair.from, pair.to, TranslationOptions.Builder().downloadModel(true).build())
            .succeeded("translate", onResult)
    }

    override fun showOriginal(tabId: String) {
        sessions[tabId]?.sessionTranslation?.restoreOriginalPage()?.succeeded("show original") { }
    }

    override fun loadDownloaded(onResult: (List<DownloadedLanguage>?) -> Unit) {
        loadLanguages { languages ->
            if (languages == null) return@loadLanguages onResult(null)
            RuntimeTranslation.listModelDownloadStates().answer("downloaded languages") { models ->
                if (models == null) return@answer onResult(null)
                val sizes = models.mapNotNull { model -> model.language?.code?.let { it to model.size } }.toMap()
                val appLanguage = appLanguageOf(sizes.keys, languages.from + languages.to)
                val codes = sizes.keys.toList()
                val missing = codes.map { code -> missingBytes(code, if (code == PIVOT) appLanguage else PIVOT) }
                GeckoResult.allOf(missing).answer("missing files") { bytes ->
                    onResult(bytes?.let { downloadedLanguages(sizes, codes.zip(it).toMap()) })
                }
            }
        }
    }

    /** What is not here yet of the files for [code] to and from [other]. */
    private fun missingBytes(code: String, other: String): GeckoResult<Long> =
        RuntimeTranslation.checkPairDownloadSize(code, other).then { there ->
            RuntimeTranslation.checkPairDownloadSize(other, code).map { back -> (there ?: 0L) + (back ?: 0L) }
        }

    override fun removeDownloaded(code: String, onResult: (Boolean) -> Unit) =
        RuntimeTranslation.manageLanguageModel(
            ModelManagementOptions.Builder()
                .languageToManage(code)
                .operation(RuntimeTranslation.DELETE)
                .operationLevel(RuntimeTranslation.LANGUAGE)
                .build()
        ).succeeded("remove language", onResult)

    override fun removeAllDownloaded(onResult: (Boolean) -> Unit) =
        RuntimeTranslation.manageLanguageModel(
            ModelManagementOptions.Builder()
                .operation(RuntimeTranslation.DELETE)
                .operationLevel(RuntimeTranslation.ALL)
                .build()
        ).succeeded("remove languages", onResult)

    private fun <T> GeckoResult<T>.answer(what: String, onResult: (T?) -> Unit) {
        accept(
            { onResult(it) },
            { error ->
                Log.w(TAG, "No answer from the engine: $what", error)
                onResult(null)
            }
        )
    }

    private fun GeckoResult<Void>.succeeded(what: String, onResult: (Boolean) -> Unit) {
        accept(
            { onResult(true) },
            { error ->
                Log.w(TAG, "The engine refused: $what", error)
                onResult(false)
            }
        )
    }

    companion object {
        /** Between two other languages, the engine translates into English first. */
        internal const val PIVOT = "en"

        internal fun TranslationState.toPageLanguage() = PageLanguage(
            language = detectedLanguages?.docLangTag,
            isSupported = detectedLanguages?.isDocLangTagSupported == true,
            isForeign = detectedLanguages?.userLangTag != null,
            requested = requestedTranslationPair?.let { pair ->
                val from = pair.fromLanguage ?: return@let null
                LanguagePair(from, pair.toLanguage ?: return@let null)
            },
            hasVisibleChange = hasVisibleChange == true,
            isEngineReady = isEngineReady == true,
            hasFailed = error != null
        )

        /**
         * The engine's own language, which its sizes ([downloadedLanguages]) are about: the only
         * one it lists no files for, or English when English is not among [listed].
         */
        internal fun appLanguageOf(listed: Set<String>, supported: List<String>): String =
            if (PIVOT !in listed) PIVOT else supported.firstOrNull { it !in listed } ?: PIVOT

        /**
         * What is on the device, from the engine's [sizes] and what is [missing] of each.
         *
         * The engine's own "is downloaded" won't do: it means the files for both directions, and a
         * page read in English only ever fetched one. Its size for a language covers both
         * directions with English, and as long as some are missing also those between English and
         * its own language ([sizes] for English), which are listed by themselves here.
         */
        internal fun downloadedLanguages(sizes: Map<String, Long>, missing: Map<String, Long>): List<DownloadedLanguage> {
            val pivotAdded = if ((missing[PIVOT] ?: 0L) > 0L) sizes[PIVOT] ?: 0L else 0L
            return sizes.mapNotNull { (code, size) ->
                val own = if (code == PIVOT) size else size - pivotAdded
                val here = own - (missing[code] ?: 0L)
                if (here > 0L) DownloadedLanguage(code, here) else null
            }
        }
    }
}
