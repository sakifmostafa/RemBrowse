package com.rembrowser.rembrowse.engine

import android.os.SystemClock
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.SiteOrigins
import com.rembrowser.rembrowse.util.UrlResolver
import org.json.JSONObject
import org.mozilla.geckoview.ArrivedPage
import org.mozilla.geckoview.GeckoSession.SessionState

/** A page that ends again this soon after it was brought back is left for the user to reload. */
private const val CRASH_LOOP_WINDOW_MS = 10_000L

/** How many addresses are remembered besides the state collected last. */
private const val MAX_RECENT = 10

/**
 * What is known about the page one tab is on, as opposed to one it was only sent to. An address
 * need not become a page: it may be a file to save, its site may never answer, or the page on
 * screen asks before it is left and the user stays. Two things go by the page really shown:
 *
 * - What the app says of the tab: its address, its title and its lock. Where the user sends the
 *   tab shows at once ([sentTo], [goes]), and gives way again when no page comes of it ([stopped],
 *   [stayed], [errorPageOverdue]). Where a page sends it shows once the page is there ([arrived]):
 *   shown before, it let a site have its own page under another site's address, by going to one
 *   that never answers.
 * - Where the tab goes on, in a new engine window, after the page's content process crashed or
 *   was killed for its memory ([comeBack], [goOnTo], [move]). The engine collects a state for
 *   that (the tab's history, and where the page was scrolled to), but up to ten seconds after a
 *   page has loaded. A page whose process ended sooner is not in it: by the state alone the tab
 *   went back to the page before, or to an empty one. The page shown is then loaded on top of
 *   that history.
 *
 * No session is used here, so the rules are tested on their own. Main thread only.
 */
internal class TabPage(private val uptimeMillis: () -> Long = SystemClock::uptimeMillis) {

    /** Where the user sent the tab last, or the page it arrived at since. */
    var target: String? = null
        private set

    /**
     * Whether the app shows [target] as the tab's address with nothing come of it yet: the page
     * on screen, if there is one, is another.
     */
    private var isSent = false

    /** Whether the tab was sent through its history, with Back or Forward. */
    private var isMove = false

    /** Counts where the tab was sent, to tell one time from the next. */
    private var sends = 0

    /** The page the engine reported last, in the window the tab has now; the start page is a blank one to it. */
    private var shown: String? = null

    /** The addresses reported last, in any window: a state with them in it comes later. */
    private val recent = LinkedHashSet<String>()

    /**
     * Whether the blank page shown is the app's start page. One a page went to by itself, or was
     * given as its new window, is not: that page can write on it, and stop what loads over it.
     */
    private var isStartPage = false

    /** The address the app has a title for: the one shown, or the one the tab was saved with. */
    private var named: String? = null

    /** The page the tab is on, or the one it was sent to while it has nothing to show. */
    val address: String?
        get() = shown.takeUnless { it == BrowserTab.NEW_TAB_URL } ?: target

    /** Whether the address the app shows is that of the page on screen: what that page says of itself belongs to it. */
    val isAtAddress: Boolean
        get() = !isSent || shown == target

    /** What the engine said last of the page shown: whether its connection is verified as secure. */
    private var isSaidSecure = false

    /** A page the tab has been on started loading, of another site and not by Back or Forward here. */
    private var mayBeBack = false

    /** The user pressed Back or Forward while the page shown was loading, and no page has come since. */
    private var mayBeLeft = false

    /** Whether a page is loading, the one shown or the next, as the engine has it. */
    private var isLoading = false

    /**
     * Whether the tab is loading now that the engine reported its address, for the app to show; null
     * when that says nothing of it. An error page is there at once, and so is a blank one.
     */
    var isLoadingOnArrival: Boolean? = null
        private set

    /**
     * Whether another page may be on screen than the one the engine reported last. It puts a page
     * it kept on screen at once, and says so only when that page's process gets to it. Where a
     * page itself goes back (`history.back()`) that can't be told from a page that starts to
     * load, and while the page left was loading the engine reports no start at all.
     */
    val isInDoubt: Boolean
        get() = mayBeBack || mayBeLeft

    /**
     * Whether the tab may be about to leave the page on screen: the user sent it elsewhere, or
     * another page is on its way. That page can still be used meanwhile, and stay after all.
     */
    val isMovingOn: Boolean
        get() = isSent || moves > 0 || coming != null || isInDoubt

    /**
     * The site of the page on screen, or null when that isn't certain or it is no web page. Not
     * [address], which can be where the tab is only on its way to: saved passwords go by this.
     */
    val originOnScreen: String?
        get() = if (isInDoubt || isGone) null else SiteOrigins.originOf(shown)

    /**
     * Whether the page on screen, or the first on its way, is one from the web. Unlike
     * [originOnScreen] this may be a page the tab is about to leave: the developer tools look into
     * whichever is there.
     */
    val isFromTheWeb: Boolean
        get() = !waitsForUser && !isErrorPage && SiteOrigins.originOf(address) != null

    /** Whether the page on screen is known to have come over a connection verified as secure. */
    val isSecure: Boolean
        get() = isSaidSecure && !isInDoubt

    /** Whether the page shown has others before it in the history. */
    var canGoBack = false

    /** Whether the page shown has others after it in the history, as it has after Back. */
    var canGoForward = false

    private enum class Coming { PAGE, BLANK_PAGE, FILE, ERROR_PAGE }

    /** What is on its way since a page started loading; null once it has come, or nothing will. */
    private var coming: Coming? = null

    /** Whether the page the engine reported last only says that its address couldn't be loaded. */
    private var isErrorPage = false

    /** Whether all there is of the page at the tab's address is that it couldn't be loaded. */
    val isOnErrorPage: Boolean
        get() = isErrorPage && isAtAddress

    /**
     * Whether the engine will say so when the next load starts. The load of an error page it had
     * kept for Back or Forward never ends for it, so of the next one it says only that it is about
     * to begin ([begins]), and then that its page is there, or that it ended.
     */
    var reportsNextStart = true
        private set

    /**
     * Whether [progress], in percent, is of a load that goes on, or ends. Once an error page the
     * engine had kept is painted, that counts as progress as well, but nothing more comes.
     */
    fun isProgress(progress: Int): Boolean = progress >= 100 || reportsNextStart

    /**
     * Whether the engine loads [url] only when it is told to do so past its cache. An error page has
     * the address that failed: sent there again with a # in it, the engine would just look for that
     * place in the error page.
     */
    fun needsFreshLoad(url: String): Boolean = isErrorPage && '#' in url

    /** How often the user pressed Back or Forward with no page started for it yet. */
    private var moves = 0

    /** Whether the user agreed to leave the page shown, which asked. */
    private var isLeaving = false

    /** The tab is new, and opens on [url]: as it was saved, or as a page asked for it ([byPage]). */
    fun opensOn(url: String, byPage: Boolean) {
        sentTo(url)
        isSent = !byPage
        named = url.takeUnless { byPage }
    }

    /** The user sent the tab to [url]. */
    fun sentTo(url: String) {
        target = url
        isSent = true
        isMove = false
        sends++
        moves = 0
        coming = null
        isLeaving = false
        mayBeLeft = false
        begins(url)
    }

    /** The engine is about to load [url], as it says of every load but those through the history. */
    fun begins(url: String) {
        // Where it says when that starts, too, that is soon enough: it may yet be refused
        if (!reportsNextStart) coming = pageComingFrom(url)
    }

    private fun pageComingFrom(url: String) = if (url == BrowserTab.NEW_TAB_URL) Coming.BLANK_PAGE else Coming.PAGE

    /** The user goes back (-1) or forward (1). Returns whether there is a page to go to. */
    fun goes(by: Int): Boolean {
        if (!(if (by < 0) canGoBack else canGoForward)) return false
        moves++
        if (isLoading) mayBeLeft = true
        return true
    }

    /**
     * A page started loading, from [url]. Returns whether that is where the user's Back or
     * Forward leads, to be shown as the tab's address from now on. The engine puts a page it
     * kept on screen at once then, and reports its address only when that page's process gets
     * to it: a page keeping its process busy stood under the address of the page left. (Which
     * page of the history it is, only the engine knows: it passes over those that added
     * themselves. One the page on screen loads meanwhile is not taken for it, unless the tab
     * has been there, too.)
     */
    fun started(url: String): Boolean {
        coming = pageComingFrom(url)
        isLoading = true
        if (!hasBeenAt(url)) return false
        if (moves == 0) {
            mayBeBack = SiteOrigins.originOf(url) != SiteOrigins.originOf(shown)
            return false
        }
        moves--
        mayBeLeft = false
        target = url
        isSent = true
        isMove = true
        sends++
        return true
    }

    private fun hasBeenAt(url: String): Boolean {
        val address = url.withoutUserInfo()
        return address in recent || state?.any { it.uri.withoutUserInfo() == address } == true
    }

    /** What came is a file to save (or one came for the page on screen: then the page still comes). */
    fun gotFile() {
        if (coming != null) coming = Coming.FILE
    }

    /**
     * An address failed to load. If it is the page that was coming, one that says so comes in its
     * place, but only after [stopped]. It may as well be a frame, or an address the engine refuses.
     */
    fun failed() {
        if (coming != null) coming = Coming.ERROR_PAGE
    }

    /** Whether the title the app has is that of the page at [url]. It isn't while that page is still to come. */
    fun isTitled(url: String): Boolean = url == named

    /** The user agreed to leave the page shown. */
    fun agreedToLeave() {
        isLeaving = true
    }

    /**
     * Whether the user has already agreed to leave the page shown, for one that failed to load.
     * The page saying so is a load of its own, so the engine asks the page shown again.
     */
    val isLeftForErrorPage: Boolean
        get() = isLeaving && coming == Coming.ERROR_PAGE

    /**
     * The engine reported [url] as the tab's address, and what is [there]. Returns whether that is
     * another page than the app knows, which has not said its title yet.
     */
    fun arrived(url: String, there: ArrivedPage): Boolean {
        val isNew = there != ArrivedPage.SAME
        // A window the engine opened itself, for a page that asked for one, is on a blank page
        // first, with the one it was opened for still to come. (For a window the app opened that
        // blank page is not reported here at all, see EngineWindow.)
        val isFirstOfWindow = shown == null && url == BrowserTab.NEW_TAB_URL && UrlResolver.isWebUrl(target.orEmpty())
        val isOtherSite = SiteOrigins.originOf(url) != SiteOrigins.originOf(named)
        isStartPage = isSent && !isMove && url == BrowserTab.NEW_TAB_URL && target == url
        val wasErrorPage = isErrorPage
        if (isNew) isErrorPage = there != ArrivedPage.NEW
        isLoadingOnArrival = when {
            isNew && (isErrorPage || url == BrowserTab.NEW_TAB_URL) -> false
            reportsNextStart -> null
            // An error page moves within itself only when its own address is asked for with another #
            else -> isNew
        }
        // Pressed twice, Back has a page yet to start when the first one comes
        if (!isSent || !isMove) moves = 0
        shown = url
        if (!isFirstOfWindow) target = url
        isSent = false
        recent -= url
        recent += url
        if (recent.size > MAX_RECENT) recent -= recent.first()
        // Where only loading it again failed, the title is still that of the page at the address
        val isAnother = isNew && (url != named || wasErrorPage && !isErrorPage)
        named = url
        mayBeBack = false
        // The page still there can move within itself while the next one is on its way
        if (isNew || !reportsNextStart) coming = null
        if (isNew) {
            // It says so next. What it said is kept until then where it is only loaded again
            if (isOtherSite || isErrorPage != wasErrorPage) isSaidSecure = false
            isLeaving = false
            mayBeLeft = false
            reportsNextStart = there != ArrivedPage.KEPT_ERROR
        }
        return isAnother
    }

    /** The engine reported whether the page shown is secure, as it does right after the address of every new one. */
    fun secured(isSecure: Boolean) {
        isSaidSecure = isSecure
    }

    /**
     * Loading ended. Returns the page the tab is still on when no page came of it and the user had
     * sent the tab elsewhere, so that the app says so again. That is the start page for a tab with
     * nothing to show that got a file: with the file's address it asked for the file again at
     * every start of the app. Otherwise such a tab keeps the address, to be tried again. And it is
     * the start page for a tab sent there before its first page came: the engine never reports a
     * window's first address when that is a blank page.
     */
    fun stopped(): String? {
        isLoading = false
        // The end of a load comes before the engine changes the page, and then the start of Back is
        // reported, or after the page it changed to has said its address
        mayBeBack = false
        mayBeLeft = false
        if (!reportsNextStart) {
            // The load that ended is one whose start it didn't report, that of Back maybe
            reportsNextStart = true
            moves = 0
        }
        val expected = coming
        if (expected == null || expected == Coming.ERROR_PAGE) return null
        coming = null
        val isUnreported = expected == Coming.BLANK_PAGE && shown == null && target == BrowserTab.NEW_TAB_URL
        val gotOnlyFile = expected == Coming.FILE && hasNothingToShow && target != BrowserTab.NEW_TAB_URL
        if (!isUnreported && !gotOnlyFile) return stillThere()
        target = BrowserTab.NEW_TAB_URL
        arrived(BrowserTab.NEW_TAB_URL, ArrivedPage.NEW)
        return target
    }

    /** The user was asked whether to leave the page shown, and stays. Returns that page as [stopped] does. */
    fun stayed(): String? {
        moves = 0
        mayBeLeft = false
        return stillThere()
    }

    /**
     * Set once loading ended with a failure, while the page that says so is on its way: to be
     * handed to [errorPageOverdue] when that has had time to come.
     */
    val awaitedErrorPage: Int?
        get() = sends.takeIf { coming == Coming.ERROR_PAGE }

    /**
     * No page came of the failure [awaited]: the page shown made it up, by asking for something
     * that fails while the address the user gave was loading, and stopped that. Returns the page
     * the tab is still on, as [stopped] does, unless one came or the user sent it elsewhere since.
     */
    fun errorPageOverdue(awaited: Int): String? = if (awaited == sends) stillThere() else null

    /**
     * The tab doesn't go where the user sent it. Returns the page it is still on, or null when
     * the user has not sent it anywhere, or it has nothing to show.
     */
    private fun stillThere(): String? {
        isLeaving = false
        if (!isSent || hasNothingToShow) return null
        isSent = false
        target = shown
        return shown
    }

    /** No page came yet, or only the start page, which the app draws itself. */
    private val hasNothingToShow: Boolean
        get() = shown == null || isStartPage

    /** What a new window starts from: a state, an address to load on top of it, or both. */
    class Start(val state: SessionState?, val address: String?)

    /** The state the engine collected last. */
    private var state: SessionState? = null

    /** True from the end of the page's process until the tab goes on in a new window. */
    var isGone = false
        private set

    /**
     * True for a page whose process ended again soon after it was brought back: it would go on
     * like that, so it stays gone until the user reloads it or goes elsewhere.
     */
    var waitsForUser = false
        private set

    private var broughtBackAt: Long? = null

    /**
     * The engine collected [state]. One with nothing but a blank page is from a window whose page
     * is still to come, unless the tab is on a blank page; it would replace the tab's history.
     */
    fun collected(state: SessionState) {
        val address = address
        val isBlank = address.isNullOrBlank() || address == BrowserTab.NEW_TAB_URL
        if (state.isEmpty() || !isBlank && state.all { it.uri == BrowserTab.NEW_TAB_URL }) return
        this.state = state
    }

    /** The page's process ended, with the page [onScreen] or not. */
    fun processEnded(onScreen: Boolean) {
        val broughtBackAt = broughtBackAt
        isGone = true
        waitsForUser = onScreen && broughtBackAt != null && uptimeMillis() - broughtBackAt < CRASH_LOOP_WINDOW_MS
    }

    /** Brings the page back. */
    fun comeBack(): Start {
        broughtBackAt = uptimeMillis()
        val state = state ?: return start(null, address)
        val place = placeIn(state)
        return if (place > state.current) start(state.at(state.current, withPage = false), address) else start(state.at(place), null)
    }

    /** Goes on to [url] instead, with the tab's history behind it. */
    fun goOnTo(url: String): Start {
        val state = state ?: return start(null, url)
        return if (state.isAt(state.current, url)) start(state, null) else start(state.at(state.current, withPage = false), url)
    }

    /** Goes [by] one page back (-1) or forward (1) instead; null when no such page is known. */
    fun move(by: Int): Start? {
        val state = state ?: return null
        val place = placeIn(state)
        // Nothing comes after a page the engine had not collected yet
        val last = if (place > state.current) state.current else state.lastIndex
        val to = place + by
        return if (to in 0..last) start(state.at(to), null).also { moves = 1 } else null
    }

    private fun start(state: SessionState?, address: String?): Start {
        isGone = false
        waitsForUser = false
        // The pages kept went with the window before
        isErrorPage = false
        reportsNextStart = true
        // What the new window was opened for, to tell it from the blank page it is on first
        sentTo(address ?: state?.getOrNull(state.current)?.uri ?: target.orEmpty())
        shown = null
        this.state = state
        return Start(state, address?.takeUnless { it.isBlank() })
    }

    /** Where the page is in the history of [state]: one after the page collected when that isn't it. */
    private fun placeIn(state: SessionState): Int {
        val address = address
        return when {
            address.isNullOrBlank() || state.isAt(state.current, address) -> state.current
            // Gone back since
            canGoForward && state.isAt(state.current - 1, address) -> state.current - 1
            else -> state.current + 1
        }
    }
}

private val SessionState.current: Int
    get() = currentIndex.coerceIn(0, lastIndex)

private fun SessionState.isAt(index: Int, url: String): Boolean =
    getOrNull(index)?.uri?.withoutUserInfo() == url.withoutUserInfo()

/**
 * This state with the page at [index] as the current one. Only the history is kept of it for
 * another page than its own ([withPage] false, or another [index]): the engine would scroll that
 * one to where this state's own page was.
 */
private fun SessionState.at(index: Int, withPage: Boolean = true): SessionState {
    if (withPage && index == current) return this
    val history = toString()?.let { JSONObject(it).optJSONObject("history") } ?: return this
    // The engine counts from 1
    return SessionState.fromString(JSONObject().put("history", history.put("index", index + 1)).toString()) ?: this
}

/** A backslash ends the site of a web address as a slash does. */
private val USER_INFO = Regex("^([a-z][a-z0-9+.-]*://)[^/?#\\\\]*@", RegexOption.IGNORE_CASE)

/** The engine keeps a name and password in an address in the history, but reports it without them. */
internal fun String.withoutUserInfo(): String = if ('@' in this) replaceFirst(USER_INFO, "$1") else this
