package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.sensitiveContent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.SaveOffer
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.model.SiteOrigins
import com.rembrowser.rembrowse.ui.theme.RemMotion
import com.rembrowser.rembrowse.viewmodel.LoginOffer
import com.rembrowser.rembrowse.viewmodel.LoginSuggestions
import kotlinx.coroutines.delay

/** What can be done about saved passwords on a page (see PasswordsViewModel). */
class PagePasswordActions(
    val onChoose: (SavedLogin) -> Unit = {},
    val onCloseSuggestions: () -> Unit = {},
    val onSave: (offer: LoginOffer, replaced: SavedLogin?) -> Unit = { _, _ -> },
    val onNeverSave: (LoginOffer) -> Unit = {},
    val onNotNow: (LoginOffer) -> Unit = {}
)

private const val SuggestionsTitle = "Use a saved password"
private val SuggestionsMaxWidth = 480.dp

/** Three rows and a half: that there are more shows. */
private val SuggestionsMaxHeight = 172.dp
private val InsecureNoteHeight = 48.dp

/** What the save card says and lists, with the space around that, and without its answers. */
private val OfferTextMaxHeight = 364.dp

/**
 * The saved logins for the sign-in field the user is in, at the bottom of the pane: above the
 * on-screen keyboard, and out of the way of most forms. Call it from the pane's own box.
 *
 * The page keeps the keyboard. If the focus went to the bar, the engine would take the field for
 * left, and the bar would go. So nothing in it can have the focus, and the arrow keys, Enter and
 * Esc come to it another way (BrowserKeys).
 */
@Composable
fun BoxScope.PasswordSuggestionsOverlay(suggestions: LoginSuggestions?, actions: PagePasswordActions) {
    // What was last shown, for while it goes
    var shown by remember { mutableStateOf<LoginSuggestions?>(null) }
    if (suggestions != null) {
        shown = suggestions
        // In a very low pane it lies over the card at the top. This counts as the bar begins to go: it
        // slides out of the way at once, and is gone only half a second later.
        key(suggestions.field) { NotesItsGoing() }
    }
    val reduceMotion = rememberReduceMotion()
    AnimatedVisibility(
        visible = suggestions != null,
        enter = if (reduceMotion) {
            EnterTransition.None
        } else {
            slideInVertically(RemMotion.defaultSpatial()) { it / 4 } + fadeIn(RemMotion.defaultEffects())
        },
        exit = if (reduceMotion) {
            ExitTransition.None
        } else {
            slideOutVertically(RemMotion.fastSpatial()) { it / 4 } + fadeOut(RemMotion.fastEffects())
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(FindBarInset)
    ) {
        // For another field all anew, or a press begun on the last list would end on this one
        shown?.let { key(it.field) { SuggestionsBar(it, actions, reduceMotion) } }
    }
}

@Composable
private fun SuggestionsBar(suggestions: LoginSuggestions, actions: PagePasswordActions, reduceMotion: Boolean) {
    val colors = MaterialTheme.colorScheme
    // A page can guess when the bar comes up, and have the user tap where a row will be
    val guard = rememberActionGuard(suggestions.field, reduceMotion)
    val marked = suggestions.logins.getOrNull(suggestions.marked)
    val scroll = remember(suggestions.field) { ScrollState(0) }
    Surface(
        modifier = Modifier
            .widthIn(max = SuggestionsMaxWidth)
            .fillMaxWidth()
            .sensitiveContent()
            .testTag("password_suggestions"),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 6.dp
    ) {
        BoxWithConstraints(modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
            // On a phone held sideways with its keyboard up, a title above the list would leave less than a row of it
            val isLow = maxHeight < enoughToRead() + 48.dp
            // The focus stays in the page, so this is where a screen reader hears of the arrow keys
            val title = Modifier
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    if (marked != null) {
                        contentDescription =
                            "${usernameLabel(marked)}, ${suggestions.marked + 1} of ${suggestions.logins.size}. Enter to use it."
                    } else if (isLow) {
                        contentDescription = SuggestionsTitle
                    }
                }
                .testTag("password_suggestions_title")
            if (isLow) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp, top = 12.dp).then(title).size(20.dp)
                    )
                    SuggestionsList(suggestions, actions, guard, scroll, Modifier.weight(1f).padding(top = 4.dp))
                    CloseSuggestions(actions)
                }
            } else {
                Column {
                    Row(verticalAlignment = Alignment.Top) {
                        IconAndText(
                            icon = Icons.Outlined.Key,
                            tint = colors.onSurfaceVariant,
                            text = SuggestionsTitle,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp, top = 12.dp, bottom = 8.dp)
                                .then(title)
                        )
                        CloseSuggestions(actions)
                    }
                    SuggestionsList(
                        suggestions, actions, guard, scroll,
                        Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = if (suggestions.isInsecure) SuggestionsMaxHeight + InsecureNoteHeight else SuggestionsMaxHeight)
                    )
                }
            }
        }
    }
}

private val LoginSuggestions.isInsecure get() = field.origin.startsWith("http://")

@Composable
private fun CloseSuggestions(actions: PagePasswordActions) = RemIconButton(
    icon = Icons.Outlined.Close,
    label = "Close (Esc)",
    onClick = actions.onCloseSuggestions,
    size = 32.dp,
    iconSize = 18.dp,
    modifier = Modifier
        .focusProperties { canFocus = false }
        .testTag("password_suggestions_close")
)

@Composable
private fun SuggestionsList(
    suggestions: LoginSuggestions,
    actions: PagePasswordActions,
    guard: ActionGuard,
    scroll: ScrollState,
    modifier: Modifier
) {
    Column(
        modifier = modifier
            .guardedBy(guard)
            .linesWhereCut(scroll)
            .verticalScroll(scroll)
    ) {
        // Not in the title above, where very large text would leave no room for what there is to choose
        if (suggestions.isInsecure) {
            IconAndText(
                icon = Icons.Outlined.LockOpen,
                tint = MaterialTheme.colorScheme.error,
                text = "This page isn't secure. Others on the network could read the password.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .testTag("password_suggestions_insecure")
            )
        }
        suggestions.logins.forEachIndexed { index, login ->
            SuggestionRow(
                login = login,
                isMarked = index == suggestions.marked,
                onClick = { if (guard.takesTap()) actions.onChoose(login) },
                modifier = Modifier.testTag("password_suggestion_$index")
            )
        }
    }
}

@Composable
private fun SuggestionRow(login: SavedLogin, isMarked: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val inView = remember { BringIntoViewRequester() }
    LaunchedEffect(isMarked) { if (isMarked) inView.bringIntoView() }
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(inView)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (isMarked) colors.primaryContainer else Color.Transparent)
            .border(2.dp, if (isMarked) colors.primary else Color.Transparent, shape)
            .focusProperties { canFocus = false }
            .clickable(onClickLabel = "Use this password", role = Role.Button, onClick = onClick)
            .semantics { selected = isMarked }
            .then(modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = usernameLabel(login),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isMarked) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun IconAndText(icon: ImageVector, tint: Color, text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(text, style = style)
    }
}

/**
 * Asks whether to save what the user signed in with in this pane's tab, in the place of the
 * permission card: one of them at a time, so give it no [offer] while a permission is asked for.
 * Like there, the keyboard's focus is never moved into it, and its answers wait for half a second.
 *
 * @param onReturnFocus called when an answer was given with the focus in the card, which then goes.
 */
@Composable
fun BoxScope.PasswordOfferOverlay(
    offer: LoginOffer?,
    findBarOpen: Boolean,
    actions: PagePasswordActions,
    onReturnFocus: () -> Unit = {}
) {
    var shown by remember { mutableStateOf<LoginOffer?>(null) }
    if (offer != null) shown = offer
    val reduceMotion = rememberReduceMotion()
    PaneCardOverlay(visible = offer != null, findBarOpen = findBarOpen, reduceMotion = reduceMotion) { cardModifier, room ->
        shown?.let { current ->
            key(current.id) { OfferCard(current, actions, reduceMotion, onReturnFocus, cardModifier.heightIn(max = room)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfferCard(
    offer: LoginOffer,
    actions: PagePasswordActions,
    reduceMotion: Boolean,
    onReturnFocus: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    val guard = rememberActionGuard(offer.id, reduceMotion)
    var focusInside by remember { mutableStateOf(false) }
    val answer = { give: () -> Unit ->
        give()
        if (focusInside) onReturnFocus()
    }
    val answerWhenReady = { give: () -> Unit -> if (guard.takesTap()) answer(give) }
    val which = offer.offer as? SaveOffer.Which
    // The user says which account it is for: a guess could take another one's password away
    var account by remember { mutableStateOf<Account?>(null) }

    Surface(
        modifier = modifier
            .onFocusChanged { focusInside = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Escape) return@onPreviewKeyEvent false
                // Both halves of the press are taken, so the release reaches nothing else
                if (event.type == KeyEventType.KeyDown) answer { actions.onNotNow(offer) }
                true
            }
            .sensitiveContent()
            .testTag("password_offer"),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 6.dp
    ) {
        AnswersInSight(
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
            questionMaxHeight = OfferTextMaxHeight,
            question = {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(colors.tertiaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = colors.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    OfferText(offer, modifier = Modifier.weight(1f))
                }
                if (which != null) AccountChoice(which, account, onChoose = { account = it })
                Spacer(modifier = Modifier.height(12.dp))
            }
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .guardedBy(guard),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = { answerWhenReady { actions.onNeverSave(offer) } },
                    modifier = Modifier.testTag("password_offer_never")
                ) { Text("Never for this site") }
                TextButton(
                    onClick = { answerWhenReady { actions.onNotNow(offer) } },
                    modifier = Modifier.testTag("password_offer_not_now")
                ) { Text("Not now") }
                PrimaryDialogButton(
                    label = if (offer.offer is SaveOffer.Update) "Update" else "Save",
                    enabled = which == null || account != null,
                    onClick = { answerWhenReady { actions.onSave(offer, account?.login) } },
                    modifier = Modifier.testTag("password_offer_save")
                )
            }
        }
    }
}

@Composable
private fun OfferText(offer: LoginOffer, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("password_offer_message")
    ) {
        Text(
            text = siteName(offer.origin),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = questionOf(offer),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 2.dp)
        )
        detailsOf(offer).forEach { detail ->
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                // A username can be endless; what is said here fits in with very large text, too
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        codeNoteOf(offer)?.let { note ->
            IconAndText(
                icon = Icons.Outlined.Info,
                tint = colors.onSurfaceVariant,
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (offer.hasFailed) {
            IconAndText(
                icon = Icons.Outlined.ErrorOutline,
                tint = colors.error,
                text = "It couldn't be saved just now. Try again.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp).comesInSight(offer.failures)
            )
        }
    }
}

private fun questionOf(offer: LoginOffer): String = when (val what = offer.offer) {
    SaveOffer.Save -> "Save your password?"
    is SaveOffer.Update -> when {
        what.addsUsername -> "Add this username to your saved password?"
        what.sameAs != null -> "Same password for both accounts?"
        else -> "Update your saved password?"
    }
    is SaveOffer.Which -> "Which account is this password for?"
}

/** What the user has to know to answer, below the question. */
private fun detailsOf(offer: LoginOffer): List<String> = buildList {
    val sameAs = (offer.offer as? SaveOffer.Update)?.sameAs
    if (sameAs == null && offer.username.isNotEmpty()) add(offer.username)
    if (offer.isBeforeNumber) add("This is about the password, not the number you entered after it.")
    if (sameAs != null) {
        add(if (sameAs.username.isEmpty()) "It's the one saved without a username." else "It's the one saved for ${sameAs.username}.")
        add("Updating replaces the one saved for ${offer.username}.")
    }
    if (offer.username.isEmpty() && offer.offer !is SaveOffer.Which) {
        add("The page gave no username. You can add it in Settings, Passwords.")
    }
}

/**
 * What was entered may be a code instead of a password. Only the user can tell, and is reminded of
 * that when it looks like one, as a short number or without a username, and whenever it would take
 * the place of a saved password.
 */
private fun codeNoteOf(offer: LoginOffer): String? {
    val what = offer.offer
    return when {
        // It is a password: one saved already, or the code came after it
        what is SaveOffer.Update && (what.addsUsername || what.sameAs != null) || offer.isBeforeNumber -> null
        offer.isShortNumber -> "This is a short number. If it's a code you were sent, choose Not now: it won't work again."
        what != SaveOffer.Save || offer.username.isEmpty() ->
            "If this is a code you were sent, choose Not now: it won't work again."
        else -> null
    }
}

/** An account the password may be for: a saved [login], or with none one that isn't saved yet. */
private class Account(val login: SavedLogin?)

@Composable
private fun AccountChoice(which: SaveOffer.Which, chosen: Account?, onChoose: (Account) -> Unit) {
    val accounts = remember(which) {
        which.logins.map(::Account) + if (which.canSaveAsNew) listOf(Account(null)) else emptyList()
    }
    Column(
        modifier = Modifier
            .padding(top = 8.dp)
            .selectableGroup()
    ) {
        accounts.forEachIndexed { index, account ->
            val isChosen = chosen != null && account.login?.id == chosen.login?.id
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = isChosen,
                        interactionSource = null,
                        indication = ripple(focusRingShape = MaterialTheme.shapes.small),
                        role = Role.RadioButton,
                        onClick = { onChoose(account) }
                    )
                    .testTag("password_offer_account_$index")
                    .padding(horizontal = 8.dp)
            ) {
                RadioButton(selected = isChosen, onClick = null)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = account.login?.let(::usernameLabel) ?: "Another account",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** What came of saving a password on a page. Leaves by itself after a few seconds. */
@Composable
internal fun PasswordNoticeBar(notice: String?, onDismiss: () -> Unit) {
    if (notice == null) return
    LaunchedEffect(notice) {
        delay(PASSWORD_NOTICE_MILLIS)
        onDismiss()
    }
    NoticeSnackbar(testTag = "password_notice", dismissLabel = "Dismiss", onDismiss = onDismiss) {
        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = notice, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private const val PASSWORD_NOTICE_MILLIS = 6_000L

/** The site as the address bar names it, but with its scheme over http, or it could be taken for the https one. */
internal fun siteName(origin: String): String {
    val host = SiteOrigins.displayHost(origin)
    return if (origin.startsWith("https://")) host else "http://$host"
}

internal fun usernameLabel(login: SavedLogin): String = login.username.ifEmpty { "No username" }
