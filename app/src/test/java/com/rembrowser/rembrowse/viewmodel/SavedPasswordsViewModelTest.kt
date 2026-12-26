package com.rembrowser.rembrowse.viewmodel

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.PasswordAccess
import com.rembrowser.rembrowse.data.PasswordClipboard
import com.rembrowser.rembrowse.data.PasswordFiles
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.value
import com.rembrowser.rembrowse.model.ImportCounts
import com.rembrowser.rembrowse.model.LoginWithPassword
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.ProviderException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A screen lock that waits for the test to open it. */
internal class FakeScreenLock(override var isSet: Boolean = true) : ScreenLock {
    val asked = mutableListOf<String>()

    /** What stood below the last title. */
    var detail: String? = null
        private set
    private var onResult: ((Boolean) -> Unit)? = null

    override fun ask(title: String, detail: String?, onResult: (Boolean) -> Unit) {
        asked += title
        this.detail = detail
        this.onResult = onResult
    }

    fun answer(isOpen: Boolean = true) = onResult!!(isOpen).also { onResult = null }
}

internal class FakePasswordClipboard : PasswordClipboard {
    val copied = mutableListOf<String>()

    override fun copy(password: String) {
        copied += password
    }
}

/** The list in Settings, and what it takes the screen lock for. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SavedPasswordsViewModelTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val key = FakePasswordKey()
    private val store by lazy { PasswordStore(folder.root, key) }
    private val lock = FakeScreenLock()
    private val clipboard = FakePasswordClipboard()
    private val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
    private val file = Uri.parse("content://files/document/passwords.csv")

    private val shop = "https://shop.example"
    private val alice = LoginWithPassword(shop, "alice", "hunter2")

    private fun TestScope.model(isOnScreen: Boolean = true) = SavedPasswordsViewModel(
        store, lock, clipboard, PasswordFiles(resolver), backgroundScope,
        StandardTestDispatcher(testScheduler), { testScheduler.currentTime }
    ).apply {
        setOnScreen(isOnScreen)
        runCurrent()
    }

    private val SavedPasswordsViewModel.state get() = uiState.value

    /** With the dialog of the only login open. */
    private fun TestScope.opened(login: LoginWithPassword = alice): SavedPasswordsViewModel {
        store.save(login).value()
        return model().apply { open(state.list!!.logins.single()) }
    }

    private fun TestScope.answerLock(isOpen: Boolean = true) {
        lock.answer(isOpen)
        runCurrent()
    }

    private fun TestScope.import(model: SavedPasswordsViewModel, csv: String) {
        shadowOf(resolver).registerInputStream(file, ByteArrayInputStream(csv.toByteArray()))
        model.readImport(file)
        runCurrent()
    }

    @Test
    fun theList_isSortedBySite_andFollowsWhatChanges() = runTest {
        listOf("https://zoo.example", "https://www.bank.example", "http://apple.example").forEach {
            store.save(alice.copy(origin = it)).value()
        }
        store.save(alice.copy(origin = "https://zoo.example", username = "Aaron")).value()
        store.setNever("https://never.example", true).value()
        val model = model()
        assertEquals(
            listOf("http://apple.example alice", "https://www.bank.example alice", "https://zoo.example Aaron", "https://zoo.example alice"),
            model.state.list!!.logins.map { "${it.origin} ${it.username}" }
        )
        assertEquals(listOf("https://never.example"), model.state.list!!.neverSites)
        assertTrue(lock.asked.isEmpty())

        // Saved from a page beside it
        store.save(alice).value()
        runCurrent()
        assertEquals(5, model.state.list!!.logins.size)
        model.askAgainFor("https://never.example")
        runCurrent()
        assertEquals(emptyList<String>(), model.state.list!!.neverSites)

        model.setOnScreen(false)
        assertEquals("Off screen it knows nothing", SavedPasswordsUiState(), model.state)
        store.delete(store.loginsFor(shop).value().single().id).value()
        runCurrent()
        assertNull(model.state.list)
    }

    @Test
    fun inTwoPanes_theListStays_untilTheLastOneGoes() = runTest {
        val model = opened()
        model.setOnScreen(true)
        model.show()
        answerLock()
        model.setOnScreen(false)
        assertEquals("The other pane still shows it", "hunter2", model.state.shown!!.password)
        store.save(alice.copy(username = "bob")).value()
        runCurrent()
        assertEquals(2, model.state.list!!.logins.size)
        model.setOnScreen(false)
        assertEquals(SavedPasswordsUiState(), model.state)
    }

    @Test
    fun showing_takesTheScreenLock_whichHoldsForAMinute() = runTest {
        val model = opened()
        model.show()
        runCurrent()
        assertNull(model.state.shown)
        answerLock(isOpen = false)
        assertNull(model.state.shown)

        model.show()
        answerLock()
        assertEquals("hunter2", model.state.shown!!.password)
        model.hide()
        assertNull(model.state.shown)
        advanceTimeBy(50_000)
        model.show()
        runCurrent()
        assertEquals("Without asking again", 2, lock.asked.size)
        assertNotNull(model.state.shown)

        advanceTimeBy(10_001)
        assertNull("It hides by itself", model.state.shown)
        model.show()
        runCurrent()
        assertEquals(3, lock.asked.size)
        assertNull(model.state.shown)
    }

    @Test
    fun leavingTheScreen_locksAtOnce() = runTest {
        val model = opened()
        model.show()
        answerLock()
        model.onWindowGone()
        assertNull(model.state.shown)
        model.copy()
        runCurrent()
        assertEquals(2, lock.asked.size)
        assertTrue(clipboard.copied.isEmpty())

        // Gone while the password is being opened: it must not be there on coming back
        lock.answer()
        model.onWindowGone()
        runCurrent()
        assertTrue(clipboard.copied.isEmpty())
        model.show()
        lock.answer()
        model.onWindowGone()
        runCurrent()
        assertNull(model.state.shown)

        // Android's lock covered RemBrowse and so took it off the screen: that isn't leaving
        model.show()
        model.onWindowGone()
        answerLock()
        assertEquals("hunter2", model.state.shown!!.password)
        advanceTimeBy(500)
        model.onWindowShown()
        assertEquals("hunter2", model.state.shown!!.password)
    }

    @Test
    fun aLockOpenedWhileTheUserIsElsewhere_countsNoMoreOnComingBack() = runTest {
        val model = opened()
        model.show()
        model.onWindowGone()
        answerLock()
        advanceTimeBy(20_000)
        model.onWindowShown()
        assertNull(model.state.shown)
        model.copy()
        runCurrent()
        assertEquals("It has to be opened again", 2, lock.asked.size)
        assertTrue(clipboard.copied.isEmpty())
    }

    @Test
    fun withoutAScreenLock_itSaysThatOneIsNeeded() = runTest {
        lock.isSet = false
        val model = opened()
        val attempts = listOf(model::show, model::copy, model::startEditing, { model.export(file) })
        for (attempt in attempts) {
            attempt()
            runCurrent()
            assertTrue(model.state.needsScreenLock)
            model.dismissScreenLockNote()
            assertFalse(model.state.needsScreenLock)
        }
        assertFalse(model.checkScreenLock())
        assertTrue(lock.asked.isEmpty())
        assertNull(model.state.shown)
        assertFalse(model.state.isEditing)
        assertTrue(clipboard.copied.isEmpty())
    }

    @Test
    fun copying_goesToTheClipboard_andSaysThatItLeaves() = runTest {
        val model = opened()
        model.copy()
        answerLock()
        assertEquals(listOf("hunter2"), clipboard.copied)
        assertEquals("Copied. It leaves the clipboard after a minute.", model.state.message)
        assertNull("Without showing it", model.state.shown)
    }

    @Test
    fun editing_takesTheLock_andChangesWhatWasTyped() = runTest {
        store.save(alice.copy(username = "bob")).value()
        val model = model()
        store.save(alice).value()
        runCurrent()
        model.open(model.state.list!!.logins.first())
        model.startEditing()
        assertFalse(model.state.isEditing)
        answerLock()
        assertTrue(model.state.isEditing)

        model.saveEdit("bob", "")
        runCurrent()
        assertEquals("Another password for this site has that username already.", model.state.message)
        model.saveEdit("carol", "x".repeat(5_000))
        runCurrent()
        assertEquals("That's too long.", model.state.message)
        assertTrue(model.state.isEditing)

        model.saveEdit("carol", "")
        runCurrent()
        assertFalse(model.state.isEditing)
        assertEquals("carol", model.state.opened!!.username)
        assertEquals("hunter2", store.withPassword(model.state.opened!!.id).value()!!.password)

        // Typed for longer than the lock holds: it is asked for once more
        model.startEditing()
        runCurrent()
        advanceTimeBy(60_001)
        assertTrue("What was typed stays", model.state.isEditing)
        model.saveEdit("carol", "new")
        runCurrent()
        assertEquals("hunter2", store.withPassword(model.state.opened!!.id).value()!!.password)
        answerLock()
        assertEquals("new", store.withPassword(model.state.opened!!.id).value()!!.password)

        model.startEditing()
        runCurrent()
        model.onWindowGone()
        assertFalse(model.state.isEditing)
    }

    @Test
    fun deleting_needsNoLock_andClosesTheDialog() = runTest {
        val model = opened()
        key.failure = ProviderException("busy")
        model.delete()
        runCurrent()
        assertEquals("It couldn't be deleted just now. Try again.", model.state.message)
        assertNotNull(model.state.opened)
        key.failure = null
        model.retry()
        model.delete()
        runCurrent()
        assertNull(model.state.opened)
        assertEquals(0, model.state.list!!.logins.size)
        assertTrue(lock.asked.isEmpty())
    }

    @Test
    fun whatShows_goesWhenItIsChangedOrDeletedElsewhere() = runTest {
        val model = opened()
        model.show()
        answerLock()
        assertNotNull(model.state.shown)
        Thread.sleep(2)
        store.save(alice.copy(password = "changed on a page")).value()
        runCurrent()
        assertNull(model.state.shown)
        assertNotNull(model.state.opened)
        store.delete(model.state.opened!!.id).value()
        runCurrent()
        assertNull(model.state.opened)

        // From a file without dates, twice: nothing but the password tells the two apart
        store.importLogins(listOf(alice)).value()
        runCurrent()
        model.open(model.state.list!!.logins.single())
        model.show()
        runCurrent()
        assertNotNull(model.state.shown)
        store.importLogins(listOf(alice.copy(password = "from another file"))).value()
        runCurrent()
        assertNull(model.state.shown)
    }

    @Test
    fun notNow_andNeverAgain_areToldApart() = runTest {
        store.save(alice).value()
        key.failure = ProviderException("busy")
        val model = model()
        assertEquals(PasswordAccess.NotNow, model.state.problem)
        key.failure = null
        model.retry()
        runCurrent()
        assertNull(model.state.problem)
        assertEquals(1, model.state.list!!.logins.size)

        val lost = key.key
        key.key = null
        model.retry()
        runCurrent()
        assertEquals(PasswordAccess.Lost, model.state.problem)
        assertNull(model.state.list)
        // Back after all: starting again must not delete it
        key.key = lost
        model.startAgain()
        runCurrent()
        assertEquals(1, model.state.list!!.logins.size)
        key.key = null
        model.startAgain()
        runCurrent()
        assertNull(model.state.problem)
        assertEquals(0, model.state.list!!.logins.size)
    }

    @Test
    fun anImport_saysFirstWhatWouldComeOfIt() = runTest {
        listOf("alice", "bob").forEach { store.save(alice.copy(username = it)).value() }
        val model = model()
        val csv = "url,username,password\n$shop,alice,hunter2\n$shop,bob,changed\n$shop,carol,new\nandroid://app,x,y\n"
        import(model, csv)
        assertEquals(ImportCounts(added = 1, changed = 1, undated = 1, unchanged = 1, leftOut = 1), model.state.importPreview)
        assertEquals("Nothing is saved yet", 2, store.loginsFor(shop).value().size)
        model.dismissImport()
        model.confirmImport()
        runCurrent()
        assertEquals(2, store.loginsFor(shop).value().size)

        import(model, csv)
        model.confirmImport()
        runCurrent()
        assertNull(model.state.importPreview)
        assertEquals(
            "Added 1, changed 1. 1 saved already. 1 left out. Now delete the file: anyone can read it.",
            model.state.message
        )
        assertEquals(3, model.state.list!!.logins.size)

        import(model, csv)
        assertNull(model.state.importPreview)
        assertEquals("Nothing to import. 3 saved already. 1 left out.", model.state.message)
    }

    @Test
    fun anImport_isForgottenWhenTheUserLeaves() = runTest {
        val model = model()
        val csv = "url,username,password\n$shop,alice,hunter2\n"
        import(model, csv)
        model.onWindowGone()
        assertNull(model.state.importPreview)
        model.confirmImport()
        import(model, csv)
        model.setOnScreen(false)
        model.confirmImport()
        runCurrent()
        import(model, csv)
        assertNull("Read after the list had gone", model.state.importPreview)
        assertEquals(0, store.loginsFor(shop).value().size)
    }

    @Test
    fun aFileThatIsNone_isToldApartFromOneThatCantBeRead() = runTest {
        val model = model()
        import(model, "just some text")
        assertEquals("That isn't a file with passwords. Choose the CSV file another browser exported.", model.state.message)
        shadowOf(resolver).registerInputStreamSupplier(file) { throw SecurityException() }
        model.readImport(file)
        runCurrent()
        assertEquals("Couldn't read that file.", model.state.message)
    }

    @Test
    fun anExport_takesTheLock_andThenWritesThemAll() = runTest {
        store.save(alice).value()
        store.save(alice.copy(username = "bob", password = "a,\"b\"")).value()
        val out = ByteArrayOutputStream()
        shadowOf(resolver).registerOutputStream(file, out)
        val model = model()
        model.export(file)
        runCurrent()
        assertEquals(0, out.size())
        answerLock()
        val changed = store.list().value().logins.associate { it.username to it.changedMillis }
        assertEquals(
            "url,username,password,timePasswordChanged\r\n" +
                "\"$shop\",\"alice\",\"hunter2\",\"${changed["alice"]}\"\r\n" +
                "\"$shop\",\"bob\",\"a,\"\"b\"\"\",\"${changed["bob"]}\"\r\n",
            out.toString()
        )
        assertEquals(
            "Exported 2 passwords. Anyone can read the file, so delete it once you have used it.", model.state.message
        )
    }

    @Test
    fun anExport_leavesNothingOfItInMemory() = runTest {
        store.save(alice).value()
        val written = mutableListOf<ByteArray>()
        shadowOf(resolver).registerOutputStream(file, object : ByteArrayOutputStream() {
            override fun write(bytes: ByteArray) {
                written += bytes
                assertTrue("hunter2" in String(bytes))
                super.write(bytes, 0, bytes.size)
            }
        })
        val model = model()
        model.export(file)
        answerLock()
        assertTrue(model.state.message!!.startsWith("Exported 1 password."))
        assertTrue(written.single().all { it == 0.toByte() })
    }

    @Test
    fun anExportThatFails_saysWhy() = runTest {
        store.save(alice).value()
        val model = model()
        shadowOf(resolver).registerOutputStreamSupplier(file) { throw SecurityException() }
        model.export(file)
        answerLock()
        assertEquals("Couldn't write the file.", model.state.message)

        // It breaks off, and nothing there deletes files
        shadowOf(resolver).registerOutputStream(file, object : OutputStream() {
            override fun write(b: Int) = throw IOException("full")
        })
        model.export(file)
        runCurrent()
        assertEquals(
            "Couldn't write the file. Part of it may be left, and anyone can read that, so delete it yourself.",
            model.state.message
        )

        shadowOf(resolver).registerOutputStream(file, ByteArrayOutputStream())
        key.failure = ProviderException("busy")
        model.export(file)
        runCurrent()
        assertEquals("Your passwords can't be opened just now. Try again.", model.state.message)
    }

    @Test
    fun whatIsPrinted_tellsNothing() = runTest {
        store.setNever("https://never.example", true).value()
        val model = opened()
        model.show()
        answerLock()
        import(model, "url,username,password\n$shop,carol,secret\n")
        assertNotNull(model.state.shown)
        assertNotNull(model.state.importPreview)
        val printed = "${model.state} ${model.state.list} ${model.state.opened} ${model.state.shown}"
        for (told in listOf("alice", "carol", "hunter2", "secret", "shop", "never.example")) {
            assertFalse("$told in $printed", told in printed)
        }
    }
}
