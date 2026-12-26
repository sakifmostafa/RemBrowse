package com.rembrowser.rembrowse.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.viewmodel.WebPanelNotice
import kotlinx.coroutines.delay

/** What there is to say of the web panels. It leaves by itself, a removal's later: there is time to reach Undo. */
@Composable
internal fun WebPanelNoticeBar(notice: WebPanelNotice?, onUndo: () -> Unit, onOpenAsTab: () -> Unit, onDismiss: () -> Unit) {
    if (notice == null) return
    LaunchedEffect(notice) {
        delay(if (notice is WebPanelNotice.Removed) UNDO_MILLIS else NOTICE_MILLIS)
        onDismiss()
    }
    val action = when (notice) {
        is WebPanelNotice.Removed -> "Undo" to onUndo
        WebPanelNotice.NoDevTools -> "Open as a tab" to onOpenAsTab
        WebPanelNotice.NoRoom -> null
    }
    NoticeSnackbar(
        testTag = "web_panel_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        actionLabel = action?.first,
        actionTestTag = "web_panel_notice_action",
        onAction = { action?.second?.invoke() }
    ) {
        Text(
            text = when (notice) {
                is WebPanelNotice.Removed -> "Removed ${notice.name} from the web panels."
                WebPanelNotice.NoRoom -> "There is room for ${WebPanels.MAX_PANELS} web panels. Remove one to add another."
                WebPanelNotice.NoDevTools -> "The developer tools need a tab. Open this page as one first."
            },
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private const val NOTICE_MILLIS = 5_000L
private const val UNDO_MILLIS = 10_000L
