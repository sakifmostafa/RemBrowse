package com.rembrowser.rembrowse.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.rembrowser.rembrowse.model.VideoNotice
import kotlinx.coroutines.delay

/** Why a video didn't go into a small window, over the bottom of the window. It leaves by itself. */
@Composable
fun VideoNoticeBar(notice: VideoNotice?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return

    LaunchedEffect(notice) {
        delay(VIDEO_NOTICE_MILLIS)
        onDismiss()
    }

    NoticeSnackbar(
        testTag = "video_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        modifier = modifier,
        dismissTestTag = "video_notice_dismiss"
    ) {
        Text(
            text = notice.message,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Long enough to read where in Android's settings to look. */
private const val VIDEO_NOTICE_MILLIS = 6_000L
