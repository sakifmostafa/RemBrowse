package com.rembrowser.rembrowse.sync

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * A kind of thing that is kept the same on a person's devices, beside the bookmarks and tabs, for
 * whoever turns it on. As with the bookmarks, every device holds everything and says so in a
 * document of its own: what there is, with the time each thing last changed, and what was removed.
 * What a document doesn't mention was not removed.
 *
 * Used on the main thread.
 */
interface SyncedKind {
    /** What its documents end in ([SyncDocs]): at most twelve letters from a to z. */
    val name: String

    /** Emits whenever this device's document may say something else. */
    val changes: Flow<Any?>

    /** Equal to what it was as long as the document says the same. Asked often, so it takes no work. */
    val revision: Any?

    /** The least time between two documents while the window is shown: each one wakes the other devices. */
    val gapMillis: Long get() = 0

    /** The same on a metered connection, such as mobile data. There it counts when the window goes, too. */
    val meteredGapMillis: Long get() = 0

    /**
     * Whether something was done here that the other devices are to hear of soon, whatever [gapMillis]
     * says. [sent] is the [revision] this device's document was last made of, null if that isn't known.
     */
    fun isUrgent(sent: Any?): Boolean = false

    /**
     * Whether this device's document still has what is taken out by now, here or on another device.
     * It then goes as if the connection weren't metered: the other device may leave, and one that
     * joins would get it back from here. [sent] is the same as for [isUrgent].
     */
    fun keepsWhatIsGone(sent: Any?): Boolean = false

    /**
     * Whether it takes the screen lock to turn this on, and to add a device while any has it on:
     * whoever adds one gets all that is synced.
     */
    val isSecret: Boolean get() = false

    /**
     * Told a moment after each start, and whenever it changes, whether this is on: with the
     * [marker] of the devices it is synced with, or null. While it is off, nothing is noted for them.
     */
    fun syncedWith(marker: Marker?) = Unit

    /**
     * Brings what is here together with the [documents] of all devices, and keeps the result.
     *
     * The [round] is another one each time the user turns this kind on. The first time in a round
     * this device is joining the others (see [RecordRules.together]).
     *
     * Throws a [SyncException] if it can't be done now, and has then changed nothing. It is tried again.
     */
    suspend fun bringTogether(documents: List<KindDocument>, round: SyncRound)

    /**
     * This device's document, for the caller to wipe; null as long as [bringTogether] has not been
     * done in this [round]. Throws a [SyncException] as that does.
     */
    suspend fun document(round: SyncRound): ByteArray?

    /**
     * Whether what is here has all that this device's document says. It hasn't if it can't be read,
     * or was lost and is not yet back. The document may then be all there is left of it, and stays
     * on the server though this was turned off.
     */
    suspend fun hasAllItSent(): Boolean
}

/** Makes marks that stand for a text where that must not be read. */
fun interface Marker {
    /** The same on all the devices, and only they can tell whether it stands for a given text. */
    fun markOf(text: String): String
}

/** What a device last said of a [SyncedKind], sealed until it is asked for. */
class KindDocument internal constructor(
    /** What this device itself sent before: of use if it has lost what it had. */
    val isOwn: Boolean,
    private val opened: () -> ByteArray?
) {
    /** Whether what it says is known by now. */
    var isRead = false
        internal set

    /** For the caller to wipe; null when it can't be opened. */
    fun open(): ByteArray? = opened()
}

/**
 * Those that count for what was last brought together in the round with the id [last]. This
 * device's own is from before that was turned off, if it was: what was removed here since would be
 * back with it.
 */
internal fun List<KindDocument>.countingIn(round: SyncRound, last: String?): List<KindDocument> =
    filter { !it.isOwn || last == null || last == round.id }

/** A document in JSON, as its bytes. */
internal fun JSONObject.toDocument(): ByteArray {
    val bytes = put("v", DeviceDocument.VERSION).toString().toByteArray()
    if (bytes.size > SyncCrypto.MAX_PLAIN) throw SyncException(TOO_MUCH)
    return SyncCrypto.zip(bytes)
}

/** Null when the document can't be read, or a later version wrote it, whose meaning this one can't know. */
internal fun KindDocument.json(): JSONObject? = open()?.let(SyncCrypto::unzip)
    ?.let { runCatching { JSONObject(it) }.getOrNull() }
    ?.takeIf { it.optInt("v") in 1..DeviceDocument.VERSION }
    ?.also { isRead = true }

/** The same as the server's answer to a document that is too large. */
internal const val TOO_MUCH = "There is more to sync than the server takes."

/**
 * [SyncedKind.bringTogether] for what the main thread holds: [together] works on what is there at
 * the moment, elsewhere, and once more if that has changed meanwhile.
 */
internal suspend fun <T> bringTogether(worker: CoroutineDispatcher, current: () -> T, apply: (T) -> Unit, together: (T) -> T) {
    while (true) {
        val here = current()
        val new = withContext(worker) { together(here) }
        if (current() != here) continue
        if (new != here) apply(new)
        return
    }
}
