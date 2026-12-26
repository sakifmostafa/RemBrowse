package com.rembrowser.rembrowse.fakes

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.viewinterop.AndroidView
import com.rembrowser.rembrowse.data.DevToolsSizeStore
import com.rembrowser.rembrowse.data.InMemorySecretStore
import com.rembrowser.rembrowse.data.InMemoryTerminalStore
import com.rembrowser.rembrowse.data.NoDevToolsSizes
import com.rembrowser.rembrowse.data.NoWebPanels
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.TerminalStore
import com.rembrowser.rembrowse.data.WebPanelStore
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.terminal.SshConnector
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.ui.LocalShortcuts
import com.rembrowser.rembrowse.ui.RemBrowseScreen
import com.rembrowser.rembrowse.ui.Shortcuts
import com.rembrowser.rembrowse.ui.components.LocalPaneKeyboard
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DevToolsViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.TerminalViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * RemBrowse's screen in an [InterfaceWindow], whose size follows the setting as MainActivity has
 * it follow, with a real page view for every web page.
 */
internal class InterfaceBrowser(
    interfaceSize: Int = 100,
    connector: SshConnector = FakeSshConnector(),
    terminals: TerminalStore = InMemoryTerminalStore(),
    passwords: PasswordStore? = null,
    devToolsSizes: DevToolsSizeStore = NoDevToolsSizes,
    isPhone: Boolean = false,
    private val shortcuts: Shortcuts = Shortcuts(),
    webPanels: WebPanelStore = NoWebPanels
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val engine = FakeBrowserEngine()
    val browser = BrowserViewModel(
        engine,
        FakeBrowserStateRepository(PersistedBrowserState(settings = BrowserSettings(interfaceSize = interfaceSize))),
        webPanelStore = webPanels
    )
    val extensions = FakeExtensionManager()
    private val extensionsVm = ExtensionsViewModel(extensions, FakeAmoApiClient(), scope)
    private val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), scope, Dispatchers.Unconfined)
    private val mainHandler = Handler(Looper.getMainLooper())
    val terminal = TerminalViewModel(
        store = terminals,
        secrets = InMemorySecretStore(),
        connector = connector,
        scope = scope,
        postToMain = { mainHandler.post(it) },
        onTabTitleChanged = browser::setTerminalTitle
    )
    val chrome = BrowserChromeState()

    /** The sign-in forms on its pages, which only a browser with passwords looks at. */
    val signIns = FakePagePasswords()
    private val passwordsVm = passwords?.let { store ->
        PasswordsViewModel(signIns, store, InMemoryPasswordSettingsStore(), scope, Dispatchers.Unconfined).apply { setAutofillApp(false) }
    }

    val devTools = DevToolsViewModel(engine.devTools, devToolsSizes, isPhone).also { browser.onScriptStoppedUnseen = it::onStoppedUnseen }

    /** Every page view made, with its tab: a tab with two has had its view made again. */
    val pages = mutableListOf<Pair<String, PaneGeckoView>>()

    /** The same for the developer tools. */
    val tools = mutableListOf<Pair<String, PaneGeckoView>>()
    lateinit var window: InterfaceWindow
    lateinit var inputModes: InputModeManager

    /** The view of the terminal on screen. */
    val terminalView: TerminalScreenView get() = terminalIn(window.view)!!

    /** Shows the screen; what should be open at the start is opened in [browser] before. */
    fun show(dark: Boolean = true) {
        window = InterfaceWindow(browser.uiState.value.settings.interfaceSize) {
            inputModes = LocalInputModeManager.current
            CompositionLocalProvider(LocalSiteIconsEnabled provides false, LocalShortcuts provides shortcuts) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browser,
                        extensionsViewModel = extensionsVm,
                        downloadsViewModel = downloadsVm,
                        terminalViewModel = terminal,
                        passwordsViewModel = passwordsVm,
                        devToolsViewModel = devTools,
                        devToolsViewport = { tabId, modifier ->
                            val keyboard = LocalPaneKeyboard.current
                            AndroidView(
                                modifier = modifier,
                                factory = { context ->
                                    PaneGeckoView(context).apply {
                                        takesCode = true
                                        tools += tabId to this
                                        keyboard?.taker = { requestFocus() }
                                    }
                                }
                            )
                        },
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        onFocusWebContent = { tab -> pages.lastOrNull { it.first == tab }?.second?.requestFocus() },
                        paneViewport = { tab, modifier ->
                            AndroidView(
                                modifier = modifier.fillMaxSize(),
                                factory = { context -> PaneGeckoView(context).also { pages += tab.id to it } }
                            )
                        },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        scope.launch {
            browser.uiState.map { it.settings.interfaceSize }.distinctUntilChanged().collect(window.scale::choose)
        }
    }

    private fun terminalIn(view: View): TerminalScreenView? = when (view) {
        is TerminalScreenView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { terminalIn(view.getChildAt(it)) }
        else -> null
    }

    fun close() {
        terminal.closeAll()
        scope.cancel()
        if (::window.isInitialized) window.close()
    }
}
