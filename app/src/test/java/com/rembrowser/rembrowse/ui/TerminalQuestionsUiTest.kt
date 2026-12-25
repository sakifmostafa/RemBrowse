package com.rembrowser.rembrowse.ui

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.InMemoryTerminalStore
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.fakes.FakeSshConnector
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.fakes.WindowInFront
import com.rembrowser.rembrowse.model.KnownHost
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.terminal.HostKeyCheck
import com.rembrowser.rembrowse.terminal.TerminalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CountDownLatch

/**
 * What is asked on top of a pane, where the pane is low: by a terminal, by a page's site or by
 * RemBrowse about its passwords, and a crashed tab. On a laptop at an interface size of 150%, alone
 * and in a split, and on a small phone at 110%, upright and sideways, each with its keyboard up too,
 * with normal text and with text twice as large. Everything can be scrolled to, with the answers in
 * sight all the time, and with them the whole fingerprint of the server's key, when that is what the
 * question is about.
 */
@RunWith(AndroidJUnit4::class)
// Text measured as on a device
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TerminalQuestionsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @get:Rule
    val folder = TemporaryFolder()
    private val front = WindowInFront(composeRule, inside = "browser_pane_0")

    private val host = SshHost("h", "Harbour office", "harbour.example", username = "me")
    private val before = "SHA256:cdvxaIN6RP+t0WZSOrRvWO69Dj2Sd3N/aAjUkR2+gfg"
    private val newKey = HostKeyCheck("", 0, "ssh-ed25519", "AAAAother", "SHA256:Xw2bN8cQ4rT6yU1iO3pA5sD7fG9hJ2kL4zX6cV8bN0m", changed = false)

    private class Place(
        val name: String,
        val window: String,
        val height: Int,
        val percent: Int,
        val layout: LayoutMode = LayoutMode.SINGLE_1X1,
        /** How high the on-screen keyboard is, in dp. */
        val keyboard: Int = 0,
        /** The largest text with which the answers stay in sight. Larger, they would leave only a slit to read through. */
        val answersUpTo: Float = 2f,
        /** The same for a server's key with the answers. */
        val keyUpTo: Float = answersUpTo
    )

    private val laptop = Place("a laptop", "w1280dp-h%ddp-mdpi", 800, 150)
    private val sideways = Place("a phone sideways", "w640dp-h%ddp-xhdpi", 360, 110)
    private val lowest = Place(
        "a phone sideways with its keyboard up", sideways.window, sideways.height, sideways.percent, keyboard = 200, answersUpTo = 0f
    )
    private val places = listOf(
        laptop,
        Place("a low laptop", "w1280dp-h%ddp-mdpi", 720, 150),
        Place("side by side on it", "w1280dp-h%ddp-mdpi", 720, 150, LayoutMode.SPLIT_1X2),
        Place("one above the other on it", "w1280dp-h%ddp-mdpi", 720, 150, LayoutMode.SPLIT_2X1, answersUpTo = 1f),
        Place("one above the other on a laptop", "w1280dp-h%ddp-mdpi", 800, 150, LayoutMode.SPLIT_2X1, answersUpTo = 1f),
        Place("a phone", "w360dp-h%ddp-xhdpi", 640, 110),
        Place("a phone with its keyboard up", "w360dp-h%ddp-xhdpi", 640, 110, keyboard = 270, answersUpTo = 1f),
        sideways,
        lowest
    )

    private val harbour = "https://accounts.members.harbour-office.example.org"
    private val username = "harbour.master@northern-islands.example.org"

    private fun browser(
        place: Place,
        height: Int = place.height,
        fontScale: Float = 1f,
        connector: FakeSshConnector = FakeSshConnector(),
        logins: List<LoginWithPassword> = emptyList()
    ): InterfaceBrowser {
        RuntimeEnvironment.setQualifiers(place.window.format(height))
        RuntimeEnvironment.setFontScale(fontScale)
        val known = KnownHost("harbour.example:22", "ssh-ed25519", "AAAA", before, 0)
        val terminals = InMemoryTerminalStore(listOf(host), knownHosts = listOf(known).takeIf { connector.hostKey?.changed == true }.orEmpty())
        val passwords = PasswordStore(folder.newFolder(), FakePasswordKey()).apply { logins.forEach { save(it) } }
        return InterfaceBrowser(place.percent, connector, terminals, passwords).apply { browser.setLayoutMode(place.layout) }
    }

    /** A terminal for [target] in the active pane, not connected yet. */
    private fun InterfaceBrowser.openTerminal(target: TerminalTarget = TerminalTarget.SavedHost(host.id)): String = browser.openTerminal(target).also {
        show()
        composeRule.waitForIdle()
    }

    private fun InterfaceBrowser.connect(tab: String, target: TerminalTarget = TerminalTarget.SavedHost(host.id), until: (TerminalStatus) -> Boolean) {
        composeRule.runOnUiThread { terminal.connect(tab, target) }
        waitFor(tab, until)
    }

    private fun InterfaceBrowser.waitFor(tab: String, until: (TerminalStatus) -> Boolean) {
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            until(terminal.session(tab).status.value)
        }
        composeRule.waitForIdle()
    }

    /** A page with a sign-in form in the active pane. */
    private fun InterfaceBrowser.openPage(): String = browser.uiState.value.activeTab!!.id.also {
        browser.navigatePane(0, "$harbour/login")
        show()
        composeRule.waitForIdle()
    }

    private fun check(
        name: String,
        vararg answers: String,
        key: String? = null,
        news: String? = null,
        /** What is an icon only in the lowest pane. */
        title: String? = null,
        connector: () -> FakeSshConnector = { FakeSshConnector() },
        logins: List<LoginWithPassword> = emptyList(),
        ask: InterfaceBrowser.() -> Unit
    ) {
        val wrong = mutableListOf<String>()
        for (place in places) for (fontScale in listOf(1f, 2f)) {
            fun <T> asked(height: Int, look: () -> T): T {
                val app = browser(place, height, fontScale, connector(), logins)
                try {
                    app.ask()
                    composeRule.waitForIdle()
                    if (height == place.height && place.keyboard > 0) app.showKeyboard(place.keyboard)
                    return look()
                } finally {
                    app.close()
                }
            }
            val wanted = asked(4000) { front.sizes() }.filterKeys { it != title || place != lowest }
            asked(place.height) {
                front.picture("$name-${place.name}-${fontScale.toInt()}")
                val always = answers.filter { fontScale <= place.answersUpTo } + listOfNotNull(key?.takeIf { fontScale <= place.keyUpTo })
                val faults = front.faults(always, wanted, news).toMutableList()
                // By now it is scrolled to its end, where they are together even in the lowest pane
                if (place.keyboard == 0) front.outOfSight(answers.toList() + listOfNotNull(key)).mapTo(faults) { "'$it' isn't in sight at the end" }
                faults.mapTo(wrong) { "$name, ${place.name}, text at ${(fontScale * 100).toInt()}%: $it" }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun aChangedKey() = check("changed key", "Cancel", "Connect anyway", key = newKey.fingerprint, connector = {
        FakeSshConnector(hostKey = newKey.copy(changed = true, previousFingerprint = before))
    }) { connect(openTerminal()) { it is TerminalStatus.ConfirmingHostKey } }

    @Test
    fun aNewKey() = check("new key", "Cancel", "Trust and connect", key = newKey.fingerprint, connector = { FakeSshConnector(hostKey = newKey) }) {
        connect(openTerminal()) { it is TerminalStatus.ConfirmingHostKey }
    }

    @Test
    fun aPassword() = check("password", "Cancel", "Connect") { connect(openTerminal()) { it is TerminalStatus.NeedsPassword } }

    @Test
    fun aHostToConnectTo() = check("not connected", "Connect") { openTerminal() }

    private val islands = TerminalTarget.Address("harbour.master", "accounts.members.harbour-office-of-the-northern-islands.example.org")

    @Test
    fun aServerThatTakesItsTime() {
        val answers = CountDownLatch(1)
        try {
            check("connecting", "Cancel", connector = { FakeSshConnector(answers = answers) }) {
                connect(openTerminal(islands), islands) { it is TerminalStatus.Connecting }
            }
        } finally {
            answers.countDown()
        }
    }

    /** The strip above the terminal has the name as well. */
    @Test
    fun connectingToALongName_takesOneLine_allOfItInSightInTheLowestPane() {
        val answers = CountDownLatch(1)
        val said = "Connecting to ${islands.display}…"
        try {
            for ((place, fontScale) in listOf(lowest to 1f, sideways to 2f)) {
                val app = browser(place, fontScale = fontScale, connector = FakeSshConnector(answers = answers))
                app.connect(app.openTerminal(islands), islands) { it is TerminalStatus.Connecting }
                if (place.keyboard > 0) app.showKeyboard(place.keyboard)
                assertEquals(place.name, emptyList<String>(), front.outOfSight(listOf(said, "Cancel")))
                val sizes = front.sizes()
                assertTrue(place.name, sizes.getValue(said).height < sizes.getValue("Cancel").height * 1.5f)
                app.close()
            }
        } finally {
            answers.countDown()
        }
    }

    @Test
    fun aServerThatDoesNotAnswer() = check("not reached", "Edit host", "Try again", connector = {
        FakeSshConnector(failure = "The server at harbour.example didn't answer. Check that it is on and that the address and the port are right.")
    }) { connect(openTerminal()) { it is TerminalStatus.Disconnected } }

    @Test
    fun aLostConnection() {
        lateinit var server: FakeSshConnector
        check("lost", "Reconnect", connector = { FakeSshConnector().also { server = it } }) {
            val tab = openTerminal()
            connect(tab) { it is TerminalStatus.NeedsPassword }
            composeRule.runOnUiThread { terminal.session(tab).answerPassword("secret", false) }
            waitFor(tab) { it is TerminalStatus.Connected }
            server.shells.single().end("The server closed the connection.")
            waitFor(tab) { it is TerminalStatus.Disconnected }
        }
    }

    @Test
    fun aCrashedTab() = check("crashed", "Reload") {
        val tab = browser.uiState.value.activeTab!!.id
        browser.navigatePane(0, "https://example.com/")
        show()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { engine.sessions.getValue(tab).simulateCrashLoop() }
    }

    @Test
    fun aPermission() = check("permission", "Block", "Allow this time", "Allow") {
        val tab = openPage()
        composeRule.runOnUiThread { engine.simulatePermissionRequest(tab, harbour, setOf(SitePermissionKind.CAMERA, SitePermissionKind.MICROPHONE)) }
    }

    @Test
    fun whetherToSaveAPassword() = check("save password", "Never for this site", "Not now", "Save") {
        val tab = openPage()
        composeRule.runOnUiThread { signIns.onSignedIn(tab, LoginWithPassword(harbour, username, "Tr0ub4dor&3"), false) }
    }

    @Test
    fun whichAccountAPasswordIsFor() = check(
        "which account", "Never for this site", "Not now", "Save",
        logins = listOf(LoginWithPassword(harbour, username, "one"), LoginWithPassword(harbour, "bob", "two"))
    ) {
        val tab = openPage()
        composeRule.runOnUiThread { signIns.onSignedIn(tab, LoginWithPassword(harbour, "", "Tr0ub4dor&3"), false) }
    }

    @Test
    fun aSavedPasswordToUse() = check(
        "use a password", "Close (Esc)", news = "No username", title = "Use a saved password",
        logins = listOf(LoginWithPassword(harbour, "bob", "one"), LoginWithPassword(harbour, username, "two"), LoginWithPassword(harbour, "", "three"))
    ) {
        val tab = openPage()
        composeRule.runOnUiThread { signIns.enter(harbour, tab) }
    }

    private var hides = 0

    private fun InterfaceBrowser.showKeyboard(height: Int) {
        val keyboard = window.view.context.getSystemService(InputMethodManager::class.java)
        composeRule.runOnUiThread { keyboard.showSoftInput(window.view, 0) }
        shadowOf(keyboard).setSoftInputVisibilityHandler { visible -> if (!visible) hides++ }
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (height * window.realDensity).toInt()))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
        composeRule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(window.view, insets) }
        composeRule.waitForIdle()
    }

    @Test
    fun theQuestionAboutAKey_putsTheKeyboardAway() {
        val app = browser(sideways, connector = FakeSshConnector(hostKey = newKey))
        val tab = app.openTerminal()
        // From the address bar, where the focus is at the start: an address being typed is left alone
        composeRule.runOnUiThread { app.terminalView.requestFocus() }
        app.showKeyboard(200)
        assertEquals("Left alone until then", 0, hides)
        app.connect(tab) { it is TerminalStatus.ConfirmingHostKey }
        assertEquals(1, hides)
        app.close()
    }

    @Test
    fun theQuestionAboutAKey_besideThePaneInUse_leavesTheKeyboardThere() {
        val app = browser(Place("", laptop.window, laptop.height, laptop.percent, LayoutMode.SPLIT_1X2), connector = FakeSshConnector(hostKey = newKey))
        val tab = app.openTerminal()
        composeRule.runOnUiThread { app.browser.focusPane(1) }
        app.showKeyboard(200)
        app.connect(tab) { it is TerminalStatus.ConfirmingHostKey }
        assertEquals("Someone may be typing into the page", 0, hides)
        composeRule.runOnUiThread { app.browser.focusPane(0) }
        composeRule.waitForIdle()
        assertEquals("Turning to the question", 1, hides)
        app.close()
    }
}
