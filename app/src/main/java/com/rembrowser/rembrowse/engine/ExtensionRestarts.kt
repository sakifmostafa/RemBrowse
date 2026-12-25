package com.rembrowser.rembrowse.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The extensions being restarted right now, by id, kept on disk. */
interface ExtensionRestartStore {
    fun load(): Set<String>
    fun save(extensionIds: Set<String>)
}

class SharedPrefsExtensionRestartStore(context: Context) : ExtensionRestartStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("rembrowse_extension_restarts_v1", Context.MODE_PRIVATE)

    override fun load(): Set<String> = prefs.getStringSet(KEY, null).orEmpty().toSet()

    // On disk before Gecko starts: a note still on its way there is no use when the process dies
    override fun save(extensionIds: Set<String>) {
        prefs.edit(commit = true) { putStringSet(KEY, extensionIds.toSet()) }
    }

    private companion object {
        const val KEY = "restarting"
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
 */
internal class ExtensionRestarts(private val store: ExtensionRestartStore) {
    private val underway = store.load().toMutableSet()

    /** Those an earlier run left unfinished. */
    private val interrupted = underway.toMutableSet()

    fun begins(extensionId: String, isOn: Boolean) {
        if (isOn && underway.add(extensionId)) store.save(underway)
    }

    /** The restart is done, or the user switched the extension on or off, or removed it. */
    fun settled(extensionId: String) {
        interrupted -= extensionId
        if (underway.remove(extensionId)) store.save(underway)
    }

    /**
     * Whether [extensionId] is off only because an earlier run ended during its restart, and is to
     * be switched on again. Asked once per run: a repair that fails is tried again at the next start.
     */
    fun needsRepair(extensionId: String, isOn: Boolean, isOffByUser: Boolean): Boolean {
        if (!interrupted.remove(extensionId)) return false
        if (!isOn && isOffByUser) return true
        settled(extensionId)
        return false
    }
}
