// In GeckoView's package on purpose, as what it tests is.
package org.mozilla.geckoview

import android.app.Application
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.EventCallback
import org.mozilla.gecko.util.GeckoBundle
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** What the engine says of the page at an address, over GeckoView's own message channel. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class ArrivedPageListenerTest {

    private val session = GeckoSession()
    private val arrivals = ArrivedPageListener(session)
    private val told = mutableListOf<Pair<String?, ArrivedPage>>()

    init {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                told += url to arrivals.last
            }
        }
    }

    /** As the engine sends it, [word] being what the script RemBrowse patches adds. */
    private fun reports(url: String, word: String?, isTopLevel: Boolean = true) {
        val message = GeckoBundle()
        message.putString("uri", url)
        message.putBoolean("isTopLevel", isTopLevel)
        message.putBundleArray("permissions", emptyArray())
        word?.let { message.putString("arrivedPage", it) }
        ReflectionHelpers.callInstanceMethod<Boolean>(
            EventDispatcher::class.java,
            session.eventDispatcher,
            "dispatchToThreads",
            ClassParameter.from(String::class.java, "GeckoView:LocationChange"),
            ClassParameter.from(GeckoBundle::class.java, message),
            ClassParameter.from(EventCallback::class.java, null)
        )
    }

    @Test
    fun whatArrived_isKnown_whenTheSessionsDelegateHearsOfTheAddress() {
        val words = listOf("new", "same", "new-error", "kept-error", "new", null)
        // All of them sent before the first one is heard
        words.forEachIndexed { index, word -> reports("https://$index.example/", word) }
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            listOf(
                ArrivedPage.NEW,
                ArrivedPage.SAME,
                ArrivedPage.NEW_ERROR,
                ArrivedPage.KEPT_ERROR,
                ArrivedPage.NEW,
                ArrivedPage.NEW
            ).mapIndexed { index, what -> "https://$index.example/" to what },
            told
        )
    }

    @Test
    fun whatAFrameDoes_saysNothingOfThePage() {
        reports("https://a.example/", "kept-error")
        reports("https://ads.example/", null, isTopLevel = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("https://a.example/" to ArrivedPage.KEPT_ERROR), told)
        assertEquals(ArrivedPage.KEPT_ERROR, arrivals.last)
    }
}
