package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.Languages
import com.rembrowser.rembrowse.util.ByteSizes
import com.rembrowser.rembrowse.viewmodel.DownloadedLanguages
import com.rembrowser.rembrowse.viewmodel.TranslationUiState

/** Settings → Translation: whether to offer it, the languages on the device, and what never to offer. */
@Composable
fun TranslationSettingsSection(state: TranslationUiState, actions: TranslationActions) {
    // Again when offering is turned on or off: that decides whether they may be looked up
    LaunchedEffect(state.settings.offer) { actions.onLoadDownloaded(false) }
    val settings = state.settings

    Quiet(
        "Pages are translated on this device and their text isn't sent anywhere. " +
            "A language's files come from Mozilla's servers when you first translate it, " +
            "and the translator itself (about 1 MB) with the first of them."
    )
    Spacer(modifier = Modifier.height(8.dp))
    Quiet(
        "To find pages to offer, RemBrowse gets the list of languages from Mozilla too. " +
            "With the offer turned off, it does so only when you open Translate page. " +
            "Once the list is on this device, the browser engine checks it for changes about once a day. " +
            "When Mozilla has improved a language you have downloaded, the engine may replace its files then, " +
            "without asking and on any connection. Remove a language to stop that."
    )
    if (state.isSupported == false) {
        Spacer(modifier = Modifier.height(12.dp))
        Text("This device can't translate pages.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("translation_unsupported"))
        return
    }
    Spacer(modifier = Modifier.height(20.dp))
    SwitchRow(
        title = "Offer to translate pages",
        description = "Shows a button in the address bar for pages in another language",
        checked = settings.offer,
        onCheckedChange = actions.onSetOffer,
        testTag = "translation_offer"
    )

    Group("Downloaded languages") {
        when (val downloaded = state.downloaded) {
            DownloadedLanguages.Loading -> Quiet("Looking…")
            DownloadedLanguages.NotAsked -> {
                Quiet("Listing them gets the list of languages from Mozilla.")
                TextButton(onClick = { actions.onLoadDownloaded(true) }, modifier = Modifier.testTag("translation_list")) {
                    Text("List languages")
                }
            }
            is DownloadedLanguages.Failed -> {
                Text(
                    text = downloaded.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("translation_downloaded_error")
                )
                TextButton(onClick = { actions.onLoadDownloaded(true) }, modifier = Modifier.testTag("translation_downloaded_retry")) {
                    Text("Try again")
                }
            }
            is DownloadedLanguages.Ready -> DownloadedList(downloaded, enabled = !state.isRemoving, actions = actions)
        }
    }

    Group("Languages never offered") {
        val languages = settings.neverLanguages.sortedBy { Languages.name(it) }
        if (languages.isEmpty()) {
            Quiet("None. You can add one from Translate page.")
        } else {
            RemovableRows(languages, name = { Languages.name(it) }, removeLabel = { "Offer ${Languages.name(it)} again" }, tag = "translation_language") {
                actions.onSetNeverLanguage(it, false)
            }
        }
    }

    Group("Sites never translated") {
        val sites = settings.neverSites.sorted()
        if (sites.isEmpty()) {
            Quiet("None. You can add one from Translate page.")
        } else {
            RemovableRows(sites, name = { it }, removeLabel = { "Offer on $it again" }, tag = "translation_site") {
                actions.onSetNeverSite(it, false)
            }
        }
    }
}

@Composable
private fun DownloadedList(downloaded: DownloadedLanguages.Ready, enabled: Boolean, actions: TranslationActions) {
    var removingAll by rememberSaveable { mutableStateOf(false) }
    val sizes = downloaded.languages.associate { it.code to it.bytes }
    if (sizes.isEmpty()) return Quiet("None yet.")
    RemovableRows(
        items = downloaded.languages.map { it.code },
        name = { Languages.name(it) },
        detail = { ByteSizes.format(sizes.getValue(it)) },
        icon = Icons.Outlined.Delete,
        removeLabel = { "Remove ${Languages.name(it)}" },
        enabled = enabled,
        tag = "translation_downloaded",
        onRemove = actions.onRemoveDownloaded
    )
    if (sizes.size > 1) {
        TextButton(onClick = { removingAll = true }, enabled = enabled, modifier = Modifier.testTag("translation_remove_all")) {
            Text("Remove all")
        }
    }
    if (removingAll) {
        AlertDialog(
            onDismissRequest = { removingAll = false },
            title = { Text("Remove all languages?") },
            text = { Text("This frees ${ByteSizes.format(sizes.values.sum())}. A language is downloaded again when you next translate it.") },
            confirmButton = {
                PrimaryDialogButton("Remove all", modifier = Modifier.testTag("translation_remove_all_confirm")) {
                    removingAll = false
                    actions.onRemoveAllDownloaded()
                }
            },
            dismissButton = { TextButton(onClick = { removingAll = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupTitle(title)
        content()
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RemovableRows(
    items: List<String>,
    name: (String) -> String,
    removeLabel: (String) -> String,
    tag: String,
    detail: (String) -> String? = { null },
    icon: ImageVector = Icons.Outlined.Close,
    enabled: Boolean = true,
    onRemove: (String) -> Unit
) {
    ListCard {
        Column {
            items.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp)
                ) {
                    Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(text = name(item), style = MaterialTheme.typography.bodyLarge)
                        detail(item)?.let { Quiet(it) }
                    }
                    RemIconButton(
                        icon = icon,
                        label = removeLabel(item),
                        onClick = { onRemove(item) },
                        enabled = enabled,
                        size = 48.dp,
                        iconSize = 20.dp,
                        modifier = Modifier.testTag("${tag}_remove_$item")
                    )
                }
            }
        }
    }
}
