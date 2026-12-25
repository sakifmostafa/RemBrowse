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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The connection a download would go over. */
enum class NetworkKind { OFFLINE, METERED, UNMETERED }

/** The translate button in the address bar. */
enum class TranslateButton { HIDDEN, OFFER, TRANSLATING, TRANSLATED }

/** The page in a tab, and the translation the user asked for that isn't on screen yet. */
data class TabTranslation(
    val page: PageLanguage,
    val pending: LanguagePair? = null,
    /** [pending] had to download its files first. */
    val downloads: Boolean = false,
    /** The engine has been at work for a while and changed nothing. Should it do so yet, that counts. */
    val foundNothing: Boolean = false
) {
    val isTranslating: Boolean
        get() = pending != null ||
            (page.requested != null && !page.hasVisibleChange && !page.hasFailed && !foundNothing)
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
 * downloaded is a language's files, once. Nothing starts, and nothing is downloaded for a
 * translation, before the user asks. While offering is turned off, the engine's translations are
 * off as well, and fetch nothing, until the user opens Translate page. Main thread only.
 */
class TranslationViewModel(
    private val translator: PageTranslator,
    private val store: TranslationStore,
    deviceLanguages: List<String>,
    private val network: () -> NetworkKind,
    private val scope: CoroutineScope,
    /** Whether a tab's page is on screen: the engine doesn't translate one that isn't. */
    private val isOnScreen: (tabId: String) -> Boolean = { true }
) {
    private val _uiState = MutableStateFlow(
        store.load().let { TranslationUiState(settings = it, knowsEveryPage = it.offer, deviceLanguages = deviceLanguages) }
    )
    val uiState: StateFlow<TranslationUiState> = _uiState.asStateFlow()

    /**
     * Tabs whose page is loading again to be translated anew: the engine reports the page as
     * untouched, more than once at times, before it takes up the translation. Elsewhere that means
     * the user left.
     */
    private val reloading = mutableSetOf<String>()

    /** Tells the answers for the languages now chosen from late ones for others. */
    private var sizeSerial = 0

    /** The engine's translations are on; they stay on once Translate page was opened, until the next start. */
    private var engineOn = _uiState.value.settings.offer

    /** Waiting for the engine to change something on a tab's page. */
    private val quietWaits = mutableMapOf<String, Job>()

    init {
        // EngineConfig has seen to it already, unless the engine had to start without its file
        if (!engineOn) translator.setEnabled(false)
        translator.onPageChanged = ::onPageChanged
        translator.checkSupport { supported -> _uiState.update { it.copy(isSupported = supported) } }
    }

    private fun onPageChanged(tabId: String, page: PageLanguage?) {
        val before = _uiState.value.tabs[tabId]
        if (page == null) {
            reloading -= tabId
            quietWaits.remove(tabId)?.cancel()
            _uiState.update { state ->
                state.copy(tabs = state.tabs - tabId, dialog = state.dialog?.takeIf { it.tabId != tabId })
            }
            return
        }
        val pending = before?.pending
        val isSameTranslation = page.requested != null && page.requested == before?.page?.requested
        val foundNothing = before?.foundNothing == true && isSameTranslation && !page.hasVisibleChange
        setTab(tabId, (before ?: TabTranslation(page)).copy(page = page, foundNothing = foundNothing))
        waitForChange(tabId, page, isNew = !isSameTranslation || before?.page?.isEngineReady != true)
        if (page.hasVisibleChange && _uiState.value.notice == NOTHING_TO_TRANSLATE) dismissNotice()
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
            page.isBlank && tabId !in reloading -> {
                settle(tabId)
                closeDialogOf(tabId)
            }
        }
    }

    /**
     * The engine doesn't say when there is nothing to translate: it is ready, and that is all. So
     * after a while on screen without a change, the page counts as such. The translation isn't
     * stopped: a slow one, or text that comes later, still shows.
     */
    private fun waitForChange(tabId: String, page: PageLanguage, isNew: Boolean) {
        val isWaiting = page.requested != null && page.isEngineReady && !page.hasVisibleChange && !page.hasFailed
        if (isWaiting && !isNew) return
        quietWaits.remove(tabId)?.cancel()
        if (!isWaiting) return
        quietWaits[tabId] = scope.launch {
            do {
                val wasOnScreen = isOnScreen(tabId)
                delay(QUIET_MILLIS)
            } while (!wasOnScreen || !isOnScreen(tabId))
            val tab = _uiState.value.tabs[tabId] ?: return@launch
            settle(tabId)
            setTab(tabId, tab.copy(pending = null, foundNothing = true))
            if (_uiState.value.dialog?.tabId != tabId) _uiState.update { it.copy(notice = NOTHING_TO_TRANSLATE) }
        }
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
        val from = current?.from ?: Languages.find(tab?.page?.language, languages.from)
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
        // The engine loads a page that it has begun to translate again first
        val reloads = tab.page.requested != null
        if (reloads) reloading += tabId else reloading -= tabId
        setTab(tabId, tab.copy(pending = pair, downloads = downloads))
        translator.translate(tabId, pair) { accepted ->
            if (_uiState.value.tabs[tabId]?.pending != pair) return@translate
            if (!accepted) return@translate fail(tabId)
            // For some pages the engine says yes and does nothing, without a word
            scope.launch {
                delay(if (reloads) RELOAD_MILLIS else SILENCE_MILLIS)
                val now = _uiState.value.tabs[tabId] ?: return@launch
                if (now.pending != pair || now.page.requested != null) return@launch
                // With the dialog closed, the user may have left for another page during the reload
                if (reloads && _uiState.value.dialog?.tabId != tabId) settle(tabId) else fail(tabId)
            }
        }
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
        reloading -= tabId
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

    private fun listDownloaded() = translator.loadDownloaded { languages ->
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
        removal { removed ->
            if (!removed) _uiState.update { it.copy(notice = "That couldn't be removed. Try again.") }
            listDownloaded()
        }
    }

    private fun setTab(tabId: String, tab: TabTranslation) = _uiState.update { it.copy(tabs = it.tabs + (tabId to tab)) }

    private fun updateDialog(change: (TranslateDialogState) -> TranslateDialogState) =
        _uiState.update { it.copy(dialog = it.dialog?.let(change)) }

    private fun withoutConnection(message: String): String =
        if (network() == NetworkKind.OFFLINE) "$message You're offline." else "$message Try again."

    companion object {
        internal const val SILENCE_MILLIS = 5_000L

        /** The same where the page has to load again first. */
        internal const val RELOAD_MILLIS = 30_000L
        /** How long a page on screen may stay unchanged with the engine ready; slow devices take seconds. */
        internal const val QUIET_MILLIS = 30_000L
        internal const val NOTHING_TO_TRANSLATE = "There seems to be nothing to translate on this page."
        private const val OFFLINE_DOWNLOAD = "You're offline. Connect to the internet to download the languages, then try again."

        /** "about 23 MB": the engine's own estimate, to the megabyte. */
        fun sizeLabel(bytes: Long): String =
            if (bytes >= MEGABYTE) "about ${(bytes + MEGABYTE / 2) / MEGABYTE} MB" else "about ${ByteSizes.format(bytes)}"

        private const val MEGABYTE = 1024L * 1024L
    }
}
