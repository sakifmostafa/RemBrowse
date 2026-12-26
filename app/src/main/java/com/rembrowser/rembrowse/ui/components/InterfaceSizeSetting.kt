package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.InterfaceSize
import com.rembrowser.rembrowse.narrowerSideDp
import com.rembrowser.rembrowse.util.unscaled

/**
 * The size of RemBrowse's own interface, in Settings > Appearance. Every size is a button of its
 * own rather than a step away behind minus and plus: each press moves everything, the button
 * pressed included, and from any size one press leads back to 100%.
 *
 * The sizes the window has no room for can't be pressed, and a line says why. A size chosen in a
 * larger window stays the chosen one, and the line then says which is used meanwhile.
 */
@Composable
internal fun InterfaceSizeChoice(chosen: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val narrowerSide = windowNarrowerSideDp()
    val keyboard = rememberKeyboardPlace()
    Column(modifier = modifier) {
        ConnectedChoiceGroup(
            options = InterfaceSize.STEPS,
            selected = chosen,
            onSelect = onChange,
            label = { "$it%" },
            testTag = { "interface_size_$it" },
            modifier = Modifier.testTag("setting_interface_size").onFocusChanged { keyboard.isHere = it.hasFocus },
            enabled = { it == chosen || InterfaceSize.fits(it, narrowerSide) },
            optionModifier = { if (it == chosen) Modifier.focusRequester(keyboard.chosen) else Modifier }
        )
        interfaceSizeNotice(chosen, narrowerSide)?.let { notice ->
            Text(
                text = notice,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp).testTag("interface_size_notice")
            )
        }
    }
}

/** Whether the keyboard's focus is on one of the sizes, and the way to give it to the chosen one. */
private class KeyboardPlace {
    var isHere = false
    val chosen = FocusRequester()
}

/**
 * Keeps the keyboard on the sizes when one is chosen with it. In another size they may take one
 * line instead of two, or the page another form: the buttons are then new ones, and the focus
 * would be gone with the one just pressed.
 */
@Composable
private fun rememberKeyboardPlace(): KeyboardPlace {
    val density = LocalDensity.current.density
    val place = remember { KeyboardPlace() }
    // Asked while the buttons are still the old ones
    val wasHere = remember(density) { place.isHere }
    LaunchedEffect(density) {
        if (!wasHere) return@LaunchedEffect
        // Once the new ones are laid out
        withFrameNanos { }
        if (!place.isHere) place.chosen.requestFocus()
    }
    return place
}

/** What a window [narrowerSide] dp across has to say to [chosen] and the sizes above it, or null with room for all. */
internal fun interfaceSizeNotice(chosen: Int, narrowerSide: Int): String? {
    val used = InterfaceSize.inForce(chosen, narrowerSide)
    val largest = InterfaceSize.STEPS.last { InterfaceSize.fits(it, narrowerSide) }
    return when {
        used != chosen -> "$chosen% doesn't fit in this window, so $used% is used here."
        largest != InterfaceSize.STEPS.last() -> "Sizes above $largest% don't fit in this window."
        else -> null
    }
}

/** The window's narrower side in the screen's own dp, which decides the sizes there is room for. */
@Composable
internal fun windowNarrowerSideDp(): Int {
    // The interface's own configuration, which changes with every change of the window
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val own = context.unscaled
    return (if (own === context) configuration else own.resources.configuration).narrowerSideDp
}

/**
 * The palette's commands for the interface's size, one step from the size in use, and only those
 * that would change something. Not found under "zoom", which is what pages have, and never put
 * first: Enter on a typed word must not make everything larger.
 */
internal fun interfaceSizeCommands(chosen: Int, narrowerSide: Int, onChange: (Int) -> Unit): List<PaletteCommand> {
    val used = InterfaceSize.inForce(chosen, narrowerSide)
    val larger = InterfaceSize.larger(used)
    val smaller = InterfaceSize.smaller(used)
    return listOfNotNull(
        PaletteCommand("interface_larger", "Interface larger", Icons.Outlined.OpenInFull, promotable = false) {
            onChange(larger)
        }.takeIf { larger != used && InterfaceSize.fits(larger, narrowerSide) },
        PaletteCommand("interface_smaller", "Interface smaller", Icons.Outlined.CloseFullscreen, promotable = false) {
            onChange(smaller)
        }.takeIf { smaller != used },
        PaletteCommand("interface_standard", "Interface size 100%", Icons.Outlined.FormatSize, promotable = false) {
            onChange(InterfaceSize.STANDARD)
        }.takeIf { chosen != InterfaceSize.STANDARD }
    )
}
