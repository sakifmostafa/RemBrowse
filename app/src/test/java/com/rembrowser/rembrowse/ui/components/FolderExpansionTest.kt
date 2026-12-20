package com.rembrowser.rembrowse.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a folder on the rail's shelf opens and closes, by click and by hover. */
class FolderExpansionTest {

    @Test
    fun aClickOpensIt_andTheNextClosesIt() {
        val opened = FolderExpansion().clicked(hovering = true)
        assertTrue(opened.expanded)
        assertFalse(opened.clicked(hovering = true).expanded)
    }

    @Test
    fun hoverOpensIt_andLeavingClosesIt() {
        val hovered = FolderExpansion().hoverOpened()
        assertTrue(hovered.expanded)
        assertFalse(hovered.pointerLeft().hoverClosed().expanded)
    }

    @Test
    fun aClickOnAFolderTheHoverOpened_keepsItOpenAfterThePointerLeaves() {
        val kept = FolderExpansion().hoverOpened().clicked(hovering = true)
        assertTrue(kept.expanded)
        assertTrue(kept.pointerLeft().hoverClosed().expanded)
    }

    @Test
    fun aClickThatClosesIt_isNotUndoneByThePointerStillOnIt() {
        val closed = FolderExpansion().clicked(hovering = true).hoverOpened().clicked(hovering = true)
        assertFalse(closed.expanded)
        assertFalse(closed.hoverOpened().expanded)
        // Once the pointer has left and come back, it opens it again
        assertTrue(closed.pointerLeft().hoverOpened().expanded)
    }

    @Test
    fun aTapAlone_withNoHover_opensAndCloses() {
        var state = FolderExpansion()
        repeat(3) { state = state.clicked(hovering = false) }
        assertTrue(state.expanded)
    }

    @Test
    fun closingByTapOrEnter_withNoPointerOnIt_leavesTheNextHoverFreeToOpenIt() {
        val closed = FolderExpansion().clicked(hovering = false).clicked(hovering = false)
        assertFalse(closed.expanded)
        // No hover has left it, and the pointer coming opens it all the same
        assertTrue(closed.hoverOpened().expanded)
    }

    @Test
    fun openingByAClick_clearsAnEarlierSuppression() {
        val reopened = FolderExpansion().clicked(hovering = true).clicked(hovering = true).clicked(hovering = false)
        assertTrue(reopened.expanded)
        assertTrue(reopened.clicked(hovering = false).hoverOpened().expanded)
    }

    @Test
    fun aFolderNoLongerOnTheShelf_losesItsState() {
        val states = mapOf("ai" to FolderExpansion(pinned = true), "work" to FolderExpansion(hoverOpen = true))
        assertEquals(setOf("ai"), FolderExpansion.gone(states, shownFolderIds = setOf("work")))
        assertTrue(FolderExpansion.gone(states, shownFolderIds = setOf("ai", "work")).isEmpty())
    }

    @Test
    fun focusGoesToTheNearestShelfPlace_outwardFromTheOneThatWent() {
        val shelf = listOf("folder:ai", "gpt", "gem", "folder:work", "mail", "tg")
        // "gem" went from index 2 (between "gpt" and "folder:work")
        assertEquals(
            listOf("folder:work", "gpt", "mail", "folder:ai", "tg"),
            nearestShelfPlaces(shelf.filterNot { it == "gem" }, at = 2)
        )
        // The last place went: the one before it first
        assertEquals(listOf("tg", "mail"), nearestShelfPlaces(listOf("mail", "tg"), at = 2))
        assertTrue(nearestShelfPlaces(emptyList(), at = 0).isEmpty())
    }

    @Test
    fun theFolderLabelSaysItIsAFolder_andWhetherASiteIsOpen() {
        assertEquals("AI, folder, 3 sites", pinnedFolderLabel("AI", 3, openSites = 0))
        assertEquals("AI, folder, 1 site, 1 open", pinnedFolderLabel("AI", 1, openSites = 1))
        assertEquals("AI, folder, 3 sites, 2 open", pinnedFolderLabel("AI", 3, openSites = 2))
    }

    @Test
    fun everyIconKeyHasAPicture_andAnUnknownKeyGetsThePlainFolder() {
        assertEquals(com.rembrowser.rembrowse.model.BookmarkFolderIcons.keys, FolderIcons.map { it.key })
        assertEquals("folder", folderIcon("rocket").key)
        assertEquals("smart_toy", folderIcon("smart_toy").key)
    }
}
