package com.rembrowser.rembrowse

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Whether the links in other apps open in RemBrowse, which is for the user to say to Android. */
class DefaultBrowser(context: Context) {
    private val roles = context.getSystemService(RoleManager::class.java)

    /** Null where Android offers no choice of browser. */
    fun isRemBrowse(): Boolean? =
        roles?.takeIf { it.isRoleAvailable(RoleManager.ROLE_BROWSER) }?.isRoleHeld(RoleManager.ROLE_BROWSER)

    /** Android's own question, whether RemBrowse may be the default browser. */
    fun question(): Intent? = roles?.createRequestRoleIntent(RoleManager.ROLE_BROWSER)

    /**
     * Where the choice is made in Android's settings. Android stops asking [question] once it was
     * declined twice, and says no by itself, without showing anything.
     */
    fun settings(): Intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)

    companion object {
        /** An answer that comes this soon is Android's own, not the user's. */
        const val UNASKED_WITHIN_MS = 500L
    }
}
