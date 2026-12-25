package com.rembrowser.rembrowse.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.rembrowser.rembrowse.viewmodel.DevToolsNotice
import kotlinx.coroutines.delay

/**
 * What there is to say of the developer tools, over the bottom of the window. It leaves by itself,
 * unless it has a tab to go to ([onShow]): a script stopped there waits as well.
 */
@Composable
internal fun DevToolsNoticeBar(
    notice: DevToolsNotice?,
    onShow: (tabId: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (notice == null) return

    LaunchedEffect(notice) {
        if (notice.tabId == null) {
            delay(NOTICE_MILLIS)
            onDismiss()
        }
    }

    NoticeSnackbar(
        testTag = "dev_tools_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        modifier = modifier,
        dismissTestTag = "dev_tools_notice_dismiss",
        actionLabel = notice.tabId?.let { "Show" },
        actionTestTag = "dev_tools_notice_show",
        onAction = { notice.tabId?.let(onShow) }
    ) {
        Text(text = notice.message, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private const val NOTICE_MILLIS = 4_000L
