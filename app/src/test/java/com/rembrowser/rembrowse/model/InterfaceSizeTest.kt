package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.ui.components.interfaceSizeCommands
import com.rembrowser.rembrowse.ui.components.interfaceSizeNotice
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The steps of the interface's size, and how many of them a window has room for. */
class InterfaceSizeTest {

    @Test
    fun steps_goUpAndDownAndStopAtTheEnds() {
        assertEquals(listOf(80, 90, 100, 110, 125, 150), InterfaceSize.STEPS)
        assertEquals(110, InterfaceSize.larger(100))
        assertEquals(90, InterfaceSize.smaller(100))
        assertEquals(150, InterfaceSize.larger(150))
        assertEquals(80, InterfaceSize.smaller(80))
        assertEquals(125, InterfaceSize.stepOrNull(125))
        assertNull(InterfaceSize.stepOrNull(120))
        assertNull(InterfaceSize.stepOrNull(0))
    }

    @Test
    fun everyWindow_keeps320dpForAnEnlargedInterface() {
        for (width in 100..2000) for (chosen in InterfaceSize.STEPS) {
            val used = InterfaceSize.inForce(chosen, width)
            assertTrue("$chosen at $width dp became $used", used <= chosen)
            assertTrue("$used leaves ${width * 100 / used} of $width dp", used <= 100 || width * 100 >= 320 * used)
            // Not less than there is room for
            val next = InterfaceSize.larger(used)
            assertTrue("$chosen at $width dp could be $next", used == chosen || width * 100 < 320 * next)
        }
    }

    @Test
    fun theStandardSizeAndTheSmallerOnes_fitEveryWindow() {
        for (chosen in listOf(80, 90, 100)) assertEquals(chosen, InterfaceSize.inForce(chosen, 200))
        assertEquals(100, InterfaceSize.inForce(150, 351))
        assertEquals(110, InterfaceSize.inForce(150, 352))
        assertEquals(125, InterfaceSize.inForce(150, 400))
        assertEquals(150, InterfaceSize.inForce(150, 480))
    }

    @Test
    fun theSettingSaysWhatDoesNotFit() {
        assertNull(interfaceSizeNotice(chosen = 100, narrowerSide = 800))
        assertNull(interfaceSizeNotice(chosen = 150, narrowerSide = 480))
        assertEquals("Sizes above 110% don't fit in this window.", interfaceSizeNotice(chosen = 100, narrowerSide = 360))
        assertEquals("150% doesn't fit in this window, so 110% is used here.", interfaceSizeNotice(chosen = 150, narrowerSide = 360))
        assertEquals("110% doesn't fit in this window, so 100% is used here.", interfaceSizeNotice(chosen = 110, narrowerSide = 320))
    }

    @Test
    fun thePalette_offersOnlyWhatChangesSomething() {
        val asked = mutableListOf<Int>()
        fun commands(chosen: Int, narrowerSide: Int) = interfaceSizeCommands(chosen, narrowerSide, asked::add)

        val usual = commands(100, 800)
        assertEquals(listOf("Interface larger", "Interface smaller"), usual.map { it.label })
        usual.forEach { it.action() }
        assertEquals(listOf(110, 90), asked)

        assertEquals(listOf("Interface smaller", "Interface size 100%"), commands(150, 800).map { it.label })
        assertEquals(listOf("Interface larger", "Interface size 100%"), commands(80, 800).map { it.label })
        // 125% and 150% don't fit a phone
        assertEquals(listOf("Interface smaller", "Interface size 100%"), commands(110, 360).map { it.label })

        // Smaller than what is seen, not than what is chosen
        asked.clear()
        commands(150, 360).first().action()
        assertEquals(listOf(100), asked)
        assertTrue("Enter on a typed word never runs them", commands(125, 800).none { it.promotable })
    }

    @Test
    fun theSetting_takesOnlySizesThereAre_isSavedAtOnce_andLeavesThePagesAlone() {
        val engine = FakeBrowserEngine()
        val repository = FakeBrowserStateRepository()
        val browser = BrowserViewModel(engine, repository)
        val zoom = engine.pageZoom
        browser.setInterfaceSize(125)
        assertEquals(125, repository.storedState.settings.interfaceSize)
        for (none in listOf(0, 99, 200, -100)) browser.setInterfaceSize(none)
        assertEquals(125, browser.uiState.value.settings.interfaceSize)
        assertEquals("Pages keep their zoom", 100, browser.uiState.value.settings.pageZoom)
        assertEquals(zoom, engine.pageZoom)
        // The next start has it from the first picture on
        assertEquals(125, BrowserViewModel(FakeBrowserEngine(), repository).uiState.value.settings.interfaceSize)
    }

    /**
     * Compose's BoxWithConstraints keeps the sizes in dp from before a change of the interface's
     * size, and Material's AlertDialog cuts off what a low window has no room for.
     */
    @Test
    fun whatALibraryGetsWrong_isImportedOnlyWhereItIsPutRight() {
        val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()
        for ((theirs, own) in listOf(
            "androidx.compose.foundation.layout.BoxWithConstraints" to "BoxWithConstraints.kt",
            "androidx.compose.material3.AlertDialog" to "AlertDialog.kt"
        )) {
            val importedIn = sources.filter { file -> file.useLines { lines -> lines.any { it == "import $theirs" || it.startsWith("import $theirs as ") } } }
            assertEquals("All others should use ui/components/$own", listOf(own), importedIn.map { it.name })
        }
    }
}
