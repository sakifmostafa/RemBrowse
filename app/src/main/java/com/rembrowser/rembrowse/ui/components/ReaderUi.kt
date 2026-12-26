package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ChromeReaderMode
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ReaderFont
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.ReaderTheme
import com.rembrowser.rembrowse.model.ReaderWidth
import com.rembrowser.rembrowse.ui.theme.screenSizeDp
import com.rembrowser.rembrowse.util.BrowserShortcut
import kotlinx.coroutines.delay

/** The address bar's button for the reader view, shown on articles. */
@Composable
internal fun ReaderButton(state: ReaderState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val open = state == ReaderState.OPEN
    RemIconButton(
        icon = Icons.AutoMirrored.Outlined.ChromeReaderMode,
        label = if (open) "Close reader view" else "Reader view",
        shortcut = BrowserShortcut.READER_VIEW,
        onClick = onClick,
        enabled = state != ReaderState.OPENING,
        tint = if (open) MaterialTheme.colorScheme.primary else Color.Unspecified,
        modifier = modifier.testTag("reader_button")
    )
}

/**
 * Over the corner of a pane showing an article in the reader: how it looks, and close. They are
 * the app's and not the page's, so a page can neither press them nor imitate what they change.
 */
@Composable
fun BoxScope.ReaderControlsOverlay(
    tab: BrowserTab,
    style: ReaderStyle,
    /** A window no column width would make a difference in: the article fills it. */
    compact: Boolean,
    onStyleChange: (ReaderStyle) -> Unit,
    onClose: () -> Unit
) {
    if (!tab.showsReader) return
    val colors = MaterialTheme.colorScheme
    var showStyle by remember(tab.id) { mutableStateOf(false) }
    Box(modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
        Surface(
            shape = CircleShape,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 4.dp,
            modifier = Modifier.testTag("reader_controls")
        ) {
            Row(modifier = Modifier.padding(horizontal = 4.dp)) {
                RemIconButton(
                    icon = Icons.Outlined.FormatSize,
                    label = "Text and colours",
                    onClick = { showStyle = true },
                    selected = showStyle,
                    modifier = Modifier.testTag("reader_style")
                )
                RemIconButton(
                    icon = Icons.Outlined.Close,
                    label = "Close reader view",
                    onClick = onClose,
                    modifier = Modifier.testTag("reader_close")
                )
            }
        }
        if (showStyle) {
            // Just above the buttons, in line with their end; the panel has room around it for its shadow
            val offset = with(LocalDensity.current) { IntOffset(PanelShadowRoom.roundToPx(), -48.dp.roundToPx()) }
            Popup(
                alignment = Alignment.BottomEnd,
                offset = offset,
                onDismissRequest = { showStyle = false },
                properties = PopupProperties(focusable = true)
            ) {
                ReaderStylePanel(style = style, compact = compact, onStyleChange = onStyleChange)
            }
        }
    }
}

@Composable
internal fun ReaderStylePanel(style: ReaderStyle, compact: Boolean, onStyleChange: (ReaderStyle) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 8.dp,
        modifier = Modifier.padding(PanelShadowRoom).widthIn(max = 336.dp).testTag("reader_style_panel")
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = screenSizeDp().height * 0.7f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Text size", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                RemIconButton(
                    icon = Icons.Outlined.TextDecrease,
                    label = "Smaller text",
                    enabled = style.size > ReaderStyle.SIZES.first(),
                    onClick = { onStyleChange(style.smaller()) },
                    modifier = Modifier.testTag("reader_smaller")
                )
                Text(
                    text = "${style.size}",
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(min = 32.dp)
                        .semantics {
                            contentDescription = "Text size ${style.size}"
                            liveRegion = LiveRegionMode.Polite
                        }
                )
                RemIconButton(
                    icon = Icons.Outlined.TextIncrease,
                    label = "Larger text",
                    enabled = style.size < ReaderStyle.SIZES.last(),
                    onClick = { onStyleChange(style.larger()) },
                    modifier = Modifier.testTag("reader_larger")
                )
            }
            Choice("Font", ReaderFont.entries, style.font, { onStyleChange(style.copy(font = it)) }) {
                when (it) {
                    ReaderFont.SERIF -> "Serif"
                    ReaderFont.SANS -> "Sans"
                }
            }
            if (!compact) {
                Choice("Width", ReaderWidth.entries, style.width, { onStyleChange(style.copy(width = it)) }) {
                    when (it) {
                        ReaderWidth.NARROW -> "Narrow"
                        ReaderWidth.NORMAL -> "Normal"
                        ReaderWidth.WIDE -> "Wide"
                    }
                }
            }
            Choice("Colours", ReaderTheme.entries, style.theme, { onStyleChange(style.copy(theme = it)) }) {
                when (it) {
                    ReaderTheme.AUTO -> "Auto"
                    ReaderTheme.LIGHT -> "Light"
                    ReaderTheme.SEPIA -> "Sepia"
                    ReaderTheme.DARK -> "Dark"
                }
            }
        }
    }
}

@Composable
private fun <T : Enum<T>> Choice(name: String, options: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() }
        )
        ConnectedChoiceGroup(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            testTag = { "reader_${it.name.lowercase()}" }
        )
    }
}

/** Says that a page had no article to show after all, for a few seconds; [failure] counts the times. */
@Composable
fun ReaderFailureBar(failure: Long?, onDismiss: () -> Unit) {
    if (failure == null) return
    LaunchedEffect(failure) {
        delay(READER_NOTICE_MILLIS)
        onDismiss()
    }
    NoticeSnackbar(testTag = "reader_notice", dismissLabel = "Dismiss", onDismiss = onDismiss) {
        Text("No article found on this page")
    }
}

private val PanelShadowRoom = 8.dp

private const val READER_NOTICE_MILLIS = 5_000L
