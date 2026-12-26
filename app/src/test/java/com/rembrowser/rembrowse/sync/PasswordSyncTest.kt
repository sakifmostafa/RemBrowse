package com.rembrowser.rembrowse.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.LoginEdit
import com.rembrowser.rembrowse.data.PasswordAccess
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.value
import com.rembrowser.rembrowse.fakes.SyncedDevices
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.viewmodel.FakeScreenLock
import com.rembrowser.rembrowse.viewmodel.SyncQuestion
import java.io.File
import java.nio.ByteBuffer
import java.security.ProviderException
import java.util.TreeMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import kotlin.random.Random
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** Saved passwords on several devices: none is lost, none comes back, and nobody else reads one. */
@RunWith(RobolectricTestRunner::class)
class PasswordSyncTest {
    private companion object {
        const val KIND = SyncDocs.PASSWORDS
        const val SECOND = 1_000L
        const val MINUTE = 60 * SECOND
        const val DAY = 24 * 60 * MINUTE
        const val YEAR = 365 * DAY
        const val SEEDS = 120
        const val SHOP = "https://shop.example"
        const val FORUM = "https://forum.example"
    }

    @get:Rule
    val folder = TemporaryFolder()

    /** A device with its passwords as the app has them: only the file and the key outlast a start. */
    private inner class Keeper(private val room: SyncedDevices, name: String) {
        val directory: File = folder.newFolder()
        val key = FakePasswordKey()
        val lock = FakeScreenLock()
        lateinit var store: PasswordStore
        val device = room.Device(name, lock = lock) {
            val opened = PasswordStore(directory, key, ::now)
            this@Keeper.store = opened
            listOf(PasswordSync(opened, worker))
        }

        fun save(user: String, password: String, site: String = SHOP) = store.save(LoginWithPassword(site, user, password)).value()
        fun logins() = store.list().value().logins
        fun idOf(user: String, site: String = SHOP) = logins().single { it.origin == site && it.username == user }.id
        fun delete(user: String, site: String = SHOP) = store.delete(idOf(user, site)).value()

        /** By site and user name, in no order. */
        fun all(): Set<String> = store.all()

        fun turnOn() {
            device.sync.setSynced(KIND, true)
            lock.answer()
            room.settle()
        }
    }

    private fun PasswordStore.all(): Set<String> = list().value().logins
        .map { login -> "${login.origin.substringAfter("//").substringBefore('.')} ${login.username} ${withPassword(login.id).value()!!.password}" }
        .also { assertEquals("Nothing twice: $it", it.size, it.toSet().size) }.toSet()

    private fun TestScope.devices(vararg names: String): Pair<SyncedDevices, List<Keeper>> {
        val room = SyncedDevices(this)
        return room to names.map { Keeper(room, it) }
    }

    @Test
    fun passwordsAreTheSameOnEveryDeviceThatHasThemTurnedOn() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "one")
        b.save("bob", "two")
        a.store.setNever("https://bank.example", true).value()
        room.join(a.device, b.device)
        room.settle(5 * MINUTE)
        assertTrue("Nothing new is sent by itself", room.docs(KIND).isEmpty())

        a.turnOn()
        assertEquals(setOf("shop bob two"), b.all())
        b.turnOn()
        keepers.forEach { assertEquals(setOf("shop alice one", "shop bob two"), it.all()) }
        assertEquals(a.logins().associate { it.id to it.changedMillis }, b.logins().associate { it.id to it.changedMillis })
        assertTrue("Never asked for is each device's own", b.store.list().value().neverSites.isEmpty())

        a.save("bob", "three")
        b.store.edit(b.idOf("alice"), "alice@shop.example", null).value()
        b.save("", "four", FORUM)
        room.settle()
        keepers.forEach { assertEquals(setOf("shop alice@shop.example one", "shop bob three", "forum  four"), it.all()) }
        a.delete("bob")
        room.settle()
        keepers.forEach { assertEquals(setOf("shop alice@shop.example one", "forum  four"), it.all()) }

        val puts = room.server.puts
        val changes = keepers.map { it.store.changes.value }
        room.settle(10 * MINUTE)
        assertEquals("Nothing goes back and forth", puts, room.server.puts)
        assertEquals(changes, keepers.map { it.store.changes.value })
        assertNull(b.device.state.error)
    }

    @Test
    fun aDeviceThatJoinsLosesNoneOfItsOwn() = runTest {
        val (room, keepers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = keepers
        a.save("alice", "one")
        room.join(a.device, b.device, c.device)
        a.turnOn()
        b.turnOn()
        a.delete("alice")
        c.save("carol", "two")
        c.save("", "three", FORUM)
        c.turnOn()
        keepers.forEach { assertEquals(setOf("shop carol two", "forum  three"), it.all()) }
    }

    @Test
    fun turnedOffAndOnAgain_nothingIsLostOnEitherSide() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        listOf("alice", "bob", "carol", "dave").forEach { a.save(it, "one") }
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        b.device.turn(KIND, false)
        assertEquals(listOf("${a.device.id}-$KIND"), room.docs(KIND))
        assertEquals(4, b.all().size)

        a.delete("alice")
        b.delete("bob")
        b.save("carol", "new")
        a.save("erin", "one")
        room.settle()
        assertEquals(setOf("shop bob one", "shop carol one", "shop dave one", "shop erin one"), a.all())
        b.turnOn()
        val all = setOf("shop alice one", "shop bob one", "shop carol new", "shop dave one", "shop erin one")
        keepers.forEach { assertEquals(all, it.all()) }

        // Now it counts again, also before the server can be reached
        b.device.turn(KIND, false)
        b.delete("dave")
        room.settle()
        room.server.isDown = true
        b.turnOn()
        b.delete("erin")
        room.server.isDown = false
        room.settle(10 * MINUTE)
        keepers.forEach { assertEquals(all - "shop erin one", it.all()) }
    }

    @Test
    fun aDeletionTheOthersHaveNotHeardOfIsNotUndoneByTurningThemOffAndOn() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        listOf("alice", "bob", "carol", "dave").forEach { a.save(it, "one") }
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }

        // The phone is away. The laptop deletes one, and is turned off and on before the phone is back
        b.device.sync.setWindowShown(false)
        a.delete("alice")
        room.settle()
        a.device.turn(KIND, false)
        a.device.restart()
        room.settle()
        // This one is only deleted there, which says nothing about the other
        a.delete("dave")
        a.turnOn()
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        keepers.forEach { assertEquals(setOf("shop bob one", "shop carol one", "shop dave one"), it.all()) }

        // The same if all of sync was turned off on it, and the laptop was added again
        b.device.sync.setWindowShown(false)
        a.delete("bob")
        room.settle()
        a.device.sync.turnOff()
        room.settle()
        a.delete("dave")
        // It takes the phone to show the code
        b.device.sync.setWindowShown(true)
        room.join(a.device)
        a.turnOn()
        room.settle(MINUTE)
        keepers.forEach { assertEquals(setOf("shop carol one", "shop dave one"), it.all()) }
    }

    @Test
    fun aDeletionIsPassedOnByADeviceThatHeardOfIt_alsoIfItHadThemOffSince() = runTest {
        val (room, keepers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = keepers
        listOf("alice", "bob").forEach { a.save(it, "one") }
        room.join(a.device, b.device, c.device)
        keepers.forEach { it.turnOn() }
        c.device.sync.setWindowShown(false)
        a.delete("alice")
        room.settle()
        // The laptop leaves for good
        a.device.sync.turnOff()
        b.device.turn(KIND, false)
        b.delete("bob")
        b.turnOn()
        c.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        listOf(b, c).forEach { assertEquals(setOf("shop bob one"), it.all()) }
    }

    @Test
    fun whatADeviceHasWhenTheyAreTurnedOnThereIsKept_alsoFromADeletionHeardOfLater() = runTest {
        val (room, keepers) = devices("Laptop", "Tablet", "Phone")
        val (a, b, c) = keepers
        listOf("alice", "bob", "carol").forEach { a.save(it, "one") }
        room.join(a.device, b.device, c.device)
        keepers.forEach { it.turnOn() }
        // The laptop deletes two, and is turned off before anyone hears of it
        b.device.turn(KIND, false)
        b.save("alice", "new")
        c.device.sync.setWindowShown(false)
        listOf("alice", "bob").forEach(a::delete)
        room.settle()
        a.device.turn(KIND, false)

        b.turnOn()
        c.device.sync.setWindowShown(true)
        room.settle()
        // From here on only the phone can say that the tablet still had them
        b.device.sync.setWindowShown(false)
        room.settle()
        c.device.sync.removeDevice(b.device.id)
        room.settle()
        a.turnOn()
        val all = setOf("shop alice new", "shop bob one", "shop carol one")
        listOf(a, c).forEach { assertEquals(all, it.all()) }
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        keepers.forEach { assertEquals(all, it.all()) }

        // The same if the laptop only couldn't reach the server
        b.device.turn(KIND, false)
        room.server.isDown = true
        a.delete("carol")
        a.device.sync.setWindowShown(false)
        room.settle()
        room.server.isDown = false
        b.turnOn()
        a.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        keepers.forEach { assertEquals(all, it.all()) }

        // One made after that counts, though the laptop hadn't heard yet that the tablet is back
        b.device.turn(KIND, false)
        a.device.sync.setWindowShown(false)
        room.settle()
        b.turnOn()
        a.delete("carol")
        a.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        keepers.forEach { assertEquals(all - "shop carol one", it.all()) }
    }

    @Test
    fun oneDeletedWhileTheyAreOffIsGoneFromThatDeviceAlone_andSoIsWhatItHadTakenThePlaceOf() = runTest {
        val (room, keepers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = keepers
        c.save("alice", "older")
        room.settle(1_000)
        a.save("alice", "newer")
        room.join(a.device, b.device, c.device)
        // The laptop has heard of the older one, and that its own takes its place. The tablet hasn't
        c.turnOn()
        c.device.sync.setWindowShown(false)
        room.settle()
        a.turnOn()
        assertEquals(setOf("shop alice newer"), a.all())
        a.device.turn(KIND, false)
        a.delete("alice")

        a.turnOn()
        c.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        listOf(a, c).forEach { assertEquals("Nobody deleted this one", setOf("shop alice older"), it.all()) }
    }

    @Test
    fun ofAnAccountSavedOnTwoDevices_theOtherOneIsThereIfTheNewestTurnsOutToBeGone() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        val names = listOf("alice", "bob", "carol", "dave")
        names.forEach { a.save(it, "right") }
        a.save("erin", "same")
        room.settle(1_000)
        names.forEach { b.save(it, "wrong") }
        b.save("erin", "same")
        room.join(a.device, b.device)
        b.turnOn()
        // The phone deletes one and gives the other another name, but can't say so before the laptop joins with its own
        room.server.isDown = true
        b.delete("alice")
        b.store.edit(b.idOf("bob"), "robert", null).value()
        b.device.sync.setWindowShown(false)
        room.settle()
        room.server.isDown = false
        a.turnOn()
        assertEquals("As far as it has heard", names.map { "shop $it wrong" }.toSet() + "shop erin same", a.all())
        a.store.edit(a.idOf("carol"), "carol", "new").value()
        a.store.edit(a.idOf("dave"), "dave", null).value()
        a.store.edit(a.idOf("erin"), "erin", "new").value()
        val changedMillis = a.logins().single { it.username == "erin" }.changedMillis
        room.settle(1_000)
        // The phone deletes all it has, and has never heard of the laptop's own
        listOf("carol", "dave", "erin").forEach { b.delete(it) }
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        // Where both had the same password, both were given the new one
        val left = setOf(
            "shop alice right", "shop bob right", "shop robert wrong", "shop carol right", "shop dave right", "shop erin new"
        )
        keepers.forEach {
            assertEquals(left, it.all())
            assertEquals(changedMillis, it.logins().single { login -> login.username == "erin" }.changedMillis)
        }
    }

    @Test
    fun whatIsDeletedOrGivenAnotherNameIsGone_howeverManyDevicesHadSavedIt() = runTest {
        val (room, keepers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = keepers
        for (keeper in keepers) {
            listOf("alice", "bob").forEach { keeper.save(it, "from ${keeper.device.name}") }
            keeper.save("", "same", FORUM)
            room.settle(1_000)
        }
        room.join(a.device, b.device, c.device)
        keepers.forEach { it.turnOn() }
        room.settle()
        keepers.forEach { assertEquals(setOf("shop alice from Tablet", "shop bob from Tablet", "forum  same"), it.all()) }
        a.delete("alice")
        b.store.edit(b.idOf("bob"), "robert", null).value()
        c.store.edit(c.idOf("", FORUM), "carol", null).value()
        room.settle()
        keepers.forEach {
            assertEquals(setOf("shop robert from Tablet", "forum carol same"), it.all())
            assertEquals("Nothing is left of alice", 6, allIn(it.directory, it.key).size)
        }
        a.delete("robert")
        b.delete("carol", FORUM)
        room.settle()
        keepers.forEach { assertTrue(allIn(it.directory, it.key).isEmpty()) }
    }

    /** Both have saved the accounts, the laptop later. The phone has them on, and is away when the laptop turns them on. */
    private fun TestScope.savedOnBoth(vararg accounts: Triple<String, String, String>): Triple<SyncedDevices, Keeper, Keeper> {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        accounts.forEach { (user, _, onPhone) -> b.save(user, onPhone) }
        room.settle(1_000)
        accounts.forEach { (user, onLaptop, _) -> a.save(user, onLaptop) }
        room.join(a.device, b.device)
        b.turnOn()
        b.device.sync.setWindowShown(false)
        room.settle()
        a.turnOn()
        assertEquals(accounts.map { (user, onLaptop, _) -> "shop $user $onLaptop" }.toSet(), a.all())
        return Triple(room, a, b)
    }

    @Test
    fun whatWasDoneMeanwhileToTheSameAccountOnAnotherDeviceIsKept() = runTest {
        val (room, a, b) = savedOnBoth(
            Triple("alice", "own", "old"), Triple("", "no name", "no name"), Triple("bob", "own", "work's"), Triple("carol", "own", "work's")
        )
        // Without a connection the phone sets new passwords for two, and finds that two are for other accounts
        room.server.isDown = true
        b.store.edit(b.idOf("alice"), "alice", "new").value()
        b.store.edit(b.idOf(""), "", "newer").value()
        b.store.edit(b.idOf("bob"), "bob.work", null).value()
        b.store.edit(b.idOf("carol"), "carol.work", null).value()
        room.settle(MINUTE)
        room.server.isDown = false
        // The laptop hasn't heard of that. The user changes the other thing about each, or takes the name away
        a.store.edit(a.idOf("alice"), "alice@shop.example", null).value()
        a.store.save(LoginWithPassword(SHOP, "dave", "no name"), replaced = a.idOf("")).value()
        a.store.edit(a.idOf("bob"), "bob", "changed").value()
        a.store.edit(a.idOf("carol"), "", null).value()
        room.settle(MINUTE)
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        val all = setOf(
            "shop alice@shop.example new", "shop dave newer", "shop bob changed", "shop bob.work work's", "shop  own", "shop carol.work work's"
        )
        listOf(a, b).forEach { assertEquals(all, it.all()) }
    }

    @Test
    fun whatIsChangedAndThenDeletedOnOneDeviceAlone_isStillOnTheOther() = runTest {
        val (room, a, b) = savedOnBoth(Triple("alice", "own", "phone's"), Triple("bob", "own", "phone's"), Triple("carol", "same", "same"))
        a.store.edit(a.idOf("alice"), "alice@shop.example", null).value()
        a.store.edit(a.idOf("bob"), "bob", "new").value()
        a.store.edit(a.idOf("carol"), "carol", "new").value()
        room.settle(MINUTE)
        a.device.turn(KIND, false)
        listOf("alice@shop.example", "bob", "carol").forEach { a.delete(it) }
        a.turnOn()
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        listOf(a, b).forEach { assertEquals(setOf("shop alice phone's", "shop bob phone's", "shop carol same"), it.all()) }
    }

    @Test
    fun aDeletionTakesNothingWithIt_thatWasChangedOnAnotherDevice() = runTest {
        val (room, a, b) = savedOnBoth(Triple("alice", "own", "work's"), Triple("bob", "own", "old"), Triple("carol", "own", "phone's"))
        // Without a connection the phone changes two, each of which the laptop has, but doesn't show
        room.server.isDown = true
        b.store.edit(b.idOf("alice"), "alice.work", null).value()
        b.store.edit(b.idOf("bob"), "bob", "new").value()
        room.settle(MINUTE)
        room.server.isDown = false
        listOf("alice", "bob", "carol").forEach { a.delete(it) }
        assertTrue(a.all().isEmpty())
        room.settle(MINUTE)
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        listOf(a, b).forEach { assertEquals(setOf("shop alice.work work's", "shop bob new"), it.all()) }
        // By now both have heard of all there is
        a.delete("bob")
        room.settle()
        listOf(a, b).forEach { device ->
            assertEquals(setOf("alice.work"), allIn(device.directory, device.key).values.map { it.login.username }.toSet())
        }
    }

    @Test
    fun whatOnlyWentAlongWithAChangeOnAnotherDeviceIsDeletedAllTheSame() = runTest {
        val (room, a, b) = savedOnBoth(Triple("alice", "same", "same"), Triple("bob", "own", "older"))
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        b.device.sync.setWindowShown(false)
        room.settle()
        // The phone knows all of them, but can't say what it changes before the laptop deletes them
        room.server.isDown = true
        listOf("new", "newer").forEach { b.store.edit(b.idOf("alice"), "alice", it).value() }
        b.store.edit(b.idOf("bob"), "robert", null).value()
        room.settle(MINUTE)
        room.server.isDown = false
        listOf("alice", "bob").forEach { a.delete(it) }
        room.settle(MINUTE)
        b.device.sync.setWindowShown(true)
        room.settle(MINUTE)
        listOf(a, b).forEach { assertTrue(allIn(it.directory, it.key).isEmpty()) }
    }

    @Test
    fun aChangeIsForAllOfAnAccount_alsoIfADeviceHasThemOffThen() = runTest {
        for (isLaptopOff in listOf(true, false)) {
            val (room, a, b) = savedOnBoth(Triple("robert", "own", "older"), Triple("", "no name", "no name"))
            b.device.sync.setWindowShown(true)
            room.settle(MINUTE)
            val off = if (isLaptopOff) a else b
            off.device.turn(KIND, false)
            a.store.edit(a.idOf("robert"), "bob", null).value()
            a.store.edit(a.idOf(""), "", "new").value()
            assertEquals(setOf("shop bob own", "shop  new"), a.all())
            room.settle(MINUTE)
            off.turnOn()
            listOf(a, b).forEach { assertEquals("Nothing is listed as what it was", setOf("shop bob own", "shop  new"), it.all()) }
        }
    }

    @Test
    fun aUserNameAddedToALoginBringsNoOlderPasswordBack() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("", "old")
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        room.server.isDown = true
        b.store.edit(b.idOf(""), "", "new").value()
        room.settle(MINUTE)
        // The laptop hasn't heard of it, and learns the name with the password it knows
        a.store.save(LoginWithPassword(SHOP, "alice", "old"), replaced = a.idOf("")).value()
        room.server.isDown = false
        room.settle(10 * MINUTE)
        keepers.forEach { assertEquals(setOf("shop alice new"), it.all()) }
    }

    @Test
    fun whatTwoDevicesChangedApartIsKept() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        listOf("alice", "bob", "carol").forEach { a.save(it, "old") }
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        room.server.isDown = true

        // The password on one and then the name on the other: the old password must not come with the name
        a.save("alice", "new")
        room.settle(1_000)
        b.store.edit(b.idOf("alice"), "alice@shop.example", null).value()
        // Deleted on one, and set anew on the other later on
        a.delete("bob")
        room.settle(1_000)
        b.save("bob", "new")
        // And the other way round
        b.save("carol", "new")
        room.settle(1_000)
        a.delete("carol")
        // The same account saved on both
        a.save("dave", "first")
        room.settle(1_000)
        b.save("dave", "second")
        // Of a site without a user name it isn't known whether it is the same account
        a.save("", "mine", FORUM)
        b.save("", "yours", FORUM)
        a.save("", "same", "https://news.example")
        b.save("", "same", "https://news.example")

        room.server.isDown = false
        room.settle(10 * MINUTE)
        keepers.forEach {
            assertEquals(
                setOf("shop alice@shop.example new", "shop bob new", "shop dave second", "forum  mine", "forum  yours", "news  same"), it.all()
            )
        }
        assertEquals(a.logins().map { it.id }.toSet(), b.logins().map { it.id }.toSet())
    }

    @Test
    fun aRequestGivenUpThatArrivesAfterTheNextOneCostsNoLogin() = runTest {
        for (isLeft in listOf(false, true)) {
            val (room, keepers) = devices("Laptop", "Phone")
            val (a, b) = keepers
            room.join(a.device, b.device)
            keepers.forEach { it.turnOn() }
            b.device.sync.setWindowShown(false)

            room.server.holdsUp = { it.endsWith("-$KIND") }
            a.save("alice", "one")
            room.settle(5 * SECOND)
            room.server.holdsUp = { false }
            a.save("bob", "two")
            // The first request is given up now, or after a while
            if (isLeft) a.device.sync.setWindowShown(false)
            room.settle(MINUTE)
            val newer = a.device.sealed(KIND)
            room.server.letIn()
            assertFalse(newer.contentEquals(a.device.sealed(KIND)))
            a.device.sync.setWindowShown(true)
            room.settle(MINUTE)
            b.device.sync.setWindowShown(true)
            room.settle(MINUTE)
            keepers.forEach { assertEquals(setOf("shop alice one", "shop bob two"), it.all()) }

            val puts = room.server.puts
            room.settle(10 * MINUTE)
            assertEquals("Once is enough", puts, room.server.puts)
            keepers.forEach { it.device.sync.setWindowShown(false) }
        }
    }

    @Test
    fun aDocumentTheServerRefusesKeepsNoneOfTheOthersHere() = runTest {
        for (refused in listOf(SyncDocs.BOOKMARKS, SyncDocs.DEVICE)) {
            val (room, keepers) = devices("Laptop", "Phone")
            val (a, b) = keepers
            a.device.browser.bookmark("one")
            room.join(a.device, b.device)
            keepers.forEach { it.turnOn() }
            assertNotNull(a.device.sealed(SyncDocs.BOOKMARKS))

            room.server.refuses = { if (it == "${a.device.id}-$refused") SyncException("The sync server is full.") else null }
            a.device.browser.bookmark("two")
            a.device.browser.show("https://news.example/")
            a.save("alice", "one")
            room.settle(MINUTE)
            assertEquals(setOf("shop alice one"), b.all())
            assertEquals("The sync server is full.", a.device.state.error)

            // Nor does it keep there what is turned off
            a.device.sync.setSyncBookmarks(false)
            a.device.turn(KIND, false)
            room.settle(MINUTE)
            assertNull(a.device.sealed(SyncDocs.BOOKMARKS))
            assertNull(a.device.sealed(KIND))
            keepers.forEach { it.device.sync.setWindowShown(false) }
        }
    }

    @Test
    fun aBusyKeystoreDeletesNothing_andTheNewsIsKeptUntilItAnswers() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "one")
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        val sent = b.device.sealed(KIND)

        b.key.failure = ProviderException("Keystore busy")
        a.save("bob", "two")
        a.delete("alice")
        room.settle(5 * MINUTE)
        assertEquals("Your passwords can't be opened just now.", b.device.state.problems[KIND])
        assertNull("Nothing else is in the way", b.device.state.error)
        assertArrayEquals("What it sent is left alone", sent, b.device.sealed(KIND))
        assertEquals(setOf("shop bob two"), a.all())
        // Turned off meanwhile: it can't be told whether anything else is left
        b.device.turn(KIND, false)
        assertNotNull(b.device.sealed(KIND))
        b.turnOn()

        b.key.failure = null
        room.settle(5 * MINUTE)
        assertTrue(b.device.state.problems.isEmpty())
        // It was turned on anew: what it has comes back
        keepers.forEach { assertEquals(setOf("shop alice one", "shop bob two"), it.all()) }
        b.device.turn(KIND, false)
        assertNull(b.device.sealed(KIND))
    }

    @Test
    fun aBusyKeystore_andNothingIsTurnedOffMeanwhile() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "one")
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        b.key.failure = ProviderException("Keystore busy")
        a.save("bob", "two")
        a.delete("alice")
        room.settle(5 * MINUTE)
        b.key.failure = null
        room.settle(5 * MINUTE)
        keepers.forEach { assertEquals(setOf("shop bob two"), it.all()) }
    }

    @Test
    fun passwordsThatAreLostComeBackOnceTheUserStartsAgain() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "one")
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        b.key.key = null
        a.save("bob", "two")
        b.device.restart()
        room.settle(5 * MINUTE)
        assertTrue("any more" in b.device.state.problems.getValue(KIND))
        assertEquals(setOf("shop alice one", "shop bob two"), a.all())

        assertEquals(PasswordAccess.Lost, b.store.list())
        b.store.startAgain().value()
        b.save("carol", "three")
        room.settle(MINUTE)
        assertTrue(b.device.state.problems.isEmpty())
        keepers.forEach { assertEquals(setOf("shop alice one", "shop bob two", "shop carol three"), it.all()) }
    }

    @Test
    fun ofAnOnlyDevice_theyComeBackFromWhatItSentLast_evenIfItWasTurnedOffInBetween() = runTest {
        val (room, keepers) = devices("Laptop")
        val a = keepers.single()
        a.save("alice", "one")
        a.save("bob", "two")
        room.join(a.device)
        a.turnOn()
        a.delete("bob")
        room.settle()
        a.key.key = null
        a.device.restart()
        room.settle()
        // As one does when something doesn't work
        a.device.turn(KIND, false)
        a.turnOn()
        room.settle(MINUTE)
        assertTrue(a.device.state.problems.isNotEmpty())
        a.store.startAgain().value()
        room.settle(2 * MINUTE)
        assertEquals(setOf("shop alice one"), a.all())
        assertTrue(a.device.state.problems.isEmpty())

        // Started again while they are off, and before they are back
        a.key.key = null
        a.device.turn(KIND, false)
        a.store.startAgain().value()
        a.save("carol", "three")
        room.settle(5 * MINUTE)
        a.device.restart()
        room.settle(5 * MINUTE)
        assertNotNull("It is the only copy there is", a.device.sealed(KIND))
        room.server.isDown = true
        a.turnOn()
        a.device.turn(KIND, false)
        room.server.isDown = false
        room.settle(10 * MINUTE)
        assertNotNull("They still weren't back", a.device.sealed(KIND))
        a.turnOn()
        room.settle(MINUTE)
        assertEquals(setOf("shop alice one", "shop carol three"), a.all())
        a.device.turn(KIND, false)
        assertNull("Now it has them all", a.device.sealed(KIND))
    }

    @Test
    fun beforeWhatMayBeTheOnlyCopyIsDeleted_theUserIsAsked() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        b.save("alice", "one")
        room.join(a.device, b.device)
        b.turnOn()
        b.device.browser.bookmark("mark")
        a.device.sync.setSyncBookmarks(false)
        // The phone broke
        b.device.sync.setWindowShown(false)
        room.settle()
        val phone = b.device.id
        a.device.sync.askToRemove(phone)
        room.settle(1_000)
        val question = a.device.state.question as SyncQuestion.Remove
        assertEquals("Phone" to setOf(SyncDocs.BOOKMARKS, KIND), question.device.name to question.kinds)
        a.device.sync.answer(false)
        room.settle()
        assertNull(a.device.state.question)
        assertEquals(1, room.docs(KIND).size)

        // Said to be here only once it is: not when they are turned on, nor while they can't be opened
        a.device.sync.setSyncBookmarks(true)
        a.key.failure = ProviderException("Keystore busy")
        a.turnOn()
        a.device.sync.askToRemove(phone)
        room.settle(1_000)
        assertEquals(setOf(KIND), a.device.state.question!!.kinds)
        a.device.sync.answer(false)
        a.key.failure = null
        room.settle(MINUTE)
        assertEquals(setOf("shop alice one"), a.all())
        // A device that is still in use has said something new since
        room.server.isDown = true
        b.device.sync.setWindowShown(true)
        b.save("bob", "two")
        room.settle(MINUTE)
        room.server.isDown = false
        a.device.sync.setWindowShown(false)
        room.settle(10 * MINUTE)
        b.device.sync.setWindowShown(false)
        a.key.failure = ProviderException("Keystore busy")
        a.device.sync.setWindowShown(true)
        room.settle()
        a.device.sync.askToRemove(phone)
        room.settle(1_000)
        assertEquals(setOf(KIND), a.device.state.question!!.kinds)
        a.device.sync.answer(false)
        a.key.failure = null
        room.settle(MINUTE)
        assertEquals(setOf("shop alice one", "shop bob two"), a.all())
        // Now there is nothing to ask
        a.device.sync.askToRemove(phone)
        room.settle()
        assertNull(a.device.state.question)
        assertTrue(a.device.state.devices.isEmpty())
        assertTrue(room.server.docs.keys.none { phone in it })
    }

    @Test
    fun beforeADeviceIsRemoved_itCountsWhatWasTakenIn_notWhatHasCome() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        b.save("alice", "one")
        room.settle()
        a.device.sync.setWindowShown(false)
        b.save("bob", "two")
        room.settle()
        b.device.sync.setWindowShown(false)
        room.settle()
        // The news comes with the question whether the phone can go, and the keystore is busy just then
        a.key.failure = ProviderException("busy")
        a.key.failsOnce = true
        a.device.sync.askToRemove(b.device.id)
        room.settle(1_000)
        assertEquals(setOf("shop alice one"), a.all())
        assertEquals(setOf(KIND), a.device.state.question?.kinds)
        a.device.sync.answer(false)

        a.device.sync.askToRemove(b.device.id)
        room.settle(1_000)
        assertNull("Now it has all of it", a.device.state.question)
        assertEquals(setOf("shop alice one", "shop bob two"), a.all())
        assertTrue(room.server.docs.keys.none { b.device.id in it })
    }

    @Test
    fun beforeADeviceIsRemoved_whatItSentLastIsAskedFor() = runTest {
        val (room, keepers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = keepers
        room.join(a.device, b.device, c.device)
        listOf(a, b).forEach { it.turnOn() }
        // Two devices save one while the laptop is in the background, and break. The tablet had just turned them on
        a.device.sync.setWindowShown(false)
        b.save("alice", "one")
        c.save("carol", "two")
        c.turnOn()
        val (phone, tablet) = listOf(b, c).map { it.device.sync.setWindowShown(false); it.device.id }
        room.settle()
        // Back in front, the laptop doesn't get through, and tries again only minutes later
        room.server.isDown = true
        a.device.sync.setWindowShown(true)
        room.settle(5 * MINUTE)
        val docs = room.server.docs.keys.toSet()
        a.device.sync.askToRemove(phone)
        room.settle(1_000)
        assertEquals("down", a.device.state.error)
        assertNull(a.device.state.question)
        assertFalse(a.device.state.isBusy)

        room.server.isDown = false
        assertEquals("Nothing is deleted unheard", docs, room.server.docs.keys)
        assertTrue(a.all().isEmpty())
        a.device.sync.askToRemove(phone)
        room.settle(1_000)
        assertNull("Now it has all of it", a.device.state.question)
        assertEquals(setOf("shop alice one", "shop carol two"), a.all())
        assertTrue(room.server.docs.keys.none { phone in it })

        // The same where they aren't synced: then it has to ask
        a.device.turn(KIND, false)
        a.device.restart(isShown = false)
        room.settle()
        a.device.sync.askToRemove(tablet)
        room.settle(1_000)
        val question = a.device.state.question as SyncQuestion.Remove
        assertEquals("Tablet" to setOf(KIND), question.device.name to question.kinds)
        a.device.sync.answer(true)
        room.settle(1_000)
        assertTrue(room.server.docs.keys.none { tablet in it })
        assertTrue(a.device.state.devices.isEmpty())
    }

    @Test
    fun beforeSyncIsTurnedOff_itSaysSoIfThisDeviceHasLostWhatItSent() = runTest {
        val (room, keepers) = devices("Laptop")
        val a = keepers.single()
        a.save("alice", "one")
        room.join(a.device)
        fun question(): SyncQuestion {
            a.device.sync.askToTurnOff()
            room.settle(1_000)
            return a.device.state.question!!.also { a.device.sync.answer(false) }
        }
        fun asked() = question().kinds
        assertEquals("Never sent", emptySet<String>(), asked())
        a.turnOn()
        assertEquals(emptySet<String>(), asked())
        a.key.key = null
        assertEquals(setOf(KIND), asked())
        // Nor is anything known of the server right after a start
        room.server.isDown = true
        a.device.restart()
        room.settle()
        assertEquals(setOf(KIND), asked())
        room.server.isDown = false
        a.device.turn(KIND, false)
        a.store.startAgain().value()
        room.settle(5 * MINUTE)
        assertEquals("Turned off, it is still there", setOf(KIND), asked())
        // Of that it knows nothing after a start, until the server has answered
        room.server.isDown = true
        a.device.restart()
        room.settle()
        assertEquals(SyncQuestion.TurnOff(emptySet(), isUnsure = true), question())
        room.server.isDown = false
        room.server.changesDelay = 5 * MINUTE
        a.device.restart()
        a.device.sync.askToTurnOff()
        room.settle(4_000)
        assertNull(a.device.state.question)
        room.settle(2_000)
        assertTrue("It isn't waited for long", (a.device.state.question as SyncQuestion.TurnOff).isUnsure)
        a.device.sync.answer(false)
        room.server.changesDelay = 0
        a.device.restart()
        assertEquals("It is asked first", SyncQuestion.TurnOff(setOf(KIND)), question())
        a.turnOn()
        assertEquals(setOf("shop alice one"), a.all())
        assertEquals(emptySet<String>(), asked())

        a.device.sync.askToTurnOff()
        room.settle(1_000)
        a.device.sync.answer(true)
        room.settle()
        assertFalse(a.device.state.isOn)
        assertNull(a.device.state.question)
        assertTrue(room.server.docs.isEmpty())
        assertEquals(setOf("shop alice one"), a.all())
    }

    @Test
    fun withoutItsKeyADeviceDoesNotClaimToSyncAnything_andWhatIsDeletedThenIsGoneThereAlone() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        listOf("alice", "bob", "carol").forEach { a.save(it, "one") }
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        b.device.sync.setWindowShown(false)
        a.delete("alice")
        room.settle()
        a.device.secrets.remove("sync")
        a.device.restart()
        room.settle()
        assertTrue("sync key" in a.device.state.error!!)
        assertTrue("Settings would say that lost passwords come back", a.device.state.kinds.isEmpty())
        assertEquals("What is on the server stays there", 2, room.docs(KIND).size)

        // Nothing says that this would go from the phone, too
        a.delete("bob")
        a.device.sync.turnOff()
        room.settle()
        // It takes the phone to show the code
        b.device.sync.setWindowShown(true)
        room.join(a.device)
        a.turnOn()
        room.settle(MINUTE)
        keepers.forEach { assertEquals(setOf("shop bob one", "shop carol one"), it.all()) }
    }

    @Test
    fun passwordsSavedBeforeTheyCouldBeSyncedAreStillThere() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        val list = """{"revision":7,"logins":[
            {"id":"a1","site":"$SHOP","user":"alice","changed":${SyncedDevices.START - DAY},"length":3},
            {"id":"a2","site":"$SHOP","user":"bob","length":5},
            {"id":"a3","site":"$SHOP","user":"carol","changed":${SyncedDevices.START - 3 * DAY},"length":4},
            {"id":"a4","site":"$FORUM","user":"","length":4}],"never":["https://bank.example"]}""".toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, a.key.create()) }
        val plain = ByteBuffer.allocate(4).putInt(list.size).array() + list + "onethreefourfive".toByteArray()
        File(a.directory, "passwords").writeBytes(cipher.iv + cipher.doFinal(plain))
        val before = setOf("shop alice one", "shop bob three", "shop carol four", "forum  five")
        assertEquals(before, a.all())

        // On the other: an older one, one that says when it was changed, and a newer one
        b.store.importLogins(listOf(
            LoginWithPassword(SHOP, "alice", "older", SyncedDevices.START - 2 * DAY),
            LoginWithPassword(SHOP, "bob", "dated", SyncedDevices.START - 9 * DAY),
            LoginWithPassword(SHOP, "carol", "newer", SyncedDevices.START - 2 * DAY),
            LoginWithPassword(SHOP, "dave", "undated")
        )).value()
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        val together = setOf("shop alice one", "shop bob dated", "shop carol newer", "shop dave undated", "forum  five")
        keepers.forEach { assertEquals(together, it.all()) }
        assertEquals(listOf("https://bank.example"), a.store.list().value().neverSites)
        a.device.restart()
        room.settle()
        assertEquals(together, a.all())
    }

    @Test
    fun aFileFromAnotherBrowserTakesNoNewerPasswordsPlace() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "new")
        a.save("bob", "old")
        room.join(a.device, b.device)
        a.turnOn()
        // The phone doesn't know yet what the laptop has
        b.store.importLogins(listOf(
            LoginWithPassword(SHOP, "alice", "from the file"), LoginWithPassword(SHOP, "carol", "from the file")
        )).value()
        b.turnOn()
        val all = setOf("shop alice new", "shop bob old", "shop carol from the file")
        keepers.forEach { assertEquals(all, it.all()) }
        // Now it does, and the user was asked
        b.store.importLogins(listOf(LoginWithPassword(SHOP, "alice", "from the file"))).value()
        room.settle()
        keepers.forEach { assertEquals(all - "shop alice new" + "shop alice from the file", it.all()) }
        assertNull(a.logins().single { it.username == "alice" }.changedMillis)
    }

    @Test
    fun anOlderDeviceInTheRoomIsNotDisturbed() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        val old = room.Device("Old")
        a.save("alice", "one")
        room.join(a.device, old, b.device)
        keepers.forEach { it.turnOn() }
        room.settle()
        assertEquals(setOf("shop alice one"), b.all())
        assertNull(old.state.error)
        // Removed there, only the documents it knows go; what is left counts no more
        val lost = b.device.id
        b.device.sync.setWindowShown(false)
        room.settle()
        a.delete("alice")
        room.server.docs.keys.removeAll { it.endsWith("/$lost-device") || it.endsWith("/$lost-bookmarks") }
        room.settle(MINUTE)
        assertTrue(a.all().isEmpty())
        // And the new version takes all
        a.device.sync.turnOff()
        room.settle()
        assertEquals(listOf("$lost-$KIND"), room.docs(KIND))
        assertTrue(room.server.docs.keys.none { "${a.device.store.loadConfig()?.deviceId}" in it })
    }

    @Test
    fun nothingOfALoginIsWrittenAnywhereElse() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
        ShadowLog.clear()
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "hunter2")
        b.save("alice", "hunter3")
        room.join(a.device, b.device)
        keepers.forEach { it.turnOn() }
        a.delete("alice")
        a.save("alice", "hunter4")
        b.key.failure = ProviderException("alice hunter4 $SHOP")
        room.settle(5 * MINUTE)
        b.key.failure = null
        // Something that isn't a document of ours, sealed as if it were
        val keys = SyncKeys.decode(b.device.secrets.get("sync")!!)!!
        val broken = "{\"v\":1,\"logins\": \"alice hunter2 $SHOP".toByteArray()
        val zipped = SyncCrypto.zip(broken)
        val id = "cccccccccccccccc"
        val inRoom = SyncRoom(keys.secret)
        val other = DeviceDocument("Other", false, 1, emptyList()).toJson().toString()
        room.server.docs["${inRoom.name}/$id-device"] = ++room.server.seq to inRoom.seal("$id-device", other)
        room.server.docs["${inRoom.name}/$id-$KIND"] =
            ++room.server.seq to inRoom.sealKind("$id-$KIND", ByteBuffer.allocate(4).putInt(zipped.size).array() + zipped)
        room.settle(5 * MINUTE)
        keepers.forEach { assertEquals(setOf("shop alice hunter4"), it.all()) }

        SharedPrefsSyncStore(context, writer = { it.run() }).run {
            saveConfig(b.device.store.loadConfig())
            saveMemory(b.device.store.loadMemory())
        }
        val record = PasswordRecord(b.logins().single(), "hunter4".toByteArray(), 1, 2, 3)
        val written = prefs.all.toString() + b.device.store.loadConfig() + b.device.store.loadMemory() + b.device.state +
            record + RecordsById(mapOf("1" to record), emptyMap()) + b.store + PasswordSync(b.store)
        val logged = ShadowLog.getLogs().map { "${it.tag} ${it.msg} ${it.throwable}" }
        assertTrue("There was something to log", logged.any { "passwords can't be read" in it } && logged.any { "could not be opened" in it })
        val onServer = room.server.docs.values.map { (_, bytes) -> bytes.toString(Charsets.ISO_8859_1) }
        for (text in logged + written + onServer) for (secret in listOf("alice", "hunter", "shop.example")) {
            assertFalse("\"$secret\" in: ${text.take(200)}", secret in text)
        }
    }

    @Test
    fun itTakesTheScreenLockToTurnThemOn_andToAddADevice() = runTest {
        val (room, keepers) = devices("Laptop", "Phone")
        val (a, b) = keepers
        a.save("alice", "one")
        room.join(a.device, b.device)
        assertEquals("Also while there is nothing secret yet", listOf("Add a device"), a.lock.asked)
        a.lock.asked.clear()

        a.device.sync.setSynced(KIND, true)
        room.settle()
        assertEquals(listOf("Sync your passwords"), a.lock.asked)
        assertEquals("Sync server: sync.example.com", a.lock.detail)
        assertFalse(KIND in a.device.state.kinds)
        a.lock.answer(false)
        room.settle()
        assertFalse(KIND in a.device.state.kinds)
        assertTrue(room.docs(KIND).isEmpty())
        // A device without a lock has a code to show, but that is of no use once they are on
        a.lock.isSet = false
        a.device.sync.showPairingCode()
        room.settle(1_000)
        assertNotNull(a.device.state.pairingCode)
        a.lock.isSet = true
        a.turnOn()
        assertTrue(KIND in a.device.state.kinds)
        assertNull(a.device.state.pairingCode)
        assertTrue(room.server.pairs.isEmpty())

        // On the other one, which has none of them itself
        fun pair(keeper: Keeper) = keeper.device.sync.showPairingCode().also { room.settle(1_000) }
        pair(b)
        assertNull(b.device.state.pairingCode)
        assertEquals(listOf("Add a device"), b.lock.asked)
        b.lock.answer(false)
        room.settle(1_000)
        assertNull(b.device.state.pairingCode)
        pair(b)
        b.lock.answer()
        room.settle(1_000)
        assertNotNull(b.device.state.pairingCode)
        b.device.sync.closePairing()
        // Nor without it once the laptop is removed, which brings them back when it is next used
        a.device.sync.setWindowShown(false)
        room.settle()
        b.device.sync.removeDevice(a.device.id)
        room.settle()
        assertTrue(room.docs(KIND).isEmpty())
        pair(b)
        assertNull(b.device.state.pairingCode)
        assertEquals(3, b.lock.asked.size)
        b.lock.answer(false)
        a.device.sync.setWindowShown(true)
        room.settle()
        assertEquals(1, room.docs(KIND).size)

        // Without a screen lock neither can be done, and the user is told why
        b.lock.isSet = false
        b.lock.asked.clear()
        b.device.sync.setSynced(KIND, true)
        assertTrue(b.device.state.needsScreenLock)
        b.device.sync.dismissScreenLockNote()
        assertFalse(b.device.state.needsScreenLock)
        pair(b)
        assertTrue(b.device.state.needsScreenLock)
        assertNull(b.device.state.pairingCode)
        assertTrue(b.lock.asked.isEmpty())
        assertFalse(KIND in b.device.state.kinds)
        assertTrue(b.all().isEmpty())

        // Once they are off everywhere, there is nothing secret to be had with a code
        a.device.turn(KIND, false)
        assertEquals("Turning them off takes no lock", 2, a.lock.asked.size)
        pair(b)
        assertNotNull(b.device.state.pairingCode)
    }

    // The store alone

    private fun store(key: FakePasswordKey = FakePasswordKey(), now: () -> Long) = PasswordStore(folder.newFolder(), key, now)

    private fun opened(document: ByteArray) = KindDocument(isOwn = false) { document.copyOf() }

    @Test
    fun theBytesOfOtherDevicesAreWiped_andTheSizeTellsNoLength() {
        var now = 1L
        val round = SyncRound("r")
        val a = store { ++now }
        val b = store { ++now }
        a.save(LoginWithPassword(SHOP, "alice", "secret")).value()
        a.bringTogether(emptyList(), round).value()
        val bytes = a.document(round).value()!!
        assertEquals(0, bytes.size % 1024)
        b.bringTogether(listOf(KindDocument(isOwn = false) { bytes }), round).value()
        assertTrue("Wiped once it is brought together", bytes.all { it == 0.toByte() })
        assertEquals(setOf("shop alice secret"), b.all())

        a.save(LoginWithPassword(SHOP, "alice", "a much longer secret than it was before")).value()
        assertEquals(bytes.size, a.document(round).value()!!.size)
        assertNull("Not of an earlier round", a.document(SyncRound("s")).value())
    }

    @Test
    fun aDocumentThatCannotBeReadIsLeftAlone() {
        val round = SyncRound("r")
        val a = store { 1 }
        a.save(LoginWithPassword(SHOP, "alice", "one")).value()
        a.bringTogether(emptyList(), round).value()
        val good = a.document(round).value()!!
        val zipped = SyncCrypto.zip("""{"v":2,"logins":[],"removed":{"x":9}}""")
        val later = ByteBuffer.allocate(4).putInt(zipped.size).array() + zipped
        // One says that its list is two gigabytes long
        val long = ByteBuffer.allocate(1024).putInt(Int.MAX_VALUE).array()
        for (bytes in listOf(null, ByteArray(0), ByteArray(1024), ByteArray(5) { -1 }, long, good.copyOf(40), later)) {
            val document = KindDocument(isOwn = false) { bytes?.copyOf() }
            a.bringTogether(listOf(document), round).value()
            assertEquals(setOf("shop alice one"), a.all())
            assertFalse(document.isRead)
        }
        // Whole but for the passwords
        val length = 4 + ByteBuffer.wrap(good).getInt()
        store { 1 }.let { b ->
            b.bringTogether(listOf(opened(good.copyOf(length + 1))), round).value()
            assertTrue("A password that isn't whole is none", b.all().isEmpty())
        }
    }

    @Test
    fun aDeletionIsRememberedForAYear_andLongerWhileADeviceStillHasTheLogin() {
        var now = SyncedDevices.START
        val round = SyncRound("r")
        val a = store { now }
        val b = store { now }
        a.save(LoginWithPassword(SHOP, "alice", "one")).value()
        a.bringTogether(emptyList(), round).value()
        val old = opened(a.document(round).value()!!)
        a.delete(a.list().value().logins.single().id).value()
        now += 2 * YEAR
        a.bringTogether(listOf(old), round).value()
        assertTrue("The other one still has it", a.all().isEmpty())
        a.bringTogether(listOf(old), round).value()
        assertTrue(a.all().isEmpty())
        // Nobody has it any more, and it is forgotten
        a.bringTogether(emptyList(), round).value()
        b.bringTogether(listOf(opened(a.document(round).value()!!), old), round).value()
        assertEquals(1, b.all().size)
    }

    @Test
    fun oneThatWasThereTwiceIsRememberedForAYearFromThen() {
        var now = SyncedDevices.START
        val round = SyncRound("r")
        val a = store { now }
        val b = store { now }
        // Saved without a date, which counts as very old
        b.importLogins(listOf(LoginWithPassword(SHOP, "alice", "old"))).value()
        b.bringTogether(emptyList(), round).value()
        val old = opened(b.document(round).value()!!)
        a.save(LoginWithPassword(SHOP, "alice", "new")).value()
        a.bringTogether(listOf(old), round).value()
        assertEquals(setOf("shop alice new"), a.all())
        a.delete(a.list().value().logins.single().id).value()
        // Nobody says that they have the old one, but a device that is away may
        now += YEAR - DAY
        a.bringTogether(emptyList(), round).value()
        a.bringTogether(listOf(old), round).value()
        assertTrue(a.all().isEmpty())
    }

    @Test
    fun oneThatIsKeptIsNoLessSoForWhatIsChangedAboutItLater() {
        var now = SyncedDevices.START
        val rounds = List(2) { SyncRound("r$it") }
        val a = store { now }
        val b = store { now }
        a.importLogins(listOf("alice", "bob", "carol").map { LoginWithPassword(SHOP, it, "one") }).value()
        // One that both have saved, and know of each other's
        listOf(a, b).forEach { it.importLogins(listOf(LoginWithPassword(SHOP, "dave", "one"))).value() }
        a.bringTogether(emptyList(), rounds[0]).value()
        b.bringTogether(listOf(opened(a.document(rounds[0]).value()!!)), rounds[0]).value()
        a.bringTogether(listOf(opened(b.document(rounds[0]).value()!!)), rounds[0]).value()
        now += DAY
        b.list().value().logins.forEach { b.delete(it.id).value() }
        val deleted = opened(b.document(rounds[0]).value()!!)
        // Turned off and on without having heard of that
        now += DAY
        a.bringTogether(emptyList(), rounds[1]).value()
        // Nothing of this makes the login any newer
        fun idOf(user: String) = a.list().value().logins.single { it.username == user }.id
        a.importLogins(listOf(LoginWithPassword(SHOP, "alice", "one", changedMillis = SyncedDevices.START - DAY))).value()
        a.edit(idOf("bob"), "bob", "one").value()
        a.edit(idOf("dave"), "david", null).value()
        a.bringTogether(listOf(deleted), rounds[1]).value()
        assertEquals(setOf("shop alice one", "shop bob one", "shop carol one", "shop david one"), a.all())
        assertEquals("Nor the one unseen", 5, PasswordDocument.read(opened(a.document(rounds[1]).value()!!))!!.live.size)
        // Deleted now it is gone, also for a device whose clock is behind
        b.bringTogether(listOf(opened(a.document(rounds[1]).value()!!)), rounds[0]).value()
        now -= DAY / 2
        b.delete(idOf("alice")).value()
        a.bringTogether(listOf(opened(b.document(rounds[0]).value()!!)), rounds[1]).value()
        assertEquals(setOf("shop bob one", "shop carol one", "shop david one"), a.all())
    }

    @Test
    fun whatGoesAlongCountsForNewer_howeverSlowTheClock() {
        val round = SyncRound("r")
        // Two have saved the same, and the third, whose clock is behind theirs, changes it
        val stores = listOf(10 * MINUTE, 10 * MINUTE, 0).map { ahead -> store { SyncedDevices.START + ahead } }
        fun meet() = repeat(2) {
            val sent = stores.mapNotNull { it.document(round).value() }
            stores.forEach { it.bringTogether(sent.map(::opened), round).value() }
        }
        stores.take(2).forEach { it.save(LoginWithPassword(SHOP, "", "same")).value() }
        meet()
        stores[2].edit(stores[2].list().value().logins.single().id, "", "new").value()
        meet()
        stores.forEach { assertEquals(setOf("shop  new"), it.all()) }
    }

    @Test
    fun whatTheUserDoesIsToldFromWhatWentAlong_howeverSlowTheClock() {
        val round = SyncRound("r")
        var now = SyncedDevices.START
        val (laptop, phone, tablet) = listOf(0, -DAY, 0).map { ahead -> store { now + ahead } }
        listOf(laptop, phone, tablet).forEach { it.hear(round) }
        laptop.save(LoginWithPassword(SHOP, "alice", "work's")).value()
        phone.hear(round, laptop)
        now += MINUTE
        tablet.save(LoginWithPassword(SHOP, "alice", "own")).value()
        laptop.hear(round, tablet)
        assertEquals(setOf("shop alice own"), laptop.all())
        // By the phone's clock that login was saved tomorrow
        phone.edit(phone.list().value().logins.single().id, "alice.work", null).value()
        laptop.delete(laptop.list().value().logins.single().id).value()
        phone.hear(round, laptop)
        laptop.hear(round, phone)
        listOf(laptop, phone).forEach { assertEquals(setOf("shop alice.work work's"), it.all()) }
        phone.delete(phone.list().value().logins.single().id).value()
        laptop.hear(round, phone)
        phone.hear(round, laptop)
        listOf(laptop, phone).forEach { assertEquals(emptySet<String>(), it.all()) }
    }

    @Test
    fun whatTheUserEntersIsWhatTheySee_whateverElseThereIsForTheAccount() {
        val round = SyncRound("r")
        var now = SyncedDevices.START
        val (laptop, phone, tablet, desktop) = List(4) { store { now } }
        for ((store, password) in listOf(phone to "same", tablet to "older", laptop to "same")) {
            now += MINUTE
            store.save(LoginWithPassword(SHOP, "alice", password)).value()
            store.hear(round)
        }
        desktop.hear(round, laptop)
        laptop.hear(round, phone, tablet)
        now += MINUTE
        laptop.edit(laptop.list().value().logins.single().id, "alice", "new").value()
        // The desktop knows only the one that is shown. With that gone there are two, of which one went along
        desktop.delete(desktop.list().value().logins.single().id).value()
        laptop.hear(round, desktop)
        // Now the laptop's clock is behind
        now -= DAY
        laptop.edit(laptop.list().value().logins.single().id, "alice", "newest").value()
        assertEquals(setOf("shop alice newest"), laptop.all())
        laptop.importLogins(listOf(LoginWithPassword(SHOP, "alice", "from a file"))).value()
        assertEquals(setOf("shop alice from a file"), laptop.all())
    }

    /** Brings its logins together with what the [others] have now. */
    private fun PasswordStore.hear(round: SyncRound, vararg others: PasswordStore) =
        bringTogether(others.map { opened(it.document(round).value()!!) }, round).value()

    @Test
    fun anAccountSavedOnTwoDevicesIsOneLogin_whereverItIsUsed() {
        var now = SyncedDevices.START
        val round = SyncRound("r")
        val (a, b) = List(2) { store { now } }
        for ((store, password) in listOf(a to "one", b to "two")) {
            now += DAY
            listOf("alice", "bob").forEach { store.save(LoginWithPassword(SHOP, it, password)).value() }
            store.bringTogether(emptyList(), round).value()
        }
        a.bringTogether(listOf(opened(b.document(round).value()!!)), round).value()
        val alice = a.loginsFor(SHOP).value().single { it.username == "alice" }
        assertEquals("two", a.withPassword(alice.id).value()!!.password)
        assertEquals(a.list().value().logins, a.loginsFor(SHOP).value())
        assertNull("Nothing to ask after a sign-in", a.offerFor(LoginWithPassword(SHOP, "alice", "two")).value())
        assertEquals(LoginEdit.TAKEN, a.edit(alice.id, "bob", null).value())
        assertEquals(2, a.export().value().count)
        val counts = a.importLogins(listOf(LoginWithPassword(SHOP, "alice", "two"), LoginWithPassword(SHOP, "bob", "three", now + 1))).value()
        assertEquals(1 to 1, counts.unchanged to counts.changed)
        a.save(LoginWithPassword(SHOP, "alice", "four")).value()
        assertEquals(setOf("shop alice four", "shop bob three"), a.all())
        b.bringTogether(listOf(opened(a.document(round).value()!!)), round).value()
        assertEquals(a.all(), b.all())
    }

    @Test
    fun ofTwoWithTheSameTimeEveryDeviceKeepsTheSame() {
        val round = SyncRound("r")
        val stores = List(2) { store { 5 } }
        stores.forEachIndexed { d, store ->
            store.save(LoginWithPassword(SHOP, "alice", "from $d")).value()
            store.importLogins(listOf(LoginWithPassword(SHOP, "bob", "from $d"))).value()
            store.bringTogether(emptyList(), round).value()
        }
        val sent = stores.map { opened(it.document(round).value()!!) }
        stores[0].bringTogether(listOf(sent[1]), round).value()
        stores[1].bringTogether(listOf(sent[0]), round).value()
        assertEquals(stores[0].all(), stores[1].all())
        assertEquals(2, stores[0].all().size)
        assertArrayEquals(stores[0].document(round).value(), stores[1].document(round).value())

        // The same login changed on both to something as old, once with a date and once without
        stores[0].importLogins(listOf(LoginWithPassword(SHOP, "bob", "no date"))).value()
        stores[1].importLogins(listOf(LoginWithPassword(SHOP, "bob", "dated", changedMillis = 1))).value()
        val changed = stores.map { opened(it.document(round).value()!!) }
        stores[0].bringTogether(listOf(changed[1]), round).value()
        stores[1].bringTogether(listOf(changed[0]), round).value()
        assertTrue("shop bob dated" in stores[0].all())
        assertArrayEquals(stores[0].document(round).value(), stores[1].document(round).value())
    }

    /** All the logins in a device's file by their ids, also those the user doesn't see. */
    private fun allIn(directory: File, key: FakePasswordKey): Map<String, PasswordRecord> {
        val sealed = File(directory, "passwords").takeIf { it.exists() }?.readBytes() ?: return emptyMap()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key.key, GCMParameterSpec(128, sealed, 0, 12))
        val plain = ByteBuffer.wrap(cipher.doFinal(sealed, 12, sealed.size - 12))
        val logins = JSONObject(String(ByteArray(plain.getInt()).also(plain::get))).getJSONArray("logins")
        return List(logins.length()) { PasswordRecord.of(logins.getJSONObject(it), plain) }.associateBy { it.login.id }
    }

    /** What can be done to a login, each with a time of its own in [PasswordRecord]. */
    private enum class What { PASSWORD, NAME, JOINED }

    /** Something that was done to a login [at] this time, on a device that had [heard] of these things before. */
    private class Done(val what: What, val at: Long, val heard: Set<Done>) {
        override fun toString() = "$what at $at"
    }

    /** A document, and what its device had [heard] of that was done to the logins in it. */
    private class Sent(val bytes: ByteArray, val heard: Map<String, Set<Done>>)

    /** That a login was deleted on the device [on], which had them synced, and had [heard] of this. */
    private class Deletion(val on: Int, val at: Long, private val isShown: Boolean, private val heard: Set<Done>) {
        private val changes = heard.filter { it.what != What.JOINED }

        /** Up to when a change may go with it. What went along with another one is dated right after the last. */
        val upTo = if (isShown) at else changes.maxOf { it.at } + SECOND / 2

        /**
         * Whether it is right that this goes with it. All that came before does, but of a login the user
         * didn't see there only what had been heard of, or was changed again later. Clocks may be this far [apart].
         */
        fun takes(done: Done, apart: Long) = done in heard ||
            if (isShown || done.what == What.JOINED) done.at <= at + apart
            else changes.any { it.what == done.what && it.at >= done.at - apart }

        /** Whether a change goes with it only because something else that was changed later had been heard of. */
        fun reaches(done: Done, apart: Long) =
            done.what != What.JOINED && done.at <= upTo + apart && !done.heard.containsAll(changes)

        override fun toString() = "on $on at $at up to $upTo, having heard: $heard"
    }

    /** What was done to a login on any device, by the clock on the wall. */
    private class Told(name: String, password: String, at: Long) {
        /** All that it was given, by the times that count for them. */
        val names = TreeMap(mapOf(at to setOf(name)))
        val passwords = TreeMap(mapOf(at to setOf(password)))
        val deletions = mutableListOf<Deletion>()

        override fun toString() = "$passwords, $names, deleted $deletions"

        fun name(name: String, at: Long) = names.merge(at, setOf(name), Set<String>::plus)
        fun password(password: String, at: Long) = passwords.merge(at, setOf(password), Set<String>::plus)
    }

    /**
     * Three devices that save, change, import and delete, hear from each other in any order and also
     * of older documents, are away for a while, and find the keystore busy. Half of the times they
     * turn it off for a while, too, and in some of those their clocks are minutes apart, or they lose
     * their passwords and start again.
     *
     * They always end up with the same. What was deleted isn't there, and nothing goes from a device that
     * wasn't, except in two known cases. It is checked for all there is, whether the user sees it or not.
     */
    @Test
    fun devicesAlwaysAgreeInTheEnd() {
        for (seed in 0 until SEEDS) {
            val random = Random(seed)
            val isPlain = seed % 2 == 0
            // With many the same is seldom saved on two devices, with few nearly always
            val users = if (seed % 4 < 2) 4 else 100
            // How far one clock may be ahead of another
            val apart = if (isPlain || seed % 8 < 4) 0 else 20 * MINUTE
            val losesSome = seed % 16 == 15
            var time = SyncedDevices.START
            val ahead = List(3) { if (apart == 0L) 0 else random.nextLong(-apart / 2, apart / 2) }
            val rounds = Array(3) { SyncRound("round-$it") }
            val isOn = BooleanArray(3) { true }
            val isJoining = BooleanArray(3) { true }
            val keys = List(3) { FakePasswordKey() }
            val folders = List(3) { folder.newFolder() }
            val stores = List(3) { d -> PasswordStore(folders[d], keys[d]) { time + ahead[d] } }
            // Every document there ever was, and those the server has
            val sent = List(3) { mutableListOf<Sent>() }
            val onServer = arrayOfNulls<Sent>(3)
            val told = mutableMapOf<String, Told>()
            // What was done to the logins each device has, as far as it has heard of it
            val heard = MutableList(3) { emptyMap<String, Set<Done>>() }
            var passwords = 0
            var hasLost = false
            fun allOn(d: Int) = allIn(folders[d], keys[d])

            fun send(d: Int) {
                if (!isOn[d]) return
                val document = (stores[d].document(rounds[d]) as? PasswordAccess.Done)?.value ?: return
                onServer[d] = Sent(document, heard[d]).also { sent[d] += it }
            }

            fun note(d: Int, id: String, vararg what: What) {
                val before = heard[d][id].orEmpty()
                heard[d] += id to before + what.map { Done(it, time, before) }
            }

            /** A device hasn't got the login [id], to which all this was [done]. Then one deletion took all of it. */
            fun assertDeleted(id: String, done: Set<Done>) {
                val deletions = told.getValue(id).deletions
                if (deletions.any { one -> done.all { one.takes(it, apart) } }) return
                // Two cases are known in which one goes that should have stayed: see "The passwords" in docs/ARCHITECTURE.md
                val wasSomethingElseChangedLater = deletions.any { one -> done.all { one.takes(it, apart) || one.reaches(it, apart) } }
                val wasItDeletedOnTwoDevices = deletions.any { one ->
                    deletions.any { two -> one.on != two.on && done.all { one.takes(it, apart) || two.takes(it, apart) } }
                }
                assertTrue("Lost, seed $seed: $done, ${told[id]}", wasSomethingElseChangedLater || wasItDeletedOnTwoDevices)
            }

            fun hear(d: Int, from: Iterable<Int>, last: Boolean): PasswordAccess<Unit> {
                val documents = from.mapNotNull { other ->
                    // Its own may still be there from before they were turned off
                    val document = if (other == d) sent[d].lastOrNull() else if (last) onServer[other] else sent[other].randomOrNull(random)
                    document?.let { KindDocument(isOwn = other == d) { it.bytes.copyOf() } to it.heard }
                }
                return stores[d].bringTogether(documents.map { it.first }, rounds[d]).also {
                    if (it !is PasswordAccess.Done) return@also
                    val has = allOn(d).keys
                    if (isJoining[d]) {
                        isJoining[d] = false
                        assertTrue("One that joins loses none, seed $seed", has.containsAll(heard[d].keys))
                        for (id in heard[d].keys) note(d, id, What.JOINED)
                    }
                    val all = HashMap(heard[d])
                    for ((document, said) in documents) {
                        if (document.isRead) said.forEach { (id, done) -> all.merge(id, done, Set<Done>::plus) }
                    }
                    for ((id, done) in all) if (id !in has) assertDeleted(id, done)
                    heard[d] = all.filterKeys(has::contains)
                }
            }

            fun turn(d: Int, on: Boolean) {
                isOn[d] = on
                stores[d].isSynced = on
                onServer[d] = null
                if (on) rounds[d] = SyncRound("round-$d-$time")
                isJoining[d] = on
            }

            /** The login [id] gets this [name] and [password]; [had] is what there was. */
            fun give(d: Int, had: Map<String, PasswordRecord>, id: String, name: String, password: String, isImported: Boolean = false) {
                val old = had.getValue(id)
                val oldPassword = String(old.password)
                told.getValue(id).run {
                    if (name != old.login.username) name(name, time)
                    if (password != oldPassword) password(password, time)
                }
                note(d, id, if (password != oldPassword && !isImported) What.PASSWORD else What.NAME)
                // The unseen ones for the same account go along in what is the same, right after what this device knows of them
                for (other in had.values.filter { it !== old && PasswordRules.uniqueBy(it) == PasswordRules.uniqueBy(old) }) {
                    told.getValue(other.login.id).run {
                        if (name != old.login.username) name(name, other.namedAt + 1)
                        if (password != oldPassword && String(other.password) == oldPassword) password(password, other.setAt + 1)
                    }
                }
            }

            fun edit(d: Int, login: SavedLogin, name: String, password: String?) {
                val had = allOn(d)
                if (stores[d].edit(login.id, name, password).value() != LoginEdit.SAVED) return
                give(d, had, login.id, name, password ?: String(had.getValue(login.id).password))
            }

            /** One from a file is saved now, too, but only the file can say how old its password is. */
            fun save(d: Int, login: LoginWithPassword, isImported: Boolean = false) {
                val had = allOn(d)
                val old = stores[d].list().value().logins.find { login.username.isNotEmpty() && it.username == login.username }
                if (isImported) stores[d].importLogins(listOf(login)).value() else stores[d].save(login).value()
                when {
                    old == null -> {
                        val id = (allOn(d).keys - had.keys).single()
                        told[id] = Told(login.username, login.password, time)
                        if (isImported) note(d, id, What.NAME) else note(d, id, What.NAME, What.PASSWORD)
                    }
                    // One from a file is not taken if it is known to be older
                    stores[d].withPassword(old.id).value()!!.password == login.password ->
                        give(d, had, old.id, login.username, login.password, isImported)
                }
            }

            fun delete(d: Int, login: SavedLogin) {
                val had = allOn(d)
                stores[d].delete(login.id).value()
                for (id in had.keys - allOn(d).keys) {
                    val done = heard[d].getValue(id)
                    heard[d] -= id
                    if (isOn[d]) told.getValue(id).deletions += Deletion(d, time, isShown = id == login.id, done)
                }
            }

            // Where there are few, all have saved much the same before, and have heard of each other's in half of the rounds
            if (users == 4) {
                for (d in 0..2) for (name in List(users) { "user$it" } + "") {
                    time += random.nextLong(SECOND, MINUTE)
                    val password = if (name.isEmpty() || random.nextBoolean()) "same" else "password ${++passwords}"
                    if (random.nextInt(3) > 0) save(d, LoginWithPassword(SHOP, name, password))
                }
                time++
                if (random.nextBoolean()) repeat(2) { for (d in 0..2) { hear(d, 0..2, last = true).value(); send(d) } }
            }
            repeat(50) {
                time += random.nextLong(SECOND, 2 * MINUTE)
                val d = random.nextInt(3)
                // In the order they were saved: their ids are others each time, and a seed that fails should fail again
                val login = stores[d].list().value().logins.sortedBy { told.keys.indexOf(it.id) }.randomOrNull(random)
                val new = LoginWithPassword(SHOP, "user${random.nextInt(users)}", "password ${++passwords}")
                when (random.nextInt(18)) {
                    0, 1, 2 -> save(d, new)
                    // Of a few, so that two devices have the same
                    3 -> save(d, new.copy(username = "", password = "nobody's ${random.nextInt(4)}"))
                    4, 5 -> if (login != null) edit(d, login, login.username, new.password)
                    6, 7 -> {
                        val name = if (random.nextInt(8) == 0) "" else "user${random.nextInt(2 * users)}"
                        if (login != null && login.username != name) edit(d, login, name, null)
                    }
                    8 -> if (login != null) delete(d, login)
                    9, 10 -> send(d)
                    11, 12, 13 -> if (isOn[d]) hear(d, (0..2).shuffled(random).take(1 + random.nextInt(3)), last = random.nextBoolean()).value()
                    14 -> {
                        keys[d].failure = ProviderException("busy")
                        assertEquals(PasswordAccess.NotNow, hear(d, 0..2, last = true))
                        send(d)
                        keys[d].failure = null
                    }
                    15 -> if (!isPlain) {
                        val date = (time - random.nextLong(DAY)).takeIf { random.nextBoolean() }
                        save(d, new.copy(changedMillis = date), isImported = true)
                    }
                    16 -> if (!isPlain && random.nextBoolean()) turn(d, !isOn[d])
                    else -> if (losesSome && random.nextInt(3) == 0) {
                        keys[d].key = null
                        if (stores[d].list() == PasswordAccess.Lost) stores[d].startAgain().value()
                        isJoining[d] = isOn[d]
                        heard[d] = emptyMap()
                        hasLost = true
                    }
                }
            }
            time++
            for (d in 0..2) if (!isOn[d]) turn(d, true)
            repeat(4) { for (d in listOf(0, 1, 2).shuffled(random)) { hear(d, 0..2, last = true).value(); send(d) } }

            // Its bytes are the same wherever the same is known, the times and what was removed among them
            val documents = stores.mapIndexed { d, store -> store.document(rounds[d]).value()!! }
            assertArrayEquals("seed $seed", documents[0], documents[1])
            assertArrayEquals("seed $seed", documents[1], documents[2])
            val changes = stores.map { it.changes.value }
            for (d in 0..2) hear(d, 0..2, last = true).value()
            assertEquals("It is over, seed $seed", changes, stores.map { it.changes.value })

            val all = PasswordDocument.read(opened(documents[0]))!!.live
            for ((id, record) in all) {
                val given = told.getValue(id)
                val done = heard[0].getValue(id)
                val isDeleted = given.deletions.any { one -> done.all { one.takes(it, -apart) } }
                // One that lost its passwords has lost what it knew of deletions
                assertTrue("It was deleted, seed $seed: $done, $given", !isDeleted || hasLost)
                if (!isPlain) continue
                // What of it is older than a deletion may be gone, though it was changed since
                fun mayBeGone(at: Long) = given.deletions.any { it.upTo >= at }
                val (setAt, password) = given.passwords.lastEntry()
                val (namedAt, name) = given.names.lastEntry()
                if (!mayBeGone(setAt)) assertTrue("${String(record.password)}, seed $seed: $given", String(record.password) in password)
                if (!mayBeGone(namedAt)) assertTrue("${record.login.username}, seed $seed: $given", record.login.username in name)
            }

            stores[0].all()
            val accounts = all.values.groupBy(PasswordRules::uniqueBy).values
            val shown = stores[0].list().value().logins.map { all.getValue(it.id) }
            assertEquals("Each account once, seed $seed", accounts.size, shown.map(PasswordRules::uniqueBy).toSet().size)
            val setLast = accounts.map { same -> same.maxOf { it.setAt } }
            assertEquals("With the password set last, seed $seed", setLast.sorted(), shown.map { it.setAt }.sorted())
        }
    }
}
