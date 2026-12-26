package com.rembrowser.rembrowse.data

import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ImportCounts
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PasswordCsv
import com.rembrowser.rembrowse.model.PasswordList
import com.rembrowser.rembrowse.model.SaveOffer
import com.rembrowser.rembrowse.model.SavedLogin
import java.io.File
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** A key in memory, in the place of the Android keystore's. */
internal class FakePasswordKey(var key: SecretKey? = null) : PasswordKey {
    /** What the keystore answers instead, when it fails, and whether it does so only the next time. */
    var failure: Exception? = null
    var failsOnce = false

    override fun find(): SecretKey? {
        val failed = failure ?: return key
        if (failsOnce) failure = null
        throw failed
    }

    override fun create(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }

    override fun delete() {
        key = null
    }
}

/** The value, where nothing was in the way. */
internal fun <T> PasswordAccess<T>.value(): T = when (this) {
    is PasswordAccess.Done -> value
    else -> throw AssertionError("Expected the passwords to open, got $this")
}

/** Saved passwords survive a restart, a crash and a busy keystore, and nobody reads them from the file. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PasswordStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val key = FakePasswordKey()
    private var clock = 1_000L
    private val file get() = File(folder.root, "passwords")
    private val next get() = File(folder.root, "passwords.new")

    /** As after a restart: only the file and the key are left. */
    private fun store() = PasswordStore(folder.root, key, now = { clock })

    private val shop = "https://shop.example"
    private val alice = LoginWithPassword(shop, "alice", "pässwörd, \"quoted\"\n✓")
    private val bob = LoginWithPassword(shop, "bob", "hunter2")
    private val forum = LoginWithPassword("http://forum.example:8080", "", "only a password")

    private fun PasswordStore.saveAll(vararg logins: LoginWithPassword) = logins.forEach { save(it).value() }

    private fun PasswordStore.all(): List<LoginWithPassword> =
        list().value().logins.map { withPassword(it.id).value()!!.copy(changedMillis = null) }

    private fun PasswordStore.idOf(login: LoginWithPassword) =
        list().value().logins.single { it.origin == login.origin && it.username == login.username }.id

    @Test
    fun everythingComesBackAfterARestart() {
        store().saveAll(alice, bob, forum)
        store().setNever("https://bank.example", true).value()

        assertEquals(listOf(alice, bob, forum), store().all())
        assertEquals(listOf("https://bank.example"), store().list().value().neverSites)
        assertEquals(listOf("alice", "bob"), store().loginsFor(shop).value().map { it.username })
        assertEquals(1_000L, store().list().value().logins.first().changedMillis)

        store().setNever("https://bank.example", false).value()
        assertEquals(emptyList<String>(), store().list().value().neverSites)
    }

    @Test
    fun lookingWritesNothing() {
        assertEquals(PasswordList(), store().list().value())
        assertNull(store().withPassword("none").value())
        store().delete("none").value()
        store().setNever(shop, false).value()
        assertEquals("No file and no key for somebody who saves nothing", null, key.key)
        assertEquals(emptyList<File>(), folder.root.listFiles()!!.toList())
    }

    @Test
    fun theFileHoldsNothingReadable() {
        store().saveAll(alice, bob, forum)
        store().setNever("https://bank.example", true).value()
        val sealed = String(file.readBytes(), Charsets.ISO_8859_1)
        for (secret in listOf("alice", "bob", "hunter2", "only a password", "quoted", "shop.example", "forum", "bank", "logins")) {
            assertFalse("\"$secret\" can be read from the file", sealed.contains(secret, ignoreCase = true))
        }
        assertFalse(next.exists())

        // Sealed anew each time: the same content twice doesn't look the same
        val before = file.readBytes()
        store().edit(store().idOf(bob), "bob", "hunter3").value()
        store().edit(store().idOf(bob), "bob", "hunter2").value()
        val after = file.readBytes()
        assertEquals(before.size, after.size)
        assertFalse(before.take(12) == after.take(12))
        assertTrue("Hardly a byte should be the same", before.indices.count { before[it] == after[it] } < before.size / 8)
    }

    @Test
    fun aFileThatWasTamperedWith_isNotOpened_norWrittenOver() {
        store().saveAll(alice, bob)
        val good = file.readBytes()
        for (at in listOf(0, 11, 12, 40, good.size / 2, good.size - 17, good.size - 1)) {
            val bad = good.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
            file.writeBytes(bad)
            assertEquals("Byte $at", PasswordAccess.Lost, store().list())
            assertEquals(PasswordAccess.Lost, store().save(forum))
            assertEquals(PasswordAccess.Lost, store().importLogins(listOf(forum)))
            assertEquals(PasswordAccess.Lost, store().offerFor(forum))
            assertArrayEquals(bad, file.readBytes())
        }
        for (length in listOf(0, 5, 27, 28, good.size - 1)) {
            file.writeBytes(good.copyOf(length))
            assertEquals("Cut to $length", PasswordAccess.Lost, store().list())
        }
        // Whole again, it opens: nothing was given up meanwhile
        file.writeBytes(good)
        assertEquals(listOf(alice, bob), store().all())
    }

    @Test
    fun aMissingKey_isToldFromNothingSaved_andNoNewOneHidesIt() {
        store().saveAll(alice)
        val sealed = file.readBytes()
        val lost = key.key
        key.key = null
        assertEquals(PasswordAccess.Lost, store().list())
        assertEquals(PasswordAccess.Lost, store().save(bob))
        assertEquals(PasswordAccess.Lost, store().setNever(shop, true))
        assertNull("A new key would make it look like a damaged file", key.key)
        assertArrayEquals(sealed, file.readBytes())

        // Should the key come back after all, so do the passwords
        key.key = lost
        assertEquals(listOf(alice), store().all())
    }

    @Test
    fun startingAgain_isForPasswordsThatAreLost_only() {
        store().saveAll(alice)
        store().startAgain().value()
        assertEquals("They can be opened: nothing to give up", listOf(alice), store().all())

        key.failure = ProviderException("busy")
        assertEquals(PasswordAccess.NotNow, store().startAgain())
        key.failure = null
        assertEquals(listOf(alice), store().all())

        key.key = null
        store().startAgain().value()
        assertEquals(PasswordList(), store().list().value())
        assertFalse(file.exists())
        store().saveAll(bob)
        assertEquals(listOf(bob), store().all())
    }

    @Test
    fun aBusyKeystore_losesNothing() {
        // The very first save: no file may come of it
        key.failure = ProviderException("Keystore not ready")
        assertEquals(PasswordAccess.NotNow, store().save(alice))
        assertEquals(emptyList<File>(), folder.root.listFiles()!!.toList())
        key.failure = null
        store().saveAll(alice)

        val sealed = file.readBytes()
        // What Android's keystore throws when its service fails, is locked or can't use the key just now
        val failures = listOf(
            ProviderException("Keystore operation failed", IllegalStateException()),
            UnrecoverableKeyException("Failed to obtain information about key"),
            IllegalBlockSizeException(),
            java.security.InvalidKeyException("Keystore operation failed"),
            android.security.keystore.UserNotAuthenticatedException(),
            IllegalStateException(),
            NullPointerException()
        )
        for (failure in failures) {
            key.failure = failure
            assertEquals(failure.toString(), PasswordAccess.NotNow, store().list())
            assertEquals(PasswordAccess.NotNow, store().loginsFor(shop))
            assertEquals(PasswordAccess.NotNow, store().save(bob))
            assertEquals(PasswordAccess.NotNow, store().delete("any"))
            assertEquals(PasswordAccess.NotNow, store().startAgain())
            assertArrayEquals(sealed, file.readBytes())
            assertFalse(next.exists())
        }
        key.failure = null
        assertEquals(listOf(alice), store().all())
    }

    @Test
    fun aKeyThatWasMadeInvalidForGood_countsAsLost() {
        store().saveAll(alice)
        key.failure = KeyPermanentlyInvalidatedException()
        assertEquals(PasswordAccess.Lost, store().list())
        key.failure = ProviderException(KeyPermanentlyInvalidatedException())
        assertEquals(PasswordAccess.Lost, store().list())
        assertTrue(file.exists())
    }

    @Test
    fun aCrashBetweenWritingAndRenaming_losesNeitherTheOldNorTheNew() {
        store().saveAll(alice)
        val before = file.readBytes()
        store().saveAll(bob)
        // As it was a moment before the rename
        file.renameTo(next)
        file.writeBytes(before)

        assertEquals(listOf(alice, bob), store().all())
        assertFalse("It has taken the old one's place", next.exists())
        assertEquals(listOf(alice, bob), store().all())
    }

    @Test
    fun aCrashBeforeTheFirstRename_losesNothingEither() {
        store().saveAll(alice)
        file.renameTo(next)
        assertEquals(listOf(alice), store().all())
        assertTrue(file.exists() && !next.exists())
    }

    @Test
    fun aCrashWhileWriting_leavesWhatWasThere() {
        store().saveAll(alice)
        val before = file.readBytes()
        store().saveAll(bob)
        val whole = file.readBytes()
        for (length in listOf(0, 10, 28, whole.size - 1)) {
            file.writeBytes(before)
            next.writeBytes(whole.copyOf(length))
            assertEquals("After $length bytes", listOf(alice), store().all())
            assertFalse(next.exists())
        }
        store().saveAll(forum)
        assertEquals(listOf(alice, forum), store().all())
    }

    @Test
    fun aBusyKeystoreAfterACrash_keepsBothFiles() {
        store().saveAll(alice)
        val before = file.readBytes()
        store().saveAll(bob)
        file.renameTo(next)
        file.writeBytes(before)
        key.failure = ProviderException("busy")
        assertEquals(PasswordAccess.NotNow, store().list())
        assertTrue(file.exists() && next.exists())
        key.failure = null
        assertEquals(listOf(alice, bob), store().all())
    }

    @Test
    fun anOlderCopyLeftBeside_isNotTakenForTheNewer() {
        store().saveAll(alice)
        val older = file.readBytes()
        store().saveAll(bob)
        next.writeBytes(older)
        assertEquals(listOf(alice, bob), store().all())
        assertFalse(next.exists())
    }

    @Test
    fun aDamagedFile_withAWholeNewerCopyBeside_isSavedByIt() {
        store().saveAll(alice)
        file.renameTo(next)
        file.writeBytes(ByteArray(100))
        assertEquals(listOf(alice), store().all())
    }

    @Test
    fun storageThatCantBeWritten_changesNothing() {
        store().saveAll(alice)
        folder.root.setWritable(false)
        try {
            assertEquals(PasswordAccess.NotNow, store().save(bob))
            assertEquals(PasswordAccess.NotNow, store().delete(store().idOf(alice)))
            assertEquals("It can still be read", listOf(alice), store().all())
        } finally {
            folder.root.setWritable(true)
        }
        assertFalse(next.exists())
        store().saveAll(bob)
        assertEquals(listOf(alice, bob), store().all())
    }

    @Test
    fun aFileOfALaterVersion_isStillRead() {
        // A later version may add keys to the list and bytes after the passwords
        store().saveAll(alice)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        val list = """{"revision":7,"kind":"later","logins":[{"id":"1","site":"$shop","user":"bob","changed":5,"length":7,"note":"x"}],"never":[],"folders":[1]}"""
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key.key)
        val bytes = list.toByteArray()
        file.writeBytes(cipher.iv + cipher.doFinal(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array() + bytes + "hunter2more".toByteArray()))
        assertEquals(listOf(bob), store().all())
    }

    @Test
    fun saving_takesThePlaceOfTheSameUserName_andOfNobodyUnasked() {
        store().saveAll(alice, bob)
        val aliceId = store().idOf(alice)
        clock = 2_000
        store().saveAll(alice.copy(password = "new"))
        assertEquals(listOf(alice.copy(password = "new"), bob), store().all())
        assertEquals("It stays the same login", aliceId, store().idOf(alice))
        assertEquals(2_000L, store().list().value().logins.first().changedMillis)

        // The same name on another site, port or scheme is another login
        store().saveAll(alice.copy(origin = "http://shop.example"), alice.copy(origin = "https://shop.example:8443"))
        assertEquals(4, store().all().size)
        assertEquals("new", store().withPassword(aliceId).value()!!.password)

        // Without a user name it is a new one, unless told whose it is
        store().saveAll(LoginWithPassword(shop, "", "nobody's"))
        assertEquals(listOf("alice", "bob", ""), store().loginsFor(shop).value().map { it.username })
        store().save(LoginWithPassword(shop, "", "bob's new one"), replaced = store().idOf(bob)).value()
        assertEquals("bob's new one", store().withPassword(store().idOf(bob)).value()!!.password)
        assertEquals("nobody's", store().withPassword(store().loginsFor(shop).value().last().id).value()!!.password)

        // A login of another site is never replaced, whatever id comes with it
        store().save(LoginWithPassword("https://else.example", "eve", "x"), replaced = aliceId).value()
        assertEquals("new", store().withPassword(aliceId).value()!!.password)
    }

    @Test
    fun aUserNameThatBecomesKnown_isAddedToTheLogin() {
        store().saveAll(LoginWithPassword(shop, "", "secret"))
        val id = store().loginsFor(shop).value().single().id
        val offer = store().offerFor(LoginWithPassword(shop, "alice", "secret")).value()
        assertEquals(id, (offer as SaveOffer.Update).login.id)
        val before = store().withPassword(id).value()!!.changedMillis
        clock += 9
        store().save(LoginWithPassword(shop, "alice", "secret"), replaced = id).value()
        assertEquals(listOf(LoginWithPassword(shop, "alice", "secret")), store().all())
        assertEquals("The password is none the newer for it", before, store().withPassword(id).value()!!.changedMillis)
    }

    @Test
    fun offers_areForTheSiteItself_andForNoSiteOnTheNeverList() {
        store().saveAll(alice)
        assertNull("Saved just so", store().offerFor(alice).value())
        assertEquals(SaveOffer.Save, store().offerFor(alice.copy(origin = "https://www.shop.example")).value())
        assertEquals(SaveOffer.Save, store().offerFor(alice.copy(origin = "http://shop.example")).value())
        assertTrue(store().offerFor(alice.copy(password = "other")).value() is SaveOffer.Update)
        store().setNever(shop, true).value()
        assertNull(store().offerFor(alice.copy(password = "other")).value())
        assertEquals("Only that one", SaveOffer.Save, store().offerFor(alice.copy(origin = "https://www.shop.example")).value())
        assertNull("Longer than can be saved", store().offerFor(forum.copy(password = "x".repeat(4_097))).value())
    }

    @Test
    fun offers_knowThePasswordsOfTheOtherAccounts_andWhichAreShortNumbers() {
        val pin = LoginWithPassword(shop, "carol", "1234")
        store().saveAll(alice, bob, pin)
        val slip = store().offerFor(alice.copy(password = bob.password)).value() as SaveOffer.Update
        assertEquals("alice" to "bob", slip.login.username to slip.sameAs?.username)
        assertNull((store().offerFor(alice.copy(password = "other")).value() as SaveOffer.Update).sameAs)

        assertNull("A code, more likely", store().offerFor(alice.copy(password = "123 456")).value())
        assertEquals("carol", (store().offerFor(pin.copy(password = "5678")).value() as SaveOffer.Update).login.username)
        // On another site bob's password says nothing about alice's
        store().saveAll(forum.copy(username = "alice"))
        assertNull((store().offerFor(forum.copy(username = "alice", password = bob.password)).value() as SaveOffer.Update).sameAs)
    }

    @Test
    fun aYesToAQuestionOutOfDate_savesNothing() {
        val pin = alice.copy(password = "1234")
        val asked = store().offerFor(pin).value()
        assertEquals(SaveOffer.Save, asked)
        store().saveAll(alice)
        val byNow = store().save(pin, asked = asked).value() as SaveOffer.Update
        assertEquals(alice.username, byNow.login.username)
        assertEquals(listOf(alice), store().all())

        // To that one, the user knows what is replaced: also by a number, which isn't offered unasked
        assertNull(store().offerFor(pin).value())
        assertNull(store().save(pin, replaced = byNow.login.id, asked = byNow).value())
        assertEquals(listOf(pin), store().all())
    }

    @Test
    fun editing_andDeleting() {
        store().saveAll(alice, bob)
        clock = 9_000
        val id = store().idOf(alice)
        assertEquals(LoginEdit.TAKEN, store().edit(id, "bob", "x").value())
        assertEquals(LoginEdit.GONE, store().edit("no such", "carol", "x").value())
        assertEquals(listOf(alice, bob), store().all())

        assertEquals(LoginEdit.SAVED, store().edit(id, "carol", alice.password).value())
        assertEquals("The password is as old as it was", 1_000L, store().list().value().logins.first().changedMillis)
        assertEquals(LoginEdit.SAVED, store().edit(id, "carol", "new").value())
        assertEquals(9_000L, store().list().value().logins.first().changedMillis)
        assertEquals(LoginWithPassword(shop, "carol", "new", 9_000), store().withPassword(id).value())

        store().delete(id).value()
        assertEquals(listOf(bob), store().all())
        assertNull(store().withPassword(id).value())
    }

    @Test
    fun anImport_saysWhatCameOfIt_andATrialChangesNothing() {
        store().saveAll(alice, bob)
        clock = 5_000
        val logins = listOf(
            alice,
            bob.copy(password = "from the file"),
            forum,
            LoginWithPassword(shop, "dave", ""),
            LoginWithPassword(shop, "erin", "x".repeat(5_000))
        )
        val counts = ImportCounts(added = 1, changed = 1, undated = 1, unchanged = 1, leftOut = 2)
        assertEquals(counts, store().importLogins(logins, isTrial = true).value())
        assertEquals(listOf(alice, bob), store().all())
        assertEquals(counts, store().importLogins(logins).value())
        assertEquals(listOf(alice, bob.copy(password = "from the file"), forum), store().all())
    }

    @Test
    fun anImport_leavesAPasswordThatIsNewerHere() {
        clock = 5_000
        store().saveAll(alice, bob)
        val counts = store().importLogins(
            listOf(alice.copy(password = "old", changedMillis = 4_000), bob.copy(password = "newer", changedMillis = Long.MAX_VALUE))
        ).value()
        assertEquals(ImportCounts(changed = 1, leftOut = 1), counts)
        assertEquals(listOf(alice, bob.copy(password = "newer")), store().all())
        assertEquals("Not in the future, or no file could ever change it again", 5_000L, store().list().value().logins.last().changedMillis)
    }

    @Test
    fun anOldExport_replacesNoNewerPassword() {
        store().saveAll(alice, bob)
        val old = store().export().value().file
        clock = 9_000
        store().saveAll(alice.copy(password = "new"))
        val logins = PasswordCsv.read(old)!!.logins
        assertEquals(ImportCounts(unchanged = 1, leftOut = 1), store().importLogins(logins).value())
        assertEquals(listOf(alice.copy(password = "new"), bob), store().all())
    }

    @Test
    fun aDateNobodyKnows_staysUnknown() {
        fun dates() = store().list().value().logins.associate { it.username to it.changedMillis }
        store().importLogins(listOf(alice, bob)).value()
        assertEquals("Not today's, which would pass for newer than any other", mapOf("alice" to null, "bob" to null), dates())
        val exported = PasswordCsv.read(store().export().value().file)!!.logins
        assertEquals("Nor in an export", listOf(null, null), exported.map { it.changedMillis })

        // A file that knows them. Whether bob's old or new password is in it, nobody can say
        clock = 9_000
        val dated = listOf(alice.copy(changedMillis = 4_000), bob.copy(password = "other", changedMillis = 5_000))
        assertEquals(ImportCounts(changed = 1, undated = 1, unchanged = 1), store().importLogins(dated).value())
        assertEquals(mapOf("alice" to 4_000L, "bob" to 5_000L), dates())

        assertEquals(ImportCounts(changed = 1, undated = 1, unchanged = 1), store().importLogins(listOf(alice, bob)).value())
        assertEquals("A date goes with the password it was for", mapOf("alice" to 4_000L, "bob" to null), dates())
        assertEquals(listOf(alice, bob), store().all())

        store().edit(store().idOf(bob), "bob", "typed here").value()
        assertEquals(9_000L, dates()["bob"])
    }

    @Test
    fun withoutAUserName_onlyTheSamePasswordIsTheSameLogin() {
        val one = LoginWithPassword(shop, "", "one")
        val two = LoginWithPassword(shop, "", "two")
        store().saveAll(alice)
        assertEquals("Whose they are nobody knows", ImportCounts(added = 2), store().importLogins(listOf(one, two)).value())
        assertEquals(listOf(alice, one, two), store().all())

        val exported = PasswordCsv.read(store().export().value().file)!!
        assertEquals(0, exported.leftOut)
        assertEquals(setOf(alice, one, two), exported.logins.map { it.copy(changedMillis = null) }.toSet())
        assertEquals(ImportCounts(unchanged = 3), store().importLogins(exported.logins).value())
        store().delete(store().list().value().logins[1].id).value()
        assertEquals(ImportCounts(added = 1, unchanged = 2), store().importLogins(exported.logins).value())
        assertEquals(listOf(alice, two, one), store().all())

        // One that is there several times, each time with a later date
        val three = List(3) { LoginWithPassword(shop, "", "three", changedMillis = 500L + it) }
        assertEquals(ImportCounts(added = 1, unchanged = 2), store().importLogins(three).value())
        assertEquals(4, store().all().size)
    }

    @Test
    fun noMoreThanSoManyAreImported() {
        val many = List(PasswordCsv.MAX_LOGINS + 5) { LoginWithPassword("https://s$it.example", "me", "p$it") }
        assertEquals(ImportCounts(added = PasswordCsv.MAX_LOGINS, leftOut = 5), store().importLogins(many).value())
        assertEquals("p9999", store().withPassword(store().loginsFor("https://s9999.example").value().single().id).value()!!.password)
    }

    @Test
    fun whatIsExported_canBeImported() {
        store().saveAll(alice, bob, forum)
        val export = store().export().value()
        assertEquals(3, export.count)
        val content = PasswordCsv.read(export.file)!!
        assertEquals(0, content.leftOut)
        assertEquals(setOf(alice, bob, forum), content.logins.map { it.copy(changedMillis = null) }.toSet())
        assertEquals("With their dates", setOf(1_000L), content.logins.map { it.changedMillis }.toSet())

        export.wipe()
        assertTrue(export.file.all { it == 0.toByte() })
        assertEquals("What is saved is not touched", listOf(alice, bob, forum), store().all())
    }

    @Test
    fun nothingOfALogin_isLoggedOrPrinted() {
        ShadowLog.clear()
        val secrets = listOf("alice", "hunter2", "shop.example")
        val login = LoginWithPassword(shop, "alice", "hunter2")
        store().saveAll(login)
        key.failure = IllegalStateException("alice hunter2 $shop")
        store().list()
        key.failure = null
        val sealed = file.readBytes()
        // Opens, but holds no list: org.json's exceptions quote all they were given
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key.key)
        val broken = "{\"logins\": \"alice hunter2 $shop".toByteArray()
        file.writeBytes(cipher.iv + cipher.doFinal(java.nio.ByteBuffer.allocate(4).putInt(broken.size).array() + broken))
        assertEquals(PasswordAccess.Lost, store().list())
        file.writeBytes(sealed)

        val saved = store().list().value()
        val printed = listOf(
            login, saved, saved.logins, saved.logins.single(), SaveOffer.Which(saved.logins),
            SaveOffer.Update(saved.logins.single(), sameAs = saved.logins.single()),
            store().list(), store().withPassword(saved.logins.single().id),
            SaveOffer.Known(saved.logins.single(), hasSamePassword = true, isShortNumber = false),
            store().export(), store().export().value(), PasswordCsv.Content(listOf(login), 0),
            PasswordCsv.Line(saved.logins.single(), "hunter2".toByteArray())
        ).map { it.toString() }
        val logged = ShadowLog.getLogs().map { "${it.msg} ${it.throwable}" }
        assertTrue("There was something to log", logged.any { "saved passwords" in it })
        for (text in printed + logged) {
            secrets.forEach { assertFalse("\"$it\" in: $text", text.contains(it)) }
        }
        assertNotEquals("", printed.first())
    }

    @Test
    fun theSwitches_areKept_apartFromThePasswords() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(PasswordSettings(offerToSave = true, insteadOfAutofillApp = false), SharedPrefsPasswordSettingsStore(context).load())
        SharedPrefsPasswordSettingsStore(context).save(PasswordSettings(offerToSave = false, insteadOfAutofillApp = true))
        assertEquals(PasswordSettings(offerToSave = false, insteadOfAutofillApp = true), SharedPrefsPasswordSettingsStore(context).load())
    }

    @Test
    fun theFileIsWhereAndroidNeverBacksUp() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        // No Android keystore here: the store asks for its key only once there is something to open
        assertEquals(PasswordList(), PasswordStore(context).list().value())
        File(context.noBackupFilesDir, "passwords").writeBytes(ByteArray(60))
        assertNotEquals("It looked there", PasswordList(), (PasswordStore(context).list() as? PasswordAccess.Done)?.value)
    }
}
