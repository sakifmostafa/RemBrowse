package com.rembrowser.rembrowse.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels
import org.junit.Assert.assertEquals
import org.junit.Test

/** How the web panels and the extensions share the foot of the tab rail. */
class RailFootTest {

    private fun foot(height: Dp, panels: Int, extensions: Int, topButtons: Int = 1) = railFoot(height, topButtons, panels, extensions)

    @Test
    fun withoutPanels_theExtensionsHaveWhatTheyHad() {
        for (height in listOf(0, 250, 360, 400, 480, 800)) {
            assertEquals(RailFoot(0, railExtensionSlots(height.dp)), foot(height.dp, panels = 0, extensions = 4))
        }
    }

    @Test
    fun aLaptopsWindow_hasRoomForFivePanelsAndFourExtensions() {
        assertEquals(RailFoot(6, 4), foot(800.dp, panels = 6, extensions = 4))
        assertEquals("The extensions go into their menu first", RailFoot(9, 1), foot(800.dp, panels = 9, extensions = 4))
        assertEquals(9, foot(800.dp, panels = 9, extensions = 0).panels)
    }

    @Test
    fun aLowWindow_hasOneButtonForEach_andThenNoneForThePanels() {
        assertEquals("A phone on its side", RailFoot(1, 1), foot(360.dp, panels = 3, extensions = 4))
        assertEquals(2, foot(360.dp, panels = 3, extensions = 0).panels)
        assertEquals("With the keyboard up", RailFoot(0, 1), foot(200.dp, panels = 3, extensions = 4))
        assertEquals(RailFoot(0, 1), foot(0.dp, panels = 3, extensions = 0))
        assertEquals(RailFoot(9, MAX_RAIL_EXTENSIONS), foot(Dp.Infinity, panels = 9, extensions = 9))
    }

    @Test
    fun theButtonToAddOne_isThereWithTheFirstPanel_andWhileThereIsRoom() {
        val panels = List(WebPanels.MAX_PANELS) { WebPanel("$it", "https://$it.example/", "Panel $it") }
        assertEquals(0, WebPanels().buttons)
        assertEquals(2, WebPanels(all = panels.take(1)).buttons)
        assertEquals(8, WebPanels(all = panels.take(7)).buttons)
        assertEquals(8, WebPanels(all = panels).buttons)
    }
}
