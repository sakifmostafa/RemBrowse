package com.rembrowser.rembrowse.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Log
import com.rembrowser.rembrowse.model.ImportCounts
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PasswordCsv
import com.rembrowser.rembrowse.model.PasswordList
import com.rembrowser.rembrowse.model.SaveOffer
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.model.isShortNumber
import com.rembrowser.rembrowse.sync.KEEP_REMOVALS_MILLIS
import com.rembrowser.rembrowse.sync.KindDocument
import com.rembrowser.rembrowse.sync.PasswordDocument
import com.rembrowser.rembrowse.sync.PasswordRecord
import com.rembrowser.rembrowse.sync.PasswordRules
import com.rembrowser.rembrowse.sync.RecordsById
import com.rembrowser.rembrowse.sync.Removal
import com.rembrowser.rembrowse.sync.SyncException
import com.rembrowser.rembrowse.sync.SyncRound
import com.rembrowser.rembrowse.sync.countingIn
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "PasswordStore"

/** What came of asking the [PasswordStore] for something. */
sealed interface PasswordAccess<out T> {
    class Done<out T>(val value: T) : PasswordAccess<T>

    /**
     * It didn't work this time: the keystore is busy, or the storage full. Everything is as it was,
     * and later it may work.
     */
    data object NotNow : PasswordAccess<Nothing>

    /**
     * What is saved can never be opened again: its key is gone from the keystore, or the file is
     * damaged. It stays there until the user gives it up ([PasswordStore.startAgain]).
     */
    data object Lost : PasswordAccess<Nothing>
}

/** All passwords as a CSV file, which anyone can read: [wipe] it once it is written. */
class PasswordExport(val file: ByteArray, val count: Int) {
    fun wipe() = file.fill(0)
}

/** What came of changing a saved login. */
enum class LoginEdit {
    SAVED,

    /** Another login of the same site has that user name. */
    TAKEN,

    /** It was deleted meanwhile. */
    GONE
}

/** The key that seals the passwords; replaced in tests, which have no Android keystore. */
internal interface PasswordKey {
    /** Null when there is none. */
    fun find(): SecretKey?
    fun create(): SecretKey
    fun delete()
}

/**
 * The key in the Android keystore, which does the sealing itself and never hands the key out. It
 * asks for no screen lock: passwords are saved and chosen without one, and Settings asks for it
 * before it shows any.
 */
private object KeystorePasswordKey : PasswordKey {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "rembrowse_passwords"

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    override fun find(): SecretKey? = keyStore().getKey(ALIAS, null) as SecretKey?

    override fun create(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    override fun delete() = keyStore().deleteEntry(ALIAS)
}

/**
 * The saved passwords: one file, sealed as a whole with AES-GCM, the sites and user names in it
 * too. It is opened for each thing asked and nothing of it is kept in between. The passwords lie
 * behind the list, not in it, so that only the one asked for becomes a string, which can't be
 * wiped; the bytes of the others are.
 *
 * What is saved is the only copy there may be, so:
 * - The file is replaced as a whole or not at all: the new content is written beside it, and takes
 *   its place once it is on the storage. A crash in between leaves both, and the newer one counts.
 * - Nothing is written unless what is there has been opened, and nothing is deleted because it
 *   can't be: the keystore may only be busy.
 *
 * The file is in the folder Android never backs up, whatever the manifest says. One for the
 * process, since two would write over each other's changes; from any thread but the main one,
 * as the keystore takes its time.
 *
 * It also holds all there is to remember for syncing the passwords (PasswordSync), and brings them
 * together with the other devices' in one change of the file: of a login that was deleted the id
 * and the time stay, for a year.
 */
class PasswordStore internal constructor(
    directory: File,
    private val key: PasswordKey,
    private val now: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(context.noBackupFilesDir, KeystorePasswordKey)

    private val file: Path = File(directory, "passwords").toPath()

    /** The content that is to take [file]'s place, until it has. */
    private val next: Path = File(directory, "passwords.new").toPath()

    /**
     * Whether what is deleted is noted for the user's other devices. While the passwords aren't synced
     * that is this device's own business. Until it is known, a moment after each start, they may be.
     */
    @Volatile
    internal var isSynced = true

    private val _changes = MutableStateFlow(0)

    /** Goes up with every change, for whoever is showing what is saved. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** Everything but the passwords. */
    fun list(): PasswordAccess<PasswordList> = opened { content ->
        PasswordList(content.entries.map { it.login }, content.neverSites.toList())
    }

    /** The logins saved for exactly the site [origin]. */
    fun loginsFor(origin: String): PasswordAccess<List<SavedLogin>> = opened { content ->
        content.entries.map { it.login }.filter { it.origin == origin }
    }

    /** The login [id] with its password, or null when it is gone. */
    fun withPassword(id: String): PasswordAccess<LoginWithPassword?> = opened { content ->
        content.entries.firstOrNull { it.login.id == id }?.let {
            LoginWithPassword(it.login.origin, it.login.username, String(it.password), it.login.changedMillis)
        }
    }

    /** What to ask after a sign-in with [login]; null for nothing. */
    fun offerFor(login: LoginWithPassword): PasswordAccess<SaveOffer?> = opened { content ->
        if (!login.isSavable || login.origin in content.neverSites) null else content.offerFor(login, login.isShortNumber)
    }

    private fun Content.offerFor(login: LoginWithPassword, mayBeCode: Boolean): SaveOffer? {
        val password = login.password.toByteArray()
        val known = entries.filter { it.login.origin == login.origin }
            .map { SaveOffer.Known(it.login, it.password.contentEquals(password), isShortNumber(it.password)) }
        password.fill(0)
        return SaveOffer.after(login.username, mayBeCode, known)
    }

    /**
     * Saves [login]: in the place of the one with its user name, or else of [replaced], or else as
     * a new one. Without a user name it never takes another's place unasked.
     *
     * [asked] is the question the user said yes to. If something else was saved since that came up,
     * from another tab or in Settings, the yes could replace a password it never spoke of. Then
     * nothing is saved, and what there is to ask by now is returned.
     */
    fun save(
        login: LoginWithPassword,
        replaced: String? = null,
        asked: SaveOffer? = null
    ): PasswordAccess<SaveOffer?> = changed { content ->
        check(login.isSavable)
        if (asked != null) {
            // The user has said that it is a password, so a short number is one
            val now = content.offerFor(login, mayBeCode = false)
            if (now != null && now != asked) return@changed now
        }
        val ofSite = content.entries.filter { it.login.origin == login.origin }
        val old = ofSite.firstOrNull { login.username.isNotEmpty() && it.login.username == login.username }
            ?: ofSite.firstOrNull { it.login.id == replaced }
        val username = login.username.ifEmpty { old?.login?.username.orEmpty() }
        val password = login.password.toByteArray()
        if (old != null) {
            content.change(old, old.changedTo(username, password))
        } else {
            val new = SavedLogin(newId(), login.origin, username, changedMillis = now())
            content.put(PasswordRecord(new, password, setAt = now(), namedAt = now(), keptAt = 0))
        }
        null
    }

    /**
     * With this user name and [password]. The password counts as set now only if it is another one:
     * with a name added to it, an old one would take the place of the one set on another device since.
     */
    private fun PasswordRecord.changedTo(username: String, password: ByteArray): PasswordRecord {
        val at = nextChange(now())
        val isSamePassword = password.contentEquals(this.password)
        return PasswordRecord(
            login.copy(username = username, changedMillis = if (isSamePassword) login.changedMillis else now()),
            password,
            setAt = if (isSamePassword) setAt else at,
            namedAt = if (username == login.username) namedAt else at,
            keptAt = keptAt
        )
    }

    /** Changes the login [id]; without a [password] that stays as it is. */
    fun edit(id: String, username: String, password: String?): PasswordAccess<LoginEdit> = changed { content ->
        val old = content.entries.firstOrNull { it.login.id == id } ?: return@changed LoginEdit.GONE
        val isTaken = username != old.login.username &&
            content.entries.any { it.login.origin == old.login.origin && it.login.username == username }
        if (isTaken) return@changed LoginEdit.TAKEN
        check(username.length <= LoginWithPassword.MAX_LENGTH)
        check(password == null || password.length in 1..LoginWithPassword.MAX_LENGTH)
        content.change(old, old.changedTo(username, password?.toByteArray() ?: old.password.copyOf()))
        LoginEdit.SAVED
    }

    fun delete(id: String): PasswordAccess<Unit> = changed { it.remove(id, now(), isNoted = isSynced) }

    /** Whether sign-ins on [origin] are never to be offered for saving. */
    fun setNever(origin: String, never: Boolean): PasswordAccess<Unit> = changed { it.setNever(origin, never) }

    /**
     * Saves [logins], which came from a file. They replace other passwords saved for the same site
     * and user name, unless the file's is known to be the older one; without a user name they are
     * saved beside them, as nobody knows whose they are. Most files don't say when a
     * password was changed, and then it stays unknown ([ImportCounts.undated]): with a date made up
     * here, an old password would pass for a new one in the next import, and in other browsers. Nor
     * does it count as set now on the user's other devices, where a newer one may be saved. With
     * [isTrial] it only counts what would come of it.
     */
    fun importLogins(logins: List<LoginWithPassword>, isTrial: Boolean = false): PasswordAccess<ImportCounts> =
        if (isTrial) opened { it.add(logins) } else changed { it.add(logins) }

    private fun Content.add(logins: List<LoginWithPassword>): ImportCounts {
        val known = HashMap<Any, PasswordRecord>()
        entries.forEach { known.putIfAbsent(PasswordRules.uniqueBy(it), it) }
        fun keep(place: Any, record: PasswordRecord) {
            // First, as the key that is there may hold the very bytes that are wiped now
            known -= place
            known[place] = put(record)
        }
        var counts = ImportCounts()
        for (login in logins) {
            val password = login.password.toByteArray()
            val place = PasswordRules.accountOf(login.origin, login.username, password)
            val old = known[place]
            // The file may say anything, but no password was changed later than now
            val changedMillis = login.changedMillis?.coerceAtMost(now())
            val savedMillis = old?.login?.changedMillis
            when {
                !login.isSavable || old == null && known.size >= PasswordCsv.MAX_LOGINS ->
                    counts = counts.copy(leftOut = counts.leftOut + 1)
                old == null -> {
                    val new = SavedLogin(newId(), login.origin, login.username, changedMillis)
                    keep(place, PasswordRecord(new, password, setAt = changedMillis ?: 0, namedAt = now(), keptAt = 0))
                    counts = counts.copy(added = counts.added + 1)
                }
                password.contentEquals(old.password) -> {
                    // The file may know its date
                    if (savedMillis == null && changedMillis != null) {
                        val dated = old.login.copy(changedMillis = changedMillis)
                        keep(place, PasswordRecord(dated, password, maxOf(old.setAt, changedMillis), old.namedAt, old.keptAt))
                    }
                    counts = counts.copy(unchanged = counts.unchanged + 1)
                }
                changedMillis != null && savedMillis != null && changedMillis < savedMillis ->
                    counts = counts.copy(leftOut = counts.leftOut + 1)
                else -> {
                    val changed = old.login.copy(changedMillis = changedMillis)
                    // Newer than the one here, which is all that is known
                    val setAt = maxOf(changedMillis ?: 0, old.setAt + 1)
                    keep(place, PasswordRecord(changed, password, setAt, namedAt = old.nextChange(now()), old.keptAt))
                    val isUndated = changedMillis == null || savedMillis == null
                    counts = counts.copy(changed = counts.changed + 1, undated = counts.undated + if (isUndated) 1 else 0)
                }
            }
        }
        return counts
    }

    /**
     * All logins as a file, for the caller to write. Not written from in here: where the user wants
     * it can take its time, or never answer, and pages would wait for their passwords meanwhile.
     */
    fun export(): PasswordAccess<PasswordExport> = opened { content ->
        val logins = content.entries.sortedWith(compareBy({ it.login.origin }, { it.login.username }))
        PasswordExport(PasswordCsv.write(logins.map { PasswordCsv.Line(it.login, it.password) }), logins.size)
    }

    /**
     * Gives up passwords that can never be opened again, and starts with none. Leaves everything
     * alone if they can be opened after all, or only can't just now.
     */
    @Synchronized
    fun startAgain(): PasswordAccess<Unit> = when (val access = list()) {
        is PasswordAccess.Done -> PasswordAccess.Done(Unit)
        PasswordAccess.NotNow -> PasswordAccess.NotNow
        PasswordAccess.Lost -> trying {
            Files.deleteIfExists(next)
            Files.deleteIfExists(file)
            key.delete()
            _changes.update { it + 1 }
        }
    }

    /**
     * Brings the logins together with what the user's devices say in [documents] (see [PasswordRules]).
     * If that can't be done or saved now, everything is as it was.
     */
    internal fun bringTogether(documents: List<KindDocument>, round: SyncRound): PasswordAccess<Unit> {
        val others = mutableListOf<RecordsById<PasswordRecord>>()
        return try {
            changed { content ->
                documents.countingIn(round, content.syncRound).mapNotNullTo(others, PasswordDocument::read)
                val isJoining = content.syncRound != round.id
                content.become(PasswordRules.together(content.records, others, isJoining, now()), round)
            }
        } finally {
            // Not before it is written: what came of it has the same bytes
            others.forEach { device -> device.live.values.forEach { it.wipe() } }
        }
    }

    /** Whether what is saved was ever brought together with the other devices'. After [startAgain] it was not. */
    internal fun wasBroughtTogether(): PasswordAccess<Boolean> = opened { it.syncRound != null }

    /** What this device says to the others, for the caller to wipe; null if it was not yet brought together in this [round]. */
    internal fun document(round: SyncRound): PasswordAccess<ByteArray?> = opened { content ->
        if (content.syncRound == round.id) PasswordDocument.write(content.records) else null
    }

    /** What is in the file, while it is open. */
    private class Content(
        val revision: Long = 0,
        logins: List<PasswordRecord> = emptyList(),
        never: List<String> = emptyList(),
        removed: Map<String, Removal> = emptyMap(),
        /** The round of syncing (SyncConfig.rounds) in which the logins were last brought together, or null if they never were. */
        syncRound: String? = null
    ) {
        private val logins = logins.associateByTo(LinkedHashMap()) { it.login.id }
        private val never = LinkedHashSet(never)
        private val removed = LinkedHashMap(removed)

        /** What the user has. */
        val entries: List<PasswordRecord> get() = PasswordRules.shown(logins.values)
        val neverSites: Set<String> get() = never

        /** All there is. Of an account that was saved on two devices that is one more than the user sees. */
        val records: RecordsById<PasswordRecord> get() = RecordsById(logins, removed)
        var syncRound = syncRound
            private set

        var isChanged = false
            private set

        fun put(record: PasswordRecord): PasswordRecord {
            isChanged = true
            return record.also { logins.put(record.login.id, it)?.wipe() }
        }

        /**
         * Makes [new] of the login [old]. The unseen ones for the same account go along, or they would be
         * listed beside it as what it was. None is removed for it: that one may have been changed on a
         * device that is away, or be all there is if [new] is deleted.
         */
        fun change(old: PasswordRecord, new: PasswordRecord) {
            (PasswordRules.sameAs(old, logins.values) - old).forEach { put(it.goingWith(old, new)) }
            put(new)
        }

        /** Removes the login [id], and with it the unseen ones for the same account. */
        fun remove(id: String, now: Long, isNoted: Boolean) {
            val shown = logins[id] ?: return
            for (record in PasswordRules.sameAs(shown, logins.values)) {
                logins -= record.login.id
                if (isNoted) removed[record.login.id] = record.removal(now, isShown = record === shown)
                record.wipe()
            }
            isChanged = true
        }

        fun setNever(origin: String, isNever: Boolean) {
            if (if (isNever) never.add(origin) else never.remove(origin)) isChanged = true
        }

        fun become(together: RecordsById<PasswordRecord>, round: SyncRound) {
            val isSame = syncRound == round.id && removed == together.removed && logins.keys == together.live.keys &&
                logins.values.all { it.isSameAs(together.live.getValue(it.login.id)) }
            if (isSame) return
            // Those that stay may be the very same bytes
            val before = logins.values.filter { old -> together.live[old.login.id]?.password !== old.password }
            val live = together.live.toMap()
            val gone = together.removed.toMap()
            logins.clear()
            logins += live
            removed.clear()
            removed += gone
            syncRound = round.id
            isChanged = true
            before.forEach { it.wipe() }
        }

        fun wipe() = logins.values.forEach { it.wipe() }
    }

    private class LostException : Exception()

    private fun <T> opened(read: (Content) -> T): PasswordAccess<T> = trying {
        val content = read()
        try {
            read(content)
        } finally {
            content.wipe()
        }
    }

    private fun <T> changed(change: (Content) -> T): PasswordAccess<T> = opened { content ->
        change(content).also { if (content.isChanged) write(content) }
    }

    @Synchronized
    private fun <T> trying(block: () -> T): PasswordAccess<T> = try {
        PasswordAccess.Done(block())
    } catch (e: SyncException) {
        // Says itself what is wrong, which has nothing to do with the file
        throw e
    } catch (e: Exception) {
        // Only what kind of exception it is: the text of some quotes what they came across
        if (isLost(e)) {
            Log.w(TAG, "The saved passwords can't be opened any more: ${e.javaClass.name}")
            PasswordAccess.Lost
        } else {
            Log.w(TAG, "The saved passwords could not be opened or written this time: ${e.javaClass.name}")
            PasswordAccess.NotNow
        }
    }

    /** Whether [e] says that the file itself can't be opened. Anything not known to say so is taken for a passing failure. */
    private fun isLost(e: Exception): Boolean = generateSequence<Throwable>(e) { it.cause }.take(10).any {
        it is LostException || it is AEADBadTagException || it is KeyPermanentlyInvalidatedException
    }

    private fun read(): Content {
        // Sure to be gone, not just out of reach: the same goes for the file itself below
        if (Files.notExists(next)) return unseal(file) ?: Content()
        val newer = try {
            unseal(next)
        } catch (e: Exception) {
            if (!isLost(e)) throw e
            null // The crash came while it was being written
        }
        val saved = try {
            unseal(file)
        } catch (e: Exception) {
            if (newer == null || !isLost(e)) throw e
            null
        }
        if (newer != null && newer.revision > (saved?.revision ?: 0)) {
            saved?.wipe()
            putInPlace()
            return newer
        }
        newer?.wipe()
        Files.deleteIfExists(next)
        return saved ?: Content()
    }

    /** The content of [path], or null when there is no such file. */
    private fun unseal(path: Path): Content? {
        if (Files.notExists(path)) return null
        val sealed = Files.readAllBytes(path)
        // A new key would open nothing, and hide that the old one is gone
        val key = key.find() ?: throw LostException()
        if (sealed.size < IV_BYTES + TAG_BITS / 8) throw LostException()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        val plain = cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        try {
            return parse(plain)
        } catch (_: RuntimeException) {
            throw LostException()
        } catch (_: JSONException) {
            throw LostException()
        } finally {
            plain.fill(0)
        }
    }

    /** The list comes first, with its length before it; then the passwords, in the list's order. */
    private fun parse(plain: ByteArray): Content {
        val bytes = ByteBuffer.wrap(plain)
        val list = JSONObject(String(ByteArray(bytes.getInt()).also(bytes::get)))
        val logins = list.getJSONArray("logins")
        val never = list.getJSONArray("never")
        return Content(
            revision = list.getLong("revision"),
            logins = List(logins.length()) { i -> PasswordRecord.of(logins.getJSONObject(i), bytes) },
            never = List(never.length(), never::getString),
            // Neither was there before passwords could be synced
            removed = PasswordRecord.removedOf(list.optJSONObject("removed")),
            syncRound = list.optString("syncRound").ifEmpty { null }
        )
    }

    private fun write(content: Content) {
        val (all, noted) = content.records
        val logins = all.values
        // While they are synced, it is known only when they are brought together whether a device still has one
        val removed = if (content.syncRound != null) noted else noted.filterValues { it.at >= now() - KEEP_REMOVALS_MILLIS }
        val list = JSONObject()
            .put("revision", content.revision + 1)
            .put("logins", JSONArray().apply { logins.forEach { put(it.toJson()) } })
            .put("never", JSONArray(content.neverSites))
            .put("removed", PasswordRecord.toJson(removed))
            .putOpt("syncRound", content.syncRound)
            .toString().toByteArray()
        val plain = ByteBuffer.allocate(Int.SIZE_BYTES + list.size + logins.sumOf { it.password.size })
        plain.putInt(list.size).put(list)
        logins.forEach { plain.put(it.password) }
        val sealed = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // Everything there was has been opened, so nothing is lost should the key have to be a new one
            cipher.init(Cipher.ENCRYPT_MODE, key.find() ?: key.create())
            cipher.iv + cipher.doFinal(plain.array())
        } finally {
            plain.array().fill(0)
        }
        try {
            FileOutputStream(next.toFile()).use {
                it.write(sealed)
                it.fd.sync()
            }
            putInPlace()
        } catch (e: IOException) {
            // Or it would count after all, once the user was told it wasn't saved
            Files.deleteIfExists(next)
            throw e
        }
        _changes.update { it + 1 }
    }

    private fun putInPlace() {
        Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun newId() = UUID.randomUUID().toString()

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** What Settings → Passwords has switches for. */
data class PasswordSettings(
    /** Offers to save the password after a sign-in. */
    val offerToSave: Boolean = true,
    /** RemBrowse's own passwords are used although the device has an app that fills in passwords. */
    val insteadOfAutofillApp: Boolean = false
)

interface PasswordSettingsStore {
    fun load(): PasswordSettings
    fun save(settings: PasswordSettings)
}

/** Nothing in it tells of a site or a user name, so it isn't sealed. */
class SharedPrefsPasswordSettingsStore(context: Context) : PasswordSettingsStore {
    private val prefs = context.getSharedPreferences("passwords", Context.MODE_PRIVATE)

    override fun load() = PasswordSettings(
        offerToSave = prefs.getBoolean("offerToSave", true),
        insteadOfAutofillApp = prefs.getBoolean("insteadOfAutofillApp", false)
    )

    override fun save(settings: PasswordSettings) = prefs.edit()
        .putBoolean("offerToSave", settings.offerToSave)
        .putBoolean("insteadOfAutofillApp", settings.insteadOfAutofillApp)
        .apply()
}
