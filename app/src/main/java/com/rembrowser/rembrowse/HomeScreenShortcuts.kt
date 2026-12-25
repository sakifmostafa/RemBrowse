package com.rembrowser.rembrowse

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.util.Log
import androidx.core.net.toUri
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.HomeScreenResult

/**
 * Pages on the Home screen: each an ordinary shortcut into RemBrowse. Android and the launcher keep
 * its name, picture and address, not RemBrowse, so clearing the history or a site's data leaves it,
 * and only the user can take it away, there.
 */
class HomeScreenShortcuts(
    private val context: Context,
    private val declaredIcons: () -> Map<String, List<DeclaredSiteIcon>>
) {
    private val manager = context.getSystemService(ShortcutManager::class.java)

    /** Whether the launcher takes shortcuts. The user can change launchers, so this is asked each time. */
    val isSupported: Boolean
        get() = manager?.isRequestPinShortcutSupported == true

    /** The name [page] has on the Home screen already, or null when it isn't there. */
    fun nameOf(page: HomeScreenPage): String? =
        shortcutOf(page)?.takeIf(::isOnThisHomeScreen)?.shortLabel?.toString()

    suspend fun iconFor(page: HomeScreenPage): HomeScreenIcon = HomeScreenIcon.load(context, page, declaredIcons())

    /**
     * Has Android offer to add [page] as [name], or gives the shortcut it has there that name. That
     * one can't be asked for again: Android would offer it under its old name, and add a second.
     */
    fun put(page: HomeScreenPage, name: String, icon: HomeScreenIcon): HomeScreenResult {
        val manager = manager ?: return HomeScreenResult.FAILED
        return try {
            val existing = shortcutOf(page)
            val shortcut = ShortcutInfo.Builder(context, page.shortcutId)
                .setShortLabel(name)
                .setIntent(intentFor(context, page.url))
                // Without a connection there may only be a letter now: the icon it has is better
                .apply { if (existing == null || !icon.isLetter) setIcon(Icon.createWithAdaptiveBitmap(icon.bitmap)) }
                .build()
            when {
                existing != null && !manager.updateShortcuts(listOf(shortcut)) -> HomeScreenResult.FAILED
                existing != null && isOnThisHomeScreen(existing) -> HomeScreenResult.RENAMED
                manager.requestPinShortcut(shortcut, null) -> HomeScreenResult.ASKED
                else -> HomeScreenResult.FAILED
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Only an app in front may add a shortcut", e)
            HomeScreenResult.FAILED
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Android refused the shortcut", e)
            HomeScreenResult.FAILED
        }
    }

    private fun shortcutOf(page: HomeScreenPage): ShortcutInfo? =
        manager?.pinnedShortcuts?.firstOrNull { it.id == page.shortcutId }

    /**
     * Whether the launcher in use has [shortcut]. Android counts the ones on the Home screens of
     * launchers used before as well, and to rename one of those would change nothing here. It says
     * which it is only in what it would give this launcher to add; without an answer, it is here.
     */
    private fun isOnThisHomeScreen(shortcut: ShortcutInfo): Boolean = runCatching {
        val offer = manager?.createShortcutResultIntent(shortcut)
        context.getSystemService(LauncherApps::class.java).getPinItemRequest(offer)?.shortcutInfo?.isPinned
    }.getOrNull() ?: true

    companion object {
        private const val TAG = "HomeScreenShortcuts"

        /** Marks a shortcut's intent, which else is that of a link. */
        private const val EXTRA_SHOW_TAB = "com.rembrowser.rembrowse.homescreen.SHOW_TAB"

        internal fun intentFor(context: Context, url: String): Intent =
            Intent(Intent.ACTION_VIEW, url.toUri(), context, MainActivity::class.java).putExtra(EXTRA_SHOW_TAB, true)

        /**
         * The address of the shortcut that sent [intent], or null. Any app can send one like it, so
         * it holds no more than a link does: a web address, for an ordinary tab. All it adds is that
         * a tab at that very address is shown again instead of a new one.
         */
        fun urlIn(intent: Intent?): String? = runCatching {
            intent?.takeIf { it.action == Intent.ACTION_VIEW && it.getBooleanExtra(EXTRA_SHOW_TAB, false) }?.dataString
        }.getOrNull()?.let(HomeScreenPage::addressIn)
    }
}
