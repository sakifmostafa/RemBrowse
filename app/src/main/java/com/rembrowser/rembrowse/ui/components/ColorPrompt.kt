package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.PageColor
import kotlin.math.roundToInt

/** Offered when the page names no colours of its own. */
private val USUAL_COLORS = listOf(
    0x000000 to "Black",
    0x808080 to "Gray",
    0xFFFFFF to "White",
    0x8B5A2B to "Brown",
    0xE53935 to "Red",
    0xFB8C00 to "Orange",
    0xFDD835 to "Yellow",
    0x43A047 to "Green",
    0x00897B to "Teal",
    0x1E88E5 to "Blue",
    0x8E24AA to "Purple",
    0xD81B60 to "Pink"
)

/** A page can name any number of colours; more than this is no longer a choice, but a wall. */
private const val MOST_SUGGESTIONS = 60

private val PageColor.color: Color get() = Color(0xFF000000 or rgb.toLong())

/**
 * The question behind a page's colour field (`<input type="color">`): the page's own colours or
 * the usual ones, the exact value to type or paste, and three sliders. [onChosen] gets `#rrggbb`.
 */
@Composable
internal fun ColorPromptDialog(value: String?, suggestions: List<String>, onChosen: (String) -> Unit, onDismiss: () -> Unit) {
    var color by remember { mutableStateOf(PageColor.parse(value) ?: PageColor.of(0)) }
    var typed by remember { mutableStateOf(color.fieldValue) }
    val readable = PageColor.parse(typed) != null
    fun choose(chosen: PageColor) {
        color = chosen
        typed = chosen.fieldValue
    }
    val swatches = remember(suggestions) {
        suggestions.mapNotNull(PageColor::parse).map { it.rgb }.distinct().take(MOST_SUGGESTIONS)
            .map { it to PageColor.fieldValueOf(it) }
            .ifEmpty { USUAL_COLORS }
    }
    val submit = { if (readable) onChosen(color.fieldValue) }
    RemDialog(title = "Choose a color", onDismiss = onDismiss, maxWidth = 360.dp, testTag = "color_prompt") {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            FlowRow(modifier = Modifier.selectableGroup()) {
                swatches.forEach { (rgb, name) ->
                    ColorSwatch(PageColor.of(rgb), name, selected = readable && color.rgb == rgb) { choose(PageColor.of(rgb)) }
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(color.color)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                )
                Spacer(modifier = Modifier.width(12.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { text ->
                        typed = text.trim().take(7)
                        PageColor.parse(typed)?.let { color = it }
                    },
                    label = { Text("Hex value") },
                    singleLine = true,
                    isError = !readable,
                    supportingText = if (readable) null else ({ Text("Six digits, such as #1e88e5") }),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.weight(1f).testTag("color_prompt_hex")
                )
            }
            ColorSlider(
                name = "Hue",
                value = color.hue,
                end = 360f,
                shown = "${color.hue.roundToInt()}°",
                track = (0..6).map { PageColor(it * 60f, 1f, 1f).color }
            ) { choose(color.copy(hue = it)) }
            ColorSlider(
                name = "Saturation",
                value = color.saturation,
                end = 1f,
                shown = "${(color.saturation * 100).roundToInt()}%",
                track = listOf(color.copy(saturation = 0f).color, color.copy(saturation = 1f).color)
            ) { choose(color.copy(saturation = it)) }
            ColorSlider(
                name = "Brightness",
                value = color.brightness,
                end = 1f,
                shown = "${(color.brightness * 100).roundToInt()}%",
                track = listOf(Color.Black, color.copy(brightness = 1f).color)
            ) { choose(color.copy(brightness = it)) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(modifier = Modifier.width(8.dp))
            PrimaryDialogButton("OK", enabled = readable, onClick = submit)
        }
    }
}

/** One colour to choose, marked by a ring as in Settings → Theme color, so not by its hue alone. */
@Composable
private fun ColorSwatch(color: PageColor, name: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(48.dp)
            .padding(4.dp)
            .keyboardFocusRing(CircleShape)
            .clip(CircleShape)
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = ringOutsideRipple(),
                role = Role.RadioButton,
                onClick = onClick
            )
            .then(if (selected) Modifier.border(2.dp, colors.onSurface, CircleShape) else Modifier)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(color.color)
                // Or white would be lost on a light dialog, and black on a dark one
                .border(1.dp, colors.outline, CircleShape)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorSlider(
    name: String,
    value: Float,
    end: Float,
    shown: String,
    track: List<Color>,
    onChange: (Float) -> Unit
) {
    val outline = MaterialTheme.colorScheme.outline
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) track.reversed() else track
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(text = name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Text(
            text = shown,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    // As Material's own slider does it for a plain value, which takes no track of one's own
    val state = remember(end) { SliderState(value, trackRange = 0f..end) }
    state.value = value
    Slider(
        state = state,
        onValueChange = onChange,
        track = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(towardsEnd))
                    .border(1.dp, outline, CircleShape)
            )
        },
        modifier = Modifier
            .semantics {
                contentDescription = name
                stateDescription = shown
            }
            .testTag("color_prompt_${name.lowercase()}")
    )
}
