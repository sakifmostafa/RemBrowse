package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.Languages
import com.rembrowser.rembrowse.viewmodel.TranslateButton
import com.rembrowser.rembrowse.viewmodel.TranslationUiState
import com.rembrowser.rembrowse.viewmodel.TranslationViewModel
import kotlinx.coroutines.delay

/** What the Translate page dialog and Settings → Translation can do. */
class TranslationActions(
    val onSetFrom: (String) -> Unit = {},
    val onSetTo: (String) -> Unit = {},
    val onTranslate: (meteredIsFine: Boolean) -> Unit = {},
    val onDeclineMetered: () -> Unit = {},
    val onShowOriginal: (tabId: String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCloseDialog: () -> Unit = {},
    val onSetOffer: (Boolean) -> Unit = {},
    val onSetNeverSite: (site: String, never: Boolean) -> Unit = { _, _ -> },
    val onSetNeverLanguage: (code: String, never: Boolean) -> Unit = { _, _ -> },
    val onLoadDownloaded: (evenIfFetched: Boolean) -> Unit = {},
    val onRemoveDownloaded: (code: String) -> Unit = {},
    val onRemoveAllDownloaded: () -> Unit = {}
)

/** The quiet button at the end of the address bar, for a page in another language or a translated one. */
@Composable
internal fun AddressTranslateButton(button: TranslateButton, size: Dp, onClick: () -> Unit) {
    RemIconButton(
        icon = Icons.Outlined.Translate,
        label = when (button) {
            TranslateButton.TRANSLATING -> "Translating this page"
            TranslateButton.TRANSLATED -> "This page is translated"
            else -> "Translate this page"
        },
        onClick = onClick,
        size = size,
        iconSize = 20.dp,
        selected = button == TranslateButton.TRANSLATED,
        tint = if (button == TranslateButton.OFFER) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.primary
        },
        modifier = Modifier.testTag("translate_button")
    )
}

/** Translate page: from and to which language, what that downloads, and how it goes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TranslateDialog(state: TranslationUiState, actions: TranslationActions) {
    val dialog = state.dialog ?: return
    val colors = MaterialTheme.colorScheme
    val tab = state.tabs[dialog.tabId]
    val isTranslating = tab?.isTranslating == true
    val shown = tab?.page?.shown
    val languages = state.languages

    RemDialog(title = "Translate page", onDismiss = actions.onCloseDialog, maxWidth = 440.dp, testTag = "translate_dialog") {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (languages != null) {
                LanguageField("From", dialog.from, languages.from, !isTranslating, "translate_from", actions.onSetFrom)
                LanguageField("To", dialog.to, languages.to, !isTranslating, "translate_to", actions.onSetTo)
            }

            val bytes = dialog.downloadBytes
            val status = when {
                dialog.error != null -> null
                isTranslating && tab?.isSlow == true -> TranslationViewModel.SLOW_DOWNLOAD
                isTranslating && tab?.page?.isEngineReady != true && tab?.downloads == true -> "Downloading the languages. This can take a while."
                isTranslating -> "Translating…"
                tab?.foundNothing == true && dialog.pair == tab.page.requested -> TranslationViewModel.NOTHING_TO_TRANSLATE
                tab?.neverReady == true && dialog.pair == tab.page.requested -> TranslationViewModel.NEVER_READY
                languages == null -> "Loading the list of languages…"
                shown != null && shown == dialog.pair -> "This page is translated."
                dialog.from == null -> "Choose the language of this page."
                dialog.to == null -> "Choose a language to translate into."
                dialog.asksAboutMetered && bytes != null ->
                    "You may be charged for data on this connection. Download ${TranslationViewModel.sizeLabel(bytes)} now?"
                bytes == null -> "Checking what has to be downloaded…"
                bytes == 0L -> "These languages are already on this device."
                else -> "Downloads ${TranslationViewModel.sizeLabel(bytes)} first. The files stay on this device."
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            ) {
                if (isTranslating || (languages == null && dialog.error == null)) {
                    RemLoadingIndicator(modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                } else if (dialog.error != null) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = "Error", tint = colors.error, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text(
                    text = dialog.error ?: status.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (dialog.error != null) colors.error else colors.onSurface,
                    modifier = Modifier.testTag("translate_status")
                )
            }
            Text(
                text = "Pages are translated on this device. Their text isn't sent anywhere.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth()
            ) {
                when {
                    dialog.asksAboutMetered -> {
                        TextButton(onClick = actions.onDeclineMetered, modifier = Modifier.testTag("translate_not_now")) { Text("Not now") }
                        PrimaryDialogButton("Download", modifier = Modifier.testTag("translate_download")) { actions.onTranslate(true) }
                    }
                    isTranslating -> RemOutlinedButton(
                        onClick = { actions.onShowOriginal(dialog.tabId) },
                        modifier = Modifier.testTag("translate_stop")
                    ) { Text("Stop") }
                    else -> {
                        if (shown != null) {
                            RemOutlinedButton(
                                onClick = { actions.onShowOriginal(dialog.tabId) },
                                modifier = Modifier.testTag("translate_original")
                            ) { Text("Show original") }
                        }
                        // The languages, or what they would download, didn't arrive
                        if (dialog.error != null && (languages == null || (dialog.pair != null && bytes == null))) {
                            PrimaryDialogButton("Try again", modifier = Modifier.testTag("translate_retry"), onClick = actions.onRetry)
                        } else {
                            PrimaryDialogButton(
                                label = "Translate",
                                enabled = dialog.pair != null && bytes != null && shown != dialog.pair,
                                modifier = Modifier.testTag("translate_start")
                            ) { actions.onTranslate(false) }
                        }
                    }
                }
            }

            val site = dialog.site
            val language = tab?.page?.language?.takeIf { tab.page.isSupported && !dialog.isPrivate }
            val count = listOfNotNull(site, language).size
            if (count > 0) {
                SettingsRows {
                    if (site != null) {
                        SwitchRow(
                            title = "Never translate this site",
                            description = "No button in the address bar on $site",
                            checked = site in state.settings.neverSites,
                            onCheckedChange = { actions.onSetNeverSite(site, it) },
                            testTag = "translate_never_site",
                            place = RowPlace(0, count)
                        )
                    }
                    if (language != null) {
                        SwitchRow(
                            title = "Never offer for ${Languages.name(language)}",
                            description = null,
                            checked = Languages.find(language, state.settings.neverLanguages) != null,
                            onCheckedChange = { actions.onSetNeverLanguage(language, it) },
                            testTag = "translate_never_language",
                            place = RowPlace(count - 1, count)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageField(
    label: String,
    selected: String?,
    codes: List<String>,
    enabled: Boolean,
    testTag: String,
    onSelect: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val anchor = remember { MenuAnchor() }
    val sorted = remember(codes) { codes.sortedBy { Languages.name(it) } }
    Box {
        Surface(
            onClick = { open = true },
            enabled = enabled,
            shape = MaterialTheme.shapes.small,
            color = colors.surface,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outline),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(anchor)
                .semantics { role = Role.DropdownList }
                .testTag(testTag)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(text = selected?.let(Languages::name) ?: "Choose a language", style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }
        RemDropdownMenu(expanded = open, onDismissRequest = { open = false }, anchor = anchor) {
            sorted.forEach { code ->
                RemSelectableMenuItem(
                    text = { Text(Languages.name(code)) },
                    selected = code == selected,
                    onClick = {
                        open = false
                        onSelect(code)
                    },
                    modifier = Modifier.testTag("${testTag}_$code")
                )
            }
        }
    }
}

/** A translation that went wrong after its dialog was closed. Leaves by itself after a few seconds. */
@Composable
internal fun TranslationNoticeBar(message: String?, onDismiss: () -> Unit) {
    if (message == null) return
    LaunchedEffect(message) {
        delay(TRANSLATION_NOTICE_MILLIS)
        onDismiss()
    }
    NoticeSnackbar(testTag = "translation_notice", dismissLabel = "Dismiss", onDismiss = onDismiss) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = "Error", modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = message, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private const val TRANSLATION_NOTICE_MILLIS = 6_000L
