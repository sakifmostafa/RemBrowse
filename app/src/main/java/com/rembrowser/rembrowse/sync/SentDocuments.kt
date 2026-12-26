package com.rembrowser.rembrowse.sync

/**
 * Sends this device's documents, and notices when the server has an older one than was sent last. A
 * request that was given up may arrive all the same, even after the next one, and the server keeps
 * what comes last. Believed to be there, the newer document would reach no other device.
 */
internal class SentDocuments(private val server: SyncServer, private val room: String) {
    /** The documents of the requests given up, by name. A hash will do: a wrong one costs a request. */
    private val givenUp = HashMap<String, ArrayDeque<Int>>()
    private val replaced = HashSet<String>()

    suspend fun put(id: String, sealed: ByteArray) {
        var hasArrived = false
        try {
            server.put(room, id, sealed)
            hasArrived = true
        } finally {
            if (!hasArrived) givenUp.getOrPut(id, ::ArrayDeque).apply {
                add(sealed.contentHashCode())
                if (size > MAX_GIVEN_UP) removeFirst()
            }
        }
    }

    /** To be told each answer of the server: it hands this device its own documents, too. */
    fun take(changes: RoomChanges) {
        for ((id, sealed) in changes.docs) {
            if (givenUp[id]?.remove(sealed.contentHashCode()) == true) replaced += id
        }
    }

    /** Whether the document [id] is to be sent again, as an older one has taken its place. Says so once. */
    fun isReplaced(id: String): Boolean = replaced.remove(id)

    private companion object {
        /** While the server is away, each change here is a request given up. */
        const val MAX_GIVEN_UP = 100
    }
}
