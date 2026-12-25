package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.TranslationStore
import com.rembrowser.rembrowse.engine.PageTranslator
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.Languages
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.TranslationLanguages
import com.rembrowser.rembrowse.model.TranslationSettings
import com.rembrowser.rembrowse.model.translationSiteOf
import com.rembrowser.rembrowse.util.ByteSizes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The connection a download would go over. */
enum class NetworkKind { OFFLINE, METERED, UNMETERED }

/** The translate button in the address bar. */
enum class TranslateButton { HIDDEN, OFFER, TRANSLATING, TRANSLATED }

/** A page that has been seen translated, and the languages it was. */
data class TranslatedPage(
    val address: String,
    val pair: LanguagePair,
    /** The tab it is in, when that is a private one: it is forgotten with the tab. */
    val privateTabId: String? = null
)

/** The page in a tab, and the translation the user asked for that isn't on screen yet. */
data class TabTranslation(
    val page: PageLanguage,
    val pending: LanguagePair? = null,
    /** [pending] had to download its files first. */
    val downloads: Boolean = false,
    /** The engine has been at work for a while and changed nothing. Should it do so yet, that counts. */
    val foundNothing: Boolean = false,
    /** The engine took the translation on and never got ready. Should it do so yet, that counts too. */
    val neverReady: Boolean = false,
    /** Its download has been without a visible step for long. It may be slow, so it is still waited for. */
    val isSlow: Boolean = false,
    /** The page counts as translated without the engine having said so (see [TranslationViewModel.CACHED_MILLIS]). */
    val isFromCache: Boolean = false
) {
    val isTranslating: Boolean
        get() = pending != null ||
            (page.requested != null && !page.hasVisibleChange && !page.hasFailed && !foundNothing && !neverReady)
}

/** The Translate page dialog. */
data class TranslateDialogState(
    val tabId: String,
    /** The page's site, for "Never translate this site". */
    val site: String?,
    /** The page is in a private tab: what is chosen here is not kept. */
    val isPrivate: Boolean = false,
    val from: String? = null,
    val to: String? = null,
    /** How much this pair downloads first; null while that is being found out, or can't be. */
    val downloadBytes: Long? = null,
    /** Asking whether to download over a connection that may cost money. */
    val asksAboutMetered: Boolean = false,
    val error: String? = null
) {
    val pair: LanguagePair? get() = if (from != null && to != null) LanguagePair(from, to) else null
}

/** The languages on the device, for Settings. */
sealed interface DownloadedLanguages {
    data object Loading : DownloadedLanguages

    /** Not looked up: that would fetch the list of languages, with offering turned off. */
    data object NotAsked : DownloadedLanguages
    data class Failed(val message: String) : DownloadedLanguages
    data class Ready(val languages: List<DownloadedLanguage>) : DownloadedLanguages
}

data class TranslationUiState(
    /** Whether this device can translate; null until the engine has said. */
    val isSupported: Boolean? = null,
    /** The engine has looked at every page: one it said nothing of can't be translated. */
    val knowsEveryPage: Boolean = true,
    val settings: TranslationSettings = TranslationSettings(),
    val deviceLanguages: List<String> = emptyList(),
    val languages: TranslationLanguages? = null,
    val tabs: Map<String, TabTranslation> = emptyMap(),
    val dialog: TranslateDialogState? = null,
    val downloaded: DownloadedLanguages = DownloadedLanguages.Loading,
    /** Files are being removed. */
    val isRemoving: Boolean = false,
    /** What went wrong after the dialog was closed. */
    val notice: String? = null
) {
    /** Why the page in [tab] can't be translated, or null when it can be tried. */
    fun unavailableReason(tab: BrowserTab?): String? = when {
        tab?.isWebPage != true -> "Only for web pages"
        isSupported == false -> "This device can't translate pages"
        knowsEveryPage && tab.id !in tabs && !tab.isLoading -> "This page can't be translated"
        else -> null
    }

    fun buttonFor(tab: BrowserTab?): TranslateButton {
        if (tab == null || unavailableReason(tab) != null) return TranslateButton.HIDDEN
        val translation = tabs[tab.id] ?: return TranslateButton.HIDDEN
        return when {
            translation.isTranslating -> TranslateButton.TRANSLATING
            translation.page.shown != null -> TranslateButton.TRANSLATED
            isSupported == true && isWorthOffering(translation.page, tab.url) -> TranslateButton.OFFER
            else -> TranslateButton.HIDDEN
        }
    }

    private fun isWorthOffering(page: PageLanguage, url: String): Boolean {
        val language = page.language ?: return false
        return settings.offer && page.isSupported && page.isForeign &&
            Languages.find(language, deviceLanguages) == null &&
            // Whoever translates into a language reads it
            !Languages.same(language, settings.target) &&
            Languages.find(language, settings.neverLanguages) == null &&
            translationSiteOf(url) !in settings.neverSites
    }
}

/**
 * Translates pages in place with the engine's own translations, on the device: what is
 * downloaded is a language's files. Nothing starts, and no language is downloaded for the first
 * time, before the user asks. While offering is turned off, the engine's translations are
 * off as well, and fetch nothing, until the user opens Translate page. Main thread only.
 */
class TranslationViewModel(
    private val translator: PageTranslator,
    private val store: TranslationStore,
    deviceLanguages: List<String>,
    private val network: () -> NetworkKind,
    private val scope: CoroutineScope,
    /** Pages seen translated: the engine may have all of such a page in its cache. */
    private val translatedPages: MutableSet<TranslatedPage> = mutableSetOf(),
    /** What the page now in a tab, translated between these languages, is in [translatedPages]. */
    private val pageIn: (tabId: String, pair: LanguagePair) -> TranslatedPage = { tabId, pair -> TranslatedPage("", pair, tabId) },
    /** Whether a tab's page is on screen: the engine doesn't translate one that isn't. */
    private val isOnScreen: (tabId: String) -> Boolean = { true }
) {
    private val _uiState = MutableStateFlow(
        store.load().let { TranslationUiState(settings = it, knowsEveryPage = it.offer, deviceLanguages = deviceLanguages) }
    )
    val uiState: StateFlow<TranslationUiState> = _uiState.asStateFlow()

    /** Tells the answers for the languages now chosen from late ones for others. */
    private var sizeSerial = 0

    /** The same for the list of downloaded languages. */
    private var listSerial = 0

    /** The engine's translations are on; they stay on once Translate page was opened, until the next start. */
    private var engineOn = _uiState.value.settings.offer

    /** Waiting for the engine to take up a translation asked for. */
    private val startWaits = mutableMapOf<String, Job>()

    /** Waiting for the engine to get ready for a tab's page, and then to change something on it. */
    private val engineWaits = mutableMapOf<String, Job>()

    /** Nothing is translated on screen while the window isn't there. */
    private val isWindowShown = MutableStateFlow(true)

    init {
        // EngineConfig has seen to it already, unless the engine had to start without its file
        if (!engineOn) translator.setEnabled(false)
        translator.onPageChanged = ::onPageChanged
        translator.onTranslationOff = ::onTranslationOff
        translator.onAddressChanged = { tabId ->
            _uiState.value.tabs[tabId]?.page?.shown?.let { remember(pageIn(tabId, it)) }
        }
        translator.onSessionEnded = { tabId -> translatedPages.removeAll { it.privateTabId == tabId } }
        translator.checkSupport { supported -> _uiState.update { it.copy(isSupported = supported) } }
    }

    fun setWindowShown(shown: Boolean) {
        isWindowShown.value = shown
    }

    private fun onPageChanged(tabId: String, reported: PageLanguage?) {
        val before = _uiState.value.tabs[tabId]
        if (reported == null) {
            startWaits.remove(tabId)?.cancel()
            engineWaits.remove(tabId)?.cancel()
            _uiState.update { state ->
                state.copy(tabs = state.tabs - tabId, dialog = state.dialog?.takeIf { it.tabId != tabId })
            }
            return
        }
        val pending = before?.pending
        val isSameTranslation = reported.requested != null && reported.requested == before?.page?.requested
        val isFromCache = before?.isFromCache == true && isSameTranslation
        val page = if (isFromCache) reported.copy(hasVisibleChange = true) else reported
        page.shown?.let { remember(pageIn(tabId, it)) }
        val foundNothing = before?.foundNothing == true && isSameTranslation && !page.hasVisibleChange
        val neverReady = before?.neverReady == true && isSameTranslation && !page.isEngineReady && !page.hasVisibleChange
        val isSlow = before?.isSlow == true && isSameTranslation && !page.isEngineReady && !page.hasVisibleChange
        val tab = before ?: TabTranslation(page)
        setTab(
            tabId,
            tab.copy(page = page, foundNothing = foundNothing, neverReady = neverReady, isSlow = isSlow, isFromCache = isFromCache)
        )
        waitForEngine(tabId, page, isNew = !isSameTranslation || before?.page?.isEngineReady != page.isEngineReady)
        if (page.hasVisibleChange && _uiState.value.notice in listOf(NOTHING_TO_TRANSLATE, NEVER_READY, SLOW_DOWNLOAD)) dismissNotice()
        if (pending != null && page.requested == pending) startWaits.remove(tabId)?.cancel()
        when {
            pending == null -> {
                // The dialog was about a page that has gone, or its language has just been found out
                if (page.isBlank && before?.page?.isBlank == false) closeDialogOf(tabId)
                val dialog = _uiState.value.dialog
                if (dialog?.tabId == tabId && dialog.from == null && page.language != null) prefill()
            }
            page.hasFailed -> fail(tabId)
            page.shown == pending -> {
                settle(tabId)
                closeDialogOf(tabId)
            }
        }
    }

    private fun remember(page: TranslatedPage) {
        translatedPages += page
        if (translatedPages.size > PAGES_REMEMBERED) translatedPages.remove(translatedPages.first())
    }

    private fun onTranslationOff(tabId: String, hasMoved: Boolean) {
        if (hasMoved) _uiState.update { it.copy(notice = PAGE_MOVED) }
        if (_uiState.value.tabs[tabId]?.pending == null) return
        settle(tabId)
        closeDialogOf(tabId)
    }

    private fun waitForEngine(tabId: String, page: PageLanguage, isNew: Boolean) {
        val isWaiting = page.requested != null && !page.hasVisibleChange && !page.hasFailed
        if (isWaiting && !isNew) return
        engineWaits.remove(tabId)?.cancel()
        if (!isWaiting) return
        engineWaits[tabId] = scope.launch {
            if (page.isEngineReady) waitForChange(tabId, page.requested) else waitUntilReady(tabId, page.requested)
        }
    }

    /**
     * The engine doesn't say when there is nothing to translate: it is ready, and that is all. So
     * after a while on screen without a change, the page counts as such. The translation isn't
     * stopped: a slow one, or text that comes later, still shows.
     *
     * Nor does it say so when it has the whole page in its cache, as after Show original: the page
     * is translated at once then. So a page seen translated between these languages counts as that.
     */
    private suspend fun waitForChange(tabId: String, pair: LanguagePair) {
        val mayBeCached = pageIn(tabId, pair) in translatedPages
        val step = if (mayBeCached) CACHED_MILLIS else STEP_MILLIS
        var waited = 0L
        while (waited < if (mayBeCached) CACHED_MILLIS else QUIET_MILLIS) {
            val wasSeen = isSeen(tabId)
            delay(step)
            waited = if (wasSeen && isSeen(tabId)) waited + step else 0
        }
        if (!mayBeCached) return stopWaiting(tabId, NOTHING_TO_TRANSLATE) { it.copy(foundNothing = true) }
        val tab = _uiState.value.tabs[tabId] ?: return
        setTab(tabId, tab.copy(isFromCache = true))
        onPageChanged(tabId, tab.page)
    }

    /**
     * Nor does it say so when the process that translates dies while it loads. So it is given up
     * when the files are here and it still isn't ready. A download is only seen to move file by
     * file, so a slow one looks like one that stands still: that is said, and it goes on. If it
     * fails, the engine does say so. Off screen nothing is asked, and the time starts anew.
     */
    private suspend fun waitUntilReady(tabId: String, pair: LanguagePair) {
        var missing = Long.MAX_VALUE
        var waited = 0L
        while (missing > 0L || waited < READY_MILLIS) {
            isWindowShown.first { it }
            delay(STEP_MILLIS)
            if (!isSeen(tabId)) {
                waited = 0
                continue
            }
            waited += STEP_MILLIS
            if (missing > 0L && waited == DOWNLOAD_MILLIS) {
                // Not even the size could be found out
                if (missing == Long.MAX_VALUE) break
                _uiState.value.tabs[tabId]?.let { setTab(tabId, it.copy(isSlow = true)) }
                sayOutsideDialog(tabId, SLOW_DOWNLOAD)
            }
            if (missing > 0) translator.downloadSize(pair) { bytes ->
                if (bytes != null && bytes < missing) {
                    missing = bytes
                    waited = 0
                }
            }
        }
        stopWaiting(tabId, NEVER_READY) { it.copy(neverReady = true) }
    }

    private fun isSeen(tabId: String): Boolean = isWindowShown.value && isOnScreen(tabId)

    /** The dialog shows by itself how the page stands. */
    private fun stopWaiting(tabId: String, notice: String, change: (TabTranslation) -> TabTranslation) {
        settle(tabId)
        val tab = _uiState.value.tabs[tabId] ?: return
        setTab(tabId, change(tab))
        sayOutsideDialog(tabId, notice)
    }

    private fun sayOutsideDialog(tabId: String, notice: String) {
        if (_uiState.value.dialog?.tabId != tabId) _uiState.update { it.copy(notice = notice) }
    }

    // The dialog

    /** [isPrivate]: [tab] is a private one, and nothing about it may be kept (see [saveSettings]). */
    fun openDialog(tab: BrowserTab, isPrivate: Boolean = false) {
        val state = _uiState.value
        if (state.unavailableReason(tab) != null) return
        val site = if (isPrivate) null else translationSiteOf(tab.url)
        _uiState.update { it.copy(dialog = TranslateDialogState(tab.id, site, isPrivate), notice = null) }
        if (engineOn && (state.knowsEveryPage || tab.id in state.tabs)) return loadLanguages()
        engineOn = true
        translator.wake(tab.id) { canTranslate ->
            if (_uiState.value.dialog?.tabId != tab.id) return@wake
            if (canTranslate) return@wake loadLanguages()
            closeDialog()
            _uiState.update { it.copy(notice = "This page can't be translated.") }
        }
    }

    fun closeDialog() {
        sizeSerial++
        _uiState.update { it.copy(dialog = null) }
    }

    private fun closeDialogOf(tabId: String) {
        if (_uiState.value.dialog?.tabId == tabId) closeDialog()
    }

    private fun loadLanguages() {
        if (_uiState.value.languages != null) return prefill()
        translator.loadLanguages { languages ->
            if (languages == null) {
                updateDialog { it.copy(error = withoutConnection("The list of languages couldn't be loaded.")) }
            } else {
                _uiState.update { it.copy(languages = languages) }
                prefill()
            }
        }
    }

    /** From the page's language, to the one last used or the device's own. */
    private fun prefill() {
        val state = _uiState.value
        val dialog = state.dialog ?: return
        val languages = state.languages ?: return
        val tab = state.tabs[dialog.tabId]
        val current = tab?.pending ?: tab?.page?.requested
        val from = dialog.from ?: current?.from ?: Languages.find(tab?.page?.language, languages.from)
        val wanted = listOfNotNull(dialog.to, current?.to, state.settings.target) + state.deviceLanguages + "en"
        val to = wanted.firstNotNullOfOrNull { code ->
            Languages.find(code, languages.to)?.takeUnless { Languages.same(it, from) }
        }
        updateDialog { it.copy(from = from, to = to, error = null) }
        checkSize()
    }

    fun setFrom(code: String) = choose { it.copy(from = code, to = it.to.unlessSame(code) ?: it.from) }

    fun setTo(code: String) = choose { it.copy(to = code, from = it.from.unlessSame(code) ?: it.to) }

    private fun String?.unlessSame(other: String): String? = takeUnless { Languages.same(it, other) }

    private fun choose(change: (TranslateDialogState) -> TranslateDialogState) {
        updateDialog { change(it).copy(downloadBytes = null, asksAboutMetered = false, error = null) }
        checkSize()
    }

    private fun checkSize(then: (bytes: Long) -> Unit = {}) {
        val pair = _uiState.value.dialog?.pair ?: return
        val serial = ++sizeSerial
        translator.downloadSize(pair) { bytes ->
            if (serial != sizeSerial) return@downloadSize
            if (bytes == null) {
                updateDialog { it.copy(downloadBytes = null, error = withoutConnection("The size of the download couldn't be checked.")) }
            } else {
                updateDialog { it.copy(downloadBytes = bytes) }
                then(bytes)
            }
        }
    }

    /** Try again, after the languages or a size couldn't be loaded. */
    fun retry() {
        updateDialog { it.copy(error = null) }
        loadLanguages()
    }

    /**
     * Translates with the languages chosen. The size is looked at once more: files can have been
     * removed since, and nothing is downloaded that the dialog didn't announce.
     */
    fun translate(meteredIsFine: Boolean = false) {
        val dialog = _uiState.value.dialog ?: return
        val pair = dialog.pair ?: return
        val announced = dialog.downloadBytes ?: return
        updateDialog { it.copy(error = null, asksAboutMetered = false) }
        checkSize { bytes ->
            when {
                bytes > announced -> Unit
                bytes > 0 && network() == NetworkKind.OFFLINE -> updateDialog { it.copy(error = OFFLINE_DOWNLOAD) }
                bytes > 0 && network() == NetworkKind.METERED && !meteredIsFine ->
                    updateDialog { it.copy(asksAboutMetered = true) }
                else -> start(dialog.tabId, pair, downloads = bytes > 0)
            }
        }
    }

    fun declineMetered() = updateDialog { it.copy(asksAboutMetered = false) }

    private fun start(tabId: String, pair: LanguagePair, downloads: Boolean) {
        val tab = _uiState.value.tabs[tabId] ?: return
        saveSettings { it.copy(target = pair.to) }
        setTab(tabId, tab.copy(pending = pair, downloads = downloads))
        val wait = waitForStart(tabId, START_MILLIS)
        val isPrivate = _uiState.value.dialog?.isPrivate == true
        translator.translate(tabId, pair, keepsLanguage = !isPrivate) { accepted ->
            // Under way, given up, or asked for anew since
            if (startWaits[tabId] !== wait) return@translate
            // For some pages the engine says yes and does nothing, without a word
            if (accepted) waitForStart(tabId, SILENCE_MILLIS) else fail(tabId)
        }
    }

    private fun waitForStart(tabId: String, millis: Long): Job {
        startWaits.remove(tabId)?.cancel()
        val wait = scope.launch {
            delay(millis)
            translator.cancel(tabId)
            fail(tabId)
        }
        startWaits[tabId] = wait
        return wait
    }

    private fun fail(tabId: String) {
        val tab = _uiState.value.tabs[tabId] ?: return
        settle(tabId)
        val message = when {
            !tab.downloads -> "This page couldn't be translated."
            network() == NetworkKind.OFFLINE -> OFFLINE_DOWNLOAD
            else -> "The languages couldn't be downloaded. Try again."
        }
        if (_uiState.value.dialog?.tabId == tabId) {
            updateDialog { it.copy(error = message) }
            checkSize()
        } else {
            _uiState.update { it.copy(notice = message) }
        }
    }

    /** Nothing is waited for in [tabId] any more. */
    private fun settle(tabId: String) {
        startWaits.remove(tabId)?.cancel()
        _uiState.value.tabs[tabId]?.let { setTab(tabId, it.copy(pending = null)) }
    }

    /** Loads the page as it was, which also stops a translation under way. */
    fun showOriginal(tabId: String) {
        settle(tabId)
        closeDialogOf(tabId)
        translator.showOriginal(tabId)
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }

    // What is offered

    fun setOffer(offer: Boolean) {
        saveSettings { it.copy(offer = offer) }
        // A translated page needs the engine to be shown as it was; it is off from the next start then
        if (!offer && _uiState.value.tabs.values.any { it.pending != null || it.page.requested != null }) return
        engineOn = offer
        translator.setEnabled(offer)
        if (!offer) _uiState.update { it.copy(knowsEveryPage = false) }
    }

    fun setNeverSite(site: String, never: Boolean) =
        saveSettings { it.copy(neverSites = if (never) it.neverSites + site else it.neverSites - site) }

    fun setNeverLanguage(code: String, never: Boolean) = saveSettings { settings ->
        val others = settings.neverLanguages.filterNot { Languages.same(it, code) }.toSet()
        settings.copy(neverLanguages = if (never) others + code else others)
    }

    /**
     * The one place that writes. With the dialog open, the change comes from the page it is about,
     * and nothing is written about a private one.
     */
    private fun saveSettings(change: (TranslationSettings) -> TranslationSettings) {
        if (_uiState.value.dialog?.isPrivate == true) return
        _uiState.update { it.copy(settings = change(it.settings)) }
        store.save(_uiState.value.settings)
    }

    // The languages on the device

    /**
     * [evenIfFetched]: also when the list of languages may have to be fetched for it with offering
     * turned off. Once the user has translated a page, the list is here.
     */
    fun loadDownloaded(evenIfFetched: Boolean = false) {
        val settings = _uiState.value.settings
        if (!evenIfFetched && !engineOn && settings.target == null) {
            _uiState.update { it.copy(downloaded = DownloadedLanguages.NotAsked) }
        } else {
            listDownloaded()
        }
    }

    /** The engine doesn't always answer: a file it can't look up makes it forget to. A late answer still counts. */
    private fun listDownloaded() {
        val serial = ++listSerial
        if (_uiState.value.downloaded !is DownloadedLanguages.Ready) {
            _uiState.update { it.copy(downloaded = DownloadedLanguages.Loading) }
        }
        val wait = scope.launch {
            delay(LIST_MILLIS)
            if (serial == listSerial) showDownloaded(null)
        }
        translator.loadDownloaded { languages ->
            if (serial != listSerial) return@loadDownloaded
            wait.cancel()
            showDownloaded(languages)
        }
    }

    private fun showDownloaded(languages: List<DownloadedLanguage>?) {
        val result = if (languages == null) {
            DownloadedLanguages.Failed(withoutConnection("The downloaded languages couldn't be listed."))
        } else {
            DownloadedLanguages.Ready(languages.sortedBy { Languages.name(it.code) })
        }
        _uiState.update { it.copy(downloaded = result, isRemoving = false) }
    }

    fun removeDownloaded(code: String) = remove { translator.removeDownloaded(code, it) }

    fun removeAllDownloaded() = remove(translator::removeAllDownloaded)

    private fun remove(removal: ((Boolean) -> Unit) -> Unit) {
        if (_uiState.value.isRemoving) return
        _uiState.update { it.copy(isRemoving = true) }
        val wait = scope.launch {
            delay(LIST_MILLIS)
            _uiState.update { it.copy(notice = NOT_REMOVED) }
            listDownloaded()
        }
        removal { removed ->
            if (!removed && wait.isActive) _uiState.update { it.copy(notice = NOT_REMOVED) }
            wait.cancel()
            listDownloaded()
        }
    }

    private fun setTab(tabId: String, tab: TabTranslation) = _uiState.update { it.copy(tabs = it.tabs + (tabId to tab)) }

    private fun updateDialog(change: (TranslateDialogState) -> TranslateDialogState) =
        _uiState.update { it.copy(dialog = it.dialog?.let(change)) }

    private fun withoutConnection(message: String): String =
        if (network() == NetworkKind.OFFLINE) "$message You're offline." else "$message Try again."

    companion object {
        /** How long the engine may say nothing of a translation it has agreed to. */
        internal const val SILENCE_MILLIS = 5_000L

        /** How long it may take to agree, with loading the page again where it has to. */
        internal const val START_MILLIS = 60_000L

        /** How long it may take to get ready with the files here. */
        internal const val READY_MILLIS = 60_000L

        /** How long no file of a download may arrive before it is called slow; one can be 40 MB. */
        internal const val DOWNLOAD_MILLIS = 600_000L

        /** How long the engine may take to list or remove languages. */
        internal const val LIST_MILLIS = 30_000L
        internal const val STEP_MILLIS = 5_000L

        /** How long a page on screen may stay unchanged with the engine ready; slow devices take seconds. */
        internal const val QUIET_MILLIS = 30_000L

        /** The same when it may all have come from the engine's cache, which takes no time. */
        internal const val CACHED_MILLIS = 3_000L

        /** More than the engine's cache holds the text of. */
        internal const val PAGES_REMEMBERED = 100
        internal const val NOTHING_TO_TRANSLATE = "There seems to be nothing to translate on this page."
        internal const val NEVER_READY = "The translation didn't get going. Try again."
        internal const val SLOW_DOWNLOAD = "The download is taking long. The page is translated once it's done."
        internal const val PAGE_MOVED = "The page changed when it was loaded again, so it wasn't translated."
        private const val NOT_REMOVED = "That couldn't be removed. Try again."
        private const val OFFLINE_DOWNLOAD = "You're offline. Connect to the internet to download the languages, then try again."

        /** "about 23 MB": the engine's own estimate, to the megabyte. */
        fun sizeLabel(bytes: Long): String =
            if (bytes >= MEGABYTE) "about ${(bytes + MEGABYTE / 2) / MEGABYTE} MB" else "about ${ByteSizes.format(bytes)}"

        private const val MEGABYTE = 1024L * 1024L
    }
}
