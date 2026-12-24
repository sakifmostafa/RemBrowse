package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.model.DateTimeKind
import com.rembrowser.rembrowse.model.DateTimeRequest
import com.rembrowser.rembrowse.ui.components.ColorPromptDialog
import com.rembrowser.rembrowse.ui.components.DateTimePromptDialog
import com.rembrowser.rembrowse.ui.components.PullIndicatorState
import com.rembrowser.rembrowse.ui.components.PullToReloadIndicator
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The dialogs behind a page's date, time and colour fields, and the arrow of a page being pulled
 * down, as pictures, on a phone (see [UiSnapshotTest]).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class PagePromptSnapshotTest {

    @get:Rule
    val rule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    private fun save(name: String, request: DateTimeRequest, dark: Boolean = false) =
        save(name, dark) { DateTimePromptDialog(request = request, onChosen = {}, onDismiss = {}) }

    private fun save(name: String, dark: Boolean = false, dialog: @Composable () -> Unit) {
        rule.setContent {
            RemBrowseTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                dialog()
            }
        }
        rule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outputDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun savePull(name: String, progress: Float, armed: Boolean, dark: Boolean = false) = save(name, dark) {
        PullToReloadIndicator(remember { PullIndicatorState().apply { update(progress, armed) } })
    }

    @Test
    fun pulledHalfway() = savePull("pull-half", 0.5f, armed = false)

    @Test
    fun pulledFarEnough() = savePull("pull-armed", 1.2f, armed = true)

    @Test
    fun pulledFarEnoughDark() = savePull("pull-armed-dark", 1.2f, armed = true, dark = true)

    @Test
    fun date() = save("prompt-date", DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24", min = "2026-12-10"))

    @Test
    fun dateDark() = save("prompt-date-dark", DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24"), dark = true)

    @Test
    fun month() = save("prompt-month", DateTimeRequest(DateTimeKind.MONTH, value = "2026-12", min = "2026-03"))

    @Test
    fun time() = save("prompt-time", DateTimeRequest(DateTimeKind.TIME, value = "18:30"))

    @Test
    fun timeWithDateDark() = save("prompt-time-dark", DateTimeRequest(DateTimeKind.TIME, value = "18:30", max = "17:00"), dark = true)

    @Test
    @Config(qualifiers = "w720dp-h360dp-land-xhdpi")
    fun dateSideways() = save("prompt-date-sideways", DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24"))

    @Test
    @Config(qualifiers = "w720dp-h360dp-land-xhdpi")
    fun timeSideways() = save("prompt-time-sideways", DateTimeRequest(DateTimeKind.TIME, value = "18:30:05", step = "1"))

    @Test
    @Config(fontScale = 1.5f)
    fun dateLargeText() = save("prompt-date-large-text", DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24"))

    @Test
    fun color() = save("prompt-color") { ColorPromptDialog("#1e88e5", emptyList(), onChosen = {}, onDismiss = {}) }

    @Test
    fun colorDark() = save("prompt-color-dark", dark = true) { ColorPromptDialog("#1e88e5", emptyList(), onChosen = {}, onDismiss = {}) }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land-xhdpi")
    fun colorSideways() = save("prompt-color-sideways") { ColorPromptDialog("#fb8c00", emptyList(), onChosen = {}, onDismiss = {}) }

    @Test
    @Config(fontScale = 1.5f)
    fun colorLargeText() = save("prompt-color-large-text") { ColorPromptDialog("#fb8c00", emptyList(), onChosen = {}, onDismiss = {}) }
}
