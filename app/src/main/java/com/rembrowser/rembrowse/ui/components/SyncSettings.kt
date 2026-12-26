package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LaptopChromebook
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.rembrowser.rembrowse.sync.SyncAddress
import com.rembrowser.rembrowse.sync.SyncDocs
import com.rembrowser.rembrowse.util.UrlResolver
import com.rembrowser.rembrowse.viewmodel.SyncNotice
import com.rembrowser.rembrowse.viewmodel.SyncQuestion
import com.rembrowser.rembrowse.viewmodel.SyncUiState
import com.rembrowser.rembrowse.viewmodel.SyncedDevice
import kotlinx.coroutines.delay

/** What Settings → Sync can do. */
class SyncActions(
    val onSetUp: (address: String, serverKey: String, deviceName: String) -> Unit = { _, _, _ -> },
    val onJoin: (address: String, code: String, deviceName: String) -> Unit = { _, _, _ -> },
    val onTurnOff: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onSetSyncBookmarks: (Boolean) -> Unit = {},
    val onSetShareTabs: (Boolean) -> Unit = {},
    val onSetSynced: (kind: String, on: Boolean) -> Unit = { _, _ -> },
    val onShowPairingCode: () -> Unit = {},
    val onShowHiddenCode: () -> Unit = {},
    val onClosePairing: () -> Unit = {},
    val onDismissScreenLockNote: () -> Unit = {},
    val onRemoveDevice: (deviceId: String) -> Unit = {},
    val onAnswer: (Boolean) -> Unit = {},
    val onOpenPage: (url: String) -> Unit = {}
)

private enum class SyncStart { FIRST, ADD }

/** What is only synced once it is turned on here, by the name of its [com.rembrowser.rembrowse.sync.SyncedKind]. */
private enum class KindRow(val kind: String, val title: String, val description: String) {
    READING_LIST(SyncDocs.READING_LIST, "Reading list", "The same pages to read later on every device"),
    HISTORY(SyncDocs.HISTORY, "History", "The pages you visit, listed on every device"),
    PASSWORDS(SyncDocs.PASSWORDS, "Passwords", "The same saved passwords on every device")
}

/** How many of a device's tabs are listed before Show all. */
private const val TABS_SHOWN = 5

/**
 * Settings → Sync: turning it on with a server of the user's own, for the first device or with a
 * code from another; then what is synced, and the other devices with the pages open on them.
 */
@Composable
fun SyncSettingsSection(state: SyncUiState, actions: SyncActions) {
    Text(
        text = "Keeps your bookmarks, reading list, history and passwords the same on your phone and laptop, shows the pages open on " +
            "each, and sends pages between them. It goes through a sync server you run yourself, encrypted so that not even the " +
            "server can read it. Terminal hosts are never synced.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(20.dp))
    if (state.isOn) SyncOn(state, actions) else SyncOff(state, actions)
}

@Composable
private fun SyncError(text: String?) {
    // Kept in place while empty, so that a screen reader hears it change
    Text(
        text = text.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .padding(vertical = if (text == null) 0.dp else 8.dp)
            .heightIn(max = if (text == null) 0.dp else 400.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("sync_error")
    )
}

@Composable
private fun SyncOff(state: SyncUiState, actions: SyncActions) {
    var start by rememberSaveable { mutableStateOf(SyncStart.FIRST) }
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(state.deviceName) }
    // Not saved with the window's state: the key is a secret
    var key by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val adding = start == SyncStart.ADD
    val ready = !state.isBusy && address.isNotBlank() && (if (adding) code else key).isNotBlank()
    val turnOn = {
        if (ready) {
            if (adding) actions.onJoin(address, code, name) else actions.onSetUp(address, key, name)
        }
    }

    ConnectedChoiceGroup(
        options = SyncStart.entries,
        selected = start,
        onSelect = { start = it },
        label = { if (it == SyncStart.FIRST) "First device" else "Add this device" },
        testTag = { "sync_start_${it.name.lowercase()}" }
    )
    Column(modifier = Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = if (adding) {
                "On a device that already syncs, open Settings → Sync → Add a device. It shows a code to type here."
            } else {
                "Start your sync server first: the guide is in RemBrowse's source code, under deploy/sync-server."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Server address") },
            supportingText = { Text("For example sync.example.com") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth().testTag("sync_address")
        )
        HttpWarning(remember(address) { SyncAddress.normalize(address) })
        if (adding) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(20) },
                label = { Text("Code from your other device") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth().testTag("sync_code")
            )
        } else {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Server key") },
                supportingText = { Text("The SYNC_KEY you gave the server") },
                singleLine = true,
                // Deprecated with value-based text fields; as in the terminal's password field
                visualTransformation = @Suppress("DEPRECATION") PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("sync_key")
            )
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text("This device's name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { turnOn() }),
            modifier = Modifier.fillMaxWidth().testTag("sync_device_name")
        )
    }
    SyncError(state.error)
    Spacer(modifier = Modifier.height(12.dp))
    PrimaryDialogButton(
        label = if (state.isBusy) "Turning on…" else "Turn on sync",
        enabled = ready,
        modifier = Modifier.testTag("sync_turn_on"),
        onClick = turnOn
    )
}

/** Said before the key is first sent, and for as long as such an address is used. */
@Composable
private fun HttpWarning(address: String?) {
    if (address?.startsWith("http://") != true) return
    Text(
        text = "The connection to this server isn't encrypted. Anyone on the same network, or a device with this address on another " +
            "network, can get the server's key and delete or fill what the server holds. They can't read what is synced. " +
            "Use an https address on a device you take along.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp).testTag("sync_http_warning")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncOn(state: SyncUiState, actions: SyncActions) {
    val colors = MaterialTheme.colorScheme

    GroupTitle("This device: ${state.deviceName}")
    Text(
        text = (state.lastSyncedMillis?.let { withFullStop("Last synced ${lastCheckedText(it)}") } ?: "Not synced yet since RemBrowse started.") +
            " Server: ${state.address?.substringAfter("://")}",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp).testTag("sync_status")
    )
    HttpWarning(state.address)
    SyncError(state.error)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
    ) {
        RemOutlinedButton(onClick = actions.onSyncNow, modifier = Modifier.testTag("sync_now")) { Text("Sync now") }
        TextButton(onClick = actions.onTurnOff, enabled = !state.isBusy, modifier = Modifier.testTag("sync_turn_off")) {
            Text("Turn off sync")
        }
    }
    SettingsRows {
        val count = KindRow.entries.size + 2
        SwitchRow(
            title = "Bookmarks",
            description = "The same bookmarks and folders on every device",
            checked = state.syncBookmarks,
            onCheckedChange = actions.onSetSyncBookmarks,
            testTag = "sync_bookmarks",
            place = RowPlace(0, count)
        )
        KindRow.entries.forEach { row ->
            val problem = state.problems[row.kind]
            SwitchRow(
                title = row.title,
                description = problem?.let { "Not synced: $it" } ?: row.description,
                checked = row.kind in state.kinds,
                onCheckedChange = { actions.onSetSynced(row.kind, it) },
                testTag = "sync_${row.kind}",
                isError = problem != null,
                place = RowPlace(row.ordinal + 1, count)
            )
        }
        SwitchRow(
            title = "Open tabs",
            description = "Your other devices can see the pages open here",
            checked = state.shareTabs,
            onCheckedChange = actions.onSetShareTabs,
            testTag = "sync_tabs",
            place = RowPlace(count - 1, count)
        )
    }

    Spacer(modifier = Modifier.height(28.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        GroupTitle("Your other devices", modifier = Modifier.weight(1f))
        TextButton(onClick = actions.onShowPairingCode, enabled = !state.isBusy, modifier = Modifier.testTag("sync_add_device")) {
            Text("Add a device")
        }
    }
    if (state.devices.isEmpty()) {
        Text(
            text = "None yet. Choose Add a device, then type the code on it.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
        state.devices.forEach { device -> DeviceCard(device, actions) }
    }

    if (state.pairingCode != null || state.isCodeHidden) {
        PairingDialog(
            state.pairingCode, state.address.orEmpty(), withPasswords = SyncDocs.PASSWORDS in state.kinds,
            onShow = actions.onShowHiddenCode, onClose = actions.onClosePairing
        )
    }
    if (state.needsScreenLock) {
        ScreenLockNote("syncs your passwords, or adds a device that gets them", onDismiss = actions.onDismissScreenLockNote)
    }
    state.question?.let { QuestionDialog(it, actions.onAnswer) }
}

@Composable
private fun QuestionDialog(question: SyncQuestion, onAnswer: (Boolean) -> Unit) {
    val isTurningOff = question is SyncQuestion.TurnOff
    ConfirmDialog(
        title = when (question) {
            is SyncQuestion.TurnOff -> "Turn off sync?"
            is SyncQuestion.Remove -> "Remove ${question.device.name}?"
        },
        text = listOfNotNull(
            "This device stops syncing and its data is deleted from the server. What you have on it stays.".takeIf { isTurningOff },
            ("RemBrowse can't reach the server to see whether it has anything that this device doesn't. " +
                "If you aren't sure, cancel and try again later.").takeIf { question is SyncQuestion.TurnOff && question.isUnsure },
            lossText(question).takeIf { question.kinds.isNotEmpty() }
        ).joinToString("\n\n"),
        confirmLabel = if (isTurningOff) "Turn off" else "Remove",
        onConfirm = { onAnswer(true) },
        onDismiss = { onAnswer(false) },
        isDestructive = question.kinds.isNotEmpty(),
        testTag = "sync_question"
    )
}

/** What this device doesn't have of what is to be deleted. */
private fun lossText(question: SyncQuestion): String {
    val names = listOf(SyncDocs.BOOKMARKS to "bookmarks") + KindRow.entries.map { it.kind to it.title.lowercase() }
    val lost = names.filter { (kind, _) -> kind in question.kinds }.joinToString { (_, name) -> name }
    val whose = when (question) {
        is SyncQuestion.TurnOff -> "it"
        is SyncQuestion.Remove -> question.device.name
    }
    return "This device doesn't have everything $whose has synced: $lost. If no other device has it either, it is gone for good. " +
        "To keep it, cancel and sync it to this device first."
}

@Composable
private fun DeviceCard(device: SyncedDevice, actions: SyncActions) {
    val colors = MaterialTheme.colorScheme
    var showAll by rememberSaveable(device.id) { mutableStateOf(false) }
    ListCard(modifier = Modifier.testTag("sync_device_${device.id}")) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            ) {
                Badge(if (device.isPhone) Icons.Outlined.Smartphone else Icons.Outlined.LaptopChromebook, size = 36.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Last change " + lastCheckedText(device.lastSeenMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                RemIconButton(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Remove ${device.name}",
                    onClick = { actions.onRemoveDevice(device.id) }
                )
            }
            val shown = if (showAll) device.tabs else device.tabs.take(TABS_SHOWN)
            shown.forEach { page ->
                ActionRow(
                    title = page.title.ifBlank { page.url },
                    description = UrlResolver.extractDisplayHost(page.url),
                    icon = Icons.Outlined.Language,
                    onClick = { actions.onOpenPage(page.url) },
                    testTag = "sync_tab"
                )
            }
            if (device.tabs.size > TABS_SHOWN) {
                ActionRow(
                    title = if (showAll) "Show fewer" else "Show all ${device.tabs.size}",
                    description = null,
                    icon = if (showAll) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    onClick = { showAll = !showAll },
                    testTag = "sync_show_all"
                )
            }
        }
    }
}

/** Without a [code] there is one that the user has to unlock the device for ([SyncUiState.isCodeHidden]). */
@Composable
private fun PairingDialog(code: String?, address: String, withPasswords: Boolean, onShow: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        // Kept out of screenshots and the list of recent apps: the code is all it takes
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("Add a device") },
        text = {
            if (code == null) {
                Text(
                    "A code for a new device is waiting, hidden because this page was out of sight. It works once, for ten minutes " +
                        "from when it was made. Choose Done if you don't need it any more.",
                    modifier = Modifier.testTag("sync_code_hidden")
                )
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("On the other device, open Settings → Sync → Add this device, and type this address and code. The code works once, for ten minutes.")
                Text("Server address: ${address.removePrefix("https://")}")
                Text(
                    text = code,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = TerminalMono,
                    // Read out letter by letter
                    modifier = Modifier
                        .semantics { contentDescription = "Code: " + code.replace("-", "").toList().joinToString(" ") }
                        .testTag("sync_pairing_code")
                )
                Text(
                    "Whoever types it gets everything your devices sync, " +
                        (if (withPasswords) "your passwords too, " else "") + "so show it to nobody else."
                )
            }
        },
        confirmButton = {
            if (code == null) PrimaryDialogButton("Show code", modifier = Modifier.testTag("sync_show_code"), onClick = onShow)
            else PrimaryDialogButton("Done", onClick = onClose)
        },
        dismissButton = if (code == null) { { TextButton(onClick = onClose) { Text("Done") } } } else null
    )
}

/** Which of the user's other devices to send the page in front to. */
@Composable
fun SendToDeviceDialog(devices: List<SyncedDevice>, onSend: (SyncedDevice) -> Unit, onDismiss: () -> Unit) {
    RemDialog(title = "Send page to", onDismiss = onDismiss, maxWidth = 420.dp, testTag = "send_to_device") {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            SettingsRows {
                devices.forEachIndexed { index, device ->
                    ActionRow(
                        title = device.name,
                        description = null,
                        icon = if (device.isPhone) Icons.Outlined.Smartphone else Icons.Outlined.LaptopChromebook,
                        onClick = { onSend(device) },
                        testTag = "send_to_${device.id}",
                        place = RowPlace(index, devices.size)
                    )
                }
            }
        }
    }
}

/** A page arrived from another device, or was sent to one. Leaves by itself after a few seconds. */
@Composable
internal fun SyncNoticeBar(notice: SyncNotice?, onShow: (tabId: String) -> Unit, onDismiss: () -> Unit) {
    if (notice == null) return
    LaunchedEffect(notice) {
        delay(if (notice.tabId != null) SYNC_ACTION_NOTICE_MILLIS else SYNC_NOTICE_MILLIS)
        onDismiss()
    }
    NoticeSnackbar(
        testTag = "sync_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        actionLabel = notice.tabId?.let { "Show" },
        actionTestTag = "sync_notice_show",
        onAction = { notice.tabId?.let(onShow) }
    ) {
        Icon(
            imageVector = if (notice.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.Devices,
            contentDescription = if (notice.isError) "Error" else null,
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

private const val SYNC_NOTICE_MILLIS = 4_000L

/** Longer: there is a button to reach. */
private const val SYNC_ACTION_NOTICE_MILLIS = 8_000L
