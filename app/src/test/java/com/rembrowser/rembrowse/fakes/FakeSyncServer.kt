package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.sync.RoomChanges
import com.rembrowser.rembrowse.sync.SyncException
import com.rembrowser.rembrowse.sync.SyncServer
import kotlinx.coroutines.delay

/** What deploy/sync-server does, in memory. */
class FakeSyncServer {
    val docs = mutableMapOf<String, Pair<Long, ByteArray>>()
    val pairs = mutableMapOf<String, ByteArray>()
    var seq = 100L
    var isDown = false
    var puts = 0

    /** How long it takes to answer what is new. */
    var changesDelay = 0L

    /** How long the answer to a document sent takes, which has arrived by then. */
    var putDelay = 0L

    /** The same for a code. */
    var pairingDelay = 0L

    /** Why a document isn't taken, by its name; null for one that is. */
    var refuses: (docId: String) -> SyncException? = { null }

    /** Whether the request with a document gets stuck, by its name. It is given up after a while, and arrives with [letIn]. */
    var holdsUp: (docId: String) -> Boolean = { false }
    private val stuck = mutableListOf<Pair<String, ByteArray>>()

    fun letIn() {
        stuck.forEach { (name, sealed) -> docs[name] = ++seq to sealed }
        stuck.clear()
    }

    fun at(key: String?) = object : SyncServer {
        private fun check(open: Boolean = false) {
            if (isDown) throw SyncException("down", isTransient = true)
            if (!open && key != KEY) throw SyncException("The sync server didn't accept the key.")
        }

        override suspend fun changes(room: String, since: Long, count: Int, waitSeconds: Int): RoomChanges {
            check()
            delay(changesDelay)
            var waited = 0
            while (true) {
                val here = docs.filterKeys { it.startsWith("$room/") }.mapKeys { it.key.substringAfter('/') }
                val from = if (since > (here.values.maxOfOrNull { it.first } ?: 0)) 0 else since
                val news = here.filterValues { it.first > from }
                if (news.isNotEmpty() || here.size != count || waited >= waitSeconds) {
                    return RoomChanges(here.values.maxOfOrNull { it.first } ?: 0, here.keys, news.mapValues { it.value.second })
                }
                delay(1000)
                waited++
                check()
            }
        }

        override suspend fun put(room: String, docId: String, sealed: ByteArray) {
            check()
            refuses(docId)?.let { throw it }
            if (holdsUp(docId)) {
                stuck += "$room/$docId" to sealed
                delay(20_000)
                throw SyncException("no answer", isTransient = true)
            }
            puts++
            docs["$room/$docId"] = ++seq to sealed
            delay(putDelay)
        }
        override suspend fun delete(room: String, docId: String) { check(); docs -= "$room/$docId" }
        override suspend fun offerPairing(slot: String, sealed: ByteArray) { check(); pairs[slot] = sealed; delay(pairingDelay) }
        override suspend fun withdrawPairing(slot: String) { check(); pairs -= slot }
        override suspend fun takePairing(slot: String): ByteArray? { check(open = true); return pairs.remove(slot) }
    }

    companion object {
        const val KEY = "the-servers-key-the-servers-key"
    }
}
