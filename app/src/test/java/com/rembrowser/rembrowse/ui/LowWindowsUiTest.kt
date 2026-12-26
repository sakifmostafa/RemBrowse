package com.rembrowser.rembrowse.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.net.Uri
import android.view.KeyEvent
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.rembrowser.rembrowse.HomeScreenShortcuts
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.PasswordFiles
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.engine.DevToolsState
import com.rembrowser.rembrowse.engine.EngineFetch
import com.rembrowser.rembrowse.engine.LoginField
import com.rembrowser.rembrowse.engine.iconImageLoader
import com.rembrowser.rembrowse.fakes.FakePagePasswords
import com.rembrowser.rembrowse.fakes.InMemoryPasswordSettingsStore
import com.rembrowser.rembrowse.fakes.InterfaceWindow
import com.rembrowser.rembrowse.fakes.WindowInFront
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.DateTimeKind
import com.rembrowser.rembrowse.model.DateTimeRequest
import com.rembrowser.rembrowse.model.DownloadRequest
import com.rembrowser.rembrowse.model.DownloadedLanguage
import com.rembrowser.rembrowse.model.ExtensionInstallPrompt
import com.rembrowser.rembrowse.model.DevToolsShares
import com.rembrowser.rembrowse.model.ExtensionsUiState
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PermissionRequest
import com.rembrowser.rembrowse.model.PrintPreview
import com.rembrowser.rembrowse.model.PromptOption
import com.rembrowser.rembrowse.model.SaveOffer
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.SshKeyInfo
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TranslationLanguages
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.sync.SyncDocs
import com.rembrowser.rembrowse.ui.components.AddWebPanelDialog
import com.rembrowser.rembrowse.ui.components.BookmarkFolderEditor
import com.rembrowser.rembrowse.ui.components.BookmarksDialog
import com.rembrowser.rembrowse.ui.components.ChooseKeysDialog
import com.rembrowser.rembrowse.ui.components.ClearAllSiteDataDialog
import com.rembrowser.rembrowse.ui.components.CommandPalette
import com.rembrowser.rembrowse.ui.components.ConnectKeyboardDialog
import com.rembrowser.rembrowse.ui.components.DeleteFolderDialog
import com.rembrowser.rembrowse.ui.components.DevToolsPane
import com.rembrowser.rembrowse.ui.components.DevToolsPickingBar
import com.rembrowser.rembrowse.ui.components.DownloadPromptDialog
import com.rembrowser.rembrowse.ui.components.ExtensionInstallPromptDialog
import com.rembrowser.rembrowse.ui.components.ExtensionsPanel
import com.rembrowser.rembrowse.ui.components.ExtensionsPanelActions
import com.rembrowser.rembrowse.ui.components.FolderEditorMode
import com.rembrowser.rembrowse.ui.components.GoToAddressDialog
import com.rembrowser.rembrowse.ui.components.HistoryActions
import com.rembrowser.rembrowse.ui.components.HistoryPanel
import com.rembrowser.rembrowse.ui.components.HomeScreenDialog
import com.rembrowser.rembrowse.ui.components.PagePasswordActions
import com.rembrowser.rembrowse.ui.components.PaneDevTools
import com.rembrowser.rembrowse.ui.components.PaneDevToolsActions
import com.rembrowser.rembrowse.ui.components.PaneKeyboard
import com.rembrowser.rembrowse.ui.components.PagePromptDialog
import com.rembrowser.rembrowse.ui.components.PasswordFilePicker
import com.rembrowser.rembrowse.ui.components.PasswordOfferOverlay
import com.rembrowser.rembrowse.ui.components.PasswordSettingsSection
import com.rembrowser.rembrowse.ui.components.PasswordSuggestionsOverlay
import com.rembrowser.rembrowse.ui.components.PdfPreviewDocument
import com.rembrowser.rembrowse.ui.components.PdfPreviewInfo
import com.rembrowser.rembrowse.ui.components.PermissionPromptOverlay
import com.rembrowser.rembrowse.ui.components.PrintScreen
import com.rembrowser.rembrowse.ui.components.ReadingListSection
import com.rembrowser.rembrowse.ui.components.SavedPasswordDialogs
import com.rembrowser.rembrowse.ui.components.SearchEngineDialog
import com.rembrowser.rembrowse.ui.components.SendToDeviceDialog
import com.rembrowser.rembrowse.ui.components.StandardKeysDialog
import com.rembrowser.rembrowse.ui.components.SyncActions
import com.rembrowser.rembrowse.ui.components.SyncSettingsSection
import com.rembrowser.rembrowse.ui.components.TabGroupEdit
import com.rembrowser.rembrowse.ui.components.TabGroupEditor
import com.rembrowser.rembrowse.ui.components.TerminalSettingsActions
import com.rembrowser.rembrowse.ui.components.TerminalSettingsSection
import com.rembrowser.rembrowse.ui.components.TranslateDialog
import com.rembrowser.rembrowse.ui.components.TranslationActions
import com.rembrowser.rembrowse.ui.components.TranslationSettingsSection
import com.rembrowser.rembrowse.ui.components.WorkspaceDialog
import com.rembrowser.rembrowse.ui.components.WorkspaceEdit
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.keys
import com.rembrowser.rembrowse.viewmodel.DownloadedLanguages
import com.rembrowser.rembrowse.viewmodel.FakePasswordClipboard
import com.rembrowser.rembrowse.viewmodel.FakeScreenLock
import com.rembrowser.rembrowse.viewmodel.LoginOffer
import com.rembrowser.rembrowse.viewmodel.LoginSuggestions
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.SyncQuestion
import com.rembrowser.rembrowse.viewmodel.SyncUiState
import com.rembrowser.rembrowse.viewmodel.SyncedDevice
import com.rembrowser.rembrowse.viewmodel.TerminalUiState
import com.rembrowser.rembrowse.viewmodel.TranslateDialogState
import com.rembrowser.rembrowse.viewmodel.TranslationUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebResponse
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Every dialog and question of RemBrowse where there is least height for it: a laptop's 1280 x 720
 * at an interface size of 150%, and a small phone at 110%, with normal text and with text twice as
 * large. Nothing is squeezed, everything can be scrolled to, and the answers are in sight at once.
 * The terminal's questions, which are cards in a pane, are in TerminalQuestionsUiTest.
 */
@RunWith(AndroidJUnit4::class)
// Text measured as on a device
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LowWindowsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val front = WindowInFront(composeRule)
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(DelicateCoilApi::class)
    @Before
    fun setUp() {
        val noIcons = EngineFetch { request, _ -> WebResponse.Builder(request.uri).statusCode(404).build() }
        SingletonImageLoader.setUnsafe(iconImageLoader(app, noIcons))
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun tearDown() {
        scope.cancel()
        SingletonImageLoader.reset()
    }

    /**
     * Something shown by [content], once [press] was pressed and [then] done, which brought [news],
     * with buttons called [answers] to answer it. In a window lower than [otherBelow], in dp, it is
     * another thing. [givesWay] goes where there is no room for all. [again] brings the same [news]
     * once more.
     */
    private class Shown(
        val name: String,
        vararg val answers: String,
        val press: SemanticsMatcher? = null,
        val then: WindowInFront.() -> Unit = {},
        val news: String? = null,
        val again: (() -> Unit)? = null,
        val otherBelow: Int = 0,
        val givesWay: Set<String> = emptySet(),
        val content: @Composable () -> Unit
    )

    @Test
    fun aLaptopsWindow() = check("w1280dp-h%ddp-mdpi", 720, percent = 150, fontScale = 1f)

    @Test
    fun aLaptopsWindow_withLargeText() = check("w1280dp-h%ddp-mdpi", 720, percent = 150, fontScale = 2f)

    @Test
    fun aSmallPhone() = check("w360dp-h%ddp-xhdpi", 640, percent = 110, fontScale = 1f)

    @Test
    fun aSmallPhone_withLargeText() = check("w360dp-h%ddp-xhdpi", 640, percent = 110, fontScale = 2f)

    @Test
    fun aSmallPhoneSideways() = check("w640dp-h%ddp-xhdpi", 360, percent = 110, fontScale = 1f)

    @Test
    fun aSmallPhoneSideways_withLargeText() = check("w640dp-h%ddp-xhdpi", 360, percent = 110, fontScale = 2f)

    /** What went wrong can go wrong again in the same words, after the user has scrolled away from them. */
    @Test
    fun theSameNewsAgain_comesInSightAgain() {
        val wrong = mutableListOf<String>()
        for (shown in everything) {
            val again = shown.again ?: continue
            val news = listOf(shown.news!!)
            // In the first window that is low enough for them to be scrolled away
            val isInSight = listOf(360, 300, 240, 200).firstNotNullOfOrNull { height ->
                show(shown, "w640dp-h${height}dp-xhdpi", percent = 100, fontScale = 1f) {
                    front.scrollBack()
                    if (front.outOfSight(news).isEmpty()) return@show null
                    again()
                    front.settle()
                    front.outOfSight(news).isEmpty()
                }
            }
            if (isInSight != true) wrong += "${shown.name}: ${if (isInSight == null) "always in sight" else "not in sight again"}"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** As with a key, which needs no button in sight. */
    private fun pressAgain(button: SemanticsMatcher) {
        composeRule.onNode(button and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    /** Presses Ctrl with a key in the window in front, on the way to the keyboard app. */
    private fun pressKeys(text: String) {
        composeRule.runOnUiThread {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                WindowInspector.getGlobalWindowViews().last()
                    .dispatchKeyEventPreIme(KeyEvent(0, 0, action, keys(text).keyCode, 0, KeyEvent.META_CTRL_ON))
            }
        }
        front.settle()
    }

    /** For design review: with room for all of it, at the sizes at either end and at 100%, there also on a phone. */
    @Test
    fun inPictures() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render them", System.getProperty("rembrowse.screenshots") != null)
        val laptop = "w1280dp-h800dp-mdpi"
        for ((window, percent) in listOf(laptop to 80, laptop to 100, laptop to 150, "w360dp-h640dp-xhdpi" to 100)) {
            for (shown in everything) {
                show(shown, window, percent, fontScale = 1f) { front.picture("${shown.name}-${window.substringBefore("dp")}-at-$percent") }
            }
        }
    }

    private fun check(window: String, height: Int, percent: Int, fontScale: Float) {
        val wrong = mutableListOf<String>()
        for (shown in everything) {
            val change = shown.otherBelow * percent / 100
            val wanted = show(shown, window.format(if (height < change) change - 1 else 4000), percent, fontScale) { front.sizes() }
            show(shown, window.format(height), percent, fontScale) {
                front.picture("${shown.name}-${window.substringBefore("dp")}-${fontScale.toInt()}")
                front.faults(shown.answers.toList(), wanted - shown.givesWay, shown.news).mapTo(wrong) { "${shown.name}: $it" }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private fun <T> show(shown: Shown, window: String, percent: Int, fontScale: Float, look: () -> T): T {
        RuntimeEnvironment.setQualifiers(window)
        RuntimeEnvironment.setFontScale(fontScale)
        val interfaceWindow = InterfaceWindow(percent) { RemBrowseTheme(darkTheme = percent != 80) { shown.content() } }
        try {
            front.settle()
            shown.press?.let {
                val button = composeRule.onNode(it)
                // A list makes its items as they come in sight
                if (composeRule.onAllNodes(it).fetchSemanticsNodes().isEmpty()) composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(it)
                runCatching { button.performScrollTo() } // Where there is nothing to scroll, it is in sight
                button.performClick()
                front.settle()
            }
            front.apply(shown.then)
            return look()
        } finally {
            interfaceWindow.close()
        }
    }

    private fun prompt(prompt: PagePrompt): @Composable () -> Unit =
        { PagePromptDialog(prompt, originLabel = "tide-tables.example.com", onResolved = {}) }

    private fun time(kind: DateTimeKind, value: String?, max: String? = null, step: String? = null) =
        prompt(PagePrompt.DateTime("p", "t", DateTimeRequest(kind, value, max = max, step = step), {}, {}))

    private fun settings(section: @Composable () -> Unit): @Composable () -> Unit =
        { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { section() } }

    private val longText = "The harbour office changed the tables for the coming week. Boats that lie at the north quay " +
        "have to leave before the evening tide, and those at the south quay can stay. If you have booked a place, " +
        "your booking is moved to the new time by itself, and you get a message with the new time and place. " +
        "Anyone who can't make the new time can cancel without a charge until noon on the day before."

    private val key = SshKeyInfo(
        "k", "Harbour laptop", "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIJ8n1s0mE2kYvQ4cT7uW9xZ3bN5dF6gH1jK2lM4pR8sT Harbour laptop",
        "SHA256:cdvxaIN6RP+t0WZSOrRvWO69Dj2Sd3N/aAjUkR2+gfg", 0
    )
    private val notAKey = "That isn't a private key. Paste the whole file, from \"-----BEGIN\" to \"-----END … KEY-----\"."
    private val terminalActions = TerminalSettingsActions(
        onSaveHost = { _, _, _ -> }, onDeleteHost = {}, onConnectHost = {}, onGenerateKey = { key },
        onImportKey = { _, _, _ -> Result.failure(IllegalArgumentException(notAKey)) },
        onDeleteKey = {}, onForgetKnownHost = {}, onSetFontSize = {}
    )
    private val terminal = settings {
        TerminalSettingsSection(TerminalUiState(hosts = listOf(SshHost("h", "Harbour", "harbour.example", username = "me")), keys = listOf(key)), terminalActions)
    }

    private val laptop = SyncedDevice("a", "Laptop in the harbour office", isPhone = false, lastSeenMillis = 0, tabs = emptyList())
    private val syncedKinds = setOf(SyncDocs.READING_LIST, SyncDocs.HISTORY, SyncDocs.PASSWORDS)

    /** Settings → Sync with all of it synced, which makes the longest texts. */
    private fun sync(
        pairingCode: String? = null, isCodeHidden: Boolean = false, question: SyncQuestion? = null, needsScreenLock: Boolean = false
    ) = settings {
        val state = SyncUiState(
            address = "https://sync.example.com", deviceName = "Phone", kinds = syncedKinds,
            pairingCode = pairingCode, isCodeHidden = isCodeHidden, question = question, needsScreenLock = needsScreenLock
        )
        SyncSettingsSection(state, SyncActions())
    }

    /** A card over a page, which has about the room that the toolbar and the rail leave it. */
    private fun overPage(card: @Composable BoxScope.() -> Unit): @Composable () -> Unit =
        { Box(Modifier.fillMaxSize().padding(start = 56.dp, top = 56.dp), content = card) }

    private fun permission(vararg kinds: SitePermissionKind, onceToo: Boolean, findBarOpen: Boolean = false) = overPage {
        PermissionPromptOverlay(
            request = PermissionRequest(
                "p", "t", "https://tide-tables.example.com", "tide-tables.harbour-office.example.com", kinds.toSet(),
                embeddedHost = "accounts.harbour-office.example.org", offersAllowOnce = onceToo
            ),
            findBarOpen = findBarOpen,
            onAnswer = { _, _ -> }
        )
    }

    /** What there is to say in the developer tools' place, below a page that has shared its pane with them. */
    private fun developerTools(state: DevToolsState) = overPage {
        val actions = object : PaneDevToolsActions {
            override fun isOpen(tabId: String) = true
            override fun stopPicking(tabId: String) = Unit
            override fun tryAgain(tabId: String) = Unit
            override fun close(tabId: String) = Unit
            override fun resize(isBeside: Boolean, share: Float) = Unit
            override fun keepSize() = Unit
            override fun resetSize(isBeside: Boolean) = Unit
        }
        DevToolsPane(
            "t", state, PaneDevTools(mapOf("t" to state), DevToolsShares(), actions) { _, _ -> }, compact = true,
            keyboard = PaneKeyboard(), modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.5f)
        )
    }

    private val harbour = "https://accounts.members.harbour-office-of-the-northern-islands.example.org"
    private val username = "harbour.master@northern-islands.example.org"

    private fun offer(what: SaveOffer, username: String = this.username) = overPage {
        PasswordOfferOverlay(LoginOffer(1, "t", harbour, username, what), findBarOpen = false, PagePasswordActions())
    }

    /** How often [offer] couldn't be saved, as the view model counts it. */
    private var failures by mutableIntStateOf(1)

    private fun suggestions(origin: String) = overPage {
        val logins = listOf(username, "bob", "").mapIndexed { i, name -> SavedLogin("$i", origin, name, changedMillis = 0) }
        PasswordSuggestionsOverlay(LoginSuggestions(LoginField("t", origin), logins), PagePasswordActions())
    }

    /** When the passwords were saved, which the screen says: the same minute in every window. */
    private val savedAt = System.currentTimeMillis()

    /**
     * Settings → Passwords with two saved, which are synced, as more is said then; and what [then]
     * opens with one. A screen lock, if there is one, is opened when asked for.
     */
    private fun passwords(
        hasLock: Boolean = true,
        isLost: Boolean = false,
        then: SavedPasswordsViewModel.(SavedLogin) -> Unit = {}
    ): @Composable () -> Unit = {
        val files = LocalContext.current.contentResolver
        val onPages = remember {
            val store = PasswordStore(folder.newFolder(), FakePasswordKey())
            PasswordsViewModel(FakePagePasswords(), store, InMemoryPasswordSettingsStore(), scope, Dispatchers.Unconfined)
        }
        val lock = remember { FakeScreenLock(hasLock) }
        val saved = remember {
            val key = FakePasswordKey()
            val store = PasswordStore(folder.newFolder(), key) { savedAt }
            store.save(LoginWithPassword(harbour, username, "Tr0ub4dor&3"))
            store.save(LoginWithPassword(harbour, "bob", "hunter2"))
            if (isLost) key.delete()
            SavedPasswordsViewModel(store, lock, FakePasswordClipboard(), PasswordFiles(files), scope, Dispatchers.Unconfined)
        }
        settings { PasswordSettingsSection(onPages, saved, PasswordFilePicker({}, {}), isSynced = true) }()
        SavedPasswordDialogs(saved, isSynced = true)
        LaunchedEffect(saved) {
            saved.uiState.value.list?.logins?.first { it.username == username }?.let { saved.then(it) }
            if (lock.asked.isNotEmpty()) lock.answer()
        }
    }

    private val importedFile = Uri.parse("content://files/passwords.csv")
    private val importedText = "url,username,password\n$harbour,$username,changed\nhttps://new.example,x,y\nandroid://app,x,y\n"

    private fun homeScreen(isThere: Boolean) = @Composable {
        val page = HomeScreenPage("https://tide-tables.example.com/${if (isThere) "tides" else "charts"}", "Tide tables for the coming week")
        val homeScreen = remember {
            if (isThere) {
                val shortcut = ShortcutInfo.Builder(app, page.shortcutId).setShortLabel(page.name).setIntent(Intent(Intent.ACTION_VIEW)).build()
                app.getSystemService(ShortcutManager::class.java).requestPinShortcut(shortcut, null)
            }
            HomeScreenShortcuts(app) { emptyMap() }
        }
        HomeScreenDialog(page, homeScreen, onDone = {}, onEnterTaken = {}, onDismiss = {})
    }

    private fun group(edit: TabGroupEdit): @Composable () -> Unit = {
        val tab = BrowserTab(id = "t", url = "https://tide-tables.example.com/", title = "Tide tables")
        val tabs = GroupedTabs(listOf(tab, tab.copy(id = "u", groupId = "g")), listOf(TabGroup("g", "Harbour", "blue")))
        TabGroupEditor(edit, tabs, { _, _, _ -> }, { _, _ -> }, { _, _ -> }, {})
    }

    private fun workspace(edit: WorkspaceEdit): @Composable () -> Unit = {
        val tab = BrowserTab(id = "t", url = "https://tide-tables.example.com/", title = "Tide tables", workspaceId = "w")
        val state = BrowserUiState(
            tabs = listOf(tab, tab.copy(id = "u", isPrivate = true)),
            workspaces = listOf(Workspace("w", "Everything about the harbours of the north", "work"), Workspace("v", "Home", "home")),
            workspaceId = "w"
        )
        WorkspaceDialog(edit, state, { _, _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {})
    }

    private class NoDocument : PdfPreviewDocument(File("none.pdf")) {
        override fun open(onOpened: (PdfPreviewInfo?) -> Unit): Request {
            onOpened(null)
            return Request()
        }

        override fun close() = Unit
    }

    /** In the place of a print's pages. */
    private val preview = setOf("Couldn't show a preview", "You can still save this page as a PDF or print it.")
    private val print: @Composable () -> Unit = {
        PrintScreen(
            preview = PrintPreview("t", "none.pdf", "Tide tables for the coming week, with charts", "https://tide-tables.example.com/", serial = 1),
            onSaveAsPdf = { false }, onPrint = {}, onCancel = {}, openDocument = { NoDocument() }
        )
    }

    private val everything = listOf(
        Shown("page alert", "OK", content = prompt(PagePrompt.Alert("p", "t", null, longText) {})),
        Shown("page question", "Leave", "Stay", content = prompt(PagePrompt.Confirm("p", "t", "Leave this page?", longText, {}, {}, "Leave", "Stay"))),
        Shown("page asks for text", "OK", "Cancel", content = prompt(PagePrompt.TextInput("p", "t", null, longText, "", {}, {}))),
        Shown("sign in", "Sign in", "Cancel", content = prompt(PagePrompt.Authentication(
            "p", "t", null, longText, passwordOnly = false, defaultUsername = "me", previousAttemptFailed = true, { _, _ -> }, {},
            site = "accounts.members.harbour-office-of-the-northern-islands.example.org"
        ))),
        Shown("list of options", "Done", "Cancel", content = prompt(PagePrompt.Choice(
            "p", "t", "Choose the quays", null, multiple = true, options = listOf(PromptOption("n", "North quay"), PromptOption("s", "South quay")), {}, {}
        ))),
        // Typed in where there is no room for a calendar or a clock
        Shown("date", "OK", "Cancel", "Clear", otherBelow = 560, content = time(DateTimeKind.DATE, "2026-12-24")),
        Shown("date and time", "Next", "Cancel", "Clear", otherBelow = 560, content = time(DateTimeKind.DATE_TIME, "2026-12-24T18:30")),
        Shown("month", "Cancel", "Clear", content = time(DateTimeKind.MONTH, "2026-12")),
        Shown("time", "OK", "Cancel", "Clear", otherBelow = 560, content = time(DateTimeKind.TIME, "18:30")),
        Shown("time with seconds past its limit", "OK", "Cancel", "Clear", otherBelow = 560, content = time(DateTimeKind.TIME, "18:30:05", max = "17:00:00", step = "1")),
        Shown("time after a date", "OK", "Back", "Cancel", "Clear", press = hasText("Next") and hasClickAction(), otherBelow = 560,
            content = time(DateTimeKind.DATE_TIME, "2026-12-24T18:30")),
        Shown("color", "OK", "Cancel", content = prompt(PagePrompt.Color("p", "t", "#1e88e5", emptyList(), {}, {}))),
        Shown("download", "Download", "Cancel") {
            DownloadPromptDialog(
                DownloadRequest("t", "https://tide-tables.example.com/a.pdf", "Tide tables for the coming week, with charts and all the times of the ferries.pdf",
                    "application/pdf", 2_400_000, skipConfirmation = false, body = "".byteInputStream()),
                onDecision = {}
            )
        },
        Shown("extension", "Add", "Cancel") {
            ExtensionInstallPromptDialog(
                ExtensionInstallPrompt(
                    "e", "Tide tables for every harbour", "2.4.1",
                    listOf("Access your data for all websites", "Read and modify bookmarks", "Access browsing history", "Display notifications to you",
                        "Access browser tabs", "Store unlimited amount of client-side data", "Control browser proxy settings", "Access your location"),
                    dataCollection = listOf("browsingActivity", "personallyIdentifyingInfo"), offersTechnicalData = true, onDecision = { _, _ -> }
                ),
                onDecision = { _, _ -> }
            )
        },
        Shown("remove extension", "Remove", "Cancel", press = hasContentDescription("Remove Tide tables for every harbour")) {
            ExtensionsPanel(
                ExtensionsUiState(installedExtensions = listOf(InstalledExtension("e", "Tide tables for every harbour", "2.4.1", "", enabled = true))),
                ExtensionsPanelActions({}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {})
            )
        },
        Shown("new folder", "Create", "Cancel") { BookmarkFolderEditor(FolderEditorMode.Create, { _, _ -> }, {}) },
        Shown("rename folder", "Rename", "Cancel") { BookmarkFolderEditor(FolderEditorMode.Rename, { _, _ -> }, {}, initialName = "Boats") },
        Shown("folder icon", "Save", "Cancel") { BookmarkFolderEditor(FolderEditorMode.ChangeIcon, { _, _ -> }, {}, initialName = "Boats") },
        Shown("delete folder", "Delete folder", "Cancel") {
            DeleteFolderDialog(BookmarkFolder("f", "Boats, harbours, ferries and everything on the northern islands"), 12, {}, {})
        },
        Shown("clear history", "Clear", "Cancel", press = hasTestTag("history_clear")) {
            HistoryPanel(
                List(3) { HistoryEntry("https://$it.example/", "Page $it", 0) }, keepHistory = true, actions = HistoryActions({}, {}, {}),
                isSynced = true
            )
        },
        Shown("remove languages", "Remove all", "Cancel", press = hasTestTag("translation_remove_all"), content = settings {
            TranslationSettingsSection(
                TranslationUiState(isSupported = true, downloaded = DownloadedLanguages.Ready(listOf(DownloadedLanguage("de", 30_000_000), DownloadedLanguage("fr", 30_000_000)))),
                TranslationActions()
            )
        }),
        Shown("turn off sync", "Turn off", "Cancel", content = sync(question = SyncQuestion.TurnOff(emptySet()))),
        Shown("turn off sync, with something to lose", "Turn off", "Cancel",
            content = sync(question = SyncQuestion.TurnOff(syncedKinds + SyncDocs.BOOKMARKS, isUnsure = true))),
        Shown("remove a device", "Remove", "Cancel", content = sync(question = SyncQuestion.Remove(laptop, syncedKinds + SyncDocs.BOOKMARKS))),
        Shown("no screen lock to sync passwords", "OK", content = sync(needsScreenLock = true)),
        Shown("add a device", "Done", content = sync(pairingCode = "KX4M-7PQ2-9RTW-3HVN")),
        Shown("add a device, code hidden", "Done", "Show code", content = sync(isCodeHidden = true)),
        Shown("send to device", "Close") { SendToDeviceDialog(listOf(laptop, laptop.copy(id = "b", name = "Phone")), {}, {}) },
        Shown("clear site data", "Clear", "Cancel") { ClearAllSiteDataDialog({}, {}) },
        Shown("keys for a command", "Use these keys", "Cancel") { ChooseKeysDialog(BrowserShortcut.PICK_ELEMENT, remember { Shortcuts() }, {}) },
        Shown("keys that another command has", "Move them here", "Cancel", press = hasTestTag("shortcut_standard"),
            news = "History has these keys. If you move them here, it has none. Ctrl+P won't work in a terminal.",
            again = { pressAgain(hasTestTag("shortcut_standard")) }) {
            ChooseKeysDialog(BrowserShortcut.PRINT, remember { Shortcuts().apply { choose(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+P")) } }, {})
        },
        Shown("keys for one with others", "Move them here", "Cancel", then = { pressKeys("Ctrl+H") },
            news = "History has these keys. If you move them here, it has none. Ctrl+R and F5 will stop working. " +
                "Ctrl+H won't work in a terminal.",
            again = { pressKeys("Ctrl+H") }) {
            ChooseKeysDialog(BrowserShortcut.RELOAD, remember { Shortcuts() }, {})
        },
        // There is no more to say about any keys than about these. With large text it takes scrolling to read to the end
        Shown("keys that change a lot", "Move them here", "Cancel", then = { pressKeys("Ctrl+\\") }) {
            ChooseKeysDialog(BrowserShortcut.FOCUS_ADDRESS_BAR, remember { Shortcuts() }, {})
        },
        Shown("keys without a keyboard", "OK") { ConnectKeyboardDialog(BrowserShortcut.PICK_ELEMENT, {}) },
        Shown("standard keys", "Bring back", "Cancel") { StandardKeysDialog({}, {}) },
        Shown("search engine", "Close") { SearchEngineDialog(CustomSearchEngine("", "", ""), { _, _ -> }, {}) },
        Shown("translate", "Close") {
            TranslateDialog(
                TranslationUiState(
                    isSupported = true, languages = TranslationLanguages(listOf("de"), listOf("en")),
                    dialog = TranslateDialogState("t", "tide-tables.example.com", from = "de", to = "en", downloadBytes = 23_000_000, asksAboutMetered = true)
                ),
                TranslationActions()
            )
        },
        Shown("no bookmarks", "Close") { BookmarksDialog(emptyList(), {}, {}, {}) },
        Shown("nothing to read", "Close") {
            BookmarksDialog(emptyList(), {}, {}, {}, readingList = ReadingListSection(emptyList(), {}, {}, { _, _ -> }, {}), showReadingListFirst = true)
        },
        Shown("go to address") { GoToAddressDialog("https://tide-tables.example.com/", emptyList(), emptyList(), compact = false, onNavigate = {}, onNavigateInNewTab = {}, onSelectTab = {}, onDismiss = {}) },
        Shown("command palette") { CommandPalette(emptyList(), emptyList(), onNavigate = {}, onSelectTab = {}, onDismiss = {}) },
        Shown("print", givesWay = preview, content = print),
        Shown("print, not saved", press = hasText("Save as PDF") and hasClickAction(), givesWay = preview,
            news = "Couldn't save the PDF to Downloads. Try again, or use Print… to save it from Android's print options.",
            again = { pressAgain(hasText("Save as PDF")) }, content = print),
        Shown("add host", "Save", "Cancel", press = hasTestTag("terminal_add_host"), content = terminal),
        Shown("generate key", "Generate", "Cancel", press = hasTestTag("terminal_generate_key"), content = terminal),
        Shown("import key", "Import", "Cancel", press = hasTestTag("terminal_import_key"), content = terminal),
        Shown("import key, not one", "Import", "Cancel", press = hasTestTag("terminal_import_key"), then = {
            type("import_key", "ssh-ed25519 AAAA")
            press("import_confirm")
        }, news = notAKey, again = { front.press("import_confirm") }, content = terminal),
        Shown("public key", "Copy", "Done", press = hasTestTag("terminal_key_k"), content = terminal),
        Shown("camera and microphone", "Block", "Allow this time", "Allow",
            content = permission(SitePermissionKind.CAMERA, SitePermissionKind.MICROPHONE, onceToo = true)),
        Shown("cookies, below the find bar", "Block", "Allow",
            content = permission(SitePermissionKind.STORAGE_ACCESS, onceToo = false, findBarOpen = true)),
        Shown("save password", "Never for this site", "Not now", "Save", content = offer(SaveOffer.Save)),
        Shown("developer tools that didn't open", "Try again", "Close developer tools", content = developerTools(DevToolsState(hasFailed = true))),
        Shown("choosing an element for the developer tools", "Cancel", content = overPage {
            DevToolsPickingBar(isColour = false, onCancel = {}, modifier = Modifier.align(Alignment.BottomCenter))
        }),
        Shown("developer tools out of reach", "Close developer tools", content = developerTools(DevToolsState(isPageOutOfReach = true))),
        Shown("save password, may be a code", "Never for this site", "Not now", "Save", content = offer(SaveOffer.Save, username = "")),
        Shown("save password, not saved", "Never for this site", "Not now", "Save", news = "It couldn't be saved just now. Try again.",
            again = { failures++ }, content = overPage {
                PasswordOfferOverlay(LoginOffer(1, "t", harbour, username, SaveOffer.Save, failures = failures), findBarOpen = false, PagePasswordActions())
            }),
        Shown("update password", "Never for this site", "Not now", "Update",
            content = offer(SaveOffer.Update(SavedLogin("a", harbour, username, 0), sameAs = SavedLogin("b", harbour, "bob", 0)))),
        Shown("password for which account", "Never for this site", "Not now", "Save",
            content = offer(SaveOffer.Which(listOf(SavedLogin("a", harbour, username, 0), SavedLogin("b", harbour, "bob", 0))), username = "")),
        Shown("use a password", "Close (Esc)", news = username, content = suggestions(harbour)),
        Shown("use a password on an insecure page", "Close (Esc)", content = suggestions("http://192.168.1.20")),
        Shown("saved password", "Delete", "Edit", content = passwords { open(it) }),
        Shown("saved password, copied", "Delete", "Edit", news = "Copied. It leaves the clipboard after a minute.",
            again = { pressAgain(hasContentDescription("Copy password")) }, content = passwords {
                open(it)
                copy()
            }),
        Shown("edit password", "Save", content = passwords {
            open(it)
            startEditing()
        }),
        Shown("edit password, name taken", "Save", then = {
            type("password_edit_username", "bob")
            press("password_edit_save")
        }, news = "Another password for this site has that username already.", again = { front.press("password_edit_save") }, content = passwords {
            open(it)
            startEditing()
        }),
        Shown("delete password", "Delete", "Cancel", press = hasTestTag("password_delete"), content = passwords { open(it) }),
        Shown("import passwords", "Import", "Cancel", content = passwords {
            shadowOf(app.contentResolver).registerInputStream(importedFile, importedText.byteInputStream())
            readImport(importedFile)
        }),
        Shown("start again with the passwords that are synced", "Start again", "Cancel", press = hasTestTag("password_start_again"),
            content = passwords(isLost = true)),
        Shown("no screen lock", "OK", content = passwords(hasLock = false) {
            open(it)
            show()
        }),
        Shown("add to Home screen", "Add", content = homeScreen(isThere = false)),
        Shown("rename on Home screen", "Rename", content = homeScreen(isThere = true)),
        Shown("add a web panel", "Add", content = { AddWebPanelDialog("https://tide-tables.example.com/", { _, _ -> false }, {}, {}) }),
        Shown("no web address", "Add", press = hasTestTag("add_panel_confirm"), news = "Enter a web address, such as example.com.",
            again = { front.press("add_panel_confirm") }, content = { AddWebPanelDialog("tide tables", { _, _ -> false }, {}, {}) }),
        Shown("new group", "Create", "Cancel", content = group(TabGroupEdit.New("t"))),
        Shown("rename group", "Rename", "Cancel", content = group(TabGroupEdit.Rename("g"))),
        Shown("group colour", "Save", "Cancel", content = group(TabGroupEdit.Recolour("g"))),
        Shown("new workspace", "Create", "Cancel", content = workspace(WorkspaceEdit.New())),
        Shown("rename workspace", "Rename", "Cancel", content = workspace(WorkspaceEdit.Rename("w"))),
        Shown("workspace icon", "Save", "Cancel", content = workspace(WorkspaceEdit.ChangeIcon("w"))),
        Shown("delete workspace", "Delete workspace", "Cancel", content = workspace(WorkspaceEdit.Delete("w")))
    )
}
