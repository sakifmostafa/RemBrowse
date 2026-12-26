package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.data.ShortcutStore
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.SHORTCUT_GROUPS
import com.rembrowser.rembrowse.util.keys
import com.rembrowser.rembrowse.util.text
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * Settings → Shortcuts in the whole browser, its keys going the way Android sends them: past the
 * keyboard app first, then to the window in front, which is the dialog while that is open.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-qwerty")
class ShortcutSettingsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val saved = mutableMapOf<String, String>()
    private val shortcuts = Shortcuts(object : ShortcutStore {
        override fun load() = saved
        override fun save(changes: Map<String, String?>) =
            changes.forEach { (name, text) -> if (text == null) saved -= name else saved[name] = text }
        override fun clear() = saved.clear()
    })
    private val app by lazy { InterfaceBrowser(shortcuts = shortcuts) }
    private val browserKeys by lazy { BrowserKeys(app.browser, app.chrome, shortcuts = shortcuts) }

    @After
    fun tearDown() = app.close()

    private fun launch(byTouch: Boolean = false) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(byTouch)
        app.browser.openSettings(SettingsSection.SHORTCUTS)
        app.show()
        composeRule.waitForIdle()
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private fun row(shortcut: BrowserShortcut) = node("shortcut_${shortcut.id}").performScrollTo()

    /** Opens the dialog for [shortcut] with the mouse. */
    private fun choose(shortcut: BrowserShortcut) {
        row(shortcut).performClick()
        node("shortcut_dialog").assertIsDisplayed()
    }

    private fun assertDialogIsGone() = node("shortcut_dialog").assertDoesNotExist()

    /** What the row says, its label left out. */
    private fun assertRow(shortcut: BrowserShortcut, vararg texts: String) =
        row(shortcut).assertTextEquals(shortcut.label, *texts)

    private val BrowserShortcut.label get() = SHORTCUT_GROUPS.flatMap { it.commands }.single { it.shortcut == this }.label

    /** Sends a key to the window in front. Returns whether it was taken before the keyboard app. */
    private fun send(action: Int, keyCode: Int, meta: Int = 0, repeat: Int = 0, flags: Int = 0): Boolean {
        var early = false
        composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            val event = KeyEvent(
                now, now, action, keyCode, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD
            )
            val inFront = WindowInspector.getGlobalWindowViews().last()
            val isBrowser = inFront === app.window.activity.window.decorView
            early = isBrowser && browserKeys.beforeIme(event, inFront.findFocus()) || inFront.dispatchKeyEventPreIme(event)
            if (!early && !(isBrowser && browserKeys.dispatch(event, inFront.findFocus()))) inFront.dispatchKeyEvent(event)
        }
        composeRule.waitForIdle()
        return early
    }

    /** Presses "Ctrl+M" and the like: what is held goes down first and comes up last. [then] is done while all are down. */
    private fun press(text: String, repeats: Int = 0, then: () -> Unit = {}) {
        val keys = keys(text)
        val held = listOfNotNull(
            (KeyEvent.KEYCODE_CTRL_LEFT to (KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)).takeIf { keys.ctrl },
            (KeyEvent.KEYCODE_ALT_LEFT to (KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)).takeIf { keys.alt },
            (KeyEvent.KEYCODE_SHIFT_LEFT to (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)).takeIf { keys.shift }
        )
        var meta = 0
        for ((code, state) in held) {
            meta = meta or state
            send(KeyEvent.ACTION_DOWN, code, meta)
        }
        send(KeyEvent.ACTION_DOWN, keys.keyCode, meta)
        for (repeat in 1..repeats) send(KeyEvent.ACTION_DOWN, keys.keyCode, meta, repeat)
        then()
        send(KeyEvent.ACTION_UP, keys.keyCode, meta)
        for ((code, state) in held.reversed()) {
            meta = meta and state.inv()
            send(KeyEvent.ACTION_UP, code, meta)
        }
    }

    /** Tells the dialog that another window came in front of it, or has gone again: Android does, Robolectric doesn't. */
    private fun setInFront(isInFront: Boolean) {
        composeRule.runOnUiThread {
            ReflectionHelpers.callInstanceMethod<Unit>(
                WindowInspector.getGlobalWindowViews().last().viewTreeObserver, "dispatchOnWindowFocusChange",
                ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, isInFront)
            )
        }
        composeRule.waitForIdle()
    }

    private fun tabTo(tag: String) {
        // More often than any of the dialogs has buttons
        repeat(8) { if (!node(tag).fetchSemanticsNode().config[SemanticsProperties.Focused]) press("Tab") }
        node(tag).assertIsFocused()
    }

    private fun assertField(text: String) = node("shortcut_field").assertTextEquals(text)
    private fun assertNote(text: String) = node("shortcut_note").assertTextEquals(text)

    private fun assertNothingPressedYet() {
        assertField("Press the new keys")
        assertNote("Hold Ctrl or Alt with another key, or use F1 to F12. Keys that Android keeps for itself never get here.")
    }

    @Test
    fun theList_hasEveryCommandWithItsKeys_andWhatCountsInATerminal() {
        launch()
        for (command in SHORTCUT_GROUPS.flatMap { it.commands }) {
            row(command.shortcut).assertIsDisplayed().assertTextContains(command.label).assertTextContains(command.keys?.text ?: "No keys")
        }
        assertRow(BrowserShortcut.NEXT_TAB, "Ctrl+Tab")
        assertRow(BrowserShortcut.NEW_TERMINAL, "Ctrl+Shift+T")
        assertRow(BrowserShortcut.PRINT, "Ctrl+P", "Not in a terminal")
        assertRow(BrowserShortcut.RELOAD, "Ctrl+R", "Also F5 · Not in a terminal")
        assertRow(BrowserShortcut.FOCUS_ADDRESS_BAR, "Ctrl+L", "Also Alt+D · Ctrl+Shift+L in a terminal")
        assertRow(BrowserShortcut.CLOSE_TAB, "Ctrl+W", "Also Ctrl+Shift+W in a terminal")
        assertRow(BrowserShortcut.ZOOM_IN, "Ctrl+Plus", "Also Ctrl+Numpad Plus")
        node("shortcuts_standard").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun aCommandWithoutStandardKeys_saysSo_andTakesSome() {
        launch()
        val command = BrowserShortcut.TOGGLE_WEB_PANEL
        assertRow(command, "No keys")
        choose(command)
        node("shortcut_standard").assertDoesNotExist()
        node("shortcut_none").assertIsNotEnabled()
        press("Ctrl+Shift+M")
        node("shortcut_use").performClick()
        assertDialogIsGone()
        assertRow(command, "Ctrl+Shift+M", "Standard: none")

        choose(command)
        node("shortcut_none").performClick()
        assertRow(command, "No keys")
        assertTrue(shortcuts.table.chosen.isEmpty())
    }

    @Test
    fun newKeys_arePressedAndUsed() {
        launch()
        choose(BrowserShortcut.PRINT)
        node("shortcut_field").assertIsFocused()
        assertField("Press the new keys")
        node("shortcut_use").assertIsNotEnabled()

        press("Ctrl+M")
        assertField("Ctrl+M")
        assertNote("In a terminal the shell gets Ctrl+M.")
        assertTrue("Not before they are confirmed", shortcuts.table.chosen.isEmpty())
        // Others can still be pressed
        press("Ctrl+Shift+M")
        assertField("Ctrl+Shift+M")
        assertNote("")
        node("shortcut_use").assertIsEnabled().assertTextEquals("Use these keys").performClick()

        assertDialogIsGone()
        assertRow(BrowserShortcut.PRINT, "Ctrl+Shift+M", "Standard: Ctrl+P")
        assertEquals(mapOf("print" to "ctrl+shift+41"), saved)
        node("shortcuts_standard").performScrollTo().assertIsEnabled()
    }

    /** Without a mouse: Enter opens the dialog and confirms, and is over by the time the row has the keyboard again. */
    @Test
    fun theKeyboardAlone_isEnough() {
        launch()
        row(BrowserShortcut.PRINT).requestFocus()
        press("Enter", repeats = 3)
        node("shortcut_dialog").assertIsDisplayed()
        assertField("Press the new keys")

        press("Ctrl+M", repeats = 3)
        press("Enter", repeats = 3, then = { node("shortcut_dialog").assertIsDisplayed() })
        assertDialogIsGone()
        assertEquals(keys("Ctrl+M"), shortcuts.table.keysOf(BrowserShortcut.PRINT))
        node("shortcut_print").assertIsFocused()
    }

    private fun openPalette(typed: String) {
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        composeRule.runOnUiThread { app.chrome.showCommandPalette = true }
        composeRule.waitForIdle()
        node("command_palette_input").performTextInput(typed)
        composeRule.waitForIdle()
    }

    @Test
    fun thePalette_leadsHere() {
        openPalette("customise")
        node("palette_change_shortcuts").assertTextContains("Change keyboard shortcuts").performClick()
        composeRule.waitForIdle()
        node("shortcut_new_tab").assertIsDisplayed()
    }

    /** As with Android's own list of them: there are no keys to change. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-nokeys")
    fun withoutAKeyboard_thePaletteLeavesItOut() {
        openPalette("change")
        node("palette_go").assertIsDisplayed()
        node("palette_change_shortcuts").assertDoesNotExist()
    }

    /** What Settings shows and what the keys do are one thing. */
    @Test
    fun theNewKeys_workAtOnce_andTheHintsNameThem() {
        launch()
        choose(BrowserShortcut.COMMAND_PALETTE)
        press("Ctrl+M")
        node("shortcut_use").performClick()

        press("Ctrl+K")
        assertFalse("Its standard keys are free", app.chrome.showCommandPalette)
        press("Ctrl+M")
        assertTrue(app.chrome.showCommandPalette)
        node("command_palette").assertIsDisplayed()
    }

    @Test
    fun keysOfAnotherCommand_areMovedOnceItIsNamed() {
        launch()
        choose(BrowserShortcut.PRINT)
        press("Ctrl+H")
        assertNote("History has these keys. If you move them here, it has none. In a terminal the shell gets Ctrl+H.")
        node("shortcut_use").assertTextEquals("Move them here").performClick()

        assertDialogIsGone()
        assertRow(BrowserShortcut.PRINT, "Ctrl+H", "Standard: Ctrl+P · Not in a terminal")
        assertRow(BrowserShortcut.OPEN_HISTORY, "No keys", "Standard: Ctrl+H")
        assertEquals("Nothing was chosen for History", setOf("print"), saved.keys)
    }

    @Test
    fun whoeverHasTheKeys_andWhatIsLeft_isSaidAsItIs() {
        launch()
        choose(BrowserShortcut.PRINT)
        for ((pressed, note) in listOf(
            "F5" to "Reload has these keys. If you move them here, it still has Ctrl+R. In a terminal the shell gets F5.",
            "Ctrl+R" to "Reload has these keys. If you move them here, it still has F5. In a terminal the shell gets Ctrl+R.",
            "Ctrl+W" to "Close tab has these keys. If you move them here, it still has Ctrl+Shift+W in a terminal.",
            "Ctrl+Shift+W" to "In a terminal, Close tab has these keys. If you move them here, it still has Ctrl+W there.",
            "Ctrl+Shift+L" to "In a terminal, Address bar has these keys. If you move them here, it has none there.",
            "Ctrl+Shift+N" to "New private tab has these keys, and in a terminal New tab has them. If you move them here, neither has them."
        )) {
            press(pressed)
            assertField(pressed)
            assertNote(note)
        }
    }

    /** F5 goes with Ctrl+R, which nobody who presses new keys for Reload would think of. */
    @Test
    fun allThatStopsWorking_isNamedBefore() {
        launch()
        choose(BrowserShortcut.RELOAD)
        for ((pressed, note) in listOf(
            "Ctrl+Shift+M" to "Ctrl+R and F5 will stop working.",
            "Ctrl+M" to "Ctrl+R and F5 will stop working. In a terminal the shell gets Ctrl+M.",
            "F5" to "Ctrl+R will stop working. In a terminal the shell gets F5.",
            "Ctrl+Alt+F" to "Ctrl+R and F5 will stop working. Programs in a terminal will no longer get Ctrl+Alt+F.",
            "Ctrl+H" to "History has these keys. If you move them here, it has none. Ctrl+R and F5 will stop working. " +
                "In a terminal the shell gets Ctrl+H."
        )) {
            press(pressed)
            assertField(pressed)
            assertNote(note)
        }
        press("Ctrl+Shift+M")
        node("shortcut_use").performClick()
        assertRow(BrowserShortcut.RELOAD, "Ctrl+Shift+M", "Standard: Ctrl+R")

        choose(BrowserShortcut.FOCUS_ADDRESS_BAR)
        press("Ctrl+Alt+M")
        assertNote(
            "Ctrl+L and Alt+D will stop working, and Ctrl+Shift+L in a terminal. Programs in a terminal will no longer get Ctrl+Alt+M."
        )
    }

    @Test
    fun noKeys_thenTheStandardOnesAgain() {
        launch()
        choose(BrowserShortcut.RELOAD)
        node("shortcut_standard").assertIsNotEnabled()
        node("shortcut_none").performClick()
        assertDialogIsGone()
        assertRow(BrowserShortcut.RELOAD, "No keys", "Standard: Ctrl+R")

        choose(BrowserShortcut.RELOAD)
        node("shortcut_none").assertIsNotEnabled()
        node("shortcut_standard").assertTextEquals("Standard keys (Ctrl+R)").performClick()
        assertDialogIsGone()
        assertRow(BrowserShortcut.RELOAD, "Ctrl+R", "Also F5 · Not in a terminal")
        assertTrue(saved.isEmpty())
    }

    /** The standard keys may be with another command by now, which isn't left without them unasked. */
    @Test
    fun standardKeysThatAnotherCommandHas_areAskedFor() {
        shortcuts.choose(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+P"))
        launch()
        assertRow(BrowserShortcut.PRINT, "No keys", "Standard: Ctrl+P")
        choose(BrowserShortcut.PRINT)
        node("shortcut_standard").performClick()
        assertField("Ctrl+P")
        assertNote("History has these keys. If you move them here, it has none. In a terminal the shell gets Ctrl+P.")
        node("shortcut_use").assertTextEquals("Move them here").performClick()
        assertRow(BrowserShortcut.PRINT, "Ctrl+P", "Not in a terminal")
        assertRow(BrowserShortcut.OPEN_HISTORY, "No keys", "Standard: Ctrl+H")
    }

    @Test
    fun keysThatCantBeChosen_sayWhy_andCantBeUsed() {
        launch()
        choose(BrowserShortcut.PRINT)
        for ((pressed, reason) in listOf(
            "M" to "Hold Ctrl or Alt with it, or use F1 to F12.",
            "Shift+M" to "Shift isn't enough by itself. Hold Ctrl or Alt as well.",
            "Ctrl+V" to "Ctrl+V is for editing text, so it stays as it is.",
            "Enter" to "Enter alone is needed everywhere. Hold Ctrl or Alt with it.",
            "Backspace" to "Backspace alone is needed everywhere. Hold Ctrl or Alt with it."
        )) {
            press(pressed)
            assertField(pressed)
            assertNote(reason)
            node("shortcut_use").assertIsNotEnabled()
        }
        press("Enter")
        node("shortcut_dialog").assertIsDisplayed()
        assertTrue(saved.isEmpty())
        // Once some can be used, Enter does
        press("Ctrl+Enter")
        assertField("Ctrl+Enter")
        press("Enter")
        assertDialogIsGone()
        assertEquals(keys("Ctrl+Enter"), shortcuts.table.keysOf(BrowserShortcut.PRINT))
    }

    @Test
    fun esc_leavesItAsItWas() {
        launch()
        row(BrowserShortcut.PRINT).requestFocus()
        press("Enter")
        press("Ctrl+M")
        press("Esc", then = { node("shortcut_dialog").assertIsDisplayed() })
        assertDialogIsGone()
        assertTrue(shortcuts.table.chosen.isEmpty())
        node("shortcut_print").assertIsFocused()
    }

    /** What is held shows at once. Letting go of it without a key brings back what was pressed before. */
    @Test
    fun whatIsHeld_showsUntilTheKeyComes() {
        launch()
        choose(BrowserShortcut.PRINT)
        press("Ctrl+M")
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, ctrl)
        assertField("Ctrl")
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, ctrl or shift)
        assertField("Ctrl+Shift")
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, shift)
        assertField("Shift")
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        assertField("Ctrl+M")
    }

    /**
     * Alt+Tab shows another window. Alt is let go there, and what comes here is nothing, or a release
     * marked as cancelled that has Alt still down.
     */
    @Test
    fun whatIsHeld_isForgotten_onceAnotherWindowHasTheKeyboard() {
        launch()
        choose(BrowserShortcut.PRINT)
        press("Ctrl+M")
        val alt = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        val leaving = listOf(
            { setInFront(false) },
            { send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT, alt, flags = KeyEvent.FLAG_CANCELED) }
        )
        for (leave in leaving) {
            send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT, alt)
            assertField("Alt")
            leave()
            assertField("Ctrl+M")
        }
        // What shows is what Enter uses
        press("Enter")
        assertDialogIsGone()
        assertEquals(keys("Ctrl+M"), shortcuts.table.keysOf(BrowserShortcut.PRINT))
    }

    @Test
    fun enterAndEsc_thatAnotherWindowCutOff_answerNothing() {
        launch()
        choose(BrowserShortcut.PRINT)
        press("Ctrl+M")
        for (code in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE)) {
            send(KeyEvent.ACTION_DOWN, code)
            send(KeyEvent.ACTION_UP, code, flags = KeyEvent.FLAG_CANCELED)
            node("shortcut_dialog").assertIsDisplayed()

            send(KeyEvent.ACTION_DOWN, code)
            setInFront(false)
            setInFront(true)
            send(KeyEvent.ACTION_UP, code)
            node("shortcut_dialog").assertIsDisplayed()
        }
        assertTrue(shortcuts.table.chosen.isEmpty())
        press("Enter")
        assertDialogIsGone()
        assertEquals(keys("Ctrl+M"), shortcuts.table.keysOf(BrowserShortcut.PRINT))
    }

    /** The keyboard app has keys of its own, Ctrl+Space for the next language among them. */
    @Test
    fun theKeyboardApp_getsNoneOfTheKeysThatArePressedHere() {
        launch()
        choose(BrowserShortcut.PRINT)
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        for (repeat in 0..2) assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE, ctrl, repeat))
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SPACE, ctrl))
        assertField("Ctrl+Space")
        assertTrue(send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE))
        assertTrue(send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
        assertDialogIsGone()
    }

    @Test
    fun tab_goesOnToTheButtons_whichThePlainKeysPress() {
        launch()
        row(BrowserShortcut.PRINT).requestFocus()
        press("Enter")
        // As in any other dialog, so there is nothing to say about it
        press("Tab")
        node("shortcut_none").assertIsFocused()
        assertNothingPressedYet()
        press("Shift+Tab")
        node("shortcut_field").assertIsFocused()
        assertNothingPressedYet()
        press("Tab")
        press("M")
        assertNothingPressedYet()
        press("Space")
        assertDialogIsGone()
        assertNull(shortcuts.table.keysOf(BrowserShortcut.PRINT))
        node("shortcut_print").assertIsFocused()
    }

    /** Pressed on a button, keys for a command show in the field and Enter confirms them there: it must not press No keys. */
    @Test
    fun keysPressedOnAButton_bringTheKeyboardBackToTheField() {
        launch()
        choose(BrowserShortcut.PRINT)
        press("Ctrl+M")
        press("Tab")
        assertField("Ctrl+M")
        node("shortcut_none").assertIsFocused()
        press("Ctrl+Shift+M")
        assertField("Ctrl+Shift+M")
        node("shortcut_field").assertIsFocused()

        // Nor may it stay on a button that goes out of use with the keys
        tabTo("shortcut_use")
        press("Ctrl+V")
        node("shortcut_use").assertIsNotEnabled()
        node("shortcut_field").assertIsFocused()
        press("Ctrl+Alt+M")
        press("Enter")
        assertDialogIsGone()
        assertEquals(keys("Ctrl+Alt+M"), shortcuts.table.keysOf(BrowserShortcut.PRINT))
    }

    @Test
    fun touch_getsThereToo() {
        launch(byTouch = true)
        row(BrowserShortcut.PRINT).performTouchInput { click() }
        assertTrue(WindowInspector.getGlobalWindowViews().last().isInTouchMode)
        node("shortcut_field").assertIsFocused()
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            assertTrue("Before the keyboard app here, too", send(action, KeyEvent.KEYCODE_M, ctrl))
        }
        assertField("Ctrl+M")
        node("shortcut_use").performTouchInput { click() }
        assertDialogIsGone()
        assertRow(BrowserShortcut.PRINT, "Ctrl+M", "Standard: Ctrl+P · Not in a terminal")
    }

    @Test
    fun allStandardKeys_areBroughtBackOnceAsked() {
        shortcuts.choose(BrowserShortcut.PRINT, keys("Ctrl+M"))
        shortcuts.choose(BrowserShortcut.OPEN_HISTORY, null)
        launch()
        node("shortcuts_standard").performScrollTo().performClick()
        node("standard_keys_dialog").assertIsDisplayed()
        node("standard_keys_cancel").performClick()
        node("standard_keys_dialog").assertDoesNotExist()
        assertEquals(2, saved.size)

        node("shortcuts_standard").performClick()
        node("standard_keys_confirm").performClick()
        node("standard_keys_dialog").assertDoesNotExist()
        assertTrue(saved.isEmpty())
        assertRow(BrowserShortcut.PRINT, "Ctrl+P", "Not in a terminal")
        assertRow(BrowserShortcut.OPEN_HISTORY, "Ctrl+H", "Not in a terminal")
        node("shortcuts_standard").performScrollTo().assertIsNotEnabled()
    }

    /** The button is of no use then, and the focus would go from the end of the page to its start. */
    @Test
    fun broughtBackByKeyboard_theFocusStaysAtTheEndOfTheList() {
        shortcuts.choose(BrowserShortcut.PRINT, null)
        launch()
        node("shortcuts_standard").performScrollTo().requestFocus()
        press("Enter")
        tabTo("standard_keys_confirm")
        press("Enter")
        node("standard_keys_dialog").assertDoesNotExist()
        assertTrue(shortcuts.table.chosen.isEmpty())
        node("shortcut_${SHORTCUT_GROUPS.last().commands.last().shortcut.id}").assertIsFocused().assertIsDisplayed()
    }

    /** Back is for the dialog, and what a laptop's own keys do isn't RemBrowse's. */
    @Test
    fun theSystemsKeys_areLeftToTheSystem() {
        launch()
        choose(BrowserShortcut.PRINT)
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) assertFalse(send(action, KeyEvent.KEYCODE_VOLUME_UP))
        assertField("Press the new keys")
        val meta = KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) send(action, KeyEvent.KEYCODE_M, meta)
        assertNote("Android has the keys with Meta (the Search or Windows key) for itself.")
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) send(action, KeyEvent.KEYCODE_BACK)
        assertDialogIsGone()
        assertTrue(saved.isEmpty())
    }

    /** Ctrl+Enter can be chosen, and is held a moment longer than the palette takes to open. */
    @Test
    fun ctrlEnterHeld_opensThePalette_andRunsNothingInIt() {
        shortcuts.choose(BrowserShortcut.COMMAND_PALETTE, keys("Ctrl+Enter"))
        launch()
        val address = app.browser.uiState.value.activeTab!!.url
        press("Ctrl+Enter", repeats = 5)
        node("command_palette").assertIsDisplayed()
        assertEquals(address, app.browser.uiState.value.activeTab!!.url)
        press("Enter")
        node("command_palette").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-nokeys")
    fun aPhone_hasTheListToRead_andAsksForAKeyboard() {
        launch(byTouch = true)
        assertRow(BrowserShortcut.PRINT, "Ctrl+P", "Not in a terminal")
        row(BrowserShortcut.PRINT).performTouchInput { click() }
        assertDialogIsGone()
        node("shortcut_connect_keyboard").assertIsDisplayed()
        composeRule.onNode(hasText("OK") and hasClickAction() and hasAnyAncestor(hasTestTag("shortcut_connect_keyboard"))).performClick()
        node("shortcut_connect_keyboard").assertDoesNotExist()
    }

    /** A phone with a keyboard connected does all of it, in 360 dp. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-qwerty")
    fun aPhoneWithAKeyboard_choosesMovesClearsAndBringsBack() {
        launch(byTouch = true)
        choose(BrowserShortcut.PRINT)
        press("Ctrl+Alt+Shift+Numpad Enter")
        node("shortcut_use").performTouchInput { click() }
        assertRow(BrowserShortcut.PRINT, "Ctrl+Alt+Shift+Numpad Enter", "Standard: Ctrl+P")

        choose(BrowserShortcut.RELOAD)
        press("Ctrl+H")
        node("shortcut_use").assertTextEquals("Move them here").performTouchInput { click() }
        assertRow(BrowserShortcut.OPEN_HISTORY, "No keys", "Standard: Ctrl+H")

        choose(BrowserShortcut.PRINT)
        node("shortcut_none").performTouchInput { click() }
        assertRow(BrowserShortcut.PRINT, "No keys", "Standard: Ctrl+P")

        node("shortcuts_standard").performScrollTo().performTouchInput { click() }
        node("standard_keys_confirm").performTouchInput { click() }
        assertTrue(shortcuts.table.chosen.isEmpty())
    }
}
