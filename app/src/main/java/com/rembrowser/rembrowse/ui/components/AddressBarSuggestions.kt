package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.HistoryEntry

/** Most suggestion rows under the address bar, and in a narrow window. */
private const val MAX_ADDRESS_SUGGESTIONS = 8
private const val MAX_ADDRESS_SUGGESTIONS_COMPACT = 5

/** Fewest rows shown however little room there is: the open-or-search row and one more. */
private const val MIN_ADDRESS_SUGGESTIONS = 2

/** A suggestion row (48dp) with the space after it. */
private val SUGGESTION_ROW_PITCH = 50.dp

/** The list's padding, the gap above it and a margin under it. */
private val SUGGESTION_LIST_CHROME = 28.dp

/** Space kept between the list and the window's sides. */
private val SUGGESTION_GUTTER = 8.dp

/** The list is at least this wide (where the window allows), however narrow the address bar. */
private val MIN_SUGGESTION_WIDTH = 480.dp

/** Space between the address bar and the list. */
private val SUGGESTION_GAP = 4.dp

/**
 * The rows offered under the address bar for typed [text], ranked as Go to address ranks them
 * (see [buildPaletteResults]) but with addresses only: first the row that opens or searches for
 * the text, then the other open tabs that match, then matching pages from the history that are
 * not open. Commands and saved hosts are left out; they are a Ctrl+K or Ctrl+G away. Nothing
 * for blank text.
 */
internal fun addressBarSuggestions(
    text: String,
    tabs: List<BrowserTab>,
    activeTabId: String?,
    history: List<HistoryEntry>,
    onNavigate: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    limit: Int,
    otherWorkspaces: Map<String, String> = emptyMap()
): List<PaletteCommand> {
    if (text.isBlank() || limit <= 0) return emptyList()
    // "Switch to" the tab already on screen would do nothing
    val otherTabs = tabs.filter { it.id != activeTabId }
    return limitKeepingGoRow(
        buildPaletteResults(text, emptyList(), otherTabs, onNavigate, onSelectTab, history, emptyList(), otherWorkspaces),
        limit = limit
    )
}

/**
 * Where the highlight goes when an arrow key is pressed among [rowCount] rows: from none, Down
 * goes to the first row and Up to the last; past either end it goes back to none, the typed text
 * itself, as in desktop browsers. Null means no row is highlighted.
 */
internal fun moveSuggestionHighlight(current: Int?, rowCount: Int, down: Boolean): Int? {
    if (rowCount <= 0) return null
    return when {
        current == null || current !in 0 until rowCount -> if (down) 0 else rowCount - 1
        down -> (current + 1).takeIf { it < rowCount }
        else -> (current - 1).takeIf { it >= 0 }
    }
}

/**
 * How many rows fit in [roomBelow], the height between the address bar and the on-screen keyboard
 * (or the window's bottom): 8, or 5 in a narrow window, but never fewer than 2.
 */
internal fun addressSuggestionRowLimit(compact: Boolean, roomBelow: Dp): Int {
    val most = if (compact) MAX_ADDRESS_SUGGESTIONS_COMPACT else MAX_ADDRESS_SUGGESTIONS
    return ((roomBelow - SUGGESTION_LIST_CHROME) / SUGGESTION_ROW_PITCH).toInt().coerceIn(MIN_ADDRESS_SUGGESTIONS, most)
}

/**
 * How wide the list is: as wide as the address bar, but at least 480dp where the window has the
 * room (a phone's bar is narrow), and never wider than the window less a gutter on each side.
 */
internal fun addressSuggestionsWidth(barWidth: Dp, windowWidth: Dp): Dp {
    val most = (windowWidth - SUGGESTION_GUTTER * 2).coerceAtLeast(0.dp)
    return min(max(barWidth, min(most, MIN_SUGGESTION_WIDTH)), most)
}

/**
 * Where the list's left edge goes: under the address bar's left edge, moved left as far as needed
 * to keep the list inside the window, and never closer than [gutter] to either side.
 */
internal fun addressSuggestionsX(anchorLeft: Int, popupWidth: Int, windowWidth: Int, gutter: Int): Int {
    val rightmost = windowWidth - popupWidth - gutter
    // A list too wide for both gutters keeps to the window's left edge
    val leftmost = if (rightmost >= gutter) gutter else 0
    return anchorLeft.coerceIn(leftmost, maxOf(rightmost, leftmost))
}

/**
 * Puts the list just under the address bar, kept inside the window (see [addressSuggestionsX]).
 * The list is placed inside the bar's padding, so its left edge is moved back by [anchorInset] to
 * line up with the bar's own.
 */
private class BelowAnchor(private val density: Density, private val anchorInset: Dp) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = with(density) {
        IntOffset(
            x = addressSuggestionsX(anchorBounds.left - anchorInset.roundToPx(), popupContentSize.width, windowSize.width, SUGGESTION_GUTTER.roundToPx()),
            y = anchorBounds.bottom + SUGGESTION_GAP.roundToPx()
        )
    }
}

/**
 * The suggestions under the address bar, drawn as Go to address draws its rows. Placed in the
 * address bar's layout, which it opens under. It never takes focus, so the field keeps its caret,
 * selection and on-screen keyboard while it is open and the arrow keys and Enter reach the field.
 * It doesn't close by itself for a tap outside it: on a phone, every tap on the on-screen keyboard
 * counts as one, and the list would flicker with each letter. The bar closes it when the field loses
 * focus (a tap on the page), for a press anywhere else in the window ([AddressBarPresses]), and on Esc.
 */
@Composable
internal fun AddressBarSuggestionsPopup(
    rows: List<PaletteCommand>,
    highlighted: Int?,
    width: Dp,
    /** How far in from the address bar's left edge the layout it is placed in starts. */
    anchorInset: Dp,
    onRun: (PaletteCommand) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val position = remember(density, anchorInset) { BelowAnchor(density, anchorInset) }
    NotesItsGoing()
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier
                .width(width)
                .testTag("address_suggestions")
                .semantics { paneTitle = "Address suggestions" },
            shape = MaterialTheme.shapes.large,
            color = colors.surface,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.primaryContainer),
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                rows.forEachIndexed { index, row ->
                    PaletteRow(
                        command = row,
                        isHighlighted = index == highlighted,
                        focusable = false,
                        onClick = { onRun(row) }
                    )
                }
            }
        }
    }
}
