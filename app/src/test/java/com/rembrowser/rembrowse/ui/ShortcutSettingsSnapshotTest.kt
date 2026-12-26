package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.keys
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders Settings → Shortcuts and its dialogs to PNG files for design review, like
 * [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi-qwerty")
class ShortcutSettingsSnapshotTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private fun press(keys: String) {
        val pressed = keys(keys)
        val meta = (if (pressed.ctrl) KeyEvent.META_CTRL_ON else 0) or (if (pressed.alt) KeyEvent.META_ALT_ON else 0) or
            (if (pressed.shift) KeyEvent.META_SHIFT_ON else 0)
        composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                WindowInspector.getGlobalWindowViews().last().dispatchKeyEventPreIme(KeyEvent(now, now, action, pressed.keyCode, 0, meta))
            }
        }
        composeRule.waitForIdle()
    }

    /** Pictures of the list from its start and its end, of the dialogs, and of the long keys in the palette and in More. */
    private fun pictures(device: String, dark: Boolean) {
        val shortcuts = Shortcuts().apply {
            choose(BrowserShortcut.CLOSE_TAB, keys("Ctrl+Alt+Shift+Backspace"))
            choose(BrowserShortcut.NEW_PRIVATE_TAB, keys("Ctrl+Alt+Page Down"))
            choose(BrowserShortcut.REOPEN_CLOSED_TAB, null)
            choose(BrowserShortcut.OPEN_DOWNLOADS, keys("Ctrl+H"))
        }
        val app = InterfaceBrowser(shortcuts = shortcuts)
        fun picture(name: String) {
            composeRule.waitForIdle()
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(outputDir, "shortcuts-$device-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        try {
            app.browser.openSettings(SettingsSection.SHORTCUTS)
            app.show(dark = dark)
            picture("list")
            node("shortcut_pick_element").performScrollTo()
            picture("middle")
            node("shortcuts_standard").performScrollTo()
            picture("end")
            node("shortcuts_standard").performClick()
            picture("standard")
            node("standard_keys_cancel").performClick()
            node("shortcut_print").performScrollTo().performClick()
            picture("dialog")
            press("Ctrl+M")
            picture("free")
            press("Ctrl+Shift+N")
            picture("taken")
            press("Ctrl+V")
            picture("refused")
            node("shortcut_cancel").performClick()
            composeRule.runOnUiThread { app.chrome.showCommandPalette = true }
            picture("palette")
            composeRule.runOnUiThread { app.chrome.showCommandPalette = false }
            composeRule.waitForIdle()
            node("more_button").performClick()
            picture("more")
        } finally {
            app.close()
        }
    }

    @Test
    fun phone() = pictures("phone", dark = false)

    @Test
    @Config(fontScale = 2f)
    fun phone_largeText() = pictures("phone-large", dark = true)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-qwerty")
    fun laptop() = pictures("laptop", dark = true)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-qwerty")
    fun laptop_light() = pictures("laptop-light", dark = false)

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-nokeys")
    fun phone_withoutAKeyboard() {
        val app = InterfaceBrowser()
        try {
            app.browser.openSettings(SettingsSection.SHORTCUTS)
            app.show()
            composeRule.waitForIdle()
            node("shortcut_new_tab").performClick()
            composeRule.waitForIdle()
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(outputDir, "shortcuts-phone-nokeys.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            app.close()
        }
    }
}
