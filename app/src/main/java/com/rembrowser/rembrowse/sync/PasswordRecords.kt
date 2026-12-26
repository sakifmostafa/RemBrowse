package com.rembrowser.rembrowse.sync

import android.util.Log
import com.rembrowser.rembrowse.model.SavedLogin
import java.nio.ByteBuffer
import java.util.Arrays
import org.json.JSONArray
import org.json.JSONObject

/**
 * A saved login with its password, as bytes that can be wiped, and with what it takes to bring it
 * together with another device's state of it. The password and the user name may each have been
 * changed on another device, so each has a time of its own: were there one for both, correcting
 * the name on one device would bring the old password back on the other.
 *
 * [SavedLogin.changedMillis] is what the user is told, and may be unknown. The times here only decide
 * what counts. A change made to something is always later than what it was made to: well after it if
 * the user made it to this very login, and right after it if it only went along ([goingWith]).
 */
internal class PasswordRecord(
    val login: SavedLogin,
    val password: ByteArray,
    /** When it got this [password], as far as anyone knows; 0 if nobody does. */
    val setAt: Long,
    /** When it was saved, or changed in any other way than its password. */
    val namedAt: Long,
    /** No deletion before this counts: see [ChangeTimes.kept]. */
    val keptAt: Long
) {
    val times: ChangeTimes get() = ChangeTimes(maxOf(setAt, namedAt), keptAt)

    /** The time of a change the user makes to it [now], well after any that only went along ([goingWith]). */
    fun nextChange(now: Long): Long = maxOf(now, times.changed + STEP_MILLIS)

    /**
     * That it is deleted [now]. One that isn't [shown][RecordRules.shown] goes with the one that is, but
     * only as it is known here, or as it went along elsewhere. What the user did to this very login on
     * another device still counts if it is dated later than the last change known here, where they never saw it.
     */
    fun removal(now: Long, isShown: Boolean): Removal {
        val next = nextChange(now)
        val changed = if (isShown) next else times.changed + STEP_MILLIS / 2
        return Removal(ChangeTimes(changed, kept = maxOf(next, keptAt)), at = now)
    }

    /**
     * This one once the user has made [new] of [old], which was for the same account: changed in what
     * it had in common with it. That is dated right after what is known here, as whatever the user did
     * to this very login on another device meanwhile counts for more.
     */
    fun goingWith(old: PasswordRecord, new: PasswordRecord): PasswordRecord {
        val takesPassword = password.contentEquals(old.password) && !password.contentEquals(new.password)
        val source = if (takesPassword) new else this
        return PasswordRecord(
            login.copy(username = new.login.username, changedMillis = source.login.changedMillis),
            source.password.copyOf(),
            setAt = if (takesPassword) setAt + 1 else setAt,
            namedAt = if (login.username != new.login.username) namedAt + 1 else namedAt,
            keptAt = keptAt
        )
    }

    fun wipe() = password.fill(0)

    fun isSameAs(other: PasswordRecord) = login == other.login && password.contentEquals(other.password) &&
        setAt == other.setAt && namedAt == other.namedAt && keptAt == other.keptAt

    /** Without the password, which lies elsewhere: here is only how long it is. */
    fun toJson(): JSONObject = JSONObject()
        .put("id", login.id)
        .put("site", login.origin)
        .put("user", login.username)
        .put("changed", login.changedMillis)
        .put("set", setAt)
        .put("named", namedAt)
        .put("kept", keptAt)
        .put("length", password.size)

    override fun toString() = "PasswordRecord"

    companion object {
        private const val STEP_MILLIS = 1_000L

        /** What [toJson] wrote, with its password, which is the next in [passwords]. */
        fun of(json: JSONObject, passwords: ByteBuffer): PasswordRecord {
            val changedMillis = if (json.isNull("changed")) null else json.getLong("changed")
            val length = json.getInt("length")
            require(length in 0..passwords.remaining())
            return PasswordRecord(
                login = SavedLogin(json.getString("id"), json.getString("site"), json.getString("user"), changedMillis),
                password = ByteArray(length).also(passwords::get),
                // Saved before there were these times: then the date the user is shown is all that is known
                setAt = json.optLong("set", changedMillis ?: 0),
                namedAt = json.optLong("named", 0),
                keptAt = json.optLong("kept", 0)
            )
        }

        /** Of a login that was removed only its id and times are left. */
        fun toJson(removed: Map<String, Removal>) = JSONObject().apply {
            removed.toSortedMap().forEach { (id, removal) ->
                put(id, JSONArray().put(removal.at).put(removal.upTo.changed).put(removal.upTo.kept))
            }
        }

        fun removedOf(json: JSONObject?): Map<String, Removal> = json?.keys()?.asSequence().orEmpty().mapNotNull { id ->
            val times = json?.optJSONArray(id)?.takeIf { it.length() >= 3 } ?: return@mapNotNull null
            id to Removal(ChangeTimes(times.optLong(1), kept = times.optLong(2)), at = times.optLong(0))
        }.toMap()
    }
}

/** How two devices' passwords are brought together: by the logins' ids. The user has each account of a site once. */
internal object PasswordRules : RecordRules<PasswordRecord>() {
    override fun timesOf(record: PasswordRecord) = record.times

    override fun kept(record: PasswordRecord, at: Long) =
        PasswordRecord(record.login, record.password, record.setAt, record.namedAt, keptAt = maxOf(record.keptAt, at))

    private val byPassword = compareBy<PasswordRecord>({ it.setAt }, { it.login.changedMillis ?: -1L })
        .thenComparator { one, other -> Arrays.compareUnsigned(one.password, other.password) }
    private val byName = compareBy<PasswordRecord>({ it.namedAt }, { it.login.username })

    override fun newest(one: PasswordRecord, other: PasswordRecord): PasswordRecord {
        val password = maxOf(one, other, byPassword)
        val name = maxOf(one, other, byName)
        val login = name.login.copy(changedMillis = password.login.changedMillis)
        return PasswordRecord(login, password.password, password.setAt, name.namedAt, maxOf(one.keptAt, other.keptAt))
    }

    override fun uniqueBy(record: PasswordRecord) = accountOf(record.login.origin, record.login.username, record.password)

    /**
     * What the user has once. Without a user name nobody knows whose a password is, and another one
     * may be another account's: only the same password is then the same login.
     */
    fun accountOf(origin: String, username: String, password: ByteArray): Any =
        origin to username.ifEmpty { ByteBuffer.wrap(password) }

    /**
     * The password set last counts, whatever else was changed since. It goes by the time that a change
     * is always later than, or what the user has just entered could end up behind another one.
     */
    override val preference: Comparator<PasswordRecord> = compareBy({ it.setAt }, { it.namedAt }, { it.login.id })
}

/**
 * What a device says of its passwords: their list, zipped, with its length before it, then the
 * passwords in the list's order. They aren't zipped with it, as what zips keeps bytes that can't be
 * wiped. The zeros behind them hide from the server how long a new password is.
 */
internal object PasswordDocument {
    private const val BLOCK = 1024

    /** For the caller to wipe. */
    fun write(records: RecordsById<PasswordRecord>): ByteArray {
        val logins = records.live.values.sortedBy { it.login.id }
        val list = JSONObject()
            .put("v", DeviceDocument.VERSION)
            .put("logins", JSONArray().apply { logins.forEach { put(it.toJson()) } })
            .put("removed", PasswordRecord.toJson(records.removed))
            .toString().toByteArray()
        if (list.size > SyncCrypto.MAX_PLAIN) throw SyncException(TOO_MUCH)
        val zipped = SyncCrypto.zip(list)
        val size = Int.SIZE_BYTES + zipped.size + logins.sumOf { it.password.size }
        val document = ByteBuffer.allocate((size + BLOCK - 1) / BLOCK * BLOCK)
        document.putInt(zipped.size).put(zipped)
        logins.forEach { document.put(it.password) }
        return document.array()
    }

    /** Null when it can't be read, or a later version wrote it. The records are for the caller to wipe. */
    fun read(document: KindDocument): RecordsById<PasswordRecord>? {
        val bytes = document.open() ?: return null
        val records = mutableListOf<PasswordRecord>()
        return try {
            val left = ByteBuffer.wrap(bytes)
            val length = left.getInt()
            require(length in 0..left.remaining())
            val list = JSONObject(SyncCrypto.unzip(ByteArray(length).also(left::get))!!)
            require(list.getInt("v") in 1..DeviceDocument.VERSION)
            val logins = list.getJSONArray("logins")
            for (i in 0 until logins.length()) records += PasswordRecord.of(logins.getJSONObject(i), left)
            RecordsById(records.associateBy { it.login.id }, PasswordRecord.removedOf(list.optJSONObject("removed")))
                .also { document.isRead = true }
        } catch (_: Exception) {
            // Not what kind of failure: its text may quote what it came across
            Log.w("Sync", "A document with passwords can't be read")
            records.forEach { it.wipe() }
            null
        } finally {
            bytes.fill(0)
        }
    }
}
