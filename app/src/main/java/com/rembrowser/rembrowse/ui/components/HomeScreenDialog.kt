package com.rembrowser.rembrowse.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.HomeScreenIcon
import com.rembrowser.rembrowse.HomeScreenShortcuts
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.HomeScreenResult
import com.rembrowser.rembrowse.util.UrlResolver
import kotlinx.coroutines.delay

/**
 * Asks what to call [page] on the Home screen, beside its picture there. For a page that is there
 * already it is the new name. With a keyboard at hand the name is selected, to be typed over; on a
 * phone the on-screen keyboard stays away until the name is tapped, as it is mostly right.
 */
@Composable
internal fun HomeScreenDialog(
    page: HomeScreenPage,
    homeScreen: HomeScreenShortcuts,
    onDone: (HomeScreenResult) -> Unit,
    /** Enter was taken here: its release must not reach the page once the dialog is gone. */
    onEnterTaken: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    val nameThere = remember(page) { homeScreen.nameOf(page) }
    var field by remember(page) {
        val first = nameThere ?: page.name
        // A long name shows the end of what is selected: on a phone, where nothing is, its start
        mutableStateOf(TextFieldValue(first, if (hasKeyboard) TextRange(0, first.length) else TextRange.Zero))
    }
    val icon by produceState<HomeScreenIcon?>(null, page) { value = homeScreen.iconFor(page) }
    // The name it was confirmed with. The icon may still be on its way then, and is waited for
    var confirmed by remember(page) { mutableStateOf<String?>(null) }
    LaunchedEffect(confirmed, icon) {
        onDone(homeScreen.put(page, confirmed ?: return@LaunchedEffect, icon ?: return@LaunchedEffect))
    }
    val name = HomeScreenPage.nameFrom(field.text)
    val confirm = { if (confirmed == null) confirmed = name }

    val nameFocus = remember { FocusRequester() }

    RemDialog(title = "Add to Home screen", onDismiss = onDismiss, maxWidth = 440.dp, testTag = "home_screen_dialog") {
        AnswersInSight(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp), spacing = 12.dp, question = {
            // In here, as the field is made only once the room for it is known
            if (hasKeyboard) LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }
            Row {
                // Level with the field, which leaves room for its label on top
                HomeScreenPicture(icon, Modifier.padding(top = 8.dp))
                Spacer(modifier = Modifier.width(16.dp))
                OutlinedTextField(
                    value = field,
                    onValueChange = { if (it.text.length <= HomeScreenPage.MAX_NAME) field = it },
                    label = { Text("Name") },
                    supportingText = {
                        Text(UrlResolver.toSiteDisplay(page.url).orEmpty(), maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    },
                    singleLine = true,
                    enabled = confirmed == null,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(nameFocus)
                        .onPreviewKeyEvent { event ->
                            val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                            if (isEnter && event.type == KeyEventType.KeyDown) {
                                onEnterTaken()
                                confirm()
                            }
                            isEnter
                        }
                        .testTag("home_screen_name")
                )
            }
            if (nameThere != null) {
                Text(
                    text = "This page is on your Home screen already. You can give it another name.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                PrimaryDialogButton(
                    label = if (nameThere != null) "Rename" else "Add",
                    enabled = name != null && confirmed == null,
                    onClick = confirm,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_screen_confirm")
                )
            }
        }
    }
}

/** The page's picture in a circle, the shape that shows least of it. Empty until it is known. */
@Composable
private fun HomeScreenPicture(icon: HomeScreenIcon?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(PICTURE_SIZE)
            .clip(CircleShape)
            .background(colors.surfaceContainerHighest)
            // A white one would be lost on a white dialog
            .border(1.dp, colors.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Image(
                bitmap = remember(icon) { icon.bitmap.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.requiredSize(PICTURE_SIZE * HomeScreenIcon.SQUARE_DP / HomeScreenIcon.SHOWN_DP)
            )
        }
    }
}

private val PICTURE_SIZE = 56.dp

/**
 * What became of the page, where Android doesn't say so itself: it was renamed, or not added. Leaves
 * by itself after a few seconds.
 */
@Composable
internal fun HomeScreenNoticeBar(result: HomeScreenResult?, onDismiss: () -> Unit) {
    if (result == null || result == HomeScreenResult.ASKED) return
    LaunchedEffect(result) {
        delay(HOME_SCREEN_NOTICE_MILLIS)
        onDismiss()
    }
    val isRenamed = result == HomeScreenResult.RENAMED
    NoticeSnackbar(testTag = "home_screen_notice", dismissLabel = "Dismiss", onDismiss = onDismiss) {
        Icon(
            imageVector = if (isRenamed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = if (isRenamed) null else "Error",
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = if (isRenamed) "Renamed on your Home screen" else "Couldn't add this page to your Home screen",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private const val HOME_SCREEN_NOTICE_MILLIS = 4_000L
