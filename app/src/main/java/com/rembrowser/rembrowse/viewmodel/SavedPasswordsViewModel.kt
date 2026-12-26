package com.rembrowser.rembrowse.viewmodel

import android.net.Uri
import android.os.SystemClock
import com.rembrowser.rembrowse.data.LoginEdit
import com.rembrowser.rembrowse.data.PasswordAccess
import com.rembrowser.rembrowse.data.PasswordClipboard
import com.rembrowser.rembrowse.data.PasswordFiles
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.model.ImportCounts
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PasswordCsv
import com.rembrowser.rembrowse.model.PasswordList
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.model.SiteOrigins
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

/** The device's own screen lock, asked for over the window as on the lock screen. */
interface ScreenLock {
    /** Whether there is one: a PIN, a pattern or a password. */
    val isSet: Boolean

    /**
     * Tells [onResult] whether it was the right finger, face or PIN: false, too, when the user went
     * back. Nothing may wait for it: Android doesn't always answer. [detail] stands below the [title].
     */
    fun ask(title: String, detail: String? = null, onResult: (Boolean) -> Unit)
}

/** A password on show. */
class ShownPassword(val password: String) {
    override fun toString() = "ShownPassword"
}

data class SavedPasswordsUiState(
    /** Without the passwords, by site and user name; null until it has been read. */
    val list: PasswordList? = null,
    /** What is saved can't be opened: not just now, or never again. */
    val problem: PasswordAccess<Nothing>? = null,
    /** The login whose dialog is open. */
    val opened: SavedLogin? = null,
    val shown: ShownPassword? = null,
    val isEditing: Boolean = false,
    /** What would come of the file chosen for an import; the user has not said yes yet. */
    val importPreview: ImportCounts? = null,
    /** The user wanted something that needs a screen lock, and the device has none. */
    val needsScreenLock: Boolean = false,
    /** What came of the last thing asked for. */
    val message: String? = null,
    /** How often something was said, since the same [message] can come again. */
    val said: Int = 0,
    /** The list is on screen, and must not be in the picture Android keeps for Recents. */
    val isOnScreen: Boolean = false
)

/**
 * Settings → Passwords: what is saved, and changing, importing and exporting it. Passwords on
 * pages are [PasswordsViewModel]'s. Main thread only.
 *
 * Whoever holds the device can see for which sites there are passwords, but to see, copy or change
 * one, or to export them, it takes the screen lock. That holds for [UNLOCKED_MILLIS], and ends
 * when RemBrowse leaves the screen ([onWindowGone]).
 */
class SavedPasswordsViewModel(
    private val store: PasswordStore,
    private val lock: ScreenLock,
    private val clipboard: PasswordClipboard,
    private val files: PasswordFiles,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime
) {
    private val _uiState = MutableStateFlow(SavedPasswordsUiState())
    val uiState: StateFlow<SavedPasswordsUiState> = _uiState.asStateFlow()

    private var places = 0
    private var watching: Job? = null
    private var unlockedAt: Long? = null
    private var relock: Job? = null

    /** What was read from a file, until the user says whether it is to be saved. */
    private var toImport: List<LoginWithPassword>? = null

    private suspend fun <T> stored(ask: PasswordStore.() -> PasswordAccess<T>): PasswordAccess<T> =
        withContext(io + NonCancellable) { store.ask() }

    /**
     * Each place that shows the list says when it comes and goes: a split window can have two. It is
     * read when the first comes, and again with each change.
     */
    fun setOnScreen(isOnScreen: Boolean) {
        places += if (isOnScreen) 1 else -1
        if (isOnScreen && places == 1) {
            _uiState.update { it.copy(isOnScreen = true) }
            watching = scope.launch { store.changes.collect { read() } }
        } else if (places == 0) {
            watching?.cancel()
            toImport = null
            _uiState.value = SavedPasswordsUiState()
        }
    }

    /** Tries once more, after the list couldn't be opened. */
    fun retry() {
        scope.launch { read() }
    }

    private suspend fun read() {
        val list = stored { list() }
        _uiState.update { state ->
            if (!state.isOnScreen) return@update state
            if (list !is PasswordAccess.Done) {
                return@update SavedPasswordsUiState(
                    problem = if (list == PasswordAccess.Lost) PasswordAccess.Lost else PasswordAccess.NotNow,
                    message = state.message,
                    isOnScreen = true
                )
            }
            val logins = list.value.logins.sortedWith(compareBy({ nameForSorting(it.origin) }, { it.username.lowercase() }))
            val never = list.value.neverSites.sortedBy(::nameForSorting)
            // Changed or deleted from elsewhere, the open one changes or goes with it
            val opened = state.opened?.let { open -> logins.firstOrNull { it.id == open.id } }
            state.copy(
                list = PasswordList(logins, never),
                problem = null,
                opened = opened,
                // Without a date it may be another password by now
                shown = state.shown.takeIf { opened?.changedMillis != null && opened.changedMillis == state.opened?.changedMillis },
                isEditing = state.isEditing && opened != null
            )
        }
    }

    private fun nameForSorting(origin: String) = SiteOrigins.displayHost(origin).removePrefix("www.")

    // The screen lock

    /** Does [action] once the screen lock is open, now or since a moment ago; [onRefused] when it isn't. */
    private fun unlocked(title: String, onRefused: () -> Unit = {}, action: suspend () -> Unit) {
        val openedAt = unlockedAt
        when {
            openedAt != null && elapsedMillis() - openedAt < UNLOCKED_MILLIS -> scope.launch { action() }
            !checkScreenLock() -> onRefused()
            else -> lock.ask(title) { isOpen ->
                if (!isOpen) return@ask onRefused()
                unlockedAt = elapsedMillis()
                relock?.cancel()
                relock = scope.launch {
                    delay(UNLOCKED_MILLIS)
                    lockAgain()
                }
                scope.launch { action() }
            }
        }
    }

    /** Whether there is a screen lock to ask for; if not, the user is told that it takes one. */
    fun checkScreenLock(): Boolean {
        if (!lock.isSet) _uiState.update { it.copy(needsScreenLock = true) }
        return lock.isSet
    }

    private fun lockAgain() {
        unlockedAt = null
        relock?.cancel()
        _uiState.update { it.copy(shown = null) }
    }

    /** RemBrowse left the screen: whoever comes back to it has to open the lock again. */
    fun onWindowGone() {
        lockAgain()
        toImport = null
        // The open login stays: Android may show its lock in a window that covers this one
        _uiState.update { it.copy(isEditing = false, importPreview = null) }
    }

    /**
     * RemBrowse is back on the screen. Where Android's lock covered it, the lock was opened a moment
     * ago. If that was longer ago, the user has been somewhere else since, and it counts no more.
     */
    fun onWindowShown() {
        val openedAt = unlockedAt ?: return
        if (elapsedMillis() - openedAt > BACK_FROM_LOCK_MILLIS) lockAgain()
    }

    fun dismissScreenLockNote() = _uiState.update { it.copy(needsScreenLock = false) }

    // One login

    fun open(login: SavedLogin) = _uiState.update { it.copy(opened = login, shown = null, isEditing = false, message = null) }

    fun close() = _uiState.update { it.copy(opened = null, shown = null, isEditing = false, message = null) }

    fun show() = withOpened("Show the password") { login ->
        val password = passwordOf(login) ?: return@withOpened
        _uiState.update { if (it.opened?.id == login.id) it.copy(shown = ShownPassword(password), message = null) else it }
    }

    fun hide() = _uiState.update { it.copy(shown = null) }

    fun copy() = withOpened("Copy the password") { login ->
        clipboard.copy(passwordOf(login) ?: return@withOpened)
        say("Copied. It leaves the clipboard after a minute.")
    }

    fun startEditing() = withOpened("Change this login") { login ->
        _uiState.update { if (it.opened?.id == login.id) it.copy(isEditing = true, shown = null, message = null) else it }
    }

    fun stopEditing() = _uiState.update { it.copy(isEditing = false, message = null) }

    /** Saves what was typed; an empty [password] leaves the one there is. */
    fun saveEdit(username: String, password: String) = withOpened("Change this login") { login ->
        if (maxOf(username.length, password.length) > LoginWithPassword.MAX_LENGTH) return@withOpened say("That's too long.")
        when (val edit = stored { edit(login.id, username, password.ifEmpty { null }) }) {
            is PasswordAccess.Done -> when (edit.value) {
                LoginEdit.SAVED -> _uiState.update { it.copy(isEditing = false, message = "Changes saved.", said = it.said + 1) }
                LoginEdit.TAKEN -> say("Another password for this site has that username already.")
                LoginEdit.GONE -> close()
            }
            else -> say(NOT_SAVED)
        }
    }

    fun delete() {
        val login = _uiState.value.opened ?: return
        scope.launch {
            if (stored { delete(login.id) } is PasswordAccess.Done) close() else say("It couldn't be deleted just now. Try again.")
        }
    }

    /** The user can be asked again after signing in to [origin]. */
    fun askAgainFor(origin: String) {
        scope.launch { if (stored { setNever(origin, false) } !is PasswordAccess.Done) say(NOT_SAVED) }
    }

    private fun withOpened(title: String, action: suspend (SavedLogin) -> Unit) {
        val login = _uiState.value.opened ?: return
        unlocked(title) { action(login) }
    }

    private suspend fun passwordOf(login: SavedLogin): String? {
        val opened = stored { withPassword(login.id) }
        if (opened !is PasswordAccess.Done) say("It can't be opened just now. Try again.")
        // Meanwhile the user may have left the screen, and the lock closed again
        return (opened as? PasswordAccess.Done)?.value?.password?.takeIf { unlockedAt != null }
    }

    // Files

    /** Reads [file] and asks before anything of it is saved. */
    fun readImport(file: Uri) {
        scope.launch {
            // One byte more than such a file may have, to tell a larger one
            val bytes = withContext(io) { files.read(file, PasswordCsv.MAX_BYTES + 1) }
                ?: return@launch say("Couldn't read that file.")
            val content = withContext(io) { PasswordCsv.read(bytes) }
            bytes.fill(0)
            if (content == null) return@launch say("That isn't a file with passwords. Choose the CSV file another browser exported.")
            val trial = stored { importLogins(content.logins, isTrial = true) }
            if (trial !is PasswordAccess.Done) return@launch say(NOT_OPENED)
            val counts = trial.value.copy(leftOut = trial.value.leftOut + content.leftOut)
            if (counts.added + counts.changed == 0) return@launch say("Nothing to import. ${rest(counts)}".trim())
            // The user has left the list meanwhile
            if (!_uiState.value.isOnScreen) return@launch
            toImport = content.logins
            _uiState.update { it.copy(importPreview = counts, message = null) }
        }
    }

    fun dismissImport() {
        toImport = null
        _uiState.update { it.copy(importPreview = null) }
    }

    /** The user has seen what would come of it, and wants it. */
    fun confirmImport() {
        val logins = toImport ?: return
        val preview = _uiState.value.importPreview ?: return
        dismissImport()
        scope.launch {
            val imported = stored { importLogins(logins) }
            if (imported !is PasswordAccess.Done) return@launch say(NOT_SAVED)
            val counts = imported.value.copy(leftOut = preview.leftOut)
            val outcome = listOf("Added ${counts.added}, changed ${counts.changed}.", rest(counts), "Now delete the file: anyone can read it.")
            say(outcome.filter { it.isNotEmpty() }.joinToString(" "))
        }
    }

    private fun rest(counts: ImportCounts) = listOfNotNull(
        "${counts.unchanged} saved already.".takeIf { counts.unchanged > 0 },
        "${counts.leftOut} left out.".takeIf { counts.leftOut > 0 }
    ).joinToString(" ")

    /** Writes all passwords into [file], which the user has chosen for that. */
    fun export(file: Uri) = unlocked("Export your passwords", onRefused = { scope.launch(io) { files.deleteIfEmpty(file) } }) {
        // Not cancelled half-way, either: that would leave half a file for anyone to read
        say(withContext(io + NonCancellable) { exportTo(file) })
    }

    /** What came of it, for the user. */
    private fun exportTo(file: Uri): String {
        val export = (store.export() as? PasswordAccess.Done)?.value
        if (export == null) {
            files.deleteIfEmpty(file)
            return NOT_OPENED
        }
        val written = try {
            files.write(file, export.file)
        } finally {
            export.wipe()
        }
        return when (written) {
            PasswordFiles.Written.ALL -> "Exported ${if (export.count == 1) "1 password" else "${export.count} passwords"}. " +
                "Anyone can read the file, so delete it once you have used it."
            PasswordFiles.Written.NOTHING -> "Couldn't write the file."
            PasswordFiles.Written.PARTLY ->
                "Couldn't write the file. Part of it may be left, and anyone can read that, so delete it yourself."
        }
    }

    /** Gives up what can never be opened again. */
    fun startAgain() {
        scope.launch { if (stored { startAgain() } is PasswordAccess.Done) read() else say(NOT_SAVED) }
    }

    fun say(message: String?) = _uiState.update { it.copy(message = message, said = it.said + 1) }

    private companion object {
        const val UNLOCKED_MILLIS = 60_000L
        const val BACK_FROM_LOCK_MILLIS = 3_000L
        const val NOT_SAVED = "That couldn't be saved just now. Try again."
        const val NOT_OPENED = "Your passwords can't be opened just now. Try again."
    }
}
