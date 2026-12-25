package com.rembrowser.rembrowse.ui

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.InMemoryTerminalStore
import com.rembrowser.rembrowse.fakes.FakeSshConnector
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.fakes.WindowInFront
import com.rembrowser.rembrowse.model.KnownHost
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.terminal.HostKeyCheck
import com.rembrowser.rembrowse.terminal.TerminalStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * What a terminal asks on top of itself, and a crashed tab, where the pane is low: on a laptop at an
 * interface size of 150%, alone and in a split, and on a small phone at 110%, upright, with its
 * keyboard up, and sideways, with normal text and with text twice as large. Everything can be
 * scrolled to, with the answers in sight all the time, and with them the whole fingerprint of the
 * server's key, when that is what the question is about.
 */
@RunWith(AndroidJUnit4::class)
// Text measured as on a device
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TerminalQuestionsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()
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
    private val places = listOf(
        laptop,
        Place("a low laptop", "w1280dp-h%ddp-mdpi", 720, 150),
        Place("side by side on it", "w1280dp-h%ddp-mdpi", 720, 150, LayoutMode.SPLIT_1X2),
        Place("one above the other on it", "w1280dp-h%ddp-mdpi", 720, 150, LayoutMode.SPLIT_2X1, answersUpTo = 1f),
        Place("one above the other on a laptop", "w1280dp-h%ddp-mdpi", 800, 150, LayoutMode.SPLIT_2X1, answersUpTo = 1f),
        Place("a phone", "w360dp-h%ddp-xhdpi", 640, 110),
        Place("a phone with its keyboard up", "w360dp-h%ddp-xhdpi", 640, 110, keyboard = 270, answersUpTo = 1f),
        sideways
    )

    private fun browser(place: Place, height: Int = place.height, fontScale: Float = 1f, connector: FakeSshConnector = FakeSshConnector()): InterfaceBrowser {
        RuntimeEnvironment.setQualifiers(place.window.format(height))
        RuntimeEnvironment.setFontScale(fontScale)
        val known = KnownHost("harbour.example:22", "ssh-ed25519", "AAAA", before, 0)
        return InterfaceBrowser(place.percent, connector, InMemoryTerminalStore(listOf(host), knownHosts = listOf(known).takeIf { connector.hostKey?.changed == true }.orEmpty())).apply {
            browser.setLayoutMode(place.layout)
        }
    }

    /** [host]'s terminal in the active pane, not connected yet. */
    private fun InterfaceBrowser.openTerminal(): String = browser.openTerminal(TerminalTarget.SavedHost(host.id)).also {
        show()
        composeRule.waitForIdle()
    }

    private fun InterfaceBrowser.connect(tab: String, until: (TerminalStatus) -> Boolean) {
        composeRule.runOnUiThread { terminal.connect(tab, TerminalTarget.SavedHost(host.id)) }
        waitFor(tab, until)
    }

    private fun InterfaceBrowser.waitFor(tab: String, until: (TerminalStatus) -> Boolean) {
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            until(terminal.session(tab).status.value)
        }
        composeRule.waitForIdle()
    }

    private fun check(
        name: String,
        vararg answers: String,
        key: String? = null,
        connector: () -> FakeSshConnector = { FakeSshConnector() },
        ask: InterfaceBrowser.() -> Unit
    ) {
        val wrong = mutableListOf<String>()
        for (place in places) for (fontScale in listOf(1f, 2f)) {
            fun <T> asked(height: Int, look: () -> T): T {
                val app = browser(place, height, fontScale, connector())
                try {
                    app.ask()
                    composeRule.waitForIdle()
                    if (height == place.height && place.keyboard > 0) app.showKeyboard(place.keyboard)
                    return look()
                } finally {
                    app.close()
                }
            }
            val wanted = asked(4000) { front.sizes() }
            asked(place.height) {
                front.picture("$name-${place.name}-${fontScale.toInt()}")
                val always = answers.filter { fontScale <= place.answersUpTo } + listOfNotNull(key?.takeIf { fontScale <= place.keyUpTo })
                val faults = front.faults(always, wanted).toMutableList()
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
