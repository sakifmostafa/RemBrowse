package com.rembrowser.rembrowse.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.TranslationSettings

interface TranslationStore {
    fun load(): TranslationSettings
    fun save(settings: TranslationSettings)
}

class InMemoryTranslationStore(private var settings: TranslationSettings = TranslationSettings()) : TranslationStore {
    override fun load() = settings
    override fun save(settings: TranslationSettings) { this.settings = settings }
}

/** Kept apart from the browser's state, which older versions of RemBrowse also read and write. */
class SharedPrefsTranslationStore(context: Context) : TranslationStore {
    private val prefs: SharedPreferences = context.getSharedPreferences("translation", Context.MODE_PRIVATE)

    override fun load() = TranslationSettings(
        offer = prefs.getBoolean("offer", true),
        target = prefs.getString("target", null),
        neverLanguages = prefs.getStringSet("neverLanguages", null).orEmpty().toSet(),
        neverSites = prefs.getStringSet("neverSites", null).orEmpty().toSet()
    )

    override fun save(settings: TranslationSettings) = prefs.edit {
        putBoolean("offer", settings.offer)
        putString("target", settings.target)
        putStringSet("neverLanguages", settings.neverLanguages)
        putStringSet("neverSites", settings.neverSites)
    }
}
