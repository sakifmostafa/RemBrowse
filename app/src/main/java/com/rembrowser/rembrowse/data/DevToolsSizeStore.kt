package com.rembrowser.rembrowse.data

import android.content.Context
import android.content.SharedPreferences
import com.rembrowser.rembrowse.model.DevToolsShares

/** Remembers how much of its pane the developer tools were given last. */
interface DevToolsSizeStore {
    fun load(): DevToolsShares
    fun save(shares: DevToolsShares)
}

/** For tests and previews. */
object NoDevToolsSizes : DevToolsSizeStore {
    override fun load() = DevToolsShares()
    override fun save(shares: DevToolsShares) = Unit
}

class SharedPrefsDevToolsSizeStore(private val prefs: SharedPreferences) : DevToolsSizeStore {

    constructor(context: Context) : this(context.getSharedPreferences("rembrowse_dev_tools_v1", Context.MODE_PRIVATE))

    override fun load() = DevToolsShares()
        .with(isBeside = true, share = prefs.getFloat(KEY_BESIDE, DevToolsShares.BESIDE))
        .with(isBeside = false, share = prefs.getFloat(KEY_BELOW, DevToolsShares.BELOW))

    override fun save(shares: DevToolsShares) =
        prefs.edit().putFloat(KEY_BESIDE, shares.beside).putFloat(KEY_BELOW, shares.below).apply()

    private companion object {
        const val KEY_BESIDE = "beside"
        const val KEY_BELOW = "below"
    }
}
