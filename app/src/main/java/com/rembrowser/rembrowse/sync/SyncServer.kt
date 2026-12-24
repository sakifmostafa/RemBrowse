package com.rembrowser.rembrowse.sync

import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

/** Why something with the sync server didn't work, in words for the user. */
class SyncException(message: String, val isTransient: Boolean = false) : Exception(message)

/** The address of a person's own sync server, as they type it. */
object SyncAddress {
    private val LOCAL_ENDINGS = listOf(".local", ".lan", ".internal", ".home.arpa")

    /**
     * [typed] as an address to use, without a slash at its end. Null when it is none, or when it
     * would send the server's key over the internet unencrypted: `http://` is only for a
     * computer in the same network.
     */
    fun normalize(typed: String): String? {
        val text = typed.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val url = if ("://" in text) {
            text.toHttpUrlOrNull()
        } else {
            "https://$text".toHttpUrlOrNull()?.let { if (isLocal(it.host)) "http://$text".toHttpUrlOrNull() else it }
        } ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (!url.isHttps && !isLocal(url.host)) return null
        return url.newBuilder().query(null).fragment(null).build().toString().trimEnd('/')
    }

    private fun isLocal(host: String): Boolean {
        if (':' in host) return host == "::1" || host.startsWith("fd") || host.startsWith("fc") || host.startsWith("fe80")
        val parts = host.split('.').map { it.toIntOrNull() }
        if (parts.size == 4 && parts.all { it != null }) {
            val (a, b) = parts.map { it!! }
            return a == 127 || a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 169 && b == 254) ||
                (a == 100 && b in 64..127)
        }
        return '.' !in host || LOCAL_ENDINGS.any(host::endsWith)
    }
}

/** What changed in a room: its documents since a number, and the names of all there are. */
class RoomChanges(val seq: Long, val ids: Set<String>, val docs: Map<String, ByteArray>)

interface SyncServer {
    /** The documents newer than [since]. Waits up to [waitSeconds] for one while there are still [count]. */
    suspend fun changes(room: String, since: Long, count: Int, waitSeconds: Int): RoomChanges
    suspend fun put(room: String, docId: String, sealed: ByteArray)
    suspend fun delete(room: String, docId: String)
    suspend fun offerPairing(slot: String, sealed: ByteArray)
    suspend fun withdrawPairing(slot: String)

    /** What was left at [slot], once; null when there is nothing (any more). */
    suspend fun takePairing(slot: String): ByteArray?
}

/** The server in `deploy/sync-server`, at [address] (see [SyncAddress]). [key] may be missing only for [takePairing]. */
class HttpSyncServer(address: String, private val key: String?, client: OkHttpClient) : SyncServer {
    private val base: HttpUrl = requireNotNull(address.toHttpUrlOrNull())

    // The key is for this server and no other
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    override suspend fun changes(room: String, since: Long, count: Int, waitSeconds: Int): RoomChanges {
        val url = url("rooms", room).newBuilder()
            .addQueryParameter("since", since.toString())
            .addQueryParameter("count", count.toString())
            .addQueryParameter("wait", waitSeconds.toString())
            .build()
        val body = send(Request.Builder().url(url), waitSeconds)
        // Read away from the main thread, and whatever is in it: nobody vouches for the server
        return withContext(Dispatchers.IO) { parse(body) }
    }

    private fun parse(body: ByteArray): RoomChanges =
        try {
            val json = JSONObject(body.decodeToString())
            val ids = json.getJSONArray("ids").let { all -> (0 until all.length()).mapTo(HashSet()) { all.getString(it) } }
            val docs = json.objects("docs").associate { it.getString("id") to Base64.getDecoder().decode(it.getString("data")) }
            RoomChanges(json.getLong("seq"), ids, docs)
        } catch (_: JSONException) {
            throw notASyncServer()
        } catch (_: IllegalArgumentException) {
            throw notASyncServer()
        } catch (_: StackOverflowError) {
            throw notASyncServer()
        } catch (_: OutOfMemoryError) {
            throw notASyncServer()
        }

    override suspend fun put(room: String, docId: String, sealed: ByteArray) {
        send(Request.Builder().url(url("rooms", room, "docs", docId)).put(sealed.toRequestBody()))
    }

    override suspend fun delete(room: String, docId: String) {
        send(Request.Builder().url(url("rooms", room, "docs", docId)).delete())
    }

    override suspend fun offerPairing(slot: String, sealed: ByteArray) {
        send(Request.Builder().url(url("pair", slot)).put(sealed.toRequestBody()))
    }

    override suspend fun withdrawPairing(slot: String) {
        send(Request.Builder().url(url("pair", slot)).delete())
    }

    override suspend fun takePairing(slot: String): ByteArray? = try {
        send(Request.Builder().url(url("pair", slot)), mayBeMissing = true)
    } catch (e: NotFound) {
        // The server says so in JSON; a web page saying it is not one of these servers
        if (e.isFromSyncServer) null else throw notASyncServer()
    }

    private fun url(vararg path: String): HttpUrl =
        base.newBuilder().addPathSegment("v1").apply { path.forEach(::addPathSegment) }.build()

    private class TooLong : IOException()

    private class NotFound(val isFromSyncServer: Boolean) : IOException()

    private suspend fun send(request: Request.Builder, waitSeconds: Int = 0, mayBeMissing: Boolean = false): ByteArray {
        key?.let { request.header("Authorization", "Bearer $it") }
        val call = client.newBuilder().readTimeout(waitSeconds + 20L, TimeUnit.SECONDS)
            // An answer that trickles in would otherwise never end
            .callTimeout(waitSeconds + 90L, TimeUnit.SECONDS).build().newCall(request.build())
        val (code, body) = try {
            call.result(if (mayBeMissing) MAX_PAIRING else MAX_ANSWER)
        } catch (_: TooLong) {
            throw SyncException("There is more on the sync server than this device can take.")
        } catch (_: OutOfMemoryError) {
            throw SyncException("There is more on the sync server than this device can take.")
        } catch (_: IOException) {
            throw SyncException("Can't reach the sync server right now.", isTransient = true)
        }
        return when (code) {
            in 200..299 -> body
            401 -> throw SyncException("The sync server didn't accept the key.")
            404 -> if (mayBeMissing) {
                throw NotFound(runCatching { JSONObject(body.decodeToString()).has("error") }.getOrDefault(false))
            } else {
                throw notASyncServer()
            }
            413 -> throw SyncException("There is more to sync than the server takes.")
            429 -> throw SyncException("Too many tries. Wait a minute, then try again.", isTransient = true)
            507 -> throw SyncException("The sync server is full.")
            in 500..599 -> throw SyncException("The sync server has a problem right now.", isTransient = true)
            else -> throw notASyncServer()
        }
    }

    /** Ends the call when the coroutine is cancelled: a waiting one can last most of a minute. */
    private suspend fun Call.result(max: Long): Pair<Int, ByteArray> = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        val source = it.body.source()
                        if (source.request(max + 1)) throw TooLong()
                        it.code to source.readByteArray()
                    }
                }
                result.fold({ waiting.resume(it) }, { waiting.resumeWithException(it) })
            }
        })
    }

    private fun notASyncServer() = SyncException("There is no RemBrowse sync server at that address.")

    private companion object {
        const val MAX_ANSWER = 16L * 1024 * 1024
        const val MAX_PAIRING = 64L * 1024
    }
}
