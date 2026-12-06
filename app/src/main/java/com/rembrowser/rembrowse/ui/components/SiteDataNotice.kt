package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.SiteDataNotice
import kotlinx.coroutines.delay

/**
 * "Cleared cookies and site data for x.com", or that the engine refused to start it (see
 * BrowserEngine.clearSiteData), over the bottom of the window. Nothing to answer, so it leaves by itself after a few seconds, like the download notice;
 * a second clear starts its time again. The icon says which it is as well as the words.
 */
@Composable
fun SiteDataNoticeBar(notice: SiteDataNotice?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return

    LaunchedEffect(notice) {
        delay(SITE_DATA_NOTICE_MILLIS)
        onDismiss()
    }

    NoticeSnackbar(
        testTag = "site_data_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        modifier = modifier,
        dismissTestTag = "site_data_notice_dismiss"
    ) {
        Icon(
            imageVector = if (notice.cleared) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = if (notice.cleared) null else "Error",
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = notice.message,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** As long as the screenshot notice: a short line, read at a glance. */
private const val SITE_DATA_NOTICE_MILLIS = 4_000L
