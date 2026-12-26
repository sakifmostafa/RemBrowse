package com.rembrowser.rembrowse.engine

import android.util.Log
import org.mozilla.gecko.util.DebugConfig
import java.io.File

/**
 * Engine preferences that GeckoView has no setter for. They are handed over in the startup
 * configuration file GeckoView reads (`GeckoRuntimeSettings.Builder.configFilePath`), whose
 * `prefs` become default preference values before the engine starts.
 *
 * Eighteen preferences:
 *
 * **Translations off** ([TRANSLATIONS_PREF]) while the user has turned offering them off. On, as
 * GeckoView has it, the engine detects the language of every page, and for that fetches the list
 * of languages from Mozilla at the first one (`TranslationsParent.#createLangTags`). Opening
 * Translate page turns it on ([GeckoPageTranslator.wake]).
 *
 * **No statistics are sent** ([TELEMETRY_UPLOAD_PREF] off), on every device. The engine counts
 * things for Mozilla, translations and their languages among them. Without a value the preference
 * counts as off already; set here, that doesn't hang on the engine's default.
 *
 * **Paused media keeps its controls** ([MEDIA_CONTROL_TIMER_PREF] off), on every device. The engine
 * counts media that has been paused for a minute as over, and the notification would lose its Play
 * button then. `MediaPlayback` takes the controls away itself, after five minutes.
 *
 * **Passwords stay with their site** ([LOGIN_PREFS], five of them, off), on every device. The engine
 * would otherwise look for logins beyond the page's exact site (those saved for http on its https
 * pages, and those of its other subdomains), suggest passwords of its own making, which GeckoView
 * can't save, and catch what is typed into sign-in forms in private tabs. And it would keep a list,
 * unsealed and for a month, of the sites that were signed in to: it starts that along with a storage
 * delegate for logins (`GeckoViewStartup.sys.mjs`), only to pick which sites get a process of their
 * own, which here all do. See [GeckoPagePasswords].
 *
 * **What is typed into forms isn't kept** ([FORM_HISTORY_PREF] off), on every device. The engine
 * notes the text fields of every form that is sent (no passwords, card numbers or private tabs),
 * unsealed and for half a year, to suggest them the next time. GeckoView can't show those
 * suggestions, so it would all be kept for nothing. [deleteFormHistory] deletes what is there.
 *
 * **Addresses of pages stay out of Android's log** ([DUMP_PREF] off), on every device (see the
 * preference).
 *
 * **Nothing over http before the user agrees** ([HTTP_BACKGROUND_REQUEST_PREF] off), on every
 * device. It matters with secure connections only (see the preference).
 *
 * **Servers that wait for room** ([HTTP2_WINDOW_PREF] as desktop Firefox has it), on every device.
 * Over HTTP/2 a browser says how much of an answer a server may send before it is asked for more.
 * GeckoView says 32 KB, desktop Firefox 128 KB. Some servers don't send anything until their first
 * piece fits as a whole, and take no notice of the engine making more room right after its request:
 * with 32 KB their pages load forever. Seen on an emulator with the site from Mozilla bug 2106319:
 * still blank after 20 seconds with 32 KB, there with 128 KB. Firefox 163 takes GeckoView's own
 * value out; from then on this can go.
 *
 * **Back goes to the previous page** ([REQUIRE_INTERACTION_PREF] off), on every device. Gecko's
 * Back skips entries it didn't see the user interact with, and on single-page sites it misses
 * some the user did use (Back from a post on X left the site instead of showing the feed).
 *
 * **A show-password button** ([REVEAL_PASSWORD_PREF] on), on every device. Gecko can draw an eye
 * button at the end of a page's password field that shows what was typed, as Chrome on Android
 * and Firefox's own Android browser offer; GeckoView leaves it off.
 *
 * **A page can't take the focus from another pane** ([DISABLE_WINDOW_FLIP_PREF] on), on every
 * device. Desktop Firefox sets it; GeckoView leaves it off. Up to 161 the engine refused a page's
 * `window.focus()` whenever its session didn't have the focus; since 162 it refuses only a page
 * that is not on screen (`GeckoViewContent.sys.mjs`, `framefocusrequested`). In a split view every
 * pane is on screen, so a page in one could take the engine's focus from the page being typed in:
 * seen on an emulator with a page that calls `window.focus()` every 4 seconds, where each call
 * took the caret out of the other pane's field and the next letter typed was lost.
 *
 * **Background tabs keep running** ([SUSPEND_INACTIVE_PREF] off), on every device. Gecko on
 * Android (only there; desktop Firefox has it off) suspends a background tab's page outright:
 * its timers stop, and its own workers' replies are held until it is shown again
 * (`nsGlobalWindowInner::Suspend`). Sites that share one connection between their tabs depend
 * on the background tab answering: Telegram Web A keeps its connection, in a worker, in the
 * first tab opened, and the other tabs ask that tab for everything over a `BroadcastChannel`.
 * With that tab in the background, the tab on screen waited forever (a chat that never
 * loaded). Measured on an emulator with a page that does the same: suspended, none of 54
 * requests from the tab on screen were answered; off, all 75 were, within 3 ms. Off, a
 * background page's own timers still fire at most once a second (`TimeoutManager`), but its
 * workers and network are not slowed. Playing media was never suspended. The process
 * priority of a background tab, and so when Android may kill it, is unchanged. With RemBrowse
 * minimised, its pages keep running the same way while it is the last app used; once other apps
 * are used Android caches it and freezes all its processes (seen on the emulator: Android 16,
 * `use_freezer=true`).
 *
 * **Desktop viewport width** ([DESKTOP_WIDTH_PREF]), on large screens only. A tab that asks
 * for desktop sites gets Gecko's "desktop mode" viewport, whose width is
 * `max(width of the view, browser.viewport.desktopWidth)`; the page is then scaled to fit the
 * view. With Gecko's default of 980 CSS px that is right for a phone, but in a split-view pane
 * narrower than 980 px every page is laid out 980 px wide and shrunk, so its text becomes
 * small. Lowering the preference makes the viewport follow the pane's real width, which is
 * what a desktop browser does when its window is narrow: the page reflows at normal size.
 * Panes wider than 980 px already used their own width and are unaffected.
 *
 * **A fine pointer that can hover** ([POINTER_PREF]), when a mouse or touchpad is connected
 * (see [PointerDevices]: a device that is also a touchscreen or a stylus doesn't count).
 * Gecko on Android reports the primary pointer as coarse whenever a touchscreen exists, even
 * with a touchpad (`nsLookAndFeel.cpp`: any coarse device makes the primary pointer coarse), so a
 * Googlebook's pages saw `(pointer: coarse)` and `(hover: none)` where Chrome on the same device
 * reports fine and hover. Sites take that as a phone or tablet, and some change behaviour (a
 * chat box whose Enter starts a new line instead of sending). Only these media queries change:
 * touch events, `ontouchstart` and `maxTouchPoints` stay as they are, so the touchscreen works.
 * Read at startup, so a mouse connected later counts from the next start.
 *
 * (Checked against `Document::GetViewportInfo`, `nsXPLookAndFeel.cpp`, `nsLookAndFeel.cpp` and
 * `Preferences.cpp` in Firefox 161.)
 */
internal object EngineConfig {
    private const val TAG = "EngineConfig"

    const val DESKTOP_WIDTH_PREF = "browser.viewport.desktopWidth"

    /** Overrides the primary pointer's capabilities for the `pointer` and `hover` media queries. */
    const val POINTER_PREF = "ui.primaryPointerCapabilities"

    /** Gecko's pointer capability bits (LookAndFeel.h): fine, and able to hover. */
    const val FINE_POINTER_WITH_HOVER = 2 or 4

    /** Gecko's page translation, and with it the detection of every page's language (see above). */
    const val TRANSLATIONS_PREF = "browser.translations.enable"

    /** Whether the engine may send what it counts to Mozilla (see above). */
    const val TELEMETRY_UPLOAD_PREF = "datareporting.healthreport.uploadEnabled"

    /**
     * With secure connections only, Gecko asks a server whose https is slow for `/` over http
     * after a few seconds, to show its error page sooner (on by default). Off: nothing is sent
     * over http before the user has agreed, and a server that never answers takes the usual
     * connection timeout to be given up on.
     */
    const val HTTP_BACKGROUND_REQUEST_PREF = "dom.security.https_only_mode_send_http_background_request"

    /**
     * Gecko's Back skips history entries it hasn't seen the user interact with (on by default).
     * It notes one interaction per entry from mouse, touch and key events, and on single-page
     * sites that change address without reloading (X) it misses entries the user did use: Back
     * from a post skipped X's home feed and left the site. Off, Back and the Back arrow go to
     * the previous entry, whatever it is; a site that piles up entries can take an extra Back.
     */
    const val REQUIRE_INTERACTION_PREF = "browser.navigation.requireUserInteraction"

    /**
     * How much of an answer a server may send over HTTP/2 before the engine asks for more, in bytes
     * (`Http2Session::SendHello` sends it as `SETTINGS_INITIAL_WINDOW_SIZE`; see above). The name is
     * from server push, which the engine no longer has.
     */
    const val HTTP2_WINDOW_PREF = "network.http.http2.push-allowance"

    /** Desktop Firefox's value (`StaticPrefList.yaml`). */
    const val DESKTOP_HTTP2_WINDOW = 128 * 1024

    /** Whether the engine drops media from its controls once it has been paused for a minute (see above). */
    const val MEDIA_CONTROL_TIMER_PREF = "media.mediacontrol.stopcontrol.timer"

    /** What the engine is not to do with sign-in forms (all on by default; see above). */
    val LOGIN_PREFS = listOf(
        "signon.schemeUpgrades",
        "signon.includeOtherSubdomainsInLookup",
        "signon.generation.enabled",
        "signon.privateBrowsingCapture.enabled",
        "fission.highValue.login.monitor"
    )

    /** Whether the engine keeps what is sent in the text fields of forms (on by default; see above). */
    const val FORM_HISTORY_PREF = "browser.formfill.enable"

    /**
     * Whether scripts, the engine's own ones as well, may write to Android's log with `dump()`. On in
     * GeckoView, and some write the page's address; the engine has no setting of its own for it.
     */
    const val DUMP_PREF = "browser.dom.window.dump.enabled"

    /** Gecko on Android suspends every background tab outright (on by default; see above). */
    const val SUSPEND_INACTIVE_PREF = "dom.suspend_inactive.enabled"

    /** The eye button in a page's password fields that shows the password (off in GeckoView). */
    const val REVEAL_PASSWORD_PREF = "layout.forms.reveal-password-button.enabled"

    /** Whether a page's script is kept from raising its own window with `window.focus()` (see above). */
    const val DISABLE_WINDOW_FLIP_PREF = "dom.disable_window_flip"

    /** Gecko's own default: a desktop layout, shrunk to fit whatever is narrower. */
    const val GECKO_DESKTOP_WIDTH = 980

    /**
     * The narrowest a page is laid out on a large screen. Any pane wider than this shows pages
     * at their natural size; only a pane narrower still falls back to shrinking.
     */
    const val MIN_PANE_LAYOUT_WIDTH = 320

    /** Smallest screen width, in dp, from which a device is treated as a tablet or laptop. */
    const val LARGE_SCREEN_DP = 600

    private const val FILE_NAME = "geckoview-config.yaml"

    /** In the engine's profile: the database, what SQLite keeps beside it, and the engine's copy of a damaged one. */
    private val FORM_HISTORY_FILES = listOf("", "-wal", "-shm", "-journal", ".corrupt").map { "formhistory.sqlite$it" }

    /**
     * The desktop viewport width to use on a device whose smallest screen side is
     * [smallestScreenWidthDp]. Phones keep Gecko's default: there, asking for the desktop site
     * means wanting the wide layout fitted to the screen.
     */
    fun desktopViewportWidth(smallestScreenWidthDp: Int): Int =
        if (isPhone(smallestScreenWidthDp)) GECKO_DESKTOP_WIDTH else MIN_PANE_LAYOUT_WIDTH

    /** Whether a device whose smallest screen side is [smallestScreenWidthDp] is a phone (below [LARGE_SCREEN_DP]). */
    fun isPhone(smallestScreenWidthDp: Int): Boolean = smallestScreenWidthDp < LARGE_SCREEN_DP

    /**
     * What RemBrowse sets on a device whose smallest screen side is [smallestScreenWidthDp], with
     * or without a mouse or touchpad connected ([hasMouseOrTouchpad]), and with translating pages
     * offered or not ([offerTranslations]).
     */
    fun prefsFor(
        smallestScreenWidthDp: Int,
        hasMouseOrTouchpad: Boolean = false,
        offerTranslations: Boolean = true
    ): Map<String, Any> = buildMap {
        if (!offerTranslations) put(TRANSLATIONS_PREF, false)
        put(TELEMETRY_UPLOAD_PREF, false)
        put(MEDIA_CONTROL_TIMER_PREF, false)
        LOGIN_PREFS.forEach { put(it, false) }
        put(FORM_HISTORY_PREF, false)
        put(DUMP_PREF, false)
        put(HTTP_BACKGROUND_REQUEST_PREF, false)
        put(HTTP2_WINDOW_PREF, DESKTOP_HTTP2_WINDOW)
        put(REQUIRE_INTERACTION_PREF, false)
        put(SUSPEND_INACTIVE_PREF, false)
        put(REVEAL_PASSWORD_PREF, true)
        put(DISABLE_WINDOW_FLIP_PREF, true)
        val width = desktopViewportWidth(smallestScreenWidthDp)
        if (width != GECKO_DESKTOP_WIDTH) put(DESKTOP_WIDTH_PREF, width)
        if (hasMouseOrTouchpad) put(POINTER_PREF, FINE_POINTER_WITH_HOVER)
    }

    /** The configuration file's text for [prefs], whose values are numbers or true/false. */
    fun yaml(prefs: Map<String, Any>): String = buildString {
        append("# Written by RemBrowse at every start. Edits are overwritten.\n")
        append("prefs:\n")
        prefs.forEach { (name, value) ->
            require(value is Int || value is Boolean) { "$name: only numbers and true/false are written" }
            append("  ").append(name).append(": ").append(value).append('\n')
        }
    }

    /**
     * Writes the configuration file into [directory] and returns its path for
     * `configFilePath`, or null when the engine should start without one because the file
     * could not be written and read back.
     *
     * The file is read back with [readPrefs], the engine's own parser, before its path is
     * returned. If that fails for any reason the engine is started without the file, which
     * only costs the override; it is never given a file it would choke on at startup.
     */
    fun prepare(
        directory: File,
        smallestScreenWidthDp: Int,
        hasMouseOrTouchpad: Boolean = false,
        offerTranslations: Boolean = true,
        readPrefs: (File) -> Map<String, Any?>? = ::readWithEngineParser
    ): String? {
        val file = File(directory, FILE_NAME)
        val prefs = prefsFor(smallestScreenWidthDp, hasMouseOrTouchpad, offerTranslations)
        return try {
            directory.mkdirs()
            file.writeText(yaml(prefs))
            // Any failure here, including an Error from the parser, is caught below
            val readBack = readPrefs(file)
            if (readBack != null && prefs.all { (name, value) -> readBack[name] == value }) {
                file.absolutePath
            } else {
                Log.w(TAG, "Engine configuration did not read back as written; starting without it")
                file.delete()
                null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't prepare the engine configuration; starting without it", t)
            runCatching { file.delete() }
            null
        }
    }

    /**
     * Deletes what the engine noted of forms while [FORM_HISTORY_PREF] was still on, up to 0.17.0.
     * Only before the engine starts, which can have the file open. [filesDir] is the app's.
     */
    fun deleteFormHistory(filesDir: File) {
        val profiles = File(filesDir, "mozilla").listFiles().orEmpty()
        profiles.forEach { profile -> FORM_HISTORY_FILES.forEach { File(profile, it).delete() } }
    }

    /** Parses [file] exactly as GeckoView will, and returns the preferences it found. */
    fun readWithEngineParser(file: File): Map<String, Any?>? =
        DebugConfig.fromFile(file).mergeIntoPrefs(null)
}
