package com.rembrowser.rembrowse.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.ArchivedAdBlocker
import com.rembrowser.rembrowse.model.DefaultAdBlocker

/** The user's own choices of which extensions work in private tabs, by extension id. */
interface ExtensionPrivateAccessStore {
    /** What the user chose for [extensionId], or null when they never did. */
    fun choiceFor(extensionId: String): Boolean?

    /** Remembers [allowed], or with null forgets the choice. */
    fun setChoice(extensionId: String, allowed: Boolean?)
}

/** Remembers nothing: every extension follows [ExtensionPrivateAccess.byDefault]. */
object NoExtensionPrivateAccessChoices : ExtensionPrivateAccessStore {
    override fun choiceFor(extensionId: String): Boolean? = null
    override fun setChoice(extensionId: String, allowed: Boolean?) = Unit
}

class SharedPrefsExtensionPrivateAccessStore(context: Context) : ExtensionPrivateAccessStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("rembrowse_extension_private_access_v1", Context.MODE_PRIVATE)

    override fun choiceFor(extensionId: String): Boolean? =
        if (prefs.contains(extensionId)) prefs.getBoolean(extensionId, false) else null

    override fun setChoice(extensionId: String, allowed: Boolean?) {
        prefs.edit { if (allowed == null) remove(extensionId) else putBoolean(extensionId, allowed) }
    }
}

/**
 * Which extensions work in private tabs when the user has not said. An extension there sees every
 * private page and may remember or send what it sees, so most are left out, as in Firefox. These
 * are let in:
 * - uBlock Origin, which RemBrowse installs itself. Without it private tabs would be the ones
 *   with trackers in them.
 * - AdGuard AdBlocker, for the same reason: RemBrowse installed it itself up to 0.13.8, and some
 *   people still use it.
 * - extensions that control the proxy (VPNs). Left out, private tabs would go around the VPN and
 *   show sites the user's own address; and `proxy.settings` refuses such an extension altogether.
 */
internal object ExtensionPrivateAccess {
    private const val PROXY_PERMISSION = "proxy"

    /**
     * Whether an extension is to be kept from the page Gecko has active: a private one
     * ([isActivePagePrivate]), and the extension doesn't work in private tabs. Gecko itself
     * doesn't check: a click on the extension's button gives it access to that page.
     */
    fun isKeptFromPage(isActivePagePrivate: Boolean, worksInPrivateTabs: Boolean): Boolean =
        isActivePagePrivate && !worksInPrivateTabs

    fun byDefault(extensionId: String, permissions: Collection<String>): Boolean =
        extensionId == DefaultAdBlocker.ID || extensionId == ArchivedAdBlocker.ID || PROXY_PERMISSION in permissions
}
