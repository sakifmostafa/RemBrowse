package com.rembrowser.rembrowse.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.ui.theme.RemDimens

/**
 * The web panels as rows of a menu, where they have no icons: the one on show is ticked, and a
 * choice shows a panel or puts it away. The row to add another comes last, while there is room.
 */
@Composable
internal fun WebPanelMenuItems(
    panels: WebPanels,
    sounds: Map<String, TabSound>,
    onToggle: (panelId: String) -> Unit,
    onAdd: () -> Unit,
    listed: List<WebPanel> = panels.all
) {
    listed.forEach { panel ->
        val news = panels.newsOf(panel.id)
        val sound = sounds[panel.id]
        val signs: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (news != null) NewsBadge(news, Modifier.semantics { contentDescription = newsLabel(news) })
                if (sound != null) TabSoundIcon(sound)
            }
        }
        RemCheckableMenuItem(
            text = { Text(panel.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            checked = panel.id == panels.shownId,
            onCheckedChange = { onToggle(panel.id) },
            leadingIcon = { SiteIcon(url = panel.address, title = panel.name) },
            hint = signs.takeIf { news != null || sound != null },
            modifier = Modifier.testTag("web_panel_item_${panel.id}")
        )
    }
    if (panels.hasRoom) {
        RemMenuItem(
            text = { Text("Add a panel") },
            onClick = onAdd,
            leadingIcon = { Icon(Icons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(RemDimens.IconSize)) },
            modifier = Modifier.testTag("web_panel_item_add")
        )
    }
}

/**
 * Asks for the address of a new web panel, with [address] there already, and what to call it. With a
 * keyboard at hand the address is selected, to be typed over; on a phone the on-screen keyboard only
 * comes up when there is none yet.
 */
@Composable
internal fun AddWebPanelDialog(
    address: String,
    /** False when what was typed is no web address. */
    onAdd: (address: String, name: String) -> Boolean,
    /** Enter was taken here: its release must not reach the page once the dialog is gone. */
    onEnterTaken: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    var typed by remember { mutableStateOf(TextFieldValue(address, if (hasKeyboard) TextRange(0, address.length) else TextRange.Zero)) }
    var name by remember { mutableStateOf("") }
    var isNoAddress by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val confirm = { if (onAdd(typed.text, name)) onDismiss() else isNoAddress = true }
    val byEnter = Modifier.onPreviewKeyEvent { event ->
        val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (isEnter && event.type == KeyEventType.KeyDown) {
            onEnterTaken()
            confirm()
        }
        isEnter
    }

    RemDialog(title = "Add a web panel", onDismiss = onDismiss, maxWidth = 440.dp, testTag = "add_panel_dialog") {
        AnswersInSight(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp), spacing = 12.dp, question = {
            // In here, as the field is made only once the room for it is known
            if (hasKeyboard || address.isEmpty()) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Text(text = "A panel keeps a site at hand, whatever page is open.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = typed,
                onValueChange = {
                    if (it.text != typed.text) isNoAddress = false
                    typed = it
                },
                label = { Text("Address") },
                isError = isNoAddress,
                supportingText = if (isNoAddress) { { Text("Enter a web address, such as example.com.") } } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).then(byEnter).testTag("add_panel_address")
            )
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= HomeScreenPage.MAX_NAME) name = it },
                label = { Text("Name (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier.fillMaxWidth().then(byEnter).testTag("add_panel_name")
            )
        }) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                PrimaryDialogButton(
                    label = "Add",
                    enabled = typed.text.isNotBlank(),
                    onClick = confirm,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("add_panel_confirm")
                )
            }
        }
    }
}
