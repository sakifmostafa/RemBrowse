package com.rembrowser.rembrowse.viewmodel

import android.os.SystemClock
import com.rembrowser.rembrowse.data.PasswordAccess
import com.rembrowser.rembrowse.data.PasswordSettings
import com.rembrowser.rembrowse.data.PasswordSettingsStore
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.engine.LoginField
import com.rembrowser.rembrowse.engine.PagePasswords
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.SaveOffer
import com.rembrowser.rembrowse.model.SavedLogin
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The saved logins to choose from for the sign-in field the user is in. */
data class LoginSuggestions(
    val field: LoginField,
    val logins: List<SavedLogin>,
    /** Which of [logins] the arrow keys have marked; -1 for none. */
    val marked: Int = -1
) {
    override fun toString() = "LoginSuggestions"
}

/** The question whether to save what the user signed in with. The password isn't in it. */
data class LoginOffer(
    /** Tells it from the one before it in the same tab. */
    val id: Int,
    val tabId: String,
    val origin: String,
    /** Empty when the page had none. */
    val username: String,
    val offer: SaveOffer,
    /** The password is a number of a few digits, as most codes are. */
    val isShortNumber: Boolean = false,
    /** The user has entered a number since, which is taken for a code: this isn't about that. */
    val isBeforeNumber: Boolean = false,
    /** How often saving it didn't work; it can be tried again. */
    val failures: Int = 0
) {
    val hasFailed: Boolean get() = failures > 0

    override fun toString() = "LoginOffer"
}

data class PasswordsUiState(
    val settings: PasswordSettings = PasswordSettings(),
    /** The device has an app that fills in passwords, as far as is known: until that is found out, there may be one. */
    val hasAutofillApp: Boolean = true,
    val suggestions: LoginSuggestions? = null,
    /** At most one question for each tab, by the tab's id. */
    val offers: Map<String, LoginOffer> = emptyMap(),
    val notice: String? = null
) {
    /** Whether RemBrowse does anything about sign-in forms, or leaves them to the autofill app. */
    val isOn: Boolean get() = !hasAutofillApp || settings.insteadOfAutofillApp

    /** Something of a saved login is on show, and must not be in the picture Android keeps for Recents. */
    val showsLogins: Boolean get() = suggestions != null || offers.isNotEmpty()
}

/**
 * Saved passwords on pages: what to choose from in a sign-in field, and the question whether to
 * save what the user signed in with. Settings → Passwords is [SavedPasswordsViewModel]. Main
 * thread only.
 *
 * With an autofill app on the device both would answer at once, since the engine asks Android and
 * RemBrowse without the one knowing of the other. So one of them does nothing: RemBrowse, unless
 * the user says otherwise in Settings, and then the app isn't told of pages any more (MainActivity).
 *
 * The password signed in with stays in here, and only as long as the question about it: until it is
 * answered, the tab closes or signs in to something else, or [OFFER_MILLIS] have passed.
 */
class PasswordsViewModel(
    private val pages: PagePasswords,
    private val store: PasswordStore,
    private val settingsStore: PasswordSettingsStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Time that goes on while the device sleeps. */
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime
) {
    private val _uiState = MutableStateFlow(PasswordsUiState(settings = settingsStore.load()))
    val uiState: StateFlow<PasswordsUiState> = _uiState.asStateFlow()

    /** The field last gone into, until it can't be filled in any more. */
    private var entered: LoginField? = null
    private var lookUp: Job? = null
    private var suggestedAt = 0L

    /** What the question of a tab is about, from the sign-in on. */
    private class SignIn(val login: LoginWithPassword, val at: Long) {
        var isBeforeNumber = false
        var job: Job? = null
    }

    private val signIns = HashMap<String, SignIn>()
    private var offerId = 0

    /** The question last answered, by its id. */
    private var answeredId: Int? = null

    /** What is still known of a sign-in once its question is settled: a code may follow it (see [isProbablyCode]). */
    private class Trace(val origin: String, val isShortNumber: Boolean, val at: Long)

    /** The last sign-in in each tab. */
    private val traces = HashMap<String, Trace>()

    /** What the user didn't want to save, in each tab: [fingerprint] and when. */
    private val refused = HashMap<String, MutableMap<String, Long>>()
    private val fingerprintKey = SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "HmacSHA256")

    private var hasSaidLost = false

    init {
        pages.onFieldEntered = ::onFieldEntered
        pages.onFieldLeft = ::onFieldLeft
        pages.onSignedIn = ::onSignedIn
        pages.onTabClosed = ::onTabClosed
        pages.isOn = _uiState.value.isOn
    }

    // Not cancelled half-way: a password the user wants saved is, though the window closes meanwhile
    private suspend fun <T> stored(ask: PasswordStore.() -> PasswordAccess<T>): PasswordAccess<T> =
        withContext(io + NonCancellable) { store.ask() }

    // Choosing

    private fun onFieldEntered(field: LoginField) {
        // Said to be left or not, the field before this one is
        dropSuggestions()
        entered = field
        lookUp = scope.launch {
            val saved = stored { loginsFor(field.origin) }
            if (saved == PasswordAccess.Lost) sayLost()
            val logins = (saved as? PasswordAccess.Done)?.value.orEmpty()
            if (logins.isEmpty()) return@launch pages.close(field)
            suggestedAt = elapsedMillis()
            _uiState.update { it.copy(suggestions = LoginSuggestions(field, logins.sortedBy { login -> login.username.lowercase() })) }
        }
    }

    private fun onFieldLeft(field: LoginField) {
        if (entered === field) dropSuggestions()
    }

    private fun dropSuggestions() {
        entered = null
        lookUp?.cancel()
        _uiState.update { it.copy(suggestions = null) }
    }

    /** The user chose [login] from the suggestions: the one way for a password to get into a page. */
    fun choose(login: SavedLogin) {
        val suggestions = _uiState.value.suggestions?.takeIf { login in it.logins } ?: return
        dropSuggestions()
        scope.launch {
            val opened = stored { withPassword(login.id) }
            val chosen = (opened as? PasswordAccess.Done)?.value
            if (chosen == null) pages.close(suggestions.field) else pages.fillIn(suggestions.field, chosen)
            if (opened !is PasswordAccess.Done) say("That password can't be opened just now. Try again.")
        }
    }

    /** Also before anything is suggested, while it is looked up. */
    fun closeSuggestions() {
        val field = entered ?: return
        dropSuggestions()
        pages.close(field)
    }

    /**
     * Whether the suggestions take a key pressed now. Not in the first moment, or a key meant for
     * the page could choose from what has only just come up. And a key that comes too early starts
     * that moment again, or one of several in a row would get through.
     */
    fun takesKey(): Boolean {
        if (_uiState.value.suggestions == null) return false
        val now = elapsedMillis()
        if (now - suggestedAt >= KEYS_WAIT_MILLIS) return true
        suggestedAt = now
        return false
    }

    /** Marks the next suggestion for the keyboard, or with a [step] of -1 the one before, round and round. */
    fun mark(step: Int) = _uiState.update { state ->
        val suggestions = state.suggestions ?: return@update state
        val count = suggestions.logins.size
        val next = if (suggestions.marked < 0 && step < 0) count - 1 else (suggestions.marked + step).mod(count)
        state.copy(suggestions = suggestions.copy(marked = next))
    }

    /** Chooses the marked one; false when none is. */
    fun chooseMarked(): Boolean {
        val marked = _uiState.value.suggestions?.run { logins.getOrNull(marked) } ?: return false
        choose(marked)
        return true
    }

    // Saving

    private fun onSignedIn(tabId: String, login: LoginWithPassword, isChange: Boolean) {
        val now = elapsedMillis()
        val before = traces[tabId]?.takeIf { now - it.at < OFFER_MILLIS }
        if (before != null && isProbablyCode(login, isChange, before)) return leaveOutNumber(tabId)
        traces[tabId] = Trace(login.origin, login.isShortNumber, now)
        if (!_uiState.value.settings.offerToSave) return
        if (signIns[tabId]?.login?.let { isSentAgain(it, login) } == true) return
        // Also when there is nothing to ask: a password that was mistyped is not to be saved any more
        drop(tabId)
        if (wasRefused(tabId, login)) return
        val signIn = SignIn(login, now)
        signIns[tabId] = signIn
        signIn.job = scope.launch {
            val offer = when (val answer = stored { offerFor(login) }) {
                is PasswordAccess.Done -> answer.value
                PasswordAccess.NotNow -> null
                PasswordAccess.Lost -> null.also { sayLost() }
            }
            if (offer != null) {
                ask(tabId, signIn, offer)
                delay(OFFER_MILLIS)
            }
            drop(tabId)
        }
    }

    /** The page may send the same thing twice, the second time without the user name. */
    private fun isSentAgain(first: LoginWithPassword, second: LoginWithPassword) =
        first == second.copy(username = second.username.ifEmpty { first.username })

    private fun ask(tabId: String, signIn: SignIn, offer: SaveOffer) {
        val login = signIn.login
        val question = LoginOffer(
            ++offerId, tabId, login.origin, login.username, offer, login.isShortNumber, signIn.isBeforeNumber
        )
        _uiState.update { it.copy(offers = it.offers + (tabId to question)) }
    }

    /**
     * Whether [login] is most likely the code that a site asks for after the password, often in a
     * field for passwords. The question about it would push the one about the password away.
     *
     * The engine can't tell the two apart, and may even add the user name to a code. So only a short
     * number is left out, soon after a password that was none, if it is for the same site or has no
     * user name. Anything else can be the password the user wants saved, after one that was mistyped
     * or forgotten.
     */
    private fun isProbablyCode(login: LoginWithPassword, isChange: Boolean, before: Trace): Boolean =
        login.isShortNumber && !before.isShortNumber &&
            (login.origin == before.origin || login.username.isEmpty() && !isChange)

    /** The number may have been the right password after all: an open question must not seem to be about it. */
    private fun leaveOutNumber(tabId: String) {
        signIns[tabId]?.isBeforeNumber = true
        _uiState.update { state ->
            val open = state.offers[tabId] ?: return@update state
            state.copy(offers = state.offers + (tabId to open.copy(isBeforeNumber = true)))
        }
    }

    /** Lets go of the question of [tabId] and of what it is about. */
    private fun drop(tabId: String) {
        signIns.remove(tabId)?.job?.cancel()
        _uiState.update { it.copy(offers = it.offers - tabId) }
    }

    private fun onTabClosed(tabId: String) {
        drop(tabId)
        refused -= tabId
        traces -= tabId
    }

    /**
     * The user wants it saved: in the place of [replaced] where the question named several logins,
     * or with none as another one.
     */
    fun save(offer: LoginOffer, replaced: SavedLogin? = null) = answer(offer, "Password saved.") { login ->
        save(login, replaced = (offer.offer as? SaveOffer.Update)?.login?.id ?: replaced?.id, asked = offer.offer)
    }

    /** The user is never to be asked for this site again. */
    fun neverSave(offer: LoginOffer) =
        answer(offer, "RemBrowse won't ask for this site again.") { login -> setNever(login.origin, true) }

    /** Does as the user answered [offer]. [change] returns another question if that one is out of date. */
    private fun answer(offer: LoginOffer, notice: String, change: PasswordStore.(LoginWithPassword) -> PasswordAccess<Any?>) {
        val signIn = signIns[offer.tabId]
        if (signIn == null || _uiState.value.offers[offer.tabId]?.id != offer.id) {
            // It went, or another took its place, just as the user answered. Or it was a second tap
            if (answeredId != offer.id) say(TOO_LATE)
            return
        }
        // The question goes at once and comes back if it didn't work, so it can't be answered twice
        answeredId = offer.id
        _uiState.update { it.copy(offers = it.offers - offer.tabId) }
        scope.launch {
            val done = stored { change(signIn.login) } as? PasswordAccess.Done
            val other = done?.value as? SaveOffer
            val isOpen = signIns[offer.tabId] === signIn
            when {
                done != null && other == null -> {
                    if (isOpen) drop(offer.tabId)
                    say(notice)
                }
                !isOpen -> say("The password couldn't be saved.")
                other != null -> ask(offer.tabId, signIn, other)
                else -> {
                    answeredId = null
                    _uiState.update { it.copy(offers = it.offers + (offer.tabId to offer.copy(failures = offer.failures + 1))) }
                }
            }
        }
    }

    fun notNow(offer: LoginOffer) {
        if (_uiState.value.offers[offer.tabId]?.id != offer.id) return
        signIns[offer.tabId]?.let { refused.getOrPut(offer.tabId) { HashMap() }[fingerprint(it.login)] = elapsedMillis() }
        drop(offer.tabId)
    }

    /** Whether the user has just said no to this: a sign-in can lead over several pages that send it again. */
    private fun wasRefused(tabId: String, login: LoginWithPassword): Boolean {
        val inTab = refused[tabId] ?: return false
        inTab.values.removeAll { elapsedMillis() - it >= OFFER_MILLIS }
        return fingerprint(login) in inTab
    }

    /** Tells a site's password from others without keeping it: nothing can be made of it without the key. */
    private fun fingerprint(login: LoginWithPassword): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(fingerprintKey) }
        val password = login.password.toByteArray()
        mac.update(login.origin.toByteArray())
        mac.update(0)
        mac.update(password)
        password.fill(0)
        return mac.doFinal().joinToString("") { "%02x".format(it) }
    }

    // Settings, and what the window sees

    fun setOfferToSave(offer: Boolean) {
        change(_uiState.value.settings.copy(offerToSave = offer))
        if (!offer) signIns.keys.toList().forEach(::drop)
    }

    fun setInsteadOfAutofillApp(instead: Boolean) = change(_uiState.value.settings.copy(insteadOfAutofillApp = instead))

    private fun change(settings: PasswordSettings) {
        settingsStore.save(settings)
        _uiState.update { it.copy(settings = settings) }
        switch()
    }

    fun setAutofillApp(isThere: Boolean) {
        if (_uiState.value.hasAutofillApp == isThere) return
        _uiState.update { it.copy(hasAutofillApp = isThere) }
        switch()
    }

    private fun switch() {
        val isOn = _uiState.value.isOn
        if (pages.isOn == isOn) return
        if (!isOn) {
            closeSuggestions()
            signIns.keys.toList().forEach(::drop)
        }
        pages.isOn = isOn
    }

    /** The timers stand still while the device sleeps, or Android has stopped RemBrowse in the background. */
    fun onWindowShown() {
        val now = elapsedMillis()
        signIns.filterValues { now - it.at >= OFFER_MILLIS }.keys.toList().forEach(::drop)
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }

    private fun say(notice: String) = _uiState.update { it.copy(notice = notice) }

    /** Once: every sign-in field would say it again. */
    private fun sayLost() {
        if (!hasSaidLost) say("Your saved passwords can't be opened any more. See Settings, Passwords.")
        hasSaidLost = true
    }

    private companion object {
        /** How long a question stays, and what it is about with it. */
        const val OFFER_MILLIS = 5 * 60_000L
        const val KEYS_WAIT_MILLIS = 500L
        const val TOO_LATE = "That was too late, so nothing was saved. RemBrowse will ask again the next time you sign in there."
    }
}
