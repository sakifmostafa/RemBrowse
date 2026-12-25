package com.rembrowser.rembrowse.engine

import android.util.Log
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.TranslationLanguages
import org.mozilla.geckoview.ExperimentalGeckoViewApi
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
     * Told when nothing will come of a translation asked for before: another page has come in the
     * tab, or the user stayed on the page when it had to load again. Also told when none was.
     * [hasMoved]: the page led elsewhere when it was loaded again for the translation.
     */
    var onTranslationOff: (tabId: String, hasMoved: Boolean) -> Unit

    /** Told when a page a translation was asked for has given itself another address, without loading anew. */
    var onAddressChanged: (tabId: String) -> Unit

    /** Told when a tab's session has ended, and with it all its pages. */
    var onSessionEnded: (tabId: String) -> Unit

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
     * it on, not that it worked: [onPageChanged] tells. A page already translated is loaded again
     * first. [keepsLanguage]: the engine may remember which language it was.
     */
    fun translate(tabId: String, pair: LanguagePair, keepsLanguage: Boolean, onResult: (Boolean) -> Unit)

    /** Gives up a translation that still waits for its page to load again. */
    fun cancel(tabId: String)

    /** Loads the page again, as it was. Until it has, it counts as translated. */
    fun showOriginal(tabId: String)
    fun loadDownloaded(onResult: (List<DownloadedLanguage>?) -> Unit)
    fun removeDownloaded(code: String, onResult: (Boolean) -> Unit)
    fun removeAllDownloaded(onResult: (Boolean) -> Unit)
}

/** What is asked of the engine about a page's translation; replaced in tests. */
internal interface TranslationCommands {
    fun translate(session: GeckoSession, pair: LanguagePair): GeckoResult<Void>

    /** Loads the page again. */
    fun restore(session: GeckoSession): GeckoResult<Void>?

    /** Empties the engine's list of the languages last translated into. */
    fun forgetLanguages()
}

@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
private object GeckoTranslationCommands : TranslationCommands {
    override fun translate(session: GeckoSession, pair: LanguagePair): GeckoResult<Void> =
        session.sessionTranslation?.translate(pair.from, pair.to, TranslationOptions.Builder().downloadModel(true).build())
            ?: GeckoResult.fromException(IllegalStateException("No translations"))

    override fun restore(session: GeckoSession): GeckoResult<Void>? = session.sessionTranslation?.restoreOriginalPage()

    override fun forgetLanguages() {
        GeckoPreferenceController.clearGeckoUserPref(RECENT_LANGUAGES_PREF)
            .accept({ }, { Log.w(TAG, "The engine kept its list of languages", it) })
    }

    private const val RECENT_LANGUAGES_PREF = "browser.translations.mostRecentTargetLanguages"
}

@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
class GeckoPageTranslator internal constructor(private val commands: TranslationCommands) : PageTranslator {
    constructor() : this(GeckoTranslationCommands)

    override var onPageChanged: (tabId: String, page: PageLanguage?) -> Unit = { _, _ -> }

    override var onTranslationOff: (tabId: String, hasMoved: Boolean) -> Unit = { _, _ -> }

    override var onAddressChanged: (tabId: String) -> Unit = { }

    override var onSessionEnded: (tabId: String) -> Unit = { }

    private class Again(val pair: LanguagePair, val keepsLanguage: Boolean, val onResult: (Boolean) -> Unit)

    private class WatchedTab(val session: GeckoSession) {
        /** A new document is on its way. */
        var isArriving = false

        /** The last the engine said since the address last changed. */
        var latest: PageLanguage? = null

        /** [latest] was not about the page here, as far as could be told. */
        var isLatestStray = false

        /** What was told of the page here. */
        var page: PageLanguage? = null

        /** The translation asked for on the page here. */
        var asked: LanguagePair? = null

        /** The page as it was when the engine was told to load it again, until a page comes. */
        var restoring: PageLanguage? = null

        /** To be asked for once the page has loaded again. */
        var again: Again? = null

        /** What is on its way is the page here, loaded again. */
        var isReloading = false
        var url: String? = null
    }

    private val tabs = mutableMapOf<String, WatchedTab>()

    fun watch(tabId: String, session: GeckoSession) {
        tabs[tabId] = WatchedTab(session)
        session.translationsSessionDelegate = object : SessionTranslation.Delegate {
            override fun onTranslationStateChange(session: GeckoSession, state: TranslationState?) {
                state?.let { onState(tabId, it.toPageLanguage()) }
            }
        }
    }

    /**
     * A page that was left lives on in the engine's back/forward cache and still speaks, for the
     * tab: a translation nobody asked for here, or its failure, is that page's.
     */
    internal fun onState(tabId: String, state: PageLanguage) {
        val tab = tabs[tabId] ?: return
        val isStray = if (state.requested != null) state.requested != tab.asked else state.hasFailed && tab.asked == null
        tab.latest = state
        tab.isLatestStray = isStray
        if (!isStray && tab.again == null) tell(tabId, tab, state)
    }

    private fun tell(tabId: String, tab: WatchedTab, state: PageLanguage?) {
        val before = tab.restoring
        val page = if (before == null || state == null || state.hasFailed) state else state.stillTranslated(before)
        if (page == tab.page && page != null) return
        tab.page = page
        onPageChanged(tabId, page)
    }

    fun onPageStart(tabId: String, url: String) {
        val tab = tabs[tabId] ?: return
        tab.isReloading = tab.isAt(url)
        tab.isArriving = true
        tab.latest = null
        tab.isLatestStray = false
    }

    /**
     * The engine speaks of every page it can translate just before it reports its address
     * (TranslationsParent.onLocationChange, called from GeckoViewNavigation), and says nothing of
     * the others: a PDF, about:, an error page. So what it said last is about the page that has
     * come, also when that is one gone back to, with its translation.
     */
    fun onLocationChange(tabId: String, url: String?) {
        val tab = tabs[tabId] ?: return
        val isSameAddress = tab.isAt(url)
        tab.url = url
        if (!tab.isArriving && !tab.isLatestStray) {
            // Whether it is translated the engine doesn't say when all of it came from its cache
            if (!isSameAddress && tab.page?.requested != null) onAddressChanged(tabId)
            return
        }
        val page = tab.latest
        val again = tab.again
        tab.isArriving = false
        tab.isLatestStray = false
        tab.again = null
        tab.restoring = null
        tab.asked = page?.requested
        tell(tabId, tab, page)
        if (again != null && page != null && isSameAddress) return start(tab, again)
        onTranslationOff(tabId, again != null && tab.isReloading && !isSameAddress)
    }

    private fun WatchedTab.isAt(address: String?) =
        address != null && address.substringBefore('#') == url?.substringBefore('#')

    /** The user was asked whether the page may be left, or its form sent again, and said no. */
    fun onStayed(tabId: String) {
        val tab = tabs[tabId] ?: return
        tab.isArriving = false
        if (tab.again == null) return
        onTranslationOff(tabId, false)
        cancel(tabId)
    }

    /** The page's process died, and its translation with it. */
    fun onPageGone(tabId: String) {
        tabs[tabId]?.let { tabs[tabId] = WatchedTab(it.session) }
        onPageChanged(tabId, null)
    }

    fun forget(tabId: String) {
        tabs.remove(tabId)?.session?.translationsSessionDelegate = null
        onPageChanged(tabId, null)
        onSessionEnded(tabId)
    }

    override fun setEnabled(enabled: Boolean) = setPref(enabled) { }

    // Kept as a default, which lasts until the engine stops: EngineConfig decides at the next start
    private fun setPref(enabled: Boolean, onResult: (Boolean) -> Unit) =
        GeckoPreferenceController.setGeckoPref(
            EngineConfig.TRANSLATIONS_PREF, enabled, GeckoPreferenceController.PREF_BRANCH_DEFAULT
        ).succeeded("turn translations on or off", onResult)

    override fun wake(tabId: String, onResult: (Boolean) -> Unit) = setPref(true) { isOn ->
        val translation = tabs[tabId]?.session?.sessionTranslation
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

    // The engine can load a page again and translate it by itself, but doesn't notice when the
    // user stays on the page: it then translates whatever page comes next. So it is asked twice.
    override fun translate(tabId: String, pair: LanguagePair, keepsLanguage: Boolean, onResult: (Boolean) -> Unit) {
        val tab = tabs[tabId] ?: return onResult(false)
        val request = Again(pair, keepsLanguage, onResult)
        if (tab.page?.requested == null) return start(tab, request)
        tab.again = request
        restore(tab)
    }

    private fun start(tab: WatchedTab, request: Again) {
        tab.asked = request.pair
        commands.translate(tab.session, request.pair).succeeded("translate") { started ->
            // The engine keeps a list of the languages translated into, which nothing here needs
            if (!request.keepsLanguage) commands.forgetLanguages()
            request.onResult(started)
        }
    }

    override fun cancel(tabId: String) {
        val tab = tabs[tabId] ?: return
        if (tab.again == null) return
        tab.again = null
        // What it said meanwhile was kept back
        tab.latest?.takeUnless { tab.isLatestStray }?.let { tell(tabId, tab, it) }
    }

    override fun showOriginal(tabId: String) {
        val tab = tabs[tabId] ?: return
        tab.again = null
        restore(tab)
    }

    private fun restore(tab: WatchedTab) {
        tab.restoring = tab.restoring ?: tab.page?.takeIf { it.requested != null }
        commands.restore(tab.session)?.succeeded("show original") { }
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

        /**
         * Told to load a page again, the engine calls it untouched at once. It isn't before it has
         * loaded, and never when the user stays on it.
         */
        private fun PageLanguage.stillTranslated(before: PageLanguage) = before.copy(
            hasVisibleChange = hasVisibleChange || before.hasVisibleChange,
            isEngineReady = isEngineReady || before.isEngineReady
        )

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
