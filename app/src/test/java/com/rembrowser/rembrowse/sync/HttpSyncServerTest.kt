package com.rembrowser.rembrowse.sync

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Whatever a server answers, it ends in a [SyncException]. */
@RunWith(RobolectricTestRunner::class)
class HttpSyncServerTest {
    private var status = 200
    private var answer = ""
    private val seen = mutableListOf<String>()
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            seen += exchange.requestURI.path
            if (status in 300..399) exchange.responseHeaders.add("Location", "/elsewhere")
            runCatching {
                exchange.sendResponseHeaders(status, 0)
                exchange.responseBody.use { it.write(answer.toByteArray()) }
            }
        }
        start()
    }
    private val server = HttpSyncServer("http://127.0.0.1:${http.address.port}", "key", OkHttpClient())

    @After
    fun tearDown() = http.stop(0)

    private fun error(work: suspend () -> Unit): String? =
        runCatching { runBlocking { work() } }.exceptionOrNull()?.let { assertTrue("$it", it is SyncException); it.message }

    @Test
    fun anyAnswerThatIsNotASyncServersIsRefused() {
        val none = "There is no RemBrowse sync server at that address."
        for (text in listOf("", "<html>", "[]", "{}", """{"seq":1,"ids":[],"docs":[{"id":"a","data":"%%"}]}""", """{"ids":""" + "[".repeat(200_000))) {
            answer = text
            assertEquals(text.take(40), none, error { server.changes("room", 0, 0, 0) })
        }
        answer = "x".repeat(17 * 1024 * 1024)
        assertEquals("There is more on the sync server than this device can take.", error { server.changes("room", 0, 0, 0) })
    }

    @Test
    fun theKeyFollowsNoRedirect() {
        status = 302
        assertTrue(error { server.changes("room", 0, 0, 0) } != null)
        assertEquals(listOf("/v1/rooms/room"), seen)
    }

    @Test
    fun aMissingPageIsAnErrorButAMissingCodeIsNot() {
        status = 404
        assertTrue(error { server.withdrawPairing("slot") } != null)
        assertTrue(error { server.takePairing("slot") } != null)
        answer = """{"error":"no such code"}"""
        assertNull(error { assertNull(server.takePairing("slot")) })
        answer = "x".repeat(100_000)
        status = 200
        assertTrue(error { server.takePairing("slot") } != null)
    }
}
