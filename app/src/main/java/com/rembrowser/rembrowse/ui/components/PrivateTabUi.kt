package com.rembrowser.rembrowse.ui.components

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.ui.theme.RemDimens

/** The sign for private tabs, wherever one is shown or offered. Always with the word beside it or as its label. */
internal val PrivateTabIcon: ImageVector = Icons.Outlined.VisibilityOff

/** What [tab] is called to a screen reader and in its tooltip: its title, and that it is private. */
internal fun tabLabel(tab: BrowserTab): String =
    if (tab.isPrivate && !tab.isNewTabPage) "${tab.displayTitle}, private" else tab.displayTitle

/** What [tab] is called where its title is written out and may be cut short: private comes first. */
internal fun tabTitle(tab: BrowserTab): String =
    if (tab.isPrivate && !tab.isNewTabPage) "Private · ${tab.displayTitle}" else tab.displayTitle

/**
 * A tab's icon: its site's ([SiteIcon]), or for a private tab the site's letter with the private
 * sign on it. A private tab's site icon is never asked for: icons are kept on the device, under
 * their sites' addresses.
 */
@Composable
internal fun TabIcon(
    tab: BrowserTab,
    modifier: Modifier = Modifier,
    size: Dp = RemDimens.IconSize,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    when {
        !tab.isPrivate ->
            SiteIcon(url = tab.url, title = tab.displayTitle, modifier = modifier, size = size, isNewTab = tab.isNewTabPage, tint = tint)
        tab.isNewTabPage -> Icon(PrivateTabIcon, contentDescription = null, tint = tint, modifier = modifier.size(size))
        else -> PrivateBadged(modifier = modifier) {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                SiteIcon(url = tab.url, title = tab.displayTitle, size = size, tint = tint)
            }
        }
    }
}

/** [content] with the private sign at its lower corner. */
@Composable
internal fun PrivateBadged(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier) {
        content()
        PrivateBadge(Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 8.dp))
    }
}

/** The private sign as it sits on an icon. */
@Composable
internal fun PrivateBadge(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(14.dp)
            .background(colors.inverseSurface, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(PrivateTabIcon, contentDescription = null, tint = colors.inverseOnSurface, modifier = Modifier.size(11.dp))
    }
}

/**
 * Says a tab is private: the sign and the word. With [showWord] off (a phone's address bar,
 * where the site's name needs the room) the sign alone, still named for screen readers. Not merged into
 * a node of its own, so that a tab's card is read out with it.
 */
@Composable
internal fun PrivateMark(modifier: Modifier = Modifier, showWord: Boolean = true, color: Color = LocalContentColor.current) {
    Row(
        modifier = modifier
            .semantics { if (!showWord) contentDescription = "Private tab" }
            .testTag("private_mark"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(PrivateTabIcon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        if (showWord) Text("Private", style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/** A private tab's start page: what private means here, and what it does not. */
@Composable
fun PrivateTabPage(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .background(colors.surfaceContainerLowest)
            .testTag("private_tab_page"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            // Scrolls in a short pane, or with very large text
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
                .widthIn(max = 440.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(PrivateTabIcon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(40.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Private tab",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "RemBrowse keeps no history of private tabs, and forgets their cookies and site data when " +
                    "you close the last one; downloaded files and bookmarks stay. The sites you visit and " +
                    "whoever runs your network can still see what you do.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Asks the on-screen keyboard not to learn from what is typed in [content]'s text fields while
 * [isPrivate]: the address bar, Go to address, the command palette. The page's own fields are
 * GeckoView's, which asks for the same in a private session.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PrivateTyping(isPrivate: Boolean, content: @Composable () -> Unit) {
    val interceptor = remember(isPrivate) {
        PlatformTextInputInterceptor { request, nextHandler ->
            nextHandler.startInputMethod(if (isPrivate) request.withoutLearning() else request)
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}

private fun PlatformTextInputMethodRequest.withoutLearning() = PlatformTextInputMethodRequest { attributes ->
    createInputConnection(attributes).also {
        attributes.imeOptions = attributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }
}
