package com.rembrowser.rembrowse.data

import android.content.Context
import android.content.SharedPreferences
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.command
import com.rembrowser.rembrowse.util.whyNotChosen

/**
 * Remembers the keys that were chosen instead of the standard ones, each command's as a text of its
 * own under the command's name ([BrowserShortcut.id]). Only what is changed is written: a name or a
 * text from a newer version, which this one doesn't understand, is still there for that one.
 */
interface ShortcutStore {
    fun load(): Map<String, String>

    /** The new text for each name in [changes], or null to forget it. */
    fun save(changes: Map<String, String?>)

    /** Forgets everything, what this version doesn't understand as well. */
    fun clear()
}

/** For tests and previews. */
object NoShortcutsSaved : ShortcutStore {
    override fun load() = emptyMap<String, String>()
    override fun save(changes: Map<String, String?>) = Unit
    override fun clear() = Unit
}

class SharedPrefsShortcutStore(private val prefs: SharedPreferences) : ShortcutStore {

    constructor(context: Context) : this(context.getSharedPreferences("rembrowse_shortcuts_v1", Context.MODE_PRIVATE))

    override fun load(): Map<String, String> = buildMap {
        for ((name, text) in prefs.all) if (text is String) put(name, text)
    }

    override fun save(changes: Map<String, String?>) {
        val edit = prefs.edit()
        for ((name, text) in changes) edit.putString(name, text)
        edit.apply()
    }

    override fun clear() = prefs.edit().clear().apply()
}

/** [keys] as they are saved: what is held and the key's code ("ctrl+shift+48"), or "" for no keys. */
internal fun savedText(keys: ShortcutKeys?): String = if (keys == null) {
    ""
} else {
    listOfNotNull("ctrl".takeIf { keys.ctrl }, "alt".takeIf { keys.alt }, "shift".takeIf { keys.shift }, "${keys.keyCode}")
        .joinToString("+")
}

/** The keys that [savedText] made [text] of, or null when it says something else. */
private fun keysIn(text: String): ShortcutKeys? {
    val parts = text.split('+')
    val keys = ShortcutKeys(parts.last().toIntOrNull() ?: return null, "ctrl" in parts, "alt" in parts, "shift" in parts)
    return keys.takeIf { savedText(it) == text }
}

/**
 * The choices in what was [saved], null for no keys. A command isn't among them, and so has its
 * standard keys, when its text is one that this version doesn't understand or doesn't allow.
 */
internal fun chosenKeys(saved: Map<String, String>): Map<BrowserShortcut, ShortcutKeys?> = buildMap {
    for (shortcut in BrowserShortcut.entries) {
        val text = saved[shortcut.id] ?: continue
        val keys = if (text.isEmpty()) null else keysIn(text) ?: continue
        if (keys != null && (keys == shortcut.command.keys || whyNotChosen(keys, shortcut) != null)) continue
        put(shortcut, keys)
    }
}
