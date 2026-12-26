package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.PageZoom
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.util.BrowserShortcut

/**
 * Minus, the level in percent, plus. [percent] is read out as it changes, as the page it changes
 * may be behind a menu. [tag] names the buttons and the level for tests.
 */
@Composable
internal fun ZoomStepper(
    percent: Int,
    onChange: (ZoomChange) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** The keys that do the same, for the tooltips; not where they would change something else. */
    showKeys: Boolean = false
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        RemIconButton(
            icon = Icons.Outlined.Remove,
            label = "Zoom out",
            shortcut = BrowserShortcut.ZOOM_OUT.takeIf { showKeys },
            enabled = enabled && percent > PageZoom.LEVELS.first(),
            onClick = { onChange(ZoomChange.SMALLER) },
            modifier = Modifier.testTag("${tag}_out")
        )
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = 44.dp)
                .semantics {
                    contentDescription = "Zoom $percent%"
                    liveRegion = LiveRegionMode.Polite
                }
                .testTag("${tag}_level")
        )
        RemIconButton(
            icon = Icons.Outlined.Add,
            label = "Zoom in",
            shortcut = BrowserShortcut.ZOOM_IN.takeIf { showKeys },
            enabled = enabled && percent < PageZoom.LEVELS.last(),
            onClick = { onChange(ZoomChange.LARGER) },
            modifier = Modifier.testTag("${tag}_in")
        )
    }
}

/** The default for all sites, in Settings > Appearance. */
@Composable
internal fun DefaultZoomRow(percent: Int, onChange: (Int) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("setting_page_zoom")
    ) {
        Text(
            text = "Zoom for all sites",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        ZoomStepper(
            percent = percent,
            onChange = { change ->
                onChange(if (change == ZoomChange.LARGER) PageZoom.larger(percent) else PageZoom.smaller(percent))
            },
            tag = "default_zoom"
        )
    }
}
