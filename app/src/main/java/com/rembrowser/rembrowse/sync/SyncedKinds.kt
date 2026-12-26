package com.rembrowser.rembrowse.sync

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "Sync"

/** Where the documents of the [SyncedKind]s are, and whose of them are this device's, which go by [documents]. */
internal class KindsPlace(val server: SyncServer, val room: SyncRoom, val deviceId: String, val documents: SentDocuments)

/**
 * The documents of the [SyncedKind]s that are on: keeps what the devices said, as sealed as it came,
 * has it brought together with what is here, and sends this device's own when it says something new.
 *
 * What goes wrong with one kind alone, such as a document the server finds too large, is in
 * [problems] and keeps none of the others from being synced. Main thread only.
 */
internal class SyncedKinds(
    private val kinds: List<SyncedKind>,
    private val clock: () -> Long,
    private val worker: CoroutineDispatcher,
    private val isMetered: () -> Boolean,
    /** Has [send] called again after so many milliseconds. */
    private val sendIn: (millis: Long) -> Job
) {
    /** What is known of a kind while it is on, in one [round]. */
    private class State(val round: SyncRound) {
        /** All devices' documents of this kind, this one's own from before among them. */
        var arrived = emptyMap<String, ByteArray>()

        /** Whether [arrived] has all there were. */
        var isComplete = false

        /** The other devices' documents that were last brought together with what is here, and which of them say nothing to this version. */
        var together: Map<String, ByteArray>? = null
        var unread = emptySet<String>()
        var notTogether: String? = null

        /** What this device's document said when it was sent, as a digest; null if the server may have another. */
        var sent: ByteArray? = null

        /** What the last one was made of that the server took. */
        var sentRevision: Any? = null

        /** Whether what it sent before it was started is known as [sent]. Once is enough: what may not have arrived since is sent again. */
        var knowsBefore = false
        var later: Job? = null
        var refused: Refused? = null
        var notSent: String? = null

        fun hasAllOf(id: String) = id !in unread && together?.get(id)?.contentEquals(arrived[id]) == true
    }

    /** What the server didn't take, as a digest: it isn't sent again and again. */
    private class Refused(val digest: ByteArray, val at: Long, val why: String?)

    /** By the kind's name; there is one while it is on. */
    private val states = mutableMapOf<String, State>()

    /**
     * When the documents were last sent that aren't to be sent often, by the id of the kind's round.
     * To be kept over a start: Android may end RemBrowse each time the user leaves it.
     */
    var sentAt = emptyMap<String, Long>()

    /** The devices that are in the room. */
    private var devices = emptySet<String>()
    private val working = Mutex()

    /** What keeps a kind from being synced, in words for the user, by its name. */
    val problems: Map<String, String>
        get() = states.mapNotNull { (name, state) -> (state.notTogether ?: state.notSent)?.let { name to it } }.toMap()

    /**
     * Turns on and off by [rounds] (see [SyncConfig.rounds]), in the [room] sync is on in, if it is.
     * Returns whether one was turned on: nothing is known of it yet, and all there is on the server
     * is to be asked for again.
     */
    fun turnTo(rounds: Map<String, SyncRound>, room: SyncRoom?): Boolean {
        states.entries.removeAll { (name, state) -> rounds[name] != state.round }
        sentAt = sentAt.filterKeys { id -> rounds.values.any { it.id == id } }
        val new = kinds.filter { it.name in rounds && it.name !in states }
        new.forEach { states[it.name] = State(rounds.getValue(it.name)) }
        for (kind in kinds) kind.syncedWith(room.takeIf { kind.name in states })
        return new.isNotEmpty()
    }

    /** Keeps what [changes] brought of the kinds that are on. With [isAll] everything there is was asked for. */
    fun take(changes: RoomChanges, isAll: Boolean, own: String) {
        devices = changes.ids.filter { SyncDocs.kindOf(it) == SyncDocs.DEVICE }.mapTo(HashSet(), SyncDocs::deviceOf)
        states.forEach { (name, state) ->
            state.arrived = (state.arrived + changes.docs.filterKeys { SyncDocs.kindOf(it) == name }).filterKeys { it in changes.ids }
            // Gone from the server (set up anew, say): it is sent again
            if (SyncDocs.name(own, name) !in changes.ids) state.sent = null
            if (isAll) state.isComplete = true
        }
    }

    /**
     * The names of the kinds of which the device [deviceId] has a document among the [known], and
     * this device not all that it says, as far as it can tell.
     */
    suspend fun notAllHere(deviceId: String, isOwn: Boolean, known: Set<String>): Set<String> = kinds.filter { kind ->
        val id = SyncDocs.name(deviceId, kind.name)
        id in known && !(kind.hasAllItSent() && (isOwn || states[kind.name]?.hasAllOf(id) == true))
    }.mapTo(LinkedHashSet()) { it.name }

    suspend fun bringTogether(place: KindsPlace) = working.withLock {
        for (kind in kinds) states[kind.name]?.let { bringTogether(kind, it, place) }
    }

    private suspend fun bringTogether(kind: SyncedKind, state: State, place: KindsPlace) {
        // This device's own document may hold what is nowhere else any more: not before it has come
        if (!state.isComplete) return
        // 0.17.0 knows none of the kinds: a device removed there leaves its documents of them behind
        val others = state.arrived.filterKeys { id -> SyncDocs.deviceOf(id).let { it != place.deviceId && it in devices } }
        if (state.together?.isSameAs(others) == true) return
        val own = SyncDocs.name(place.deviceId, kind.name)
        val documents = state.arrived.filterKeys { it in others || it == own }.mapValues { (id, sealed) ->
            KindDocument(isOwn = id == own) {
                place.room.openKind(id, sealed) ?: null.also { Log.w(TAG, "A document can't be opened: ${kind.name}") }
            }
        }
        state.together = null
        state.notTogether = try {
            kind.bringTogether(documents.values.toList(), state.round)
            state.together = others
            state.unread = documents.filterValues { !it.isRead }.keys
            null
        } catch (e: SyncException) {
            e.message
        }
    }

    /**
     * Sends what is new, and takes this device's documents of the kinds that are off away. [known]
     * are the names of the documents on the server, as far as known.
     */
    suspend fun send(place: KindsPlace, known: MutableSet<String>, isShown: Boolean) = working.withLock {
        for (kind in kinds) {
            val id = SyncDocs.name(place.deviceId, kind.name)
            val state = states[kind.name]
            if (state != null) {
                send(kind, state, place, isShown)
                if (state.sent != null) known += id
            } else if (id in known && kind.hasAllItSent()) {
                place.server.delete(place.room.name, id)
                known -= id
            }
        }
    }

    private suspend fun send(kind: SyncedKind, state: State, place: KindsPlace, isShown: Boolean) {
        // Its document on the server may say what is nowhere else any more: nothing takes its place before it has come
        if (!state.isComplete) return
        val id = SyncDocs.name(place.deviceId, kind.name)
        if (place.documents.isReplaced(id)) state.sent = null
        if (!state.knowsBefore) {
            state.knowsBefore = true
            val before = state.arrived[id]
            state.sent = withContext(worker) {
                val document = before?.let { place.room.openKind(id, it) }
                document?.let { SyncCrypto.digest(it) }.also { document?.fill(0) }
            }
        }
        val revision = kind.revision
        val now = clock()
        // One that was refused has cost as much as one that was taken: the next waits as long
        if (state.sent != null || state.refused != null) {
            if (state.refused == null && state.sentRevision == revision) return
            val last = sentAt[state.round.id] ?: 0
            val isUrgent = kind.isUrgent(state.sentRevision)
            val isMetered = !isUrgent && kind.meteredGapMillis > 0 && !kind.keepsWhatIsGone(state.sentRevision) && isMetered()
            val gap = when {
                isUrgent -> minOf(kind.gapMillis, if (state.refused == null) URGENT_GAP_MS else TRY_REFUSED_AGAIN_MS)
                isMetered -> kind.meteredGapMillis
                else -> kind.gapMillis
            }
            val left = last + gap - now
            if ((isShown || isMetered) && left in 1..gap) {
                // Anew each time, as it may be sooner now
                state.later?.cancel()
                state.later = sendIn(left)
                return
            }
        }
        state.notSent = try {
            val document = documentOf(kind, state, place) ?: return
            try {
                if (send(document, kind, state, place) && kind.gapMillis > 0) sentAt = sentAt + (state.round.id to now)
            } finally {
                document.fill(0)
            }
            // Of a refused one the others know nothing: what was taken out has yet to reach them
            if (state.refused == null) state.sentRevision = revision
            state.refused?.why
        } catch (e: SyncException) {
            if (e.isTransient) throw e
            e.message
        }
    }

    private suspend fun documentOf(kind: SyncedKind, state: State, place: KindsPlace): ByteArray? {
        kind.document(state.round)?.let { return it }
        // Just turned on, or what was here is lost and begun anew
        state.together = null
        bringTogether(kind, state, place)
        return kind.document(state.round)
    }

    /** Returns whether it was sent, which it isn't if it says what the last one did. The server may have [State.refused] it. */
    private suspend fun send(document: ByteArray, kind: SyncedKind, state: State, place: KindsPlace): Boolean {
        val digest = withContext(worker) { SyncCrypto.digest(document) }
        if (digest.contentEquals(state.sent)) {
            state.refused = null
            return false
        }
        state.refused?.let { if (digest.contentEquals(it.digest) && clock() - it.at in 0..TRY_REFUSED_AGAIN_MS) return false }
        val id = SyncDocs.name(place.deviceId, kind.name)
        val sealed = withContext(worker) { place.room.sealKind(id, document) }
        // Turned off meanwhile
        if (states[kind.name] !== state) return false
        try {
            if (sealed.size > MAX_SEALED) throw SyncException(TOO_MUCH)
            // Until it is known to have arrived, what the server has is not known
            state.sent = null
            place.documents.put(id, sealed)
            state.sent = digest
            state.refused = null
        } catch (e: SyncException) {
            if (e.isTransient) throw e
            state.refused = Refused(digest, clock(), e.message)
        }
        return true
    }

    private fun Map<String, ByteArray>.isSameAs(other: Map<String, ByteArray>) =
        keys == other.keys && all { (id, sealed) -> sealed.contentEquals(other[id]) }

    private companion object {
        /** What the server takes for one document. */
        const val MAX_SEALED = 2 * 1024 * 1024

        /** A server that was full may have room again. */
        const val TRY_REFUSED_AGAIN_MS = 5 * 60_000L

        /** For who takes out one page after the other. */
        const val URGENT_GAP_MS = 60_000L
    }
}
