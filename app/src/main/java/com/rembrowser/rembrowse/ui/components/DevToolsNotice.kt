package com.rembrowser.rembrowse.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.rembrowser.rembrowse.viewmodel.DevToolsNotice
import kotlinx.coroutines.delay

/** Why the developer tools didn't open, over the bottom of the window. It leaves by itself. */
@Composable
internal fun DevToolsNoticeBar(notice: DevToolsNotice?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return

    LaunchedEffect(notice) {
        delay(NOTICE_MILLIS)
        onDismiss()
    }

    NoticeSnackbar(
        testTag = "dev_tools_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        modifier = modifier,
        dismissTestTag = "dev_tools_notice_dismiss"
    ) {
        Text(text = notice.message, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private const val NOTICE_MILLIS = 4_000L
