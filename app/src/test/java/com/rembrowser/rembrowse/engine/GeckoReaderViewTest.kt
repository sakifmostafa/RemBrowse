package com.rembrowser.rembrowse.engine

import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebExtension

/** Which page the reader's messages go to and come from, as pages come and go in a tab. */
class GeckoReaderViewTest {

    private class FakePort : WebExtension.Port() {
        val sent = mutableListOf<JSONObject>()
        lateinit var pageEnd: WebExtension.PortDelegate

        override fun postMessage(message: JSONObject) {
            sent += message
        }

        override fun setDelegate(delegate: WebExtension.PortDelegate?) {
            pageEnd = delegate!!
        }

        fun says(state: String) = pageEnd.onPortMessage(JSONObject().put("type", "state").put("state", state), this)
    }

    private val states = mutableListOf<ReaderState>()
    private var failures = 0
    private val listener = object : SessionEventListener {
        override fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate) = Unit
        override fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean) = Unit
        override fun onPromptDismissed(promptId: String) = Unit
        override fun onReaderChanged(tabId: String, state: ReaderState) {
            states += state
        }

        override fun onReaderFailed(tabId: String) {
            failures++
        }
    }
    private val reader = GeckoReaderView()
    private val channel = reader.channel("tab", listener)

    @Test
    fun aPageThatConnects_isHeardAndAsked() {
        val port = FakePort().also(channel::onConnect)
        port.says("available")
        reader.open("tab", ReaderStyle(size = 24))
        assertEquals("open", port.sent.single().getString("type"))
        assertEquals(24, port.sent.single().getJSONObject("style").getInt("size"))
        port.says("open")
        port.pageEnd.onPortMessage(JSONObject().put("type", "failed"), port)
        port.pageEnd.onPortMessage("open", port)
        port.says("something new")
        assertEquals(listOf(ReaderState.AVAILABLE, ReaderState.OPEN, ReaderState.NONE), states)
        assertEquals(1, failures)
    }

    @Test
    fun aPageLeft_isForgotten_butNotAfterTheNextOneConnected() {
        val first = FakePort().also(channel::onConnect)
        val second = FakePort().also(channel::onConnect)
        second.says("available")
        first.says("open")
        first.pageEnd.onDisconnect(first)
        assertEquals(listOf(ReaderState.AVAILABLE), states)
        second.pageEnd.onDisconnect(second)
        assertEquals(ReaderState.NONE, states.last())
        reader.open("tab", ReaderStyle())
        assertTrue(second.sent.isEmpty())
    }

    @Test
    fun aClosedSession_leavesNoStateBehind() {
        FakePort().also(channel::onConnect).says("open")
        reader.forget("tab", listener)
        assertEquals(ReaderState.NONE, states.last())
    }
}
