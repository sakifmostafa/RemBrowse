package com.rembrowser.rembrowse

import android.app.HandoffActivityData
import android.app.HandoffActivityParams
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.rembrowser.rembrowse.engine.withoutUserInfo
import com.rembrowser.rembrowse.util.UrlResolver

/**
 * Android 17's Continue On: the web page in front here is offered on the user's other devices, say
 * in the laptop's taskbar for a page on the phone. Android carries it over by itself, between
 * devices near each other that are signed in to the same Google account, once the user has turned
 * "Continue activity" on in Android's settings. The page opens in RemBrowse there, or in that
 * device's default browser when it has no RemBrowse.
 */
object PageHandoff {
    /** The page's address, in the intent that Android starts RemBrowse with on the other device. */
    const val EXTRA_URL = "com.rembrowser.rembrowse.handoff.URL"

    /** Android takes up to 50 KB in all. An address anywhere near that is no use elsewhere. */
    private const val MAX_URL_LENGTH = 16_000

    @get:ChecksSdkIntAtLeast(api = 37)
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= 37

    /** Whether the page at [url] can go on elsewhere: an ordinary web page, not RemBrowse's own or a file. */
    fun canGoOn(url: String?): Boolean = url != null && url.length <= MAX_URL_LENGTH && UrlResolver.isWebUrl(url)

    /** Offered on a device without RemBrowse as well, for its default browser. */
    @RequiresApi(37)
    fun params(): HandoffActivityParams =
        HandoffActivityParams.Builder().setAllowHandoffWithoutPackageInstalled(true).build()

    /** What the other device gets. Android asks for it when the user takes the page there. */
    @RequiresApi(37)
    fun dataFor(activity: ComponentName, url: String?): HandoffActivityData =
        HandoffActivityData.Builder(activity).apply {
            // Without a page (closed just now), RemBrowse is all there is to open
            if (url != null && canGoOn(url)) {
                // A password in the address stays here
                val address = url.withoutUserInfo()
                setExtras(PersistableBundle().apply { putString(EXTRA_URL, address) })
                setFallbackUri(address.toUri())
            }
        }.build()

    /** The page another device handed over in [intent], or null. Any app can send one, so only a web page counts. */
    fun urlIn(intent: Intent?): String? =
        runCatching { intent?.getStringExtra(EXTRA_URL) }.getOrNull()?.trim()?.takeIf(::canGoOn)
}
