package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageColorTest {

    @Test
    fun everyColour_comesBackAsItWent() {
        // One in 251 of all 16.7 million, which passes every hue and every channel's ends
        for (rgb in (0..0xFFFFFF step 251) + 0xFFFFFF) {
            val text = PageColor.fieldValueOf(rgb)
            assertEquals(text, PageColor.parse(text)?.fieldValue)
        }
    }

    @Test
    fun aFieldsText_isReadWithOrWithoutItsSign_andNothingElseIs() {
        assertEquals("#ff8000", PageColor.parse("#FF8000")?.fieldValue)
        assertEquals("#ff8000", PageColor.parse(" ff8000 ")?.fieldValue)
        listOf(null, "", "#", "#fff", "#ff80", "#ff80001", "red", "color(display-p3 1 0 0)").forEach {
            assertNull("$it", PageColor.parse(it))
        }
    }

    @Test
    fun aColourTakenToBlack_keepsItsHue() {
        val orange = PageColor.of(0xFF8000)
        val black = orange.copy(brightness = 0f)
        assertEquals("#000000", black.fieldValue)
        assertEquals("#ff8000", black.copy(brightness = 1f).fieldValue)
        // The ends of the hue slider are the same red
        assertEquals("#ff0000", PageColor(360f, 1f, 1f).fieldValue)
    }
}
