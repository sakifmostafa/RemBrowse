package com.rembrowser.rembrowse.engine

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.EventCallback
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.GeckoSession
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** What the engine is told about the windows whose links open beside them, and what comes of a click it reports. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GeckoLinksBesideTest {

    private val installs = mutableListOf<(Boolean) -> Unit>()
    private val told = mutableListOf<Set<String>>()
    private val beside = GeckoLinksBeside(install = { installs += it }, tell = { told += it })
    private val window = Any()
    private val nextWindow = Any()

    private fun ready() {
        beside.setWindows(setOf("a"), window)
        installs.last()(true)
    }

    @Test
    fun untilSomebodyTurnsItOn_theEngineHasNothingOfIt() {
        beside.setWindows(emptySet(), window)
        assertEquals(0, installs.size)
        beside.setWindows(setOf("a"), window)
        beside.setWindows(setOf("a", "b"), window)
        assertEquals("Installed once", 1, installs.size)
        assertEquals("Nobody there would hear it", emptyList<Set<String>>(), told)
        installs.single()(true)
        assertEquals(listOf(setOf("a", "b")), told)
    }

    @Test
    fun theWindows_areToldWhenTheyChange() {
        ready()
        beside.setWindows(setOf("a"), window)
        beside.setWindows(setOf("b"), window)
        beside.setWindows(emptySet(), window)
        beside.setWindows(emptySet(), window)
        assertEquals(listOf(setOf("a"), setOf("b"), emptySet()), told)
    }

    @Test
    fun startedAgain_itHearsOfThemAgain() {
        ready()
        beside.onReady()
        assertEquals(listOf(setOf("a"), setOf("a")), told)
        beside.setWindows(emptySet(), window)
        beside.onReady()
        assertEquals("It starts out with none", listOf(setOf("a"), setOf("a"), emptySet()), told)
    }

    @Test
    fun alreadyThere_itSaysSoItself_beforeAnybodyAsks() {
        beside.onReady()
        beside.setWindows(setOf("a"), window)
        assertEquals(listOf(setOf("a")), told)
    }

    @Test
    fun aWindowThatCloses_takesOnlyItsOwnWithIt() {
        ready()
        beside.setWindows(setOf("b"), nextWindow)
        beside.setWindows(emptySet(), window)
        assertEquals(listOf(setOf("a"), setOf("a", "b"), setOf("b")), told)
    }

    @Test
    fun anInstallThatFailed_isTriedAgainWithTheNextChange() {
        beside.setWindows(setOf("a"), window)
        installs.single()(false)
        assertEquals(emptyList<Set<String>>(), told)
        beside.setWindows(setOf("a", "b"), window)
        assertEquals(2, installs.size)
        installs.last()(true)
        assertEquals(listOf(setOf("a", "b")), told)
    }

    private val session = GeckoSession()
    private val answers = mutableListOf<Any?>()

    /** The message of LinksBesideParent.sys.mjs, over the session's own channel. */
    private fun reportsClick(url: String?) {
        ReflectionHelpers.callInstanceMethod<Boolean>(
            EventDispatcher::class.java,
            ReflectionHelpers.getField(session, "mEventDispatcher"),
            "dispatchToThreads",
            ClassParameter.from(String::class.java, LINK_CLICKED),
            ClassParameter.from(GeckoBundle::class.java, GeckoBundle().apply { putString("url", url) }),
            ClassParameter.from(
                EventCallback::class.java,
                object : EventCallback {
                    override fun sendSuccess(response: Any?) { answers += response }
                    override fun sendError(response: Any?) { answers += "error" }
                }
            )
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aClick_isAnsweredOnce() {
        val clicked = mutableListOf<ClickedLink>()
        beside.listenTo(session) { clicked += it }
        val url = "https://example.com/a?b=c#d"
        repeat(3) { reportsClick(url) }
        assertEquals(listOf(url, url, url), clicked.map { it.url })
        assertEquals("Not before somebody has", emptyList<Any?>(), answers)

        clicked[0].openIn("the window")
        clicked[0].leaveToPage()
        clicked[1].leaveToPage()
        clicked[1].taken()
        clicked[2].taken()
        assertEquals(listOf("the window", null, ""), answers)
    }

    @Test
    fun whatIsNoWebAddress_isLeftToThePage() {
        beside.listenTo(session) { error("Not for the app: ${it.url}") }
        listOf(null, "", "rem://settings", "javascript:alert(1)", "about:config").forEach(::reportsClick)
        assertEquals(List(5) { null }, answers)
    }
}
