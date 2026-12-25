package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.rembrowser.rembrowse.ui.theme.screenSizeDp

/**
 * Material's alert dialog, with a text that scrolls where the window is too low for all of it: a
 * large interface size, large text, a phone held sideways. Material's own cuts off what doesn't
 * fit, be it half a sentence or a password field. So the app's dialogs use this one, and
 * InterfaceSizeTest finds the import of the other.
 *
 * The buttons stay in sight. So does the title, which can say who is asking, unless it leaves the
 * text only a slit; then it scrolls along with it, and the icon goes.
 *
 * A key that was down before the dialog opened doesn't answer it ([ignoresKeyPressedBefore]).
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    val scroll = rememberScrollState()
    val textFocus = remember { FocusRequester() }
    val enough = with(LocalDensity.current) { enoughToRead().roundToPx() }
    // Until the window, or what is in it, has another size
    var titleScrolls by remember(screenSizeDp(), LocalDensity.current) { mutableStateOf(false) }
    MaterialAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { Row(Modifier.scrollsByKeys(textFocus, scroll)) { confirmButton() } },
        modifier = Modifier.ignoresKeyPressedBefore().then(modifier),
        dismissButton = dismissButton?.let { { Row(Modifier.scrollsByKeys(textFocus, scroll)) { it() } } },
        icon = icon.takeUnless { titleScrolls },
        title = title.takeUnless { titleScrolls },
        text = {
            Column(
                Modifier
                    .onSizeChanged { if (it.height < enough && scroll.canScrollForward) titleScrolls = true }
                    .focusRequester(textFocus)
                    .focusGroup()
                    .linesWhereCut(scroll)
                    .verticalScroll(scroll)
                    // An end, however far: without one, a text with a scroll area of its own crashes
                    .heightIn(max = 20_000.dp)
            ) {
                if (titleScrolls) {
                    CompositionLocalProvider(LocalContentColor provides AlertDialogDefaults.titleContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                            Box(Modifier.padding(bottom = 16.dp)) { title() }
                        }
                    }
                }
                text()
            }
        },
        properties = properties
    )
}
