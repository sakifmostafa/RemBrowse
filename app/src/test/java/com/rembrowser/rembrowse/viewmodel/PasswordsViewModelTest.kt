package com.rembrowser.rembrowse.viewmodel

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.PasswordSettings
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.value
import com.rembrowser.rembrowse.fakes.FakePagePasswords
import com.rembrowser.rembrowse.fakes.InMemoryPasswordSettingsStore
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.SaveOffer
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
import org.robolectric.annotation.Config

/** What the user is shown and asked on pages, on a store of the real kind. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PasswordsViewModelTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val key = FakePasswordKey()
    private val store by lazy { PasswordStore(folder.root, key) }
    private val pages = FakePagePasswords()
    private val settings = InMemoryPasswordSettingsStore()

    private val shop = "https://shop.example"
    private val alice = LoginWithPassword(shop, "alice", "hunter2")

    /** The clock it is given goes with the test's own. */
    private fun TestScope.model(hasAutofillApp: Boolean = false) = PasswordsViewModel(
        pages, store, settings, backgroundScope, StandardTestDispatcher(testScheduler), { testScheduler.currentTime }
    ).apply { setAutofillApp(hasAutofillApp) }

    private val PasswordsViewModel.state get() = uiState.value
    private fun PasswordsViewModel.offer(tabId: String = "a") = state.offers[tabId]

    private fun TestScope.signIn(login: LoginWithPassword, tabId: String = "a", isChange: Boolean = false) {
        pages.onSignedIn(tabId, login, isChange)
        runCurrent()
    }

    /** The passwords saved now, by user name. */
    private fun saved(origin: String = shop): Map<String, String> = store.loginsFor(origin).value()
        .associate { it.username to store.withPassword(it.id).value()!!.password }

    // Choosing

    @Test
    fun aSignInField_bringsUpWhatIsSavedForTheSite_andOnlyAChoiceFillsItIn() = runTest {
        listOf("Zoe", "alice", "Bob").forEach { store.save(alice.copy(username = it, password = "pw-$it")).value() }
        store.save(LoginWithPassword("http://shop.example", "over http", "x")).value()
        store.save(LoginWithPassword("https://www.shop.example", "www", "x")).value()
        val model = model()

        val field = pages.enter(shop)
        runCurrent()
        assertEquals(listOf("alice", "Bob", "Zoe"), model.state.suggestions!!.logins.map { it.username })
        assertTrue(pages.filledIn.isEmpty())

        model.choose(model.state.suggestions!!.logins[1])
        assertNull("It goes with the choice", model.state.suggestions)
        runCurrent()
        val (chosenFor, login) = pages.filledIn.single()
        assertTrue(chosenFor === field)
        assertEquals("Bob" to "pw-Bob", login.username to login.password)
    }

    @Test
    fun withNothingSaved_theFieldIsClosedAgain_andNothingShows() = runTest {
        val model = model()
        val field = pages.enter(shop)
        runCurrent()
        assertNull(model.state.suggestions)
        assertEquals(listOf(field), pages.closed)
        assertNull("Nor is it said", model.state.notice)
    }

    @Test
    fun oncePageAndFieldAreGone_nothingComesUpLate() = runTest {
        store.save(alice).value()
        val model = model()
        val field = pages.enter(shop)
        pages.onFieldLeft(field)
        runCurrent()
        assertNull(model.state.suggestions)

        // Another field right after the first: only the second counts
        val first = pages.enter(shop)
        val second = pages.enter(shop, tabId = "b")
        pages.onFieldLeft(first)
        runCurrent()
        assertTrue(model.state.suggestions!!.field === second)
        pages.onFieldLeft(second)
        assertNull(model.state.suggestions)
    }

    @Test
    fun aFieldOfASiteWithNothingSaved_takesDownWhatTheLastOneBroughtUp() = runTest {
        store.save(alice).value()
        val model = model()
        pages.enter(shop)
        runCurrent()
        pages.enter("https://other.example", tabId = "b")
        assertNull("At once, and without the first being said to be left", model.state.suggestions)
        runCurrent()
        assertNull(model.state.suggestions)
    }

    @Test
    fun closedByTheUser_theFieldIsClosedToo() = runTest {
        store.save(alice).value()
        val model = model()
        val field = pages.enter(shop)
        runCurrent()
        model.closeSuggestions()
        assertNull(model.state.suggestions)
        assertEquals(listOf(field), pages.closed)
    }

    @Test
    fun theKeyboardMarks_andChoosesWhatIsMarked_butNotInTheFirstMoment() = runTest {
        listOf("alice", "bob").forEach { store.save(alice.copy(username = it)).value() }
        val model = model()
        assertFalse(model.takesKey())
        pages.enter(shop)
        runCurrent()
        assertFalse("A key meant for the page", model.takesKey())
        repeat(3) {
            advanceTimeBy(499)
            assertFalse("One of several in a row", model.takesKey())
        }
        advanceTimeBy(500)
        assertTrue(model.takesKey())
        assertTrue("And the next one, too", model.takesKey())
        assertFalse("Nothing is marked yet", model.chooseMarked())

        model.mark(-1)
        assertEquals("From the end", 1, model.state.suggestions!!.marked)
        model.mark(1)
        assertEquals("Round and round", 0, model.state.suggestions!!.marked)
        assertTrue(model.chooseMarked())
        runCurrent()
        assertEquals("alice", pages.filledIn.single().second.username)
    }

    @Test
    fun aBusyKeystore_fillsInNothing_andSaysSo() = runTest {
        store.save(alice).value()
        val model = model()
        val field = pages.enter(shop)
        runCurrent()
        key.failure = ProviderException("busy")
        model.choose(model.state.suggestions!!.logins.single())
        runCurrent()
        assertTrue(pages.filledIn.isEmpty())
        assertEquals(listOf(field), pages.closed)
        assertEquals("That password can't be opened just now. Try again.", model.state.notice)
    }

    @Test
    fun passwordsThatCantBeOpenedAnyMore_areToldOfOnce() = runTest {
        store.save(alice).value()
        val model = model()
        key.key = null
        pages.enter(shop)
        runCurrent()
        assertEquals("Your saved passwords can't be opened any more. See Settings, Passwords.", model.state.notice)
        model.dismissNotice()
        pages.enter(shop)
        signIn(alice)
        assertNull(model.state.notice)
        assertNull(model.offer())
    }

    // Saving

    @Test
    fun aNewLogin_isOffered_andSaved() = runTest {
        val model = model()
        signIn(alice)
        val offer = model.offer()!!
        assertEquals(SaveOffer.Save, offer.offer)
        assertEquals(shop to "alice", offer.origin to offer.username)
        assertEquals("Nothing is saved unasked", emptyMap<String, String>(), saved())

        model.save(offer)
        assertNull("It can't be answered twice", model.offer())
        model.save(offer)
        runCurrent()
        assertEquals(mapOf("alice" to "hunter2"), saved())
        assertEquals("Password saved.", model.state.notice)
        assertNull(model.offer())
    }

    @Test
    fun anotherPasswordForTheSameLogin_isOfferedAsAnUpdate() = runTest {
        store.save(alice).value()
        val model = model()
        signIn(alice.copy(password = "new"))
        assertEquals("alice", (model.offer()!!.offer as SaveOffer.Update).login.username)
        model.save(model.offer()!!)
        runCurrent()
        assertEquals(mapOf("alice" to "new"), saved())
    }

    @Test
    fun whatIsSavedAlready_isNotAskedAbout() = runTest {
        store.save(alice).value()
        val model = model()
        signIn(alice)
        signIn(alice.copy(username = ""))
        assertNull(model.offer())
        assertNull(model.state.notice)
    }

    @Test
    fun aChangedPasswordWithoutAUserName_goesWhereTheUserSays() = runTest {
        listOf("alice", "bob").forEach { store.save(alice.copy(username = it, password = "old")).value() }
        val model = model()
        signIn(alice.copy(username = "", password = "new"), isChange = true)
        val which = model.offer()!!.offer as SaveOffer.Which
        assertEquals(listOf("alice", "bob"), which.logins.map { it.username })
        model.save(model.offer()!!, which.logins[1])
        runCurrent()
        assertEquals(mapOf("alice" to "old", "bob" to "new"), saved())

        signIn(alice.copy(username = "", password = "third"), isChange = true)
        model.save(model.offer()!!, replaced = null)
        runCurrent()
        assertEquals(mapOf("alice" to "old", "bob" to "new", "" to "third"), saved())
    }

    private val shopsSignIn = "https://login.shop.example"

    /** Codes as they come after a sign-in to the shop. */
    private val codes = listOf(
        LoginWithPassword(shop, "", "123456"),
        LoginWithPassword(shopsSignIn, "", "123 456"),
        // The engine adds the user name of the step before
        LoginWithPassword(shop, "alice", "123-456")
    )

    @Test
    fun aCodeAskedForAfterSigningIn_isNoPassword() = runTest {
        val model = model()
        // In a sign-in of two steps the password comes without the user name
        for (password in listOf(alice, alice.copy(username = "", password = "another"))) {
            signIn(password)
            val offer = model.offer()!!
            assertFalse(offer.isBeforeNumber)
            for (code in codes) {
                signIn(code)
                assertEquals("The question stays the one about the password, and says so", offer.copy(isBeforeNumber = true), model.offer())
            }
            model.save(model.offer()!!)
            runCurrent()
            for (code in codes) {
                signIn(code)
                assertNull("Nor is it asked about once that is answered", model.offer())
            }
        }
        assertEquals(mapOf("alice" to "hunter2", "" to "another"), saved())

        // Five minutes later nobody knows
        advanceTimeBy(5 * 60_000L)
        signIn(LoginWithPassword("https://bank.example", "", "123456"))
        assertTrue("But the user is told what it is", model.offer()!!.isShortNumber)
    }

    @Test
    fun theRightPasswordAfterAWrongOne_takesTheQuestionOver() = runTest {
        val model = model()
        val wrong = alice.copy(password = "mistyped")
        signIn(wrong)
        signIn(alice)
        assertEquals("alice", model.offer()!!.username)
        model.save(model.offer()!!)
        runCurrent()
        assertEquals(mapOf("alice" to "hunter2"), saved())

        // Not wanted a moment ago, so it isn't asked about; but nor is the wrong one any more
        val bob = LoginWithPassword("https://bank.example", "bob", "correct horse")
        signIn(bob, tabId = "c")
        model.notNow(model.offer("c")!!)
        signIn(bob.copy(password = "mistyped"), tabId = "c")
        assertNotNull(model.offer("c"))
        signIn(bob, tabId = "c")
        assertNull(model.offer("c"))

        // A number is taken for a code, which it may not be: the user is told what the question is about
        signIn(bob.copy(username = "carol", password = "mistyped"), tabId = "c")
        signIn(bob.copy(username = "carol", password = "1234"), tabId = "c")
        assertTrue(model.offer("c")!!.isBeforeNumber)
    }

    @Test
    fun aForgottenPasswordSetAnewWithACode_takesTheQuestionOver() = runTest {
        val model = model()
        for ((site, code) in listOf("https://forum.example" to "123456", "https://bank.example" to "KX79-QZ")) {
            signIn(LoginWithPassword(site, "alice", "forgotten"))
            val wrong = model.offer()!!
            signIn(LoginWithPassword(site, "", code))
            // The form for the new one has no user name either, and the page may send it twice
            repeat(2) { signIn(LoginWithPassword(site, "", "set anew")) }

            val offer = model.offer()!!
            assertEquals("", offer.username)
            assertFalse("It is about what came last", offer.isBeforeNumber)
            model.save(wrong)
            runCurrent()
            assertEquals("The first question is gone", emptyMap<String, String>(), saved(site))
            model.save(offer)
            runCurrent()
            assertEquals(mapOf("" to "set anew"), saved(site))
        }
    }

    @Test
    fun aPasswordForAnotherSite_isAskedAbout_whileAQuestionIsOpen() = runTest {
        val model = model()
        for (login in listOf(
            LoginWithPassword("https://bank.example", "", "correct horse"),
            LoginWithPassword("https://bank.example", "bob", "1234")
        )) {
            signIn(alice)
            signIn(login)
            assertEquals("https://bank.example", model.offer()!!.origin)
            assertFalse(model.offer()!!.isBeforeNumber)
        }
        // After a password that is a number, another number is no code
        signIn(LoginWithPassword("https://bank.example", "carol", "5678"))
        assertEquals("carol", model.offer()!!.username)
        assertTrue(model.offer()!!.isShortNumber)
        signIn(alice)
        assertFalse(model.offer()!!.isShortNumber)
    }

    @Test
    fun anAnswerToAQuestionOutOfDate_replacesNothing() = runTest {
        val model = model()
        signIn(alice.copy(password = "in a"))
        signIn(alice.copy(password = "in b"), tabId = "b")
        model.save(model.offer("b")!!)
        runCurrent()
        model.dismissNotice()

        val asked = model.offer()!!
        assertEquals(SaveOffer.Save, asked.offer)
        model.save(asked)
        runCurrent()
        assertEquals("The card said nothing of a password saved already", mapOf("alice" to "in b"), saved())
        assertNull(model.state.notice)
        val again = model.offer()!!
        assertTrue(again.offer is SaveOffer.Update)
        assertFalse(asked.id == again.id)
        model.save(again)
        runCurrent()
        assertEquals(mapOf("alice" to "in a"), saved())
        assertEquals("Password saved.", model.state.notice)

        // Saved from another tab just the same
        signIn(alice.copy(username = "bob"))
        store.save(alice.copy(username = "bob")).value()
        model.save(model.offer()!!)
        runCurrent()
        assertNull(model.offer())
        assertEquals(mapOf("alice" to "in a", "bob" to "hunter2"), saved())

        // "Never" said in another tab: this is a yes all the same
        signIn(alice.copy(username = "carol"))
        store.setNever(shop, true).value()
        model.save(model.offer()!!)
        runCurrent()
        assertEquals("hunter2", saved()["carol"])

        // The tab is gone, so it can't be asked again
        store.setNever(shop, false).value()
        signIn(alice.copy(username = "dave"))
        store.save(alice.copy(username = "dave", password = "other")).value()
        model.save(model.offer()!!)
        pages.onTabClosed("a")
        runCurrent()
        assertEquals("The password couldn't be saved.", model.state.notice)
        assertEquals("other", saved()["dave"])
    }

    @Test
    fun notNow_isNotAskedAgainForTheSamePassword_inTheSameTab_forAWhile() = runTest {
        val model = model()
        signIn(alice)
        model.notNow(model.offer()!!)
        assertNull(model.offer())
        signIn(alice)
        signIn(alice.copy(username = ""))
        assertNull(model.offer())
        assertEquals(emptyMap<String, String>(), saved())

        signIn(alice, tabId = "b")
        assertNotNull(model.offer("b"))
        signIn(alice.copy(password = "another"))
        assertNotNull("Another password", model.offer())
        model.notNow(model.offer()!!)
        advanceTimeBy(5 * 60_000L + 1)
        signIn(alice)
        assertNotNull("Later", model.offer())
    }

    @Test
    fun never_isForTheSite_andForGood() = runTest {
        val model = model()
        signIn(alice)
        model.neverSave(model.offer()!!)
        runCurrent()
        assertNull(model.offer())
        assertEquals("RemBrowse won't ask for this site again.", model.state.notice)
        assertEquals(emptyMap<String, String>(), saved())
        signIn(alice.copy(username = "bob"), tabId = "b")
        assertNull(model.offer("b"))
        signIn(LoginWithPassword("https://bank.example", "alice", "x"))
        assertNotNull(model.offer())
        assertEquals(listOf(shop), store.list().value().neverSites)
    }

    @Test
    fun aTabHasOneQuestion_theOneAboutTheLastSignIn() = runTest {
        val model = model()
        signIn(alice.copy(password = "mistyped"))
        val first = model.offer()!!
        signIn(alice)
        assertNotNull(model.offer())
        assertFalse(first.id == model.offer()!!.id)
        signIn(alice.copy(username = "bob"), tabId = "b")

        // An answer to the first, as it goes, does nothing
        model.save(first)
        model.notNow(first)
        model.neverSave(first)
        runCurrent()
        assertEquals(emptyMap<String, String>(), saved())
        assertNotNull(model.offer())

        model.save(model.offer()!!)
        runCurrent()
        assertEquals(mapOf("alice" to "hunter2"), saved())
        assertNotNull(model.offer("b"))

        // Signed in with what is saved: the question before it has settled itself
        signIn(alice.copy(password = "mistyped"), tabId = "c")
        signIn(alice, tabId = "c")
        assertNull(model.offer("c"))
    }

    @Test
    fun anAnswerThatComesTooLate_isNotTakenForOne() = runTest {
        val tooLate = "That was too late, so nothing was saved. RemBrowse will ask again the next time you sign in there."
        val model = model()
        signIn(alice)
        val expired = model.offer()!!
        advanceTimeBy(5 * 60_000L + 1)
        model.save(expired)
        runCurrent()
        assertEquals(tooLate, model.state.notice)
        assertEquals(emptyMap<String, String>(), saved())

        // Another question has taken its place
        signIn(alice.copy(password = "mistyped"))
        val replaced = model.offer()!!
        signIn(alice)
        model.dismissNotice()
        model.neverSave(replaced)
        runCurrent()
        assertEquals(tooLate, model.state.notice)
        assertEquals(emptyList<String>(), store.list().value().neverSites)

        // A second tap on the same answer is none
        model.dismissNotice()
        val offer = model.offer()!!
        repeat(2) { model.save(offer) }
        assertNull(model.state.notice)
        runCurrent()
        assertEquals("Password saved.", model.state.notice)
        assertEquals(mapOf("alice" to "hunter2"), saved())
        model.dismissNotice()
        model.save(offer)
        assertNull(model.state.notice)
    }

    @Test
    fun theSameSignInTwice_isOneQuestion() = runTest {
        val model = model()
        pages.onSignedIn("a", alice, false)
        pages.onSignedIn("a", alice.copy(), false)
        runCurrent()
        val offer = model.offer()
        signIn(alice.copy())
        signIn(alice.copy(username = ""))
        assertEquals(offer, model.offer())
    }

    @Test
    fun aQuestionGoes_withTheTab_andAfterFiveMinutes() = runTest {
        val model = model()
        signIn(alice)
        val offer = model.offer()!!
        pages.onTabClosed("a")
        assertNull(model.offer())
        model.save(offer)
        // The tab closes before the store has answered
        pages.onSignedIn("b", alice, false)
        pages.onTabClosed("b")
        runCurrent()
        assertNull(model.offer("b"))
        assertEquals(emptyMap<String, String>(), saved())

        signIn(alice)
        advanceTimeBy(5 * 60_000L - 1)
        assertNotNull(model.offer())
        advanceTimeBy(2)
        assertNull(model.offer())
    }

    @Test
    fun aQuestionOlderThanThat_isGoneWhenTheWindowComesBack() = runTest {
        var now = 0L
        val model = PasswordsViewModel(pages, store, settings, backgroundScope, StandardTestDispatcher(testScheduler), { now })
            .apply { setAutofillApp(false) }
        signIn(alice)
        // The device slept: its clock went on, the timers didn't
        now = 4 * 60_000L
        model.onWindowShown()
        assertNotNull(model.offer())
        now = 5 * 60_000L
        model.onWindowShown()
        assertNull(model.offer())
    }

    @Test
    fun whatCantBeSavedNow_canBeTriedAgain() = runTest {
        store.save(alice.copy(username = "bob")).value()
        val model = model()
        signIn(alice)
        key.failure = ProviderException("busy")
        model.save(model.offer()!!)
        runCurrent()
        assertTrue(model.offer()!!.hasFailed)
        assertNull(model.state.notice)
        // Counted, so that the card can say it again
        model.save(model.offer()!!)
        runCurrent()
        assertEquals(2, model.offer()!!.failures)
        key.failure = null
        model.save(model.offer()!!)
        runCurrent()
        assertEquals(setOf("alice", "bob"), saved().keys)

        // Gone meanwhile: then a notice has to say it
        signIn(alice.copy(username = "carol"))
        key.failure = ProviderException("busy")
        val offer = model.offer()!!
        model.save(offer)
        pages.onTabClosed("a")
        runCurrent()
        assertEquals("The password couldn't be saved.", model.state.notice)
        assertNull(model.offer())
    }

    @Test
    fun aBusyKeystore_asksNothing() = runTest {
        val model = model()
        store.save(alice).value()
        key.failure = ProviderException("busy")
        signIn(alice.copy(password = "new"))
        pages.enter(shop)
        runCurrent()
        assertNull(model.offer())
        assertNull(model.state.suggestions)
        assertNull(model.state.notice)
    }

    // Settings

    @Test
    fun turnedOff_nothingIsOffered_butCanStillBeChosen() = runTest {
        store.save(alice).value()
        val model = model()
        signIn(alice.copy(username = "bob"))
        assertNotNull(model.offer())
        model.setOfferToSave(false)
        assertNull("The open question goes, too", model.offer())
        signIn(alice.copy(username = "carol"))
        assertNull(model.offer())
        assertFalse(settings.settings.offerToSave)
        pages.enter(shop)
        runCurrent()
        assertNotNull(model.state.suggestions)
    }

    @Test
    fun withAnAutofillApp_remBrowseStaysOut_unlessTheUserSaysOtherwise() = runTest {
        store.save(alice).value()
        val model = model(hasAutofillApp = true)
        assertFalse(pages.isOn)

        model.setInsteadOfAutofillApp(true)
        assertTrue(pages.isOn)
        assertTrue(settings.settings.insteadOfAutofillApp)
        val field = pages.enter(shop)
        signIn(alice.copy(username = "bob"))
        assertNotNull(model.state.suggestions)
        model.setInsteadOfAutofillApp(false)
        assertFalse(pages.isOn)
        assertNull(model.state.suggestions)
        assertNull(model.offer())
        assertEquals(listOf(field), pages.closed)

        model.setAutofillApp(false)
        assertTrue(pages.isOn)
        // While it still looks up what is saved for a field
        val next = pages.enter(shop)
        model.setAutofillApp(true)
        assertFalse(pages.isOn)
        runCurrent()
        assertNull(model.state.suggestions)
        assertEquals(listOf(field, next), pages.closed)
    }

    @Test
    fun untilItIsKnownWhetherThereIsAnAutofillApp_remBrowseStaysOut() = runTest {
        PasswordsViewModel(pages, store, settings, backgroundScope, StandardTestDispatcher(testScheduler))
        assertFalse(pages.isOn)
        settings.settings = PasswordSettings(insteadOfAutofillApp = true)
        PasswordsViewModel(pages, store, settings, backgroundScope, StandardTestDispatcher(testScheduler))
        assertTrue(pages.isOn)
    }

    @Test
    fun whatIsPrinted_tellsNothing() = runTest {
        store.save(alice).value()
        val model = model()
        pages.enter(shop)
        signIn(alice.copy(username = "bob", password = "secret"))
        signIn(alice.copy(username = "", password = "secret 2"), tabId = "b")
        assertTrue(model.state.showsLogins)
        assertEquals(2, model.state.offers.size)
        val printed = "${model.state} ${model.state.suggestions} ${model.state.offers}"
        for (told in listOf("alice", "bob", "secret", "hunter2", "shop")) assertFalse("$told in $printed", told in printed)
    }
}
