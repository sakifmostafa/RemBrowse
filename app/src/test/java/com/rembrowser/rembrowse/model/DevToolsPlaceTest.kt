package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** With one pixel to the dp, and a divider of 8. */
class DevToolsPlaceTest {

    private fun place(
        width: Int,
        height: Int,
        shares: DevToolsShares = DevToolsShares(),
        density: Float = 1f,
        keyboard: Int = 0,
        typing: PaneTyping = PaneTyping.NEITHER
    ) = DevToolsPlace.of(width, height, 8, density, shares, keyboard, typing)

    @Test
    fun `the tools are at the side as soon as both have the room they need`() {
        val beside = place(888, 700)
        assertTrue(beside.isBeside)
        assertEquals(480, beside.page)
        assertEquals(400, beside.tools)
        assertFalse(place(887, 700).isBeside)
    }

    @Test
    fun `a dp of the screen counts, not a pixel`() {
        assertFalse(place(1_700, 1_400, density = 2f).isBeside)
        assertTrue(place(1_768, 1_400, density = 2f).isBeside)
    }

    @Test
    fun `the two and the divider fill the pane`() {
        listOf(place(1_201, 700), place(411, 761), place(300, 90)).forEach { place ->
            val extent = place.page + 8 + place.tools
            assertTrue("$place", extent == 1_201 || extent == 761 || extent == 90)
        }
    }

    @Test
    fun `each place has a share of its own`() {
        val shares = DevToolsShares().with(isBeside = true, share = 0.6f)
        assertEquals(600, place(1_008, 700, shares).tools)
        assertEquals(350, place(500, 708, shares).tools)
    }

    @Test
    fun `the divider leaves enough of either`() {
        assertEquals(320, place(1_008, 700, DevToolsShares(beside = 0f)).tools)
        assertEquals(240, place(1_008, 700, DevToolsShares(beside = 1f)).page)
        assertEquals(160, place(500, 708, DevToolsShares(below = 0f)).tools)
        assertEquals(96, place(500, 708, DevToolsShares(below = 1f)).page)
    }

    @Test
    fun `in a pane too low for either they share what there is`() {
        val low = place(500, 136, DevToolsShares(below = 1f))
        assertEquals(48, low.page)
        assertEquals(80, low.tools)
        val none = place(500, 4)
        assertEquals(0, none.page)
        assertEquals(0, none.tools)
        assertEquals(0f, none.shareAfter(20f), 0f)
    }

    @Test
    fun `the page makes room for the keyboard while the tools are typed into`() {
        val typing = place(411, 408, keyboard = 300, typing = PaneTyping.DEV_TOOLS)
        assertEquals(350, typing.tools)
        assertEquals(50, typing.page)
        assertEquals(300, typing.takenFromPage)
    }

    @Test
    fun `and gives all it has where that isn't enough`() {
        val typing = place(411, 308, keyboard = 400, typing = PaneTyping.DEV_TOOLS)
        assertEquals(300, typing.tools)
        assertEquals(0, typing.page)
        assertEquals(350, typing.takenFromPage)
    }

    @Test
    fun `the tools make room while the page is typed into`() {
        val typing = place(411, 408, keyboard = 300, typing = PaneTyping.PAGE)
        assertEquals(350, typing.page)
        assertEquals(50, typing.tools)
        assertEquals(0, typing.takenFromPage)
    }

    @Test
    fun `both do while neither is`() {
        val both = place(411, 408, keyboard = 300)
        assertEquals(200, both.page)
        assertEquals(200, both.tools)
        assertEquals(150, both.takenFromPage)
    }

    @Test
    fun `at the side the keyboard takes the same of both`() {
        val beside = place(1_008, 400, keyboard = 300, typing = PaneTyping.DEV_TOOLS)
        assertEquals(545, beside.page)
        assertEquals(300, beside.takenFromPage)
    }

    @Test
    fun `the divider stays under the pointer`() {
        val places = listOf(
            { shares: DevToolsShares -> place(1_208, 700, shares) },
            { shares -> place(500, 708, shares) },
            { shares -> place(411, 408, shares, keyboard = 300) },
            { shares -> place(411, 408, shares, keyboard = 300, typing = PaneTyping.PAGE) }
        )
        places.forEach { placeWith ->
            val before = placeWith(DevToolsShares())
            val after = placeWith(DevToolsShares().with(before.isBeside, before.shareAfter(-20f)))
            assertEquals("$before", (before.page - 20).toFloat(), after.page.toFloat(), 1f)
        }
    }

    @Test
    fun `and with the keyboard up for the tools, too`() {
        val before = place(411, 408, keyboard = 300, typing = PaneTyping.DEV_TOOLS)
        val shares = DevToolsShares(below = before.shareAfter(60f))
        assertEquals(290, place(411, 408, shares, keyboard = 300, typing = PaneTyping.DEV_TOOLS).tools)
    }
}
