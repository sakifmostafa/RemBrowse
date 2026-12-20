package com.rembrowser.rembrowse.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a folder on the rail's shelf opens and closes, by click and by hover. */
class FolderExpansionTest {

    @Test
    fun aClickOpensIt_andTheNextClosesIt() {
        val opened = FolderExpansion().clicked()
        assertTrue(opened.expanded)
        assertFalse(opened.clicked().expanded)
    }

    @Test
    fun hoverOpensIt_andLeavingClosesIt() {
        val hovered = FolderExpansion().hoverOpened()
        assertTrue(hovered.expanded)
        assertFalse(hovered.pointerLeft().hoverClosed().expanded)
    }

    @Test
    fun aClickOnAFolderTheHoverOpened_keepsItOpenAfterThePointerLeaves() {
        val kept = FolderExpansion().hoverOpened().clicked()
        assertTrue(kept.expanded)
        assertTrue(kept.pointerLeft().hoverClosed().expanded)
    }

    @Test
    fun aClickThatClosesIt_isNotUndoneByThePointerStillOnIt() {
        val closed = FolderExpansion().clicked().hoverOpened().clicked()
        assertFalse(closed.expanded)
        assertFalse(closed.hoverOpened().expanded)
        // Once the pointer has left and come back, it opens it again
        assertTrue(closed.pointerLeft().hoverOpened().expanded)
    }

    @Test
    fun aTapAlone_withNoHover_opensAndCloses() {
        var state = FolderExpansion()
        repeat(3) { state = state.clicked() }
        assertTrue(state.expanded)
    }

    @Test
    fun theFolderLabelSaysItIsAFolder_andWhetherASiteIsOpen() {
        assertEquals("AI, folder, 3 sites", pinnedFolderLabel("AI", 3, open = false))
        assertEquals("AI, folder, 1 site, one open", pinnedFolderLabel("AI", 1, open = true))
    }

    @Test
    fun everyIconKeyHasAPicture_andAnUnknownKeyGetsThePlainFolder() {
        assertEquals(com.rembrowser.rembrowse.model.BookmarkFolderIcons.keys, FolderIcons.map { it.key })
        assertEquals("folder", folderIcon("rocket").key)
        assertEquals("smart_toy", folderIcon("smart_toy").key)
    }
}
