package com.rembrowser.rembrowse.engine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EngineConfigTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var originalRuntimeName: String? = null

    /** Set in every configuration: passwords stay with the site they were saved for. */
    private val logins = arrayOf(
        "signon.schemeUpgrades" to false,
        "signon.includeOtherSubdomainsInLookup" to false,
        "signon.generation.enabled" to false,
        "signon.privateBrowsingCapture.enabled" to false,
        "fission.highValue.login.monitor" to false
    )

    @Before
    fun pretendToBeAndroid() {
        // GeckoView's YAML parser sets fields directly only when it believes it runs on Android,
        // which it decides from this property. Set here so the real parser can be exercised.
        originalRuntimeName = System.getProperty("java.runtime.name")
        System.setProperty("java.runtime.name", "Android Runtime")
    }

    @After
    fun restoreRuntimeName() {
        originalRuntimeName?.let { System.setProperty("java.runtime.name", it) }
            ?: System.clearProperty("java.runtime.name")
    }

    @Test
    fun largeScreensLayOutAtThePaneWidth_phonesKeepTheDesktopLayout() {
        assertEquals(980, EngineConfig.desktopViewportWidth(360))
        assertEquals(980, EngineConfig.desktopViewportWidth(599))
        assertEquals(320, EngineConfig.desktopViewportWidth(600))
        assertEquals(320, EngineConfig.desktopViewportWidth(800))
        assertEquals(320, EngineConfig.desktopViewportWidth(1250))
    }

    @Test
    fun yaml_isAPrefsMapWithPlainNumbersAndBooleans() {
        assertEquals(
            "# Written by RemBrowse at every start. Edits are overwritten.\n" +
                "prefs:\n" +
                "  browser.navigation.requireUserInteraction: false\n" +
                "  browser.viewport.desktopWidth: 320\n",
            EngineConfig.yaml(mapOf("browser.navigation.requireUserInteraction" to false, "browser.viewport.desktopWidth" to 320))
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun yaml_refusesValuesItCannotWritePlainly() {
        EngineConfig.yaml(mapOf("some.pref" to "text"))
    }

    @Test
    fun prepare_writesAFileThatGeckoViewsOwnParserReadsBack() {
        val path = EngineConfig.prepare(folder.root, smallestScreenWidthDp = 800)

        val file = File(folder.root, "geckoview-config.yaml")
        assertEquals(file.absolutePath, path)
        // Read with the real parser, not a stand-in: this is what the engine will see
        val prefs = EngineConfig.readWithEngineParser(file)!!
        assertEquals(
            mapOf<String, Any?>("datareporting.healthreport.uploadEnabled" to false, "media.mediacontrol.stopcontrol.timer" to false, "dom.security.https_only_mode_send_http_background_request" to false, *logins, "browser.formfill.enable" to false, "browser.navigation.requireUserInteraction" to false, "dom.suspend_inactive.enabled" to false, "layout.forms.reveal-password-button.enabled" to true, "dom.disable_window_flip" to true, "browser.viewport.desktopWidth" to 320),
            prefs
        )
        assertTrue("An integer, so it is written as a number preference", prefs["browser.viewport.desktopWidth"] is Int)
        assertTrue("A boolean, so it is written as a true/false preference", prefs["browser.navigation.requireUserInteraction"] is Boolean)
    }

    @Test
    fun prepare_onAPhone_keepsTheDesktopLayout() {
        File(folder.root, "geckoview-config.yaml").writeText("prefs:\n  x: 1\n")

        val path = EngineConfig.prepare(folder.root, smallestScreenWidthDp = 411)

        val file = File(folder.root, "geckoview-config.yaml")
        assertEquals(file.absolutePath, path)
        assertEquals(
            "The old file is replaced, not added to",
            mapOf<String, Any?>("datareporting.healthreport.uploadEnabled" to false, "media.mediacontrol.stopcontrol.timer" to false, "dom.security.https_only_mode_send_http_background_request" to false, *logins, "browser.formfill.enable" to false, "browser.navigation.requireUserInteraction" to false, "dom.suspend_inactive.enabled" to false, "layout.forms.reveal-password-button.enabled" to true, "dom.disable_window_flip" to true),
            EngineConfig.readWithEngineParser(file)
        )
    }

    @Test
    fun prepare_startsWithoutTheFileWhenItCannotBeReadBack() {
        val file = File(folder.root, "geckoview-config.yaml")

        // The parser fails outright, even with an Error rather than an Exception
        assertNull(EngineConfig.prepare(folder.root, 800) { throw NoClassDefFoundError("org/yaml/snakeyaml/Yaml") })
        assertFalse(file.exists())

        // The parser returns nothing, or something other than what was written
        assertNull(EngineConfig.prepare(folder.root, 800) { null })
        assertNull(
            EngineConfig.prepare(folder.root, 800) {
                mapOf("browser.viewport.desktopWidth" to "320")
            }
        )
        assertNull(
            EngineConfig.prepare(folder.root, 800) {
                mapOf("browser.viewport.desktopWidth" to 980)
            }
        )
        assertNull(
            "Every preference must come back, not only one",
            EngineConfig.prepare(folder.root, 800) { mapOf("browser.viewport.desktopWidth" to 320) }
        )
        assertNull(EngineConfig.prepare(folder.root, 411) { mapOf("browser.navigation.requireUserInteraction" to "false") })
        assertFalse(file.exists())
    }

    @Test
    fun prepare_startsWithoutTheFileWhenItCannotBeWritten() {
        val notADirectory = folder.newFile("occupied")

        assertNull(EngineConfig.prepare(notADirectory, smallestScreenWidthDp = 800))
    }

    @Test
    fun backgroundTabsKeepRunning_onPhonesAndLargeScreensAlike() {
        assertEquals("dom.suspend_inactive.enabled", EngineConfig.SUSPEND_INACTIVE_PREF)
        for (width in listOf(360, 411, 600, 800, 1250)) {
            for (mouse in listOf(true, false)) {
                assertEquals(false, EngineConfig.prefsFor(width, hasMouseOrTouchpad = mouse)[EngineConfig.SUSPEND_INACTIVE_PREF])
                assertEquals(true, EngineConfig.prefsFor(width, hasMouseOrTouchpad = mouse)[EngineConfig.REVEAL_PASSWORD_PREF])
                assertEquals(true, EngineConfig.prefsFor(width, hasMouseOrTouchpad = mouse)[EngineConfig.DISABLE_WINDOW_FLIP_PREF])
            }
        }
    }

    @Test
    fun pastedFileEntriesAreLeftToTheEngine_whichHasThemOnSinceFirefox161() {
        // Telegram Web A calls item.webkitGetAsEntry() on every pasted file. Gecko hid it on
        // Android until 161, so 0.14.0 to 0.15.0 turned it on here; 161's default is on
        // everywhere (StaticPrefList.yaml), so the override is gone.
        for (width in listOf(360, 411, 600, 800, 1250)) {
            for (mouse in listOf(true, false)) {
                val prefs = EngineConfig.prefsFor(width, hasMouseOrTouchpad = mouse)
                assertFalse(prefs.containsKey("dom.webkitBlink.filesystem.enabled"))
                // Folder upload is a separate pref and stays at Gecko's default (off on Android).
                assertFalse(prefs.containsKey("dom.webkitBlink.dirPicker.enabled"))
            }
        }
    }

    @Test
    fun aMouseOrTouchpad_addsTheFinePointerPref_onPhonesAndLargeScreensAlike() {
        assertEquals(6, EngineConfig.FINE_POINTER_WITH_HOVER)
        assertEquals("ui.primaryPointerCapabilities", EngineConfig.POINTER_PREF)
        for (width in listOf(360, 411, 600, 800, 1250)) {
            assertEquals(6, EngineConfig.prefsFor(width, hasMouseOrTouchpad = true)[EngineConfig.POINTER_PREF])
            assertFalse(EngineConfig.POINTER_PREF in EngineConfig.prefsFor(width, hasMouseOrTouchpad = false))
            assertFalse(EngineConfig.POINTER_PREF in EngineConfig.prefsFor(width))
        }
        assertEquals(
            mapOf<String, Any>("datareporting.healthreport.uploadEnabled" to false, "media.mediacontrol.stopcontrol.timer" to false, "dom.security.https_only_mode_send_http_background_request" to false, *logins, "browser.formfill.enable" to false, "browser.navigation.requireUserInteraction" to false, "dom.suspend_inactive.enabled" to false, "layout.forms.reveal-password-button.enabled" to true, "dom.disable_window_flip" to true, "ui.primaryPointerCapabilities" to 6),
            EngineConfig.prefsFor(411, hasMouseOrTouchpad = true)
        )
        assertEquals(
            mapOf<String, Any>(
                "datareporting.healthreport.uploadEnabled" to false, "media.mediacontrol.stopcontrol.timer" to false, "dom.security.https_only_mode_send_http_background_request" to false, *logins, "browser.formfill.enable" to false, "browser.navigation.requireUserInteraction" to false, "dom.suspend_inactive.enabled" to false, "layout.forms.reveal-password-button.enabled" to true, "dom.disable_window_flip" to true,
                "browser.viewport.desktopWidth" to 320,
                "ui.primaryPointerCapabilities" to 6
            ),
            EngineConfig.prefsFor(800, hasMouseOrTouchpad = true)
        )
    }

    @Test
    fun prepare_withAMouse_writesAFileTheEngineParserReadsBackWithThePointerPref() {
        val path = EngineConfig.prepare(folder.root, smallestScreenWidthDp = 800, hasMouseOrTouchpad = true)

        val file = File(folder.root, "geckoview-config.yaml")
        assertEquals(file.absolutePath, path)
        val prefs = EngineConfig.readWithEngineParser(file)!!
        assertEquals(
            mapOf<String, Any?>(
                "datareporting.healthreport.uploadEnabled" to false, "media.mediacontrol.stopcontrol.timer" to false, "dom.security.https_only_mode_send_http_background_request" to false, *logins, "browser.formfill.enable" to false, "browser.navigation.requireUserInteraction" to false, "dom.suspend_inactive.enabled" to false, "layout.forms.reveal-password-button.enabled" to true, "dom.disable_window_flip" to true,
                "browser.viewport.desktopWidth" to 320,
                "ui.primaryPointerCapabilities" to 6
            ),
            prefs
        )
        assertTrue("A number preference", prefs["ui.primaryPointerCapabilities"] is Int)
    }

    @Test
    fun prepare_withAMouseOnAPhone_hasThePointerPrefWithoutTheDesktopWidth() {
        EngineConfig.prepare(folder.root, smallestScreenWidthDp = 411, hasMouseOrTouchpad = true)
        assertEquals(
            mapOf<String, Any?>("datareporting.healthreport.uploadEnabled" to false, "media.mediacontrol.stopcontrol.timer" to false, "dom.security.https_only_mode_send_http_background_request" to false, *logins, "browser.formfill.enable" to false, "browser.navigation.requireUserInteraction" to false, "dom.suspend_inactive.enabled" to false, "layout.forms.reveal-password-button.enabled" to true, "dom.disable_window_flip" to true, "ui.primaryPointerCapabilities" to 6),
            EngineConfig.readWithEngineParser(File(folder.root, "geckoview-config.yaml"))
        )
    }

    @Test
    fun prepare_withoutAMouse_leavesThePointerPrefOut() {
        EngineConfig.prepare(folder.root, smallestScreenWidthDp = 800, hasMouseOrTouchpad = false)
        assertFalse(
            "ui.primaryPointerCapabilities" in EngineConfig.readWithEngineParser(File(folder.root, "geckoview-config.yaml"))!!
        )
    }

    @Test
    fun prepare_refusesAFileMissingThePointerPref() {
        assertNull(
            EngineConfig.prepare(folder.root, 800, hasMouseOrTouchpad = true) {
                mapOf("browser.viewport.desktopWidth" to 320)
            }
        )
    }

    @Test
    fun theEngineNeverSendsStatistics() {
        for (width in listOf(360, 800)) {
            for (offer in listOf(true, false)) {
                assertEquals(false, EngineConfig.prefsFor(width, offerTranslations = offer)["datareporting.healthreport.uploadEnabled"])
            }
        }
    }

    @Test
    fun theEngineKeepsNothingTypedIntoForms_andWhatItKeptIsDeleted() {
        assertEquals(false, EngineConfig.prefsFor(411)["browser.formfill.enable"])
        // Nothing there yet, at the first start
        EngineConfig.deleteFormHistory(folder.root)

        val profile = File(folder.root, "mozilla/a1b2c3d4.default").apply { mkdirs() }
        val others = listOf(File(folder.root, "mozilla/profiles.ini"), File(profile, "cookies.sqlite"), File(profile, "prefs.js"))
        val typed = listOf("formhistory.sqlite", "formhistory.sqlite-wal", "formhistory.sqlite-shm", "formhistory.sqlite.corrupt")
            .map { File(profile, it) }
        (others + typed).forEach { it.writeText("x") }

        EngineConfig.deleteFormHistory(folder.root)
        assertEquals(others.toSet(), folder.root.walk().filter { it.isFile }.toSet())
    }

    @Test
    fun translationsAreOffInTheEngineWhileTheyArentOffered() {
        assertFalse(EngineConfig.TRANSLATIONS_PREF in EngineConfig.prefsFor(411))
        assertEquals(false, EngineConfig.prefsFor(411, offerTranslations = false)[EngineConfig.TRANSLATIONS_PREF])
        EngineConfig.prepare(folder.root, 411, offerTranslations = false)
        val file = File(folder.root, "geckoview-config.yaml")
        assertEquals(false, EngineConfig.readWithEngineParser(file)!![EngineConfig.TRANSLATIONS_PREF])
    }
}
