package com.rembrowser.rembrowse.build

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the build adds to the engine for the developer tools, and what stops it (buildSrc's DevToolsClient). */
class DevToolsClientTest {

    private val constants = """MOZ_BUILDID: "20261218144139", SOURCE_REVISION_URL: "https://hg.mozilla.org/rev/abc","""

    private val engine = mutableMapOf(
        DevToolsClient.CONSTANTS to constants,
        "$MODULES/server/actors/tab.js" to "one\ntwo\n",
        "chrome/toolkit/content/global/dialog.js" to "engine's"
    )

    private val firefox = mutableMapOf(
        DevToolsClient.CONSTANTS to constants,
        "$MODULES/server/actors/tab.js" to "one\ntwo\n",
        "$MODULES/client/framework/toolbox.js" to "require('resource://devtools/client/framework/menu.js');\nnext\n",
        "$MODULES/client/framework/menu.js" to "Mozilla's menu",
        "$MODULES/client/aboutdebugging/index.js" to "about:debugging",
        "chrome/toolkit/skin/tabs.css" to "tabs",
        "chrome/toolkit/skin/other.css" to "other",
        "defaults/preferences/firefox.js" to "pref(\"browser.a\", 1);\npref(\"devtools.theme\", 'light');\n",
        "defaults/preferences/firefox-branding.js" to "pref(\"devtools.selfxss.count\", 0);\n",
        "defaults/preferences/debugger.js" to "pref(\"devtools.debugger.pretty\", true);\n"
    )

    private var alsoPacked = "chrome/toolkit/skin/tabs.css  # the tool bar\n"
    private var leftOut = "# Tools RemBrowse has no way to\n$MODULES/client/aboutdebugging/\n"
    private var replaced = ""
    private val changes = TextChanges()
    private val own = mutableMapOf<String, String>()
    private var otherBuild = ""

    @Test
    fun theClient_isAddedToTheEnginesHalf() {
        val result = build()
        assertEquals(
            setOf(
                "$MODULES/client/framework/toolbox.js", "$MODULES/client/framework/menu.js",
                "chrome/toolkit/skin/tabs.css", DevToolsClient.DEFAULTS
            ),
            result.added.keys
        )
        assertTrue("what the engine has stays its own", result.changed.isEmpty())
    }

    @Test
    fun changes_reachBothHalves() {
        changes.add("01.patch", patch("$MODULES/server/actors/tab.js", "two", "2") + patch("$MODULES/client/framework/toolbox.js", "next", "after"))
        val result = build()
        assertEquals("one\n2\n", String(result.changed["$MODULES/server/actors/tab.js"]!!))
        assertTrue(String(result.added["$MODULES/client/framework/toolbox.js"]!!).endsWith("after\n"))
        assertEquals(1, result.changed.size)
    }

    @Test
    fun toolsOfAnotherBuild_stopIt() {
        firefox[DevToolsClient.CONSTANTS] = constants.replace("20261218144139", "20261201000000")
        val error = refused()
        assertTrue(error, "MOZ_BUILDID is 20261201000000 in the Firefox release and 20261218144139 in GeckoView" in error)
        assertTrue(error, "firefoxVersion" in error)

        firefox[DevToolsClient.CONSTANTS] = constants.replace("rev/abc", "rev/def")
        assertTrue(refused(), "SOURCE_REVISION_URL" in refused())

        firefox[DevToolsClient.CONSTANTS] = "nothing"
        assertTrue(refused(), "has no MOZ_BUILDID" in refused())
    }

    /** Mozilla releases some versions of GeckoView alone: no Firefox has their build id. */
    @Test
    fun aNamedOtherBuild_servesWhereTheEnginesHalfIsTheSame() {
        firefox[DevToolsClient.CONSTANTS] = constants.replace("20261218144139", "20261201000000").replace("rev/abc", "rev/def")
        otherBuild = "20261130000000"
        assertTrue("only the one that is named", "don't fit the engine" in refused())

        otherBuild = "20261201000000"
        assertEquals(4, build().added.size)

        val tab = "$MODULES/server/actors/tab.js"
        firefox[tab] = "one\nthree\n"
        assertTrue(refused(), "1 of the engine's 1 files" in refused() && refused().endsWith("\n$tab"))
        firefox -= tab
        assertTrue(refused(), "$tab (Firefox doesn't have it)" in refused())
    }

    @Test
    fun anotherBuildThatIsNoLongerNeeded_isTakenOutAgain() {
        otherBuild = "20261218144139"
        assertTrue(refused(), "are the same build: set otherFirefoxBuild" in refused())
    }

    @Test
    fun aLostOrStrayFile_stopsIt() {
        val list = "# Patches\n\nchanges/01.patch\nown/a.js  # a note\n"
        DevToolsClient.checkFiles(list, setOf("own/a.js", "changes/01.patch"))
        fun refused(vararg found: String) =
            assertThrows(IllegalStateException::class.java) { DevToolsClient.checkFiles(list, found.toSet()) }.message!!
        val lost = refused("own/a.js")
        assertTrue(lost, "Missing: changes/01.patch." in lost && "Not in the list" !in lost)
        val stray = refused("changes/01.patch", "own/a.js", "own/a.js.orig", "changes/02.patch")
        assertTrue(stray, "Not in the list: changes/02.patch, own/a.js.orig." in stray && "Missing" !in stray)
    }

    @Test
    fun aListThatNoLongerFits_stopsIt() {
        val before = leftOut
        leftOut += "$MODULES/client/gone.js\n"
        assertTrue(refused(), "client/gone.js" in refused())
        leftOut = before
        alsoPacked += "chrome/toolkit/skin/gone.css\n"
        assertTrue(refused(), "gone.css, but Firefox doesn't have it" in refused())
        alsoPacked = "chrome/toolkit/content/global/dialog.js"
        firefox["chrome/toolkit/content/global/dialog.js"] = "Firefox's"
        assertTrue(refused(), "there is a chrome/toolkit/content/global/dialog.js already" in refused())
        alsoPacked = "chrome/toolkit/skin/tabs.css\nchrome/toolkit/skin/tabs.css\n"
        assertTrue(refused(), "twice" in refused())
    }

    @Test
    fun aListTheEngineWouldKeepUpToDate_getsAnotherPlace() {
        val list = "defaults/settings/main/devtools-browsers.json"
        firefox[list] = "[]"
        alsoPacked = list
        assertTrue(refused(), "$list, but it needs another place" in refused())
        alsoPacked = "$list as $MODULES/shared/browsers.json  # for the compatibility check"
        val added = build().added
        assertEquals("[]", String(added["$MODULES/shared/browsers.json"]!!))
        assertFalse(list in added)
        for (taken in listOf("$MODULES/server/actors/tab.js", "$MODULES/client/framework/menu.js")) {
            alsoPacked = "$list as $taken"
            assertTrue(refused(), "there is a $taken already" in refused())
        }
    }

    @Test
    fun aFileLeftOutButStillNamed_stopsIt() {
        firefox["$MODULES/client/framework/panel.js"] = "load('resource://devtools/client/aboutdebugging/index.js')"
        assertTrue(refused(), "client/framework/panel.js names $MODULES/client/aboutdebugging/index.js" in refused())
        // Unless the list says that this code isn't reached
        leftOut = "$MODULES/client/aboutdebugging/  named by framework/panel.js\n"
        assertFalse(build().added.keys.any { "aboutdebugging" in it })
    }

    @Test
    fun aFileOfRemBrowsesOwn_replacesOnlyTheVersionItWasMadeFor() {
        val menu = "$MODULES/client/framework/menu.js"
        own[menu] = "RemBrowse's menu"
        assertTrue(refused(), "Mozilla's is there too" in refused())
        replaced = "$menu ${DevToolsClient.sha256("Mozilla's menu".toByteArray())}\n"
        assertEquals("RemBrowse's menu", String(build().added[menu]!!))
        firefox[menu] = "Mozilla's new menu"
        assertTrue(refused(), "another one now" in refused())
        firefox -= menu
        assertTrue(refused(), "Mozilla's is gone" in refused())
        own.clear()
        assertTrue(refused(), "which app/devtools/own doesn't have" in refused())
    }

    @Test
    fun aChangeToAFileThatIsntThere_stopsIt() {
        changes.add("01.patch", patch("$MODULES/client/aboutdebugging/index.js", "about:debugging", "nothing"))
        assertTrue(refused(), "isn't packed" in refused())
    }

    @Test
    fun theToolsSettings_becomeAModule() {
        val module = DevToolsClient.defaults(
            """
            pref("browser.other", 1);
            pref("devtools.b", -2);
            #if defined(X)
            sticky_pref("devtools.a", "a \"quoted\" text");
              pref("devtools.c", '[{"d":1}]');
            // pref("devtools.commented", true);
            """.trimIndent()
        )
        assertTrue(module, module.endsWith("  \"devtools.a\": \"a \\\"quoted\\\" text\",\n  \"devtools.b\": -2,\n  \"devtools.c\": '[{\"d\":1}]',\n};\n"))
        assertThrows("a form this can't read", IllegalStateException::class.java) { DevToolsClient.defaults("pref(\"devtools.a\", 1 + 1);\n") }
        assertThrows("no settings at all", IllegalStateException::class.java) { DevToolsClient.defaults("pref(\"browser.a\", 1);\n") }
    }

    /** The lists and patches of app/devtools can be read, and belong together. The build checks them against Mozilla's files. */
    @Test
    fun theProjectsOwnLists_areWhole() {
        val folder = File("devtools")
        val patches = folder.resolve("changes").listFiles().orEmpty().sortedBy { it.name }
        assertTrue(patches.isNotEmpty())
        DevToolsClient.checkFiles(
            folder.resolve("files.txt").readText(),
            listOf("changes", "own").flatMap { folder.resolve(it).walk() }.filter { it.isFile }.map { it.relativeTo(folder).path }.toSet()
        )
        val changed = patches.fold(TextChanges()) { all, patch -> all.add(patch.name, patch.readText()) }.paths()
        val ownFiles = folder.resolve("own").let { root -> root.walk().filter { it.isFile }.map { it.relativeTo(root).path }.toSet() }
        assertEquals("a file is either changed or RemBrowse's own", emptySet<String>(), changed intersect ownFiles)
        val replaced = folder.resolve("replaced.txt").readLines().filterNot { it.isBlank() || it.startsWith("#") }.map { it.substringBefore(' ') }
        assertTrue(ownFiles.containsAll(replaced))
    }

    /** The licence asks for the address of the source of just the version that is packed. */
    @Test
    fun theNotices_nameThePackedVersion() {
        val version = Regex("val firefoxVersion = \"([^\"]+)\"").find(File("build.gradle.kts").readText())!!.groupValues[1]
        val notices = File("src/main/assets/licenses/THIRD-PARTY-NOTICES.txt").readText()
        assertTrue("Mozilla Firefox $version (" in notices)
        assertEquals(listOf(version), Regex("firefox/releases/([^/]+)/source/").findAll(notices).map { it.groupValues[1] }.toList())
    }

    private fun refused(): String = assertThrows(IllegalStateException::class.java) { build() }.message!!

    private fun build() = DevToolsClient.build(
        firefox.mapValues { it.value.toByteArray() },
        engine.keys,
        { engine.getValue(it).toByteArray() },
        DevToolsClient.Recipe(alsoPacked, leftOut, replaced, changes, own.mapValues { it.value.toByteArray() }),
        otherBuild
    )

    private fun patch(path: String, before: String, after: String) = "--- a/$path\n+++ b/$path\n@@ -1 +1 @@\n-$before\n+$after\n"

    private companion object {
        const val MODULES = "chrome/devtools/modules/devtools"
    }
}
