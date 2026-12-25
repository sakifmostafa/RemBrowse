package com.rembrowser.rembrowse.ui.components

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceIcons
import com.rembrowser.rembrowse.model.WorkspaceRow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the workspaces' menus and dialogs say, their icons, and where a list goes on. */
class WorkspaceUiTest {

    // --- the icons ---

    @Test
    fun everyIconHasAPicture_andANameOfItsOwn() {
        assertEquals(WorkspaceIcons.keys, WorkspacePictures.map { it.key })
        assertEquals(WorkspacePictures.size, WorkspacePictures.distinctBy { it.label }.size)
        assertEquals(WorkspacePictures.size, WorkspacePictures.distinctBy { it.vector }.size)
    }

    @Test
    fun anIconOfALaterVersion_isShownAsTheDefault() {
        assertEquals("book", workspacePicture("book").key)
        assertEquals(WorkspaceIcons.DEFAULT, workspacePicture("submarine").key)
    }

    // --- a line of the menu ---

    @Test
    fun aLine_isReadWithAllItsSigns() {
        val work = Workspace("w", "Work")
        assertEquals("Work, 1 tab", workspaceLabel(WorkspaceRow(work, tabCount = 1)))
        assertEquals(
            "Work, 12 tabs, private tabs open, playing sound",
            workspaceLabel(WorkspaceRow(work, tabCount = 12, isPlaying = true, hasPrivateTabs = true))
        )
    }

    // --- the question before one is deleted ---

    private fun pages(count: Int, isPrivate: Boolean = false) =
        List(count) { BrowserTab("${if (isPrivate) "p" else "t"}$it", url = "https://$it.example/", isPrivate = isPrivate) }

    @Test
    fun theQuestion_saysHowManyTabsClose_andWhatBringsThemBack() {
        assertEquals("Its tab closes. Reopen closed tab brings it back.", deletedTabsText(pages(1)))
        assertEquals("Its 12 tabs close. Reopen closed tab brings them back, one by one.", deletedTabsText(pages(12)))
        assertEquals("Its 100 tabs close. Reopen closed tab brings them back, one by one.", deletedTabsText(pages(100)))
    }

    @Test
    fun theQuestion_doesNotPromiseMoreThanIsRemembered() {
        assertEquals("Its 101 tabs close. Reopen closed tab brings back the first 100, one by one.", deletedTabsText(pages(101)))
    }

    @Test
    fun theQuestion_saysThatPrivateTabsAreGone() {
        assertEquals("Its tab closes for good.", deletedTabsText(pages(1, isPrivate = true)))
        assertEquals("Its 3 tabs close for good.", deletedTabsText(pages(3, isPrivate = true)))
        assertEquals(
            "Its 5 tabs close. Reopen closed tab brings back 3 of them, one by one. Private tabs don't come back.",
            deletedTabsText(pages(3) + pages(2, isPrivate = true))
        )
        assertEquals(
            "Its 2 tabs close. Reopen closed tab brings back 1 of them. Private tabs don't come back.",
            deletedTabsText(pages(1) + pages(1, isPrivate = true))
        )
    }

    @Test
    fun theQuestion_leavesOutWhatIsAsQuickToOpenAnew_andCountsAPageThatCannotComeBack() {
        val nothing = listOf(BrowserTab("new"), BrowserTab("settings", url = BrowserTab.SETTINGS_URL), BrowserTab("private", isPrivate = true))
        assertEquals("Its 2 tabs close. Reopen closed tab brings them back, one by one.", deletedTabsText(pages(2) + nothing))
        val made = BrowserTab("made", url = "data:text/html,hello")
        assertEquals("Its 3 tabs close. Reopen closed tab brings back 2 of them, one by one.", deletedTabsText(pages(2) + made))
    }

    // --- where a list goes on ---

    @Test
    fun aList_goesOnWhereItWasLeft_andAtTheTopTheFirstTime() {
        val places = WorkspacePlaces("a")
        assertNull("Still the same one", places.goOnFrom("a", 4, 10))
        assertArrayEquals(intArrayOf(0, 0), places.goOnFrom("b", 7, 30))
        assertNull(places.goOnFrom("b", 7, 30))
        assertArrayEquals(intArrayOf(7, 30), places.goOnFrom("a", 2, 0))
        assertArrayEquals(intArrayOf(2, 0), places.goOnFrom("b", 7, 30))
    }

    @Test
    fun whatASearchFound_isShownFromTheTop_andForgetsNoPlace() {
        val places = WorkspacePlaces("a")
        places.goOnFrom("b", 7, 30)
        assertArrayEquals(intArrayOf(0, 0), places.goOnFrom("a", 5, 0, search = true))
        assertArrayEquals(intArrayOf(0, 0), places.goOnFrom("b", 9, 0, search = true))
        assertArrayEquals("Where it was before the search", intArrayOf(7, 30), places.goOnFrom("a", 3, 0))
    }
}
