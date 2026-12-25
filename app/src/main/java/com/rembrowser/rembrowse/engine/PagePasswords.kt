package com.rembrowser.rembrowse.engine

import android.os.SystemClock
import android.util.Log
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.SiteOrigins
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.Autocomplete.LoginEntry
import org.mozilla.geckoview.Autocomplete.LoginSaveOption
import org.mozilla.geckoview.Autocomplete.LoginSelectOption
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AutocompleteRequest
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptInstanceDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

private const val TAG = "PagePasswords"

/** A sign-in field of the page in [tabId] that the user is in. */
class LoginField internal constructor(
    val tabId: String,
    /** The site of the page, which is that of the field, too: a frame of another site gets nothing. */
    val origin: String
) {
    override fun toString() = "LoginField"
}

/** Sign-in forms on pages, and what the user has saved for them. Main thread only. */
interface PagePasswords {
    /** Off, the engine does nothing about sign-in forms, as when another app fills them in. */
    var isOn: Boolean

    /** Told when the user goes into a sign-in field, whether anything is saved for it or not. */
    var onFieldEntered: (LoginField) -> Unit

    /** Told when a field can't be filled in any more: the user left it, or the page is gone. */
    var onFieldLeft: (LoginField) -> Unit

    /**
     * Told what the user signed in with; the user name is empty where the page had none. With
     * [isChange] the form had the old password in it, too. Never of a private tab.
     */
    var onSignedIn: (tabId: String, login: LoginWithPassword, isChange: Boolean) -> Unit

    /** Told when a tab has closed. */
    var onTabClosed: (tabId: String) -> Unit

    /**
     * Puts [login], which the user chose, into the form [field] is in. False when the page isn't
     * there any more, or [login] belongs to another site: then nothing goes into it.
     */
    fun fillIn(field: LoginField, login: LoginWithPassword): Boolean

    /** The user wants nothing put into [field], or there is nothing. */
    fun close(field: LoginField)
}

/**
 * The engine's side of saved passwords: it keeps none, and learns none before the user has chosen
 * it for a field.
 *
 * The engine asks for a site's logins when a page with a sign-in form has loaded and hands them to
 * the page's process, long before anybody wants them. So it gets a [Placeholder] instead, the
 * same for sites with saved passwords and without: neither the engine nor a page can tell them
 * apart, and what is saved is only looked up once the user is in the field. The answer to that is
 * the login chosen, which is all the engine ever gets.
 *
 * Which site a field is on, the engine says in words that came from the page's process. A frame's
 * process that was taken over could name the page's site instead of its own. What it can't know is
 * that site's placeholder: the engine passes it on by the origin it knows itself
 * (`LoginManagerParent.origin`), to documents of that site only. So the placeholder is what counts.
 *
 * Everything the engine does here is in `GeckoViewAutocomplete.sys.mjs`, `LoginManagerParent` and
 * `LoginManagerChild`; docs/ARCHITECTURE.md goes through it.
 */
internal class GeckoPagePasswords(private val uptimeMillis: () -> Long = SystemClock::uptimeMillis) :
    PagePasswords, Autocomplete.StorageDelegate {

    override var isOn = false
    override var onFieldEntered: (LoginField) -> Unit = {}
    override var onFieldLeft: (LoginField) -> Unit = {}
    override var onSignedIn: (tabId: String, login: LoginWithPassword, isChange: Boolean) -> Unit = { _, _, _ -> }
    override var onTabClosed: (tabId: String) -> Unit = {}

    /** The site a tab is on, and those it was on just before. */
    private class Sites(var current: String?) {
        /** When the tab left each, in [uptimeMillis]. */
        val left = LinkedHashMap<String, Long>()
    }

    private val sites = HashMap<String, Sites>()

    private class OpenField(
        val field: LoginField,
        val page: TabPage,
        val request: AutocompleteRequest<LoginSelectOption>
    ) {
        val result = GeckoResult<PromptResponse>()
    }

    /** The field the user is in, by tab. */
    private val open = HashMap<String, OpenField>()

    /** What stands in for a site's logins in the engine: nobody else can know it, and it opens nothing. */
    private class Placeholder(val username: String, val password: String)

    private val placeholderKey = ByteArray(32).also(SecureRandom()::nextBytes)

    /** Made from the site, so that it needs no keeping: always the same one while the app runs. */
    private fun placeholderFor(origin: String): Placeholder {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(placeholderKey, "HmacSHA256")) }
        val hex = mac.doFinal(origin.toByteArray()).joinToString("") { "%02x".format(it) }
        return Placeholder(username = hex.take(32), password = hex.drop(32))
    }

    /** Has the engine ask here for logins, until [disconnect]. */
    fun connect(runtime: GeckoRuntime) {
        runtime.autocompleteStorageDelegate = this
    }

    /** Leaves alone what a browser opened since has set. */
    fun disconnect(runtime: GeckoRuntime) {
        if (runtime.autocompleteStorageDelegate === this) runtime.autocompleteStorageDelegate = null
    }

    fun onLocationChange(tabId: String, url: String?) {
        val origin = SiteOrigins.originOf(url)
        val tab = sites.getOrPut(tabId) { Sites(origin) }
        val previous = tab.current
        if (origin == previous) return
        tab.current = origin
        val now = uptimeMillis()
        tab.left.values.removeAll { now - it > SIGN_IN_MILLIS }
        if (previous != null) tab.left[previous] = now
        leave(tabId)
    }

    /** The page's process ended, and the field with it: the engine doesn't take it back. */
    fun onPageGone(tabId: String) = leave(tabId)

    fun forget(tabId: String) {
        leave(tabId)
        sites -= tabId
        onTabClosed(tabId)
    }

    /**
     * The engine asks for the logins of [domain] and all its subdomains. It gets one placeholder for
     * each of its sites that is open in a tab, and picks the one for the page's exact origin.
     */
    override fun onLoginFetch(domain: String): GeckoResult<Array<LoginEntry>> {
        if (!isOn) return GeckoResult.fromValue(emptyArray())
        val origins = sites.values.mapNotNullTo(LinkedHashSet()) { it.current }
            .filter { hostOf(it).let { host -> host == domain || host.endsWith(".$domain") } }
        return GeckoResult.fromValue(origins.map { it.toEntry(placeholderFor(it)) }.toTypedArray())
    }

    /** The engine asks for everything there is, for a page without a site: it gets nothing. */
    override fun onLoginFetch(): GeckoResult<Array<LoginEntry>> = GeckoResult.fromValue(emptyArray())

    private fun String.toEntry(placeholder: Placeholder) = entry(this, placeholder.username, placeholder.password)

    private fun entry(origin: String, username: String, password: String): LoginEntry = LoginEntry.Builder()
        .guid(placeholderFor(origin).username)
        .origin(origin)
        // Empty, it stands for a form that sends to any address; null, for no form at all
        .formActionOrigin("")
        .username(username)
        .password(password)
        .build()

    private fun hostOf(origin: String): String {
        val host = origin.substringAfter("://")
        return if (host.startsWith("[")) host.substringBefore("]") + "]" else host.substringBefore(":")
    }

    /**
     * The user went into a sign-in field, and the engine has the site's logins to choose from: the
     * placeholder, if it is the page's own site. The same answer comes for none saved, not wanted
     * and not allowed, and no page is told of it.
     */
    fun onLoginSelect(
        tabId: String,
        page: TabPage,
        request: AutocompleteRequest<LoginSelectOption>
    ): GeckoResult<PromptResponse> {
        // The engine keeps one field open for all tabs, and has closed the one before
        leave(tabId)
        val origin = page.originOnScreen
        if (!isOn || origin == null || !isFrom(origin, request.options)) return GeckoResult.fromValue(request.dismiss())
        val entered = OpenField(LoginField(tabId, origin), page, request)
        request.setDelegate(object : PromptInstanceDelegate {
            override fun onPromptDismiss(prompt: BasePrompt) {
                if (open[tabId] === entered) leave(tabId)
            }
        })
        open[tabId] = entered
        onFieldEntered(entered.field)
        return entered.result
    }

    private fun isFrom(origin: String, options: Array<LoginSelectOption>): Boolean {
        val password = placeholderFor(origin).password
        return options.any { it.value.password == password && SiteOrigins.originOf(it.value.origin) == origin }
    }

    /** The field of [tabId] is gone without an answer. */
    private fun leave(tabId: String) {
        val left = open.remove(tabId) ?: return
        answer(left) { left.request.dismiss() }
        onFieldLeft(left.field)
    }

    /** To the engine it makes no difference once it has called the question off, except that it lets go of it. */
    private fun answer(field: OpenField, response: () -> PromptResponse) {
        runCatching { field.result.complete(response()) }
            .onFailure { Log.w(TAG, "The field was answered already: ${it.javaClass.name}") }
    }

    override fun fillIn(field: LoginField, login: LoginWithPassword): Boolean {
        val chosenFor = open[field.tabId]?.takeIf { it.field === field } ?: return false
        open -= field.tabId
        // Looked at once more: time has passed since the field was entered
        val isThere = chosenFor.page.originOnScreen == field.origin && login.origin == field.origin
        answer(chosenFor) {
            if (isThere) {
                chosenFor.request.confirm(LoginSelectOption(entry(login.origin, login.username, login.password)))
            } else {
                chosenFor.request.dismiss()
            }
        }
        return isThere
    }

    override fun close(field: LoginField) {
        val closed = open[field.tabId]?.takeIf { it.field === field } ?: return
        open -= field.tabId
        answer(closed) { closed.request.dismiss() }
    }

    /**
     * A sign-in form was sent, or its page left with something typed into it. Whether to save that
     * is asked in RemBrowse's own time, so the engine's question is closed at once: nothing else
     * hangs on its answer.
     */
    fun onLoginSave(tabId: String, isPrivate: Boolean, request: AutocompleteRequest<LoginSaveOption>): GeckoResult<PromptResponse> {
        // The engine doesn't ask for private tabs either (see EngineConfig.LOGIN_PREFS)
        if (isOn && !isPrivate) request.options.firstOrNull()?.let { signedIn(tabId, it) }
        return GeckoResult.fromValue(request.dismiss())
    }

    private fun signedIn(tabId: String, submitted: LoginSaveOption) {
        val login = submitted.value
        // Something typed into a password field that looks like a card's number, or a password the
        // engine made up. And one with a realm was given to a server's own sign-in dialog, which is
        // no form on a page.
        if (submitted.hint != Autocomplete.SaveOption.Hint.NONE || login.httpRealm != null) return
        val origin = SiteOrigins.originOf(login.origin) ?: return
        if (!wasJustOn(tabId, origin)) return
        val placeholder = placeholderFor(origin)
        if (login.password == placeholder.password) return
        // A form with an old password and a new one, but no user name: the engine takes the only
        // login it knows of for the one that was changed
        val isChange = login.username == placeholder.username
        LoginWithPassword(origin, if (isChange) "" else login.username, login.password)
            .takeIf { it.isSavable }?.let { onSignedIn(tabId, it, isChange) }
    }

    /** Whether [origin] is the tab's site, or was until a moment ago: signing in often leads to another one. A frame's isn't. */
    private fun wasJustOn(tabId: String, origin: String): Boolean {
        val tab = sites[tabId] ?: return false
        val leftAt = tab.left[origin]
        return tab.current == origin || leftAt != null && uptimeMillis() - leftAt <= SIGN_IN_MILLIS
    }

    private companion object {
        /** How long after a page was left what it sent may still come. */
        const val SIGN_IN_MILLIS = 10_000L
    }
}
