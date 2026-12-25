package com.rembrowser.rembrowse.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The extensions whose restart isn't known to be done, by id, kept on disk. Each says whether
 * switching it on again was tried already.
 */
interface ExtensionRestartStore {
    fun load(): Map<String, Boolean>
    fun save(restarts: Map<String, Boolean>)
}

class SharedPrefsExtensionRestartStore(context: Context) : ExtensionRestartStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("rembrowse_extension_restarts_v1", Context.MODE_PRIVATE)

    override fun load(): Map<String, Boolean> = prefs.all.mapValues { (_, tried) -> tried == true }

    // On disk before Gecko starts: a note still on its way there is no use when the process dies
    override fun save(restarts: Map<String, Boolean>) = prefs.edit(commit = true) {
        clear()
        restarts.forEach { (id, tried) -> putBoolean(id, tried) }
    }
}

/**
 * Remembers which extensions Gecko is restarting. Changing an extension's access to private tabs
 * restarts it, and Gecko does that by saving it as switched off by the user and then as switched
 * on. If the process dies in between, the extension stays off, and nothing in Gecko tells that
 * from the user's own choice; the note made here does.
 *
 * Only an extension that was on is noted, and the note goes when the restart is done or the user
 * sets the switch, so what the user switched off is never switched on.
 *
 * One for the process: a window closed and opened again during a restart has an extension manager
 * of its own, which must neither take the restart for an interrupted one nor act before its end.
 *
 * Main thread only.
 */
class ExtensionRestarts(private val store: ExtensionRestartStore) {
    private val notes = store.load().toMutableMap()

    /** Those an earlier run left unfinished. */
    private val interrupted = notes.toMutableMap()

    private val underway = HashMap<String, CompletableDeferred<Unit>>()

    /**
     * Gecko is about to restart [extensionId], if it [isOn]. Call what this returns when it has
     * answered. After a failure the note stays, as there is no telling how far Gecko got.
     */
    fun begins(extensionId: String, isOn: Boolean): (succeeded: Boolean) -> Unit {
        if (isOn && extensionId !in notes) note(extensionId, repairTried = false)
        val end = CompletableDeferred<Unit>()
        underway[extensionId] = end
        return { succeeded ->
            if (succeeded) settled(extensionId)
            if (underway[extensionId] === end) underway -= extensionId
            end.complete(Unit)
        }
    }

    /**
     * Waits until no restart of [extensionId] is under way: it ends with switching the extension
     * on, which must not undo what the user does next. A restart Gecko never answers for doesn't
     * keep the user waiting for good.
     */
    suspend fun awaitEnd(extensionId: String) {
        val end = underway[extensionId] ?: return
        withTimeoutOrNull(LONGEST_RESTART_MILLIS) { end.await() }
    }

    /** The restart is done, or the user switched the extension on or off, or removed it. */
    fun settled(extensionId: String) {
        interrupted -= extensionId
        if (notes.remove(extensionId) != null) store.save(notes)
    }

    /**
     * Whether [extensionId] is off only because an earlier run ended during its restart, and is to
     * be switched on again now. Asked once per run. A repair that fails is tried once more, at the
     * next start, and then no longer: if it is what ends the app, it mustn't do so at every start.
     */
    fun needsRepair(extensionId: String, isOn: Boolean, isOffByUser: Boolean): Boolean {
        val triedBefore = interrupted.remove(extensionId) ?: return false
        val isLeftOff = !isOn && isOffByUser
        if (isLeftOff && !triedBefore) note(extensionId, repairTried = true) else settled(extensionId)
        return isLeftOff
    }

    private fun note(extensionId: String, repairTried: Boolean) {
        notes[extensionId] = repairTried
        store.save(notes)
    }

    companion object {
        /** A restart takes well under a second. */
        const val LONGEST_RESTART_MILLIS = 10_000L
    }
}
