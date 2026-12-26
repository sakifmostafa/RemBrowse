package com.rembrowser.rembrowse.model

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A web panel's page is none of [BrowserUiState.tabs]. Code that looks a page up there by its id does
 * nothing in a panel, and nobody notices: a question is never shown, a permission never asked. So each
 * such place is on the list below, with why a panel can't be meant. Any other goes through [page] and
 * [withPage], which know both.
 */
class WebPanelLookupsTest {

    /** Files that are about the tabs as such: their order, groups, workspaces, and the list on screen. */
    private val aboutTheList = setOf(
        "model/PrivateTabs.kt",
        "model/TabGroups.kt",
        "model/Workspaces.kt",
        "ui/components/AddressBarSuggestions.kt",
        "ui/components/RailDrop.kt",
        "ui/components/TabDrag.kt",
        "ui/components/WorkspaceUi.kt"
    )

    /** By file, the functions that mean a tab and nothing else. */
    private val aboutATab = mapOf(
        // The tab in a pane, and the tab that opened another. The last two are what everyone else uses
        "model/LayoutModels.kt" to setOf("activeTab", "openerOf", "tabForPane", "forPanes"),
        "model/WebPanels.kt" to setOf("page", "withPage"),
        // Whether the tab the user came from is still there
        "viewmodel/WebPanelCommands.kt" to setOf("addPageOf", "with"),
        // Whether the settings are on screen, which no panel shows
        "viewmodel/SyncViewModel.kt" to setOf("showsSyncSettings"),
        "viewmodel/BrowserViewModel.kt" to setOf(
            // Opening, closing and choosing tabs, and what shows in the panes
            "restoreInitialState", "applyLayout", "sendPane", "selectTab", "selectAdjacentTab", "closeTab", "closeOtherTabs",
            "createTabGroup", "createWorkspace", "onScreenBeside", "showStartPage", "showInternalPage", "ensurePaneSlotsFilled",
            // A page opens or closes a tab. For a panel's page, WebPanelCommands.open; nothing closes a panel but its user
            "onNewTabRequested", "openTabInBackground", "onCloseRequested", "emptyTabOf",
            // Panels are always ordinary
            "isPrivateTab",
            // Left out of panels on purpose: the history, the developer tools, terminals
            "recordHistory", "onDevToolsAttention", "showTerminalTarget", "setTerminalTitle",
            // From the toolbar's menu, which is about the tab in front. A panel has a version of its own
            "clearSiteData", "toggleDesktopMode", "pageForHomeScreen",
            // Its links can't be made to open beside it
            "onLinkClicked", "toggleLinksBeside", "syncSessions"
        )
    )

    private val lookup = Regex(
        """\b\w*[tT]abs\s*(\(\))?\s*\??\.\s*(firstOrNull|first|find|any|none|single|singleOrNull|indexOfFirst|last|lastOrNull|map|filter|filterNot|associateBy)\s*\{[^{}]*?\bid\b(?!\w)"""
    )
    private val byId = Regex("""\bit\.id\b|\bid\s*[!=]=""")

    /** A function, or a property that is worked out each time (its line ends with its type). */
    private val declaration = Regex(
        """^ *(?:(?:private|internal|override|public|suspend|inline|operator|protected) )*(?:fun (?:<[^>]*> )?(?:[\w<>?.]+\.)?(\w+)|val (?:[\w<>?.]+\.)?(\w+): [\w<>?, ]+$)""",
        RegexOption.MULTILINE
    )

    @Test
    fun aPageIsLookedUpByItsId_whereAWebPanelsIsFoundToo() {
        val sources = File("src/main/java/com/rembrowser/rembrowse")
        val found = sources.walk().filter { it.extension == "kt" }.flatMap { file ->
            val name = file.relativeTo(sources).path
            val code = file.readText()
            val declared = declaration.findAll(code).toList()
            lookup.findAll(code).filter { byId.containsMatchIn(it.value) }.map { match ->
                val owner = declared.lastOrNull { it.range.first < match.range.first }?.groupValues?.drop(1)?.first { it.isNotEmpty() }
                Triple(name, owner.orEmpty(), "${code.substring(0, match.range.first).count { it == '\n' } + 1}")
            }
        }.toList()

        assertTrue("The search itself has gone wrong", found.size > 30)
        val unknown = found.filterNot { (file, owner, _) -> file in aboutTheList || owner in aboutATab[file].orEmpty() }
        assertEquals(
            "Use page(id) or withPage(id), or say above why a web panel can't be meant",
            "",
            unknown.joinToString("\n") { (file, owner, line) -> "$file:$line in $owner" }
        )
        val gone = aboutATab.flatMap { (file, owners) -> owners.filter { owner -> found.none { it.first == file && it.second == owner } }.map { "$file: $it" } }
        assertEquals("No longer there", emptyList<String>(), gone)
    }
}
