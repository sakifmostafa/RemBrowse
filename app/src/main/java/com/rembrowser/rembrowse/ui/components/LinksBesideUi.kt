package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Input
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.ui.theme.RemDimens

/** The sign for links that open in the pane beside, wherever that is offered or shown. */
internal val LinksBesideIcon: ImageVector = Icons.AutoMirrored.Outlined.Input

/** What it is called, wherever it is turned on or off. */
internal const val LINKS_BESIDE_LABEL = "Open links beside"

/** Whether [tab]'s pane is to say so. RemBrowse's own pages have no links to open. */
internal fun showsLinksBeside(tab: BrowserTab?): Boolean = tab != null && tab.opensLinksBeside && !tab.isInternalPage

/** In the address bar while the links of the page in the focused pane open beside it; ends that. */
@Composable
internal fun LinksBesideButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    RemIconButton(
        icon = LinksBesideIcon,
        label = "Stop opening links beside",
        onClick = onClick,
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.testTag("links_beside_button")
    )
}

/** The Split menu's row, for the [tab] in the focused pane. */
@Composable
internal fun LinksBesideMenuItem(tab: BrowserTab?, onToggle: () -> Unit) {
    val isOn = showsLinksBeside(tab)
    RemCheckableMenuItem(
        // Very large, the words would take the tick's place
        text = { Text(LINKS_BESIDE_LABEL, modifier = if (isOn) Modifier.leavingRoom(MenuTickRoom) else Modifier) },
        checked = isOn,
        onCheckedChange = { onToggle() },
        leadingIcon = { Icon(LinksBesideIcon, contentDescription = null, modifier = Modifier.size(RemDimens.IconSize)) },
        enabled = tab?.isInternalPage == false,
        modifier = Modifier.testTag("split_links_beside")
    )
}
