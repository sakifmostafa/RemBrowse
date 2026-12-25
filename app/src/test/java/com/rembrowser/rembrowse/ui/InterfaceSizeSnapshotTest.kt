package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.SettingsSection
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders RemBrowse with its interface at the smallest and the largest size to PNG files for
 * design review, like [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi")
class InterfaceSizeSnapshotTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    /** A picture of what [open] leaves on the screen, with tabs of each kind behind it. */
    private fun picture(name: String, percent: Int, open: InterfaceBrowser.() -> Unit) {
        val app = InterfaceBrowser(percent)
        try {
            app.browser.navigatePane(0, "https://example.com/a/page/with/a/rather/long/address")
            app.browser.openNewTab()
            app.show(dark = percent > 100)
            composeRule.waitForIdle()
            app.open()
            composeRule.waitForIdle()
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(outputDir, "interface-$name-$percent.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            app.close()
        }
    }

    private fun pictures(device: String) {
        for (percent in listOf(80, 150)) {
            picture("$device-start", percent) {}
            picture("$device-menu", percent) { node("more_button").performClick() }
            picture("$device-settings", percent) {
                composeRule.runOnUiThread { browser.openSettings(SettingsSection.APPEARANCE) }
                composeRule.waitForIdle()
                node("setting_interface_size").performScrollTo()
                // Where a size doesn't fit, the line below them says so
                if (composeRule.onAllNodesWithTag("interface_size_notice").fetchSemanticsNodes().isNotEmpty()) {
                    node("interface_size_notice").performScrollTo()
                }
            }
            picture("$device-palette", percent) {
                composeRule.runOnUiThread { chrome.showCommandPalette = true }
            }
            picture("$device-groups", percent) { composeRule.runOnUiThread { showGroups() } }
            picture("$device-workspaces", percent) { composeRule.runOnUiThread { showWorkspaces() } }
            picture("$device-workspaces-menu", percent) {
                composeRule.runOnUiThread { showWorkspaces() }
                composeRule.waitForIdle()
                node(if (chrome.showTabSwitcher) "switcher_workspace_button" else "workspace_button").performClick()
            }
        }
    }

    /** On the rail with its titles, and in the tab switcher where there is no rail. */
    private fun InterfaceBrowser.showGroups() {
        fun open(title: String) = browser.openNewTab("https://${title.lowercase()}.example.com/")
        val work = browser.createTabGroup(open("Tables"), "Work", "blue")!!
        listOf("Quays", "Charts").forEach { browser.addTabToGroup(open(it), work) }
        val travel = browser.createTabGroup(open("Trains"), "Travel to the northern islands", "green")!!
        browser.addTabToGroup(open("Ferries"), travel)
        browser.setTabGroupCollapsed(browser.createTabGroup(open("Presents"), "", "rose")!!, true)
        browser.setTabRailExpanded(true)
        chrome.showTabSwitcher = composeRule.onAllNodesWithTag("tab_switcher_button").fetchSemanticsNodes().isNotEmpty()
    }

    /** The groups again, in one of three workspaces, with sound in another. */
    private fun InterfaceBrowser.showWorkspaces() {
        val first = browser.uiState.value.workspaceId
        browser.createWorkspace("Everything there is to read this winter", "book")
        browser.createWorkspace("Home", "home")
        val radio = browser.openNewTab("https://radio.example.com/")
        engine.sessions.getValue(radio).simulateMedia(TabMedia(playing = true))
        browser.goToWorkspace(first)
        browser.renameWorkspace(first, "Reading list")
        showGroups()
    }

    @Test
    fun onAPhone() = pictures("phone")

    /** As narrow as an enlarged interface gets: 320 dp are left of it. */
    @Test
    @Config(qualifiers = "w400dp-h800dp-port-xhdpi")
    fun onAPhoneWithTheLeastRoom() = pictures("narrow")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun onALaptop() = pictures("laptop")
}
