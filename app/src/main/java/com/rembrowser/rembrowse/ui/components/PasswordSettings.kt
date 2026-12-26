package com.rembrowser.rembrowse.ui.components

import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.fillableData
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.sensitiveContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rembrowser.rembrowse.data.PasswordAccess
import com.rembrowser.rembrowse.model.ImportCounts
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.viewmodel.PasswordsUiState
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsUiState
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel

/*
 * Nothing here is kept with the window's state (rememberSaveable): Android writes that to storage.
 * And what names a site or a username is no key or test tag of anything.
 */

/** Android's file picker, for importing and exporting passwords. */
class PasswordFilePicker(val import: () -> Unit, val export: () -> Unit)

/** Kept by the screen, as [rememberBookmarkFiles] is. */
@Composable
fun rememberPasswordFilePicker(saved: SavedPasswordsViewModel?): PasswordFilePicker {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) saved?.readImport(file)
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { file ->
        if (file != null) saved?.export(file)
    }
    // A device can be without a file picker
    fun pick(launch: () -> Unit) {
        saved?.say(null)
        runCatching(launch).onFailure { saved?.say("No file picker is available.") }
    }
    return PasswordFilePicker(
        import = {
            pick { open.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) }
        },
        export = { pick { create.launch("passwords.csv") } }
    )
}

/** How many logins are listed at first, and with each Show more. */
private const val LOGINS_SHOWN = 50

/**
 * Settings → Passwords. Its dialogs are [SavedPasswordDialogs], which the screen has once for all
 * panes. [isSynced] is whether this device syncs its passwords.
 */
@Composable
fun PasswordSettingsSection(
    passwords: PasswordsViewModel,
    saved: SavedPasswordsViewModel,
    files: PasswordFilePicker,
    isSynced: Boolean = false
) {
    val onPages by passwords.uiState.collectAsStateWithLifecycle()
    val state by saved.uiState.collectAsStateWithLifecycle()
    DisposableEffect(saved) {
        saved.setOnScreen(true)
        onDispose { saved.setOnScreen(false) }
    }
    Column(modifier = Modifier.sensitiveContent().testTag("password_settings")) {
        Quiet(
            (if (isSynced) "Your passwords are encrypted, here and on the devices you sync them with. "
            else "Your passwords stay on this device, encrypted. ") + "One goes into a page only when you choose it."
        )
        Spacer(modifier = Modifier.height(16.dp))
        PasswordSwitches(onPages, passwords)

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
            GroupTitle("Saved passwords", modifier = Modifier.weight(1f))
            if (state.list != null) FilesMenu(state, saved, files)
        }
        // While the login's dialog is open, it says it
        Message(state.message.takeIf { state.opened == null }, testTag = "password_message")

        val list = state.list
        when {
            state.problem == PasswordAccess.Lost -> LostPasswords(saved, isSynced)
            state.problem != null -> {
                Quiet("Your passwords can't be opened just now.")
                TextButton(onClick = saved::retry, modifier = Modifier.testTag("password_retry")) { Text("Try again") }
            }
            list != null -> {
                if (list.logins.isEmpty()) {
                    Quiet(
                        if (onPages.isOn && onPages.settings.offerToSave) {
                            "None yet. After you sign in to a site, RemBrowse offers to save the password."
                        } else {
                            "None yet."
                        }
                    )
                } else {
                    PrivateTyping(true) { SavedLogins(list.logins, saved::open) }
                }
                NeverSites(list.neverSites, saved::askAgainFor)
            }
        }
    }
}

@Composable
private fun PasswordSwitches(state: PasswordsUiState, passwords: PasswordsViewModel) {
    val settings = state.settings
    // Still there when the app is gone: it can be turned off again
    val choosesApp = state.hasAutofillApp || settings.insteadOfAutofillApp
    SettingsRows {
        if (choosesApp) {
            SwitchRow(
                title = "Use RemBrowse instead of your autofill app",
                description = if (settings.insteadOfAutofillApp) {
                    "RemBrowse suggests and saves passwords on web pages. Your autofill app isn't told of web pages, " +
                        "so it fills in no addresses or cards there either."
                } else {
                    "Your device has an app that fills in passwords, so RemBrowse leaves signing in to it."
                },
                checked = settings.insteadOfAutofillApp,
                onCheckedChange = passwords::setInsteadOfAutofillApp,
                testTag = "password_instead_of_app",
                place = RowPlace(0, 2)
            )
        }
        SwitchRow(
            title = "Offer to save passwords",
            description = "Asks after you sign in to a site. Never in private tabs.",
            checked = settings.offerToSave,
            onCheckedChange = passwords::setOfferToSave,
            testTag = "password_offer_to_save",
            enabled = state.isOn,
            place = if (choosesApp) RowPlace(1, 2) else RowPlace.Alone
        )
    }
}

@Composable
private fun FilesMenu(state: SavedPasswordsUiState, saved: SavedPasswordsViewModel, files: PasswordFilePicker) {
    var isOpen by remember { mutableStateOf(false) }
    var warns by remember { mutableStateOf(false) }
    val count = state.list?.logins?.size ?: 0
    Box {
        RemIconButton(
            icon = Icons.Outlined.MoreVert,
            label = "Import or export passwords",
            onClick = { isOpen = true },
            modifier = Modifier.testTag("password_files")
        )
        RemDropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            RemMenuItem(
                text = { Text("Import from a file…") },
                onClick = {
                    isOpen = false
                    files.import()
                },
                modifier = Modifier.testTag("password_import")
            )
            RemMenuItem(
                text = { Text("Export to a file…") },
                enabled = count > 0,
                onClick = {
                    isOpen = false
                    // Before the user has chosen a file for nothing
                    if (saved.checkScreenLock()) warns = true
                },
                modifier = Modifier.testTag("password_export")
            )
        }
    }
    if (warns) {
        ConfirmDialog(
            title = "Export your passwords?",
            text = "The file will hold ${if (count == 1) "your password" else "all $count passwords"} as plain text. " +
                "Anyone who can open it can read them, so delete it as soon as you have used it.",
            confirmLabel = "Choose a file",
            onConfirm = {
                warns = false
                files.export()
            },
            onDismiss = { warns = false },
            testTag = "password_export_warning"
        )
    }
}

@Composable
private fun LostPasswords(saved: SavedPasswordsViewModel, isSynced: Boolean) {
    var asks by remember { mutableStateOf(false) }
    Quiet(
        "Your saved passwords can't be opened any more. The key Android kept for them is gone, or their file is damaged. " +
            if (isSynced) "Those you sync come back once you start again." else "RemBrowse can save new ones once you start again."
    )
    TextButton(onClick = { asks = true }, modifier = Modifier.testTag("password_start_again")) { Text("Start again…") }
    if (asks) {
        ConfirmDialog(
            title = if (isSynced) "Start again?" else "Start again without passwords?",
            text = "This deletes what can't be opened any more. " + if (isSynced) {
                "The passwords you sync then come back, except for any you saved here after the last sync."
            } else {
                "If another browser has your passwords, you can export them there and import the file here."
            },
            confirmLabel = "Start again",
            onConfirm = {
                asks = false
                saved.startAgain()
            },
            onDismiss = { asks = false },
            isDestructive = true,
            testTag = "password_start_again_dialog"
        )
    }
}

@Composable
private fun SavedLogins(logins: List<SavedLogin>, onOpen: (SavedLogin) -> Unit) {
    var query by remember { mutableStateOf("") }
    var limit by remember(query) { mutableIntStateOf(LOGINS_SHOWN) }
    val found = remember(logins, query) { filterLogins(logins, query) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search passwords") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                .notForAutofill()
                // The placeholder goes once something is typed
                .semantics { contentDescription = "Search passwords" }
                .testTag("password_search")
        )
        if (found.isEmpty()) {
            Quiet("No password matches “${query.trim()}”.")
            return@Column
        }
        // A letter for each site: its icon would be fetched, from every site in the list
        CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
            ListCard {
                Column {
                    found.take(limit).forEachIndexed { index, login ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        key(login.id) {
                            LoginRow(login, onOpen = { onOpen(login) }, modifier = Modifier.testTag("password_login_$index"))
                        }
                    }
                }
            }
        }
        if (found.size > limit) {
            TextButton(onClick = { limit += LOGINS_SHOWN }, modifier = Modifier.testTag("password_show_more")) {
                Text("Show more (${found.size - limit} left)")
            }
        }
    }
}

/** The logins whose site or username has [query] in it. */
internal fun filterLogins(logins: List<SavedLogin>, query: String): List<SavedLogin> {
    val wanted = query.trim()
    return logins.filter { login ->
        listOf(login.origin, siteName(login.origin), login.username).any { it.contains(wanted, ignoreCase = true) }
    }
}

@Composable
private fun LoginRow(login: SavedLogin, onOpen: () -> Unit, modifier: Modifier) {
    val name = siteName(login.origin)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = null,
                indication = ripple(focusRingShape = MaterialTheme.shapes.small),
                role = Role.Button,
                onClick = onOpen
            )
            .then(modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        SiteIcon(url = login.origin, title = name)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Quiet(usernameLabel(login))
        }
    }
}

@Composable
private fun NeverSites(sites: List<String>, onAskAgainFor: (String) -> Unit) {
    if (sites.isEmpty()) return
    Column(modifier = Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupTitle("Never asked for")
        ListCard {
            Column {
                sites.forEachIndexed { index, origin ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp)
                    ) {
                        Text(
                            text = siteName(origin),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).padding(vertical = 8.dp)
                        )
                        RemIconButton(
                            icon = Icons.Outlined.Close,
                            label = "Ask again for ${siteName(origin)}",
                            onClick = { onAskAgainFor(origin) },
                            size = 48.dp,
                            modifier = Modifier.testTag("password_ask_again_$index")
                        )
                    }
                }
            }
        }
    }
}

/** The dialogs of Settings → Passwords. */
@Composable
fun SavedPasswordDialogs(saved: SavedPasswordsViewModel, isSynced: Boolean = false) {
    val state by saved.uiState.collectAsStateWithLifecycle()
    PrivateTyping(true) {
        state.opened?.let { login ->
            if (state.isEditing) EditLoginDialog(login, state, saved) else LoginDialog(login, state, saved, isSynced)
        }
        state.importPreview?.let { ImportDialog(it, saved, isSynced) }
        if (state.needsScreenLock) {
            ScreenLockNote("shows, copies, changes or exports a password", onDismiss = saved::dismissScreenLockNote)
        }
    }
}

/** For somebody whose device has no screen lock. [what] is what RemBrowse does only after asking for it. */
@Composable
internal fun ScreenLockNote(what: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = ConfirmMaxWidth).testTag("password_needs_screen_lock"),
        title = { Text("Set up a screen lock first") },
        text = {
            Text(
                "RemBrowse asks for your device's screen lock before it $what, and this device has none. " +
                    "You can set one in Android's settings, under security."
            )
        },
        confirmButton = { PrimaryDialogButton("OK", onClick = onDismiss) }
    )
}

@Composable
private fun LoginDialog(login: SavedLogin, state: SavedPasswordsUiState, saved: SavedPasswordsViewModel, isSynced: Boolean) {
    // The replacement, LocalClipboard, is suspend-only; moving to it is a change of its own
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var deletes by remember { mutableStateOf(false) }
    RemDialog(title = "Saved password", onDismiss = saved::close, maxWidth = 440.dp, testTag = "password_dialog", isSecret = true) {
        val space = PaddingValues(start = 20.dp, end = 8.dp, bottom = 12.dp)
        AnswersInSight(modifier = Modifier.sensitiveContent(), contentPadding = space, spacing = 8.dp, question = {
            // Whole, however long: the end of a site's name says whose it is
            Field("Site", siteName(login.origin))
            Field("Username", usernameLabel(login)) {
                if (login.username.isNotEmpty()) {
                    CopyButton("Copy username", testTag = "password_copy_username") { clipboard.setText(AnnotatedString(login.username)) }
                }
            }
            val shown = state.shown
            Field(
                label = "Password",
                value = shown?.password ?: "••••••••",
                spoken = if (shown == null) "Password, hidden" else null,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = TerminalMono)
            ) {
                RemIconButton(
                    icon = if (shown == null) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    label = if (shown == null) "Show password" else "Hide password",
                    onClick = if (shown == null) saved::show else saved::hide,
                    size = 48.dp,
                    modifier = Modifier.testTag("password_show")
                )
                CopyButton("Copy password", testTag = "password_copy", onClick = saved::copy)
            }
            login.changedMillis?.let { Quiet(withFullStop("Last changed ${lastCheckedText(it)}")) }
            Message(state.message, testTag = "password_dialog_message", modifier = Modifier.comesInSight(state.news))
        }) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, end = 12.dp)) {
                TextButton(
                    onClick = { deletes = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("password_delete")
                ) { Text("Delete") }
                Spacer(modifier = Modifier.weight(1f))
                RemOutlinedButton(onClick = saved::startEditing, modifier = Modifier.testTag("password_edit")) { Text("Edit") }
            }
        }
    }
    if (deletes) {
        ConfirmDialog(
            title = "Delete this password?",
            text = (if (isSynced) "It is also deleted on the devices you sync your passwords with. " else "") +
                "RemBrowse can't bring it back. Your account on ${siteName(login.origin)} stays as it is.",
            confirmLabel = "Delete",
            onConfirm = {
                deletes = false
                saved.delete()
            },
            onDismiss = { deletes = false },
            isDestructive = true,
            testTag = "password_delete_dialog"
        )
    }
}

/** [spoken] is what a screen reader says in place of [label] and [value]. */
@Composable
private fun Field(
    label: String,
    value: String,
    spoken: String? = null,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    actions: @Composable () -> Unit = {}
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) { if (spoken != null) contentDescription = spoken }
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = value, style = style)
        }
        actions()
    }
}

@Composable
private fun CopyButton(label: String, testTag: String, onClick: () -> Unit) {
    RemIconButton(icon = Icons.Outlined.ContentCopy, label = label, onClick = onClick, size = 48.dp, modifier = Modifier.testTag(testTag))
}

@Composable
private fun EditLoginDialog(login: SavedLogin, state: SavedPasswordsUiState, saved: SavedPasswordsViewModel) {
    var username by remember(login.id) { mutableStateOf(login.username) }
    var password by remember(login.id) { mutableStateOf("") }
    var showsPassword by remember { mutableStateOf(false) }
    val save = { saved.saveEdit(username, password) }
    RemDialog(
        title = "Edit password",
        onDismiss = saved::stopEditing,
        maxWidth = 440.dp,
        testTag = "password_edit_dialog",
        isSecret = true
    ) {
        KeepFromAutofill()
        val space = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp)
        AnswersInSight(modifier = Modifier.sensitiveContent(), contentPadding = space, spacing = 12.dp, question = {
            Text(siteName(login.origin))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().notForAutofill().testTag("password_edit_username")
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("New password") },
                supportingText = { Text("Leave it empty to keep the one you have") },
                singleLine = true,
                // Deprecated with value-based text fields; as in the other password fields
                visualTransformation = @Suppress("DEPRECATION")
                if (showsPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    RemIconButton(
                        icon = if (showsPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        label = if (showsPassword) "Hide what you type" else "Show what you type",
                        onClick = { showsPassword = !showsPassword },
                        modifier = Modifier.testTag("password_edit_show")
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().notForAutofill().testTag("password_edit_password")
            )
            Message(state.message, testTag = "password_edit_message", modifier = Modifier.comesInSight(state.news), isError = true)
        }) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                PrimaryDialogButton(
                    "Save",
                    onClick = save,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("password_edit_save")
                )
            }
        }
    }
}

/**
 * Compose hands Android's autofill the text of every field, a password under its dots too, and an
 * autofill app would offer to save it as RemBrowse's own. With [fillableData] it hands over that
 * instead.
 */
internal fun Modifier.notForAutofill(): Modifier = semantics {
    contentDataType = ContentDataType.None
    inputText = AnnotatedString("")
    FillableData.createFromText("")?.let { fillableData = it }
    isSensitiveData = true
}

/** And Android itself leaves the window this is in alone. */
@Composable
private fun KeepFromAutofill() {
    val view = LocalView.current
    SideEffect { view.rootView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS }
}

@Composable
private fun ImportDialog(counts: ImportCounts, saved: SavedPasswordsViewModel, isSynced: Boolean) {
    ConfirmDialog(
        title = "Import these passwords?",
        text = importText(counts, isSynced),
        confirmLabel = "Import",
        onConfirm = saved::confirmImport,
        onDismiss = saved::dismissImport,
        testTag = "password_import_dialog"
    )
}

internal fun importText(counts: ImportCounts, isSynced: Boolean = false): String = listOfNotNull(
    "New: ${counts.added}.".takeIf { counts.added > 0 },
    "Changed: ${counts.changed}. The file's password takes the place of the saved one.${undatedText(counts)}".takeIf { counts.changed > 0 },
    "Saved already: ${counts.unchanged}.".takeIf { counts.unchanged > 0 },
    "Left out: ${counts.leftOut}. They aren't for a website, or RemBrowse has a newer password.".takeIf { counts.leftOut > 0 },
    "What is new or changed also goes to the devices you sync your passwords with.".takeIf { isSynced && counts.added + counts.changed > 0 },
    "Anyone who can open the file can read the passwords in it, so delete it afterwards."
).joinToString("\n\n")

/** An old file can replace newer passwords, and only the user knows how old it is. */
private fun undatedText(counts: ImportCounts): String = when (counts.undated) {
    0 -> ""
    counts.changed -> " RemBrowse can't tell which of the two is newer."
    else -> " For ${counts.undated} of them, RemBrowse can't tell which of the two is newer."
}

/** A question before something that can't be undone, or that the user should know more about. */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    testTag: String,
    isDestructive: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = ConfirmMaxWidth).testTag(testTag),
        title = { Text(title) },
        text = { Text(text, color = colors.onSurfaceVariant) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("${testTag}_confirm")
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("${testTag}_cancel")) { Text("Cancel") } }
    )
}

/** As the other short confirmations in Settings. */
private val ConfirmMaxWidth = 400.dp

@Composable
private fun Quiet(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The message as news: the same words again are, too. */
private val SavedPasswordsUiState.news: Any? get() = message?.let { it to said }

/** What came of something. In place while there is nothing to say, so that a screen reader hears it change. */
@Composable
private fun Message(text: String?, testTag: String, modifier: Modifier = Modifier, isError: Boolean = false) {
    Text(
        text = text.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .padding(vertical = if (text == null) 0.dp else 8.dp)
            .heightIn(max = if (text == null) 0.dp else 400.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(testTag)
    )
}
