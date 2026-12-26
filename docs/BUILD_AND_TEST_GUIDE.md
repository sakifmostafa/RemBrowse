# RemBrowse Build & Test Guide

This guide covers building, testing, and signing **RemBrowse** (`com.rembrowser.rembrowse`) on Android Laptop / Googlebook OS (Debian Linux VM) or any Linux/macOS/Windows workstation.

---

## 1. Prerequisites

On Ubuntu 22.04 or later, one script sets up everything below (a JDK, the Android SDK's command-line tools, platform 37.2, build tools 36.0.0 and platform tools, and `ANDROID_HOME` in `~/.bashrc`). It is safe to run again:

```bash
bash scripts/setup-build-server.sh
```

Or by hand:

* **JDK 21** (OpenJDK 21; project compiles bytecode targeting Java 17):
  ```bash
  sudo apt-get update && sudo apt-get install -y openjdk-21-jdk-headless unzip
  ```
  A Java runtime without the compiler (`javac`) isn't enough: Gradle stops with "does not provide the required capabilities: [JAVA_COMPILER]". Without sudo, unpack a JDK 21 such as [Eclipse Temurin](https://adoptium.net/temurin/releases/?version=21) in your home folder and set `JAVA_HOME` to it, then run the script with `SKIP_APT=1`. The build server does this: its JDK is at `~/android-sdk/jdk-21`, set in `~/.bashrc`.
* **Android CLI** (`android`) & Android SDK 37.2 (API level 37's second minor release; GeckoView needs it since 161 to compile against, set in `app/build.gradle.kts` as `release(37) { minorApiLevel = 2 }`):
  ```bash
  curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh | bash
  android sdk install platforms/android-37.2 build-tools/36.0.0 platform-tools
  ```
* **The build tools themselves** are fetched by Gradle; nothing to install: Gradle 9.9.4 (the wrapper) and Android Gradle Plugin 9.5.3, which compiles the Kotlin code itself with Kotlin 2.5.0 (there is no separate Kotlin Android plugin; the version is pinned in the root `build.gradle.kts`). Both need a JDK 17 or newer to run. Gradle 9 writes its problems report (compiler warnings) to `build/reports/problems/` at the repository root; it is scratch output, not a release file, and `.gitignore` leaves it out.
* Ensure `local.properties` points to your Android SDK directory:
  ```properties
  sdk.dir=/home/droid/Android/Sdk
  ```

---

## 2. Shared Storage (`virtiofs`) Cache Optimization

When working inside `/storage/emulated/10/...` on Android Laptop / Googlebook OS, always redirect Gradle's project cache to the VM's native `ext4` disk (`$HOME/.cache/projects/...`) to avoid FUSE lock contention and slow metadata I/O:

```bash
PROJECT_CACHE_DIR="$HOME/.cache/projects/$(basename "$PWD")-$(pwd -P | sha1sum | cut -c1-8)/gradle"
```

> **Memory Tip (4 GB VM)**: Run `testDebugUnitTest` and `assembleDebug` as separate commands with `--no-daemon` so Robolectric's test worker and Gradle's packaging task do not compete for RAM simultaneously.

---

## 3. Running Automated Tests

Run all the tests, about 2,000 (JVM unit tests, Robolectric persistence and headless Jetpack Compose UI tests):

```bash
./gradlew testDebugUnitTest --no-daemon \
  --project-cache-dir="$HOME/.cache/projects/$(basename "$PWD")-$(pwd -P | sha1sum | cut -c1-8)/gradle"
```

Run a single test class:

```bash
./gradlew testDebugUnitTest --no-daemon \
  --tests "com.rembrowser.rembrowse.viewmodel.BrowserViewModelTest" \
  --project-cache-dir="$HOME/.cache/projects/$(basename "$PWD")-$(pwd -P | sha1sum | cut -c1-8)/gradle"
```

Test suites included:
* `MouseAffordancesUiTest` — the middle button on rail tabs, pinned sites, tab switcher cards, bookmarks and History; right-click menus on the cards, bookmarks and History rows; a finger's long press opening the same menus while a held mouse click and a quick tap stay a click; plain clicks unchanged.
* `NoticeLayoutUiTest` — a notice is as wide as its text on a wide window, stops at 520dp with its buttons kept, and is one polite live region with its buttons.
* `TouchHapticsUiTest` — haptics for a finger: Settings switches and Match case (on and off), a switcher card's long press, a tab picked up and dropped, a divider double-tapped; nothing for the same with a mouse, a screen reader or a touchpad click that arrives as a finger with a button down (which also doesn't open a card's long-press menu); a click held on a rail tab opens its menu with the long-press haptic.
* `SplitDividerMouseTest` / `PaneGeckoViewTest` — dragging a divider with a mouse (every step followed, side by side, stacked and nested, past a limit and back, one save per drag, a split that turns), double-click with and without a slip, the other mouse buttons, the resize cursor over the whole grip and during a drag, finger drag and double-tap; a pane's web view giving up its cursor while the chrome has the pointer; and a pane that moved noticed once its view is there, which is how a page learns its place on the screen.
* `OneAndTwoLayoutUiTest` — the One left, two right layout from the Split menu.
* `TouchpadInputFilterTest` — touchpad input for a page's web view: a touchpad right click (a finger pointer from a mouse source) passed on as a mouse right click with its button and position, a touchpad click-and-drag kept a mouse drag, fingers resting mid-scroll or a small nudge never reaching the page, a scroll passed on whole (press, then the move past the slop) once it moves, and touchscreen input and real mouse clicks left alone.
* `AddressBarSelectionTest` / `AddressFieldTest` — the address bar with a mouse and with a touchpad (through the same filter as the window), on real text measurement: a click into the bar selects the address and a second click places the caret, double-click selects the word between punctuation (also straight away on the unfocused bar), drags select what they cover (also from the unfocused bar), triple-click selects all, focus from the keyboard selects all, and the right-click menu cuts, copies, pastes (on one line), pastes and goes, selects all and greys out what it cannot do; plus the word, paste and click-counting rules on their own.
* `TouchpadWindowsTest` — a touchpad click in a dialog reaches it as a mouse click.
* `PageContextMenuTest` / `PageContextMenuUiTest` — the right-click menu: the rows for a link, a picture or video, a linked picture and the page itself, what is not opened or copied (`javascript:`, `mailto:` links are only copied, `blob:` media), Back greyed out with nowhere to go, the copy texts; and on the real screen, opening it for a link, a video and the page, copying to the clipboard and reloading from it.
* `PageSurfaceTest` — with a real GeckoView, a texture-backed page keeps one compositor surface across frames (stock GeckoView swaps it on every frame) except for the one frame after GeckoView asks for a new surface, and each Page rendering choice sets the view up as described; plus the setting's storage and its radio group in Settings.
* `FindInPageTest` / `FindInPageUiTest` — find in page: only on web pages, searching as you type, answers for older text dropped, next, previous and match case, clearing, closing with Esc or ×, closing when another tab takes focus, the count after a new page, and how the count reads.
* `EngineWindowTest` — which reports and calls of an engine window count: the blank page a new window starts on kept from the tab's address while its page is on the way (and taken when it was asked for, comes later, or the engine opened the window itself), and "inactive" told once to a background session, again after it was active, went to another page, was in a view or was opened anew.
* `TabPageTest` — the page a tab is on: a page counts once it has arrived, and not as secure until the engine says so; another page of the same site is told from one that moved within itself; where Back and Forward lead shows at once, also when they are pressed twice or while a page loads, but not a page the one on screen loads meanwhile; an address no page came from (nothing, a file, a page the user stayed on, a failure the page on screen made up) gives way to the page on screen, a link to one changes nothing, an error page still counts, and is known as one from the moment it comes, also when the engine had kept it for Back, while a page at an address that failed before is none; a tab with nothing to show keeps the address but becomes the start page after a file; what the page on screen says of itself is held back while another address shows; and leaving a page is agreed to once, also when the next one fails. And where a tab goes on after its page's process died: the page it was on, loaded on top of a state collected before it, or without any state, and not when the state is on that page; such a state gives the Back history only, not its page's scroll position; a state from before a new window's page came doesn't replace the history; a page that dies again soon waits for the user, unless it is out of sight; and Back, Forward or another address from such a page keep the history.
* `PageKeysTest` — when a page's text box is cut off from the keyboard, and that a key sent to the page's window then is the one GeckoView sends a page without a text box.
* `ArrivedPageListenerTest` — what the engine says of the page at an address is known by the time GeckoView tells the app of that address, also when several are on their way; frames don't count.
* `QuickTypingTest` — the address bar and the add-on search keep letters typed before the view model's answer to the ones before has come back, and a letter taken back is taken back for the view model too.
* `RecompositionTest` — what redraws: typing in the address bar leaves the rail and the panes alone, a divider's drag the rail and the toolbar, a page's load progress the rail and the toolbar, a background tab the panes; and the palette's history rows are the first of the whole filtered list.
* `UnseenPanesTest` — panes under a fullscreen page, and every page while the window is away, are paused and resume when seen again; a background tab stays in the background; a page in a call keeps running wherever it is.
* `FullscreenWindowEffectTest` — every time a page goes fullscreen, the window is restored when it leaves (or when the screen goes away), and the update status never ends in two full stops.
* `PaneLayoutTest` — the layout tree: presets, splitting a pane on each side, replacing and moving tabs, the four-pane limit, removing panes, ratios, geometry and drop zones, and cleaning up invalid trees.
* `UrlResolverTest` — address vs. search detection, display form, favicon location, extension link validation.
* `DownloadFileNamesTest` / `DownloadRequestsTest` — file names from `Content-Disposition` or the address, sanitising hostile names, numbering taken names, size formatting, reading download headers.
* `KeyboardShortcutsTest` — shortcut mapping, key-repeat suppression, modifier handling.
* `ShortcutTableTest` / `ShortcutRulesTest` / `ShortcutStoreTest` / `ShortcutsTest` / `BrowserKeysShortcutsTest` — shortcuts people chose: which command has which keys in a page, a terminal and the developer tools, what can't be chosen and why, what is saved, and the presses themselves.
* `ShortcutSettingsUiTest` / `ShortcutNotesTest` / `ShortcutHintsTest` — Settings → Shortcuts by keyboard, mouse and touch, what it says about the keys that stop working, and hints that follow the choice and the pane in front. The last also finds any hint written out by hand.
* `WholeKeysUiTest` / `NameAndKeysTest` — no menu, tooltip or palette row cuts a key's name short, with the longest keys and with large text.
* `ErrorPagesTest` — error page content and HTML escaping of the failed address.
* `EngineConfigTest` — the engine's startup configuration file: which devices get it, its contents as read back by GeckoView's own parser, and starting without it when anything goes wrong.
* `MozillaArchivesTest` / `TextChangesTest` / `DevToolsClientTest` — packing the developer tools at build time: reading Firefox's archives (and stopping at a damaged one), changes applied only where their text is found exactly once, and the build stopping for another engine's release, a change that no longer fits, a file that is in the way or missing, and an engine file changed by accident.
* `GeckoDevToolsTest` / `ToolsFileTest` — the developer tools' windows: one for each tab that has a page, closed with it, private with their tab, and given up when they don't open in time; what they report, and nonsense ignored; which links they may open, and the engine's own files known by their address in any spelling; and the files they save, read piece by piece, also when the tools close halfway.
* `DevToolsPlaceTest` / `DevToolsUiTest` / `DevToolsPickingUiTest` — the developer tools in the window, with fake ones: beside or below their page, and how the two share a pane, also with the on-screen keyboard up; opened and closed by keys, menus, the palette and Back; which of the two has the keyboard after each of these; loading, failing, and a page they can't look into; the divider moved by mouse, finger, keys and a screen reader; choosing an element, and what ends that; splits, workspaces, fullscreen, screenshots, and a script that stops out of sight. `DevToolsSnapshotTest` draws them.
* `AmoJsonParserTest` — AMO v5 response parsing, locale fallbacks, duplicate and insecure entry filtering.
* `BrowserViewModelTest` — layouts, lazy session creation, tab closing, new-window requests, split ratios, prompts, bookmarks, settings (startup, new-tab position, desktop sites), handing downloads over, the page menu (only for a page on screen, closed by a new page or leaving the screen, links opened in the background next to their page or beside it in a split, Back, Reload, bookmark and find from it), and the settings page's tab (no engine session, typed `rem://` addresses, refusing them from pages).
* `ExtensionsViewModelTest` — catalog loading and cancellation, install validation, cancel and failure handling.
* `DownloadsViewModelTest` — asking first, saving, declining, failure and cancel clean-up, name collisions, progress, the list and its history.
* `BrowsingHistoryTest` / `BrowsingHistoryStoreTest` — what is recorded (web pages only, one entry per address, titles filled in, the cap), the Keep history switch, remove and clear, and the saved list.
* `AppUpdatesTest` — reading `update.json` (and rejecting unsafe entries), choosing the APK for the device, offering nothing to a device older than the release's `minSdk`, fetching it, and deleting a download that is damaged, truncated or too large.
* `NotificationIconClientTest` — the client that downloads a site notification's icon, against servers on the test machine's loopback address: a name that leads to this device or the local network is refused before anything connects, an address written in the URL is refused before it is requested, and so is a redirect to either; and the two facts about OkHttp that guard rests on (it asks the client's name lookup for every name, and connects to an address in a URL without asking).
* `SiteOriginsSiteTest` — a site as storage access is granted to it (the scheme and registrable domain), with OkHttp's list of public suffixes really read: it needs Robolectric and `OkHttp.initialize`, and fails if the list is missing.
* `GeckoImageNetworkClientTest` / `IconImageLoaderTest` — site and add-on icons through the engine, against a fake engine: only plain GET requests, sent anonymously and with the engine following no redirect; redirects followed only to web addresses, and not too many; the 1 MB cap (from the Content-Length or while reading) and the 15-second time-out; the loader built and local pictures loaded without asking for the engine, the app's own loader never starting one, and a site without an icon asked once and then answered from the disk cache.
* `UpdatesViewModelTest` / `UpdatesUiTest` — the daily check and its notice, checking on request, download progress and cancel, retrying, the install permission round trip, refused updates, and the controls in Settings → About.
* `CommandPaletteResultsTest` — what the command palette offers for a typed query.
* `ThemeContrastTest` — WCAG contrast of every theme and accent combination.
* `WindowSizeClassTest` — Material 3's window size classes at their edges (600, 840 and 1200dp wide, 480dp high).
* `MotionTest` — `RemMotion` inside the theme against Material 3's expressive motion scheme, and every spec a snap with animations off; Android's Remove animations setting followed while shown, and the find bar sliding in, or in place at once with animations off.
* `BrowserStorageRobolectricTest` — real Android `SharedPreferences` round trip, including data from v0.01, and the saved downloads list.
* `LatestWriterTest` — saving in the background: only the newest value written, never one replaced while it waited, and a flush that returns once everything before it is written, also with a write under way.
* `PopupContentSizeTest` — reading the popup helper's size reports, and ignoring anything else.
* `UploadCacheTest` — copying files picked for an upload button: names kept, same names apart, unreadable files left out, old copies removed, the MIME types offered to the picker.
* `BuiltInExtensionAssetsTest` — the bundled popup viewport helper: its id, the files its manifest names, its API and event wiring, and the messaging permissions and channel name the app listens on; and the page menu helper: its id, a content script in every frame, `nativeMessagingFromContent`, its channel name and message, and that it waits for the page and GeckoView to have answered; its version raised past those shipped; and its copying of a picture a page writes with `navigator.clipboard.write`: only a PNG on the page's own clipboard, only with the user's activation (checked as the page calls, the copy started there and then), one at a time, anything else left to the engine, the page's promise made with the `Promise` taken before the page runs and given only the outcome, and the app taking the `copyImage` message's base64 (no longer than 20 MB) without decoding it on the main thread.
* `RailExtensionSlotsTest` / `ExtensionPopupDialogTest` — how many extension buttons fit on the rail for its height; where an extension popup appears in its window (beside the collapsed and the expanded rail, left to right and right to left; centred and dimmed on a phone-sized window and after the window becomes phone-sized), that a later size grows it from its corner and a tap outside it closes it, how big it is (default, sized to its content, within desktop Firefox's limits), and when it is shown (once its reported size has stood for a moment, at once when that is the size it has, after 700 ms at the latest).
* `GoToAddressUiTest` — Go to address (Ctrl+G): opens with the page's address (empty on the start page), Enter goes there in the same tab, Alt+Enter in a new one, suggestions as you type, Esc and Ctrl+G again close it, and the page hears nothing of the key that did.
* `ClipboardImagesTest` — Copy image's parts that need no device: picture types sniffed from their first bytes, `data:` addresses, which formats are kept, and the 25 MB limit; and a page's own copied picture read from base64 (PNG only, 20 MB at most).
* `PageImageCopierTest` — a page's own copied picture going on the clipboard as a `content:` address: decoded off the main thread and answered on it, one at a time (another refused until the first is on the clipboard), and every failure, running out of memory or a worker that can't start included, answered with false.
* `ReadablePngTest` — the check a page's own copied picture passes before it goes on the clipboard, with Android's real decoder: a PNG (a large one read at a reduced size) passes; JPEG, WebP, a PNG's header alone and other bytes don't.
* `ComposingAwareInputConnectionTest` — the page input connection that notices a word being composed, for sending Enter past the keyboard app.
* `ConnectFailureMessageTest` — what a failed SSH connection says: refused (and the port), unreachable, blocked by the device, unknown host, timed out, with a Tailscale hint for tailnet addresses.
* `TerminalConnectionTest` / `KeyExchangeWatchdogTest` — a shell that ends while connecting shows as disconnected; a program's copy (OSC 52) let through only within 10 seconds of the user's input in that terminal, by the real clock (time asleep counts) (typing, or a paste or mouse report the view marks, never the emulator's own answers), with any selection target and either terminator, and never once no view shows the terminal or after a reconnect; an empty copy and a `?` query ignored and never answered; a 60,000-character copy arriving whole, and one too long to keep dropped without printing its base64, the terminal carrying on, and one that never ends given up after about a million characters; a reconnect starting with nothing half received from the last session and none of its modes (alternate screen, mouse reporting, bracketed paste); the key-exchange time limit (armed, paused, restarted, stopped).
* `SshEndToEndTest` — the real SSH client (`TrileadSshConnector`) against an Apache MINA SSHD server started in the test: password sign-in opening a shell at the terminal's size that echoes what is typed, a new server confirmed once and a changed key flagged, a wrong password asked again and giving up, a generated key signing in once the server has its public half, an imported key with a passphrase, a closed port explained, and only AES ciphers offered (never ChaCha20, which fails on Conscrypt).
* `TerminalScreenViewTest` — the terminal view on the real emulator and a fake shell: Ctrl and Alt keys, the browser's keys kept out, its size in cells, selecting and copying with the mouse, double-click words, the right-click menu, scrolling the history and full-screen programs; command suggestions (shown only for what the screen echoes, Tab and → taking them, nothing at a password prompt or in a full-screen program, lines edited with keys it can't follow left alone, Backspace followed, Enter remembering a command even with its last keys still on their way); copy and paste (a program's copy after a key press, a click or the wheel sent to tmux, or a paste, and not after 10 seconds, with the setting off, empty, as a query or with no view showing the terminal; Ctrl+C copying and clearing a selection on screen without sending anything (its key repeats too), and interrupting without one or with one pushed out of view; Ctrl+Shift+C and Ctrl+Insert never reaching the program; Ctrl+V pasting, bracketed when asked, never sending ^V even with nothing to paste, and sending it when Settings say so; copying as the button is let go after a drag, a double or triple click or a Shift+drag over tmux, never after a click that wobbles within its cell, nor with the setting off or for Select all; a selection too long to copy refused with a message, and kept by Ctrl+C); and themes, the accent cursor and the cursor style.
* `TerminalTouchSelectionTest` — selecting with a finger or a stylus, with Android's real floating toolbar: a long-press selecting a word (and nothing, with Paste and Select all, on blank space), dragging on to take in more a word at a time, a drag without a long-press scrolling, the handles moving cell by cell, swapping as they cross and scrolling the history at the edges, the toolbar hiding while a finger moves and coming back, a tap, typing, the mouse, a new size or another terminal putting it away, Copy and Paste, touchpads and programs that asked for the mouse never getting it, and the handles' contrast on every theme, the handles and a long-pressed word keeping to their text as output scrolls, a long-press still to come cancelled by another terminal, and another pane taking the focus putting it away (Back putting a touch selection away is in `BackNavigationUiTest`). `TerminalScreenViewTest` also covers the on-screen keyboard's own Select all, Copy and Paste.
* `TermuxFixesTest` — fixes taken over from Termux: a cleared row no longer counts as wrapped, Print Screen is left to the system; and the width of every ASCII and control character.
* `CommandSuggestionsTest` — suggestions from the history first, then common commands; only longer commands that start with exactly what was typed; what is remembered (once, most recent first, capped) and what is not (blank, a leading space, control characters, pasted scripts).
* `TerminalViewModelTest` / `TerminalStoreTest` / `TerminalModelsTest` — saved and asked-for passwords, host keys, key sign-in, a deleted host, output, titles and typing, reconnecting, closing a tab; the look, the copy and paste settings and the command history saved and restored (and forgotten when remembering is turned off); terminal addresses and typed `ssh` commands.
* `TerminalUiTest` — the terminal on the real screen: a new terminal connecting to a typed address with a password, a host added in Settings connecting after its key is trusted, a generated key's public half, an unreachable server, the theme menu in the terminal's bar, and the look, suggestion and copy and paste settings.
* `RemBrowseUiTest` / `CompactWindowUiTest` — the real Compose screen on a laptop-sized and a phone-sized window, including extension buttons on the rail (also on short windows) and in the More menu.

### Rendering the UI without a device

`UiSnapshotTest` renders the main screens (start page, browsing, tab switcher, split view, command palette, each settings section, the extensions manager, the downloads list, the download question and notice, extension buttons and an open popup, light theme, compact layout) to PNG files. It is skipped unless you name a target directory:

```bash
./gradlew testDebugUnitTest --tests "*UiSnapshotTest*" -Prembrowse.screenshots=build/ui-screenshots
```

`TerminalSnapshotTest` does the same for the terminal (the host picker, a session in several themes with a suggestion showing, split view, the host key, password, disconnected and failed screens, the theme menu, Settings → Terminal, and a touch selection with its handles and toolbar in the default theme and in Paper), against a fake shell:

```bash
./gradlew testDebugUnitTest --tests "*TerminalSnapshotTest*" -Prembrowse.screenshots=build/terminal-shots
```

`NoticeSnapshotTest` renders the notices over the bottom of the window (an update, a download finished and failed, a screenshot that failed) in both themes and on a phone, and `ScreenCaptureSnapshotTest` the screenshot overlay and its notice; both take the same `-Prembrowse.screenshots=<dir>`.

The images land in `app/build/ui-screenshots/` (or `terminal-shots/`). Web content is a placeholder, because the real engine cannot run on the JVM, and dialogs are drawn at the top-left corner without the dimmed backdrop a device shows.

---

## 4. Building the APKs

Every build produces **one APK per processor type** (`arm64-v8a` and `x86_64`).

### Publishing the "Download latest" APKs

```bash
./gradlew publishApk --no-daemon \
  --project-cache-dir="$HOME/.cache/projects/$(basename "$PWD")-$(pwd -P | sha1sum | cut -c1-8)/gradle"
```

This builds the release variant and copies the result to the repository's `build/` folder under stable names, so the README links never need to change:

```text
build/RemBrowse-arm64-v8a.apk
build/RemBrowse-x86_64.apk
build/VERSION.txt
build/update.json
```

It stops when a method in the release needs more than 256 registers, and names it. R8 has compiled such a method wrongly without a warning: the function that draws the whole screen, in a build in which none of its dialogs opened, while the tests, which run the code before R8, all passed. Split what it names: a composable's content in a scope of its own (`OwnScope` in `RemBrowseScreen.kt`) is a method of its own. See buildSrc's `DexRegisters`.

To publish a new version: first `bash scripts/check-updates.sh`, which lists every library, plugin, the Gradle wrapper and GeckoView that has a newer stable release (alpha, beta and release candidates are ignored; GeckoView is compared on the same artifact, so the same channel; uBlock Origin's current version on addons.mozilla.org is shown for information only, as the app installs the latest copy from there). It needs only `curl` and standard tools, prints one line per item and a summary, and exits 0 when everything is current, 1 when something is outdated and 2 when a lookup failed. Update what it reports, or decide to wait, before building. Then `./gradlew publishApk` (above), then `bash scripts/virustotal-scan.sh`, then `bash scripts/publish-to-site.sh` (see "The download site" below), then commit, push, and create the GitHub release. The scan uploads both APKs to VirusTotal (or reuses an existing analysis of the same SHA-256), waits up to about 20 minutes per file, and writes `build/virustotal.json` (read by the download page) and `build/virustotal.md` (the release-notes block). `--dir <folder>` scans a release written to another folder, as the nightly script does. It exits non-zero if any engine reports malicious or suspicious, because APKs sometimes get false positives: open the report links, and rerun with `--allow-detections` only after looking. `--dry-run` writes fixture output without a key or network (the site refuses that file). **The API key** is read from the `VT_API_KEY` environment variable, else from the `VT_API_KEY=` line in the repo-root `.env` (gitignored, mode 600; read as text, not sourced), else from `~/.config/virustotal/api_key` (mode 600). It is passed to curl from a private temp file and never printed. The free API allows 4 requests a minute and 500 a day, so a scan takes a few minutes.

To publish a new version, then, run `bash scripts/publish-to-site.sh` (`--skip-virustotal` to publish without a scan), commit `VERSION.txt`, `update.json`, `virustotal.json` and `virustotal.md` to keep the record (the APKs are not committed since 0.14.0; `.gitignore` leaves them out), push, and attach all three release files to a GitHub release: `gh release create v$VERSION build/RemBrowse-arm64-v8a.apk build/RemBrowse-x86_64.apk build/update.json --title "RemBrowse $VERSION" --notes-file <(cat <the CHANGELOG entry> ; echo ; cat build/virustotal.md)` (the notes carry `build/virustotal.md`). `update.json` holds the version, the oldest Android the APKs install on (`minSdk`) and each APK's size and SHA-256; copies of RemBrowse already installed read it from the latest GitHub release for **Settings → About → Updates** and the daily check (`https://github.com/sakifmostafa/RemBrowse/releases/latest/download/update.json`, which GitHub redirects to the newest release's copy), and fetch the APKs from the same release, so a release must carry all three files and never be edited to swap one. The download page reads the site's own copy. A build that looks for updates elsewhere: `./gradlew publishApk -Prembrowse.updateUrl=https://example.com/rembrowse/`. Release APKs are about 99–104 MB: the native engine is stored compressed, GeckoView's `omni.ja` is stored uncompressed so the engine can read it in place, Gecko's crash-report tools (`libcrashtools.so`) are left out, and R8 removes unused code and resources and optimises the rest, without renaming anything (see `app/proguard-rules.pro`, and "Reading a stack trace" below for what that does to a crash report).

### The download site

`https://rembrowse.com/` is served from the build server:

* **The page** is `site/` (plain HTML, CSS and JavaScript; no build step, no third-party requests, fonts included). Its look is Apple-like: one typeface (Inter, included), large tight headlines, the live split-view window as the hero, a bento of highlights and pill buttons, with the logo's gold as the only accent. It follows the system's dark or light setting; every colour, size, gap and duration in `site/assets/site.css` is a token at the top of the file, and the window in the demo keeps the app's own dark colours in both. The split-view demo moves with transforms and fades only, stops on hover, focus, when scrolled away or with reduced motion, and has a pause button. Sections below the first screen rise into view as you scroll (never with reduced motion or without JavaScript). It reads `update.json` to show the version, each download's size and SHA-256, and which file suits the visitor's device, so it needs no edit for a new release. Without JavaScript, the buttons still link to the stable file names. The screenshots in `site/assets/img/` are renders from `UiSnapshotTest` (see "Rendering the UI without a device"); the terminal on the page is drawn in HTML. **For search engines** the page has a title and description with the terms people look for, Open Graph and Twitter tags, `WebSite` and `FAQPage` JSON-LD blocks (no version or file size in them, so no edit per release; no app markup, as the page is the site, not the app), a visible FAQ section whose answers must stay in step with the README and user guide, favicons of 48 px multiples (`favicon.ico`, `favicon-96.png`), `robots.txt` and `sitemap.xml`. `keys.html`, `lna.html` and `update.json` are kept out of the index (`noindex` tag, and an `X-Robots-Tag` header that `nginx.conf` sets from a map of those paths, so no location needs its own headers). `lna.html`, the local network test page, may also connect to any address typed into it: its Content Security Policy's `connect-src` comes from a second map, which keeps every other page to the site itself.
* **The server** is `deploy/site-host/`: nginx (unprivileged, read-only) serving `~/RemBrowse/www`, reachable only through its own Cloudflare Tunnel (`rembrowse-site`), which provides HTTPS. Start it with `cd deploy/site-host && docker compose up -d`; the tunnel token is in `deploy/site-host/.env` (private, gitignored). Port 8474 on 127.0.0.1 serves the same files for local checks. APKs are sent as `application/vnd.android.package-archive`. The page, its CSS and JavaScript, `update.json` and the APKs are sent with `Cache-Control: no-cache`, so browsers and Cloudflare check for a newer copy every time (fonts and images may be kept for a day). A Cloudflare cache rule for this host makes Cloudflare follow those headers; without it, the zone's 4-hour browser cache setting would replace them.
* **Publishing**: `bash scripts/publish-to-site.sh` after `./gradlew publishApk`. It refuses a release whose `update.json` doesn't match the APKs (size, SHA-256), whose APKs aren't `com.rembrowser.rembrowse` at that version and `minSdk`, or aren't signed with the RemBrowse key only, and one older than what the site has (`--allow-older` overrides that). Then it copies the page, each APK and `update.json` last, each under a temporary name renamed into place, and checks what nginx serves. It refuses an `update.json` whose `channel` isn't `stable` (nightlies go out with `scripts/publish-nightly.sh`), and leaves the site's `nightly/` folder alone. It also requires `build/virustotal.json` to match the release (version and SHA-256s) and publishes it just before `update.json`; `--skip-virustotal` publishes without it (and removes an older one from the site). `--site-only` updates just the page; the page shows "Scanned by VirusTotal: N of M engines flagged it" under each download only when `virustotal.json` matches `update.json`.

### The engine patch

Every build runs `patch<Variant>GeckoOmniJa`, which rewrites five scripts inside GeckoView's `omni.ja`: `ext-proxy.js`, so extensions may use `proxy.settings` on Android; `GeckoViewNavigation.sys.mjs`, so the app is told which pages only say that an address couldn't be loaded; `geckoview.js` and `ext-android.js`, so a closed tab's memory is given back; and `geckoview.js` and `GeckoViewContent.sys.mjs`, so the engine's front window follows the app's focus (see the Architecture Guide). After a GeckoView update the build stops with "Expected `…` once in …" if Mozilla changed the code around one of the changes. Read that version of the script (`toolkit/components/extensions/parent/ext-proxy.js`, `mobile/shared/modules/geckoview/GeckoViewNavigation.sys.mjs` and `GeckoViewContent.sys.mjs`, `mobile/shared/chrome/geckoview/geckoview.js` and `ext-android.js`) and update `PATCHES` in `app/build.gradle.kts`. In the first, check that each change still only removes an Android-specific failure (the refusals, the desktop-only preference read, the missing policy service). In the second, check that `onLocationChange` still gets the engine's flags as its fourth argument and still sends `GeckoView:LocationChange`. In `geckoview.js`, check that everything registered with the window's `EventDispatcher` is still taken back as the window unloads, and that `GeckoViewContent` still notes the app's focus in `_focused`. In `ext-android.js`, check that `TabContext` is still asked with tabs and never with their numbers. Leave out what Mozilla does itself by then. To see the patched scripts in an APK:

```bash
unzip -p app/build/outputs/apk/debug/RemBrowse-*-x86_64-debug.apk assets/omni.ja > /tmp/omni.ja && unzip -p /tmp/omni.ja chrome/toolkit/content/extensions/parent/ext-proxy.js modules/GeckoViewNavigation.sys.mjs modules/GeckoViewContent.sys.mjs chrome/geckoview/content/geckoview.js chrome/geckoview/content/ext-android.js | grep -n RemBrowse
```

The same task packs the developer tools: the part of Firefox's own that GeckoView leaves out, with the changes in `app/devtools` (its README says what is where). The first build downloads the Firefox release they come from, about 90 MB, from archive.mozilla.org, checks its SHA-256 and keeps it with Gradle's other downloads, so later builds need no network. An archive whose SHA-256 isn't the expected one is not used.

### Updating the engine

The tools and GeckoView must come from the same build of Firefox, since each half expects the other's messages. So a new GeckoView needs these changes, the first three in `app/build.gradle.kts`:

1. The GeckoView version, whose last part is its build id.
2. `firefoxVersion`, the Firefox release with that build id. `https://archive.mozilla.org/pub/firefox/candidates/<version>-candidates/build1/linux-x86_64/en-US/buildhub.json` has it as `build.id` (`build2` and so on, when a release took more than one try).
3. `firefoxSha256`, from the line `linux-x86_64/en-US/firefox-<version>.tar.xz` of `https://archive.mozilla.org/pub/firefox/releases/<version>/SHA256SUMS`.
4. The version under "Developer tools" in `app/src/main/assets/licenses/THIRD-PARTY-NOTICES.txt`, which is there twice: Mozilla's licence asks for the address of the source of just these files. A unit test compares it with `firefoxVersion`.

Now and then Mozilla releases a GeckoView alone, as for a fix that only Android needs, and no Firefox has its build id. Don't wait for one: a security update comes first. Take the Firefox release nearest to it and put that one's build id into `otherFirefoxBuild`. The build accepts it only when every file of the tools that both have is the same to the last byte, and otherwise names those that differ. With the next pair that fits, it asks for the line to be emptied again.

When the two don't fit, the build stops and names both build ids. When Mozilla changed a place that a patch in `app/devtools/changes` changes, it stops and names the patch and the file. Then let git move the patches:

```bash
bash scripts/devtools-changes.sh open /tmp/tools        # before app/build.gradle.kts changes
./gradlew :app:unpackFirefoxTools :app:mergeDebugAssets # after: fetches the new files
bash scripts/devtools-changes.sh update /tmp/tools      # settle conflicts as in any git rebase
bash scripts/devtools-changes.sh save /tmp/tools
```

For `open`, too, the files of its versions must be there; the script says so if they aren't, and what to run.

New libraries in the tools need a notice as well. Look at what Mozilla changed under `devtools/client/shared/vendor`, `devtools/client/shared/sourceeditor` and `devtools/client/debugger/dist`: some of these files are bundles with other people's code inside.

The build also stops when Mozilla changed a file that RemBrowse has its own version of (`replaced.txt`), when a packed file names one that isn't packed (add it, or say in `left-out.txt` why it is never reached), when a patch or file of `app/devtools` is missing or not in `files.txt`, or when a setting of the tools can't be read. Read what changed in the first case: the new SHA-256 alone would hide it.

Then look through the release's changes to `devtools/` for a new way out of the page, a new request to the network, or something new that is kept, as no build check can find these, and run `scripts/check-devtools` (below), which tries many of them.

### Trying the developer tools

`scripts/check-devtools/check.py` uses the tools on an emulator as a person would, with taps, a mouse and keys: every tool's main job, every kind of pop-up, picking an element, their place in RemBrowse's window (its keys and menus, the divider, the on-screen keyboard, a phone's screen, a turned or closed window, fullscreen, a stopped script), each way a page, an extension or another app could try to reach the tools, what a private page leaves on the disk, and memory. It needs Python 3, `adb` and a running emulator with root access (a "Google APIs" image, not "Google Play"):

```bash
./gradlew :app:assembleDebug
python3 scripts/check-devtools/check.py                  # everything
python3 scripts/check-devtools/check.py console debugger # some of it; --help lists them
```

**It removes RemBrowse and its data from the emulator**, before and after, and only ever runs on an emulator. It reaches the tools through `DevToolsBench`, a content provider that only debug builds have and only `adb` may call, and looks into the engine through its automation port, which it opens for the test in the engine's debugging settings; RemBrowse itself never does. The same settings let the engine draw without the emulator's graphics, which hang once the colour picker shows, so try that one on a device by hand.

`scripts/check-devtools/start-time.py <APK before> <APK after>` says whether the app starts as fast as before: how long two builds take to their first window and to their first request for a page. They take turns in one installation, forty starts of each, because the same build differs more from one installation to the next than two builds do. Use release builds for it: a debug build's times say little.

### Debug builds

```bash
./gradlew assembleDebug --no-daemon \
  --project-cache-dir="$HOME/.cache/projects/$(basename "$PWD")-$(pwd -P | sha1sum | cut -c1-8)/gradle"
```

Output (about 200–225 MB each, uncompressed for fast incremental builds):
```text
app/build/outputs/apk/debug/RemBrowse-v0.08-arm64-v8a-debug.apk
app/build/outputs/apk/debug/RemBrowse-v0.08-x86_64-debug.apk
```

### Verifying an APK

```bash
APK="build/RemBrowse-x86_64.apk"
"$HOME/Android/Sdk/build-tools/36.0.0/aapt2" dump badging "$APK" | grep -E 'package:|targetSdkVersion:|application-label:|native-code:'
"$HOME/Android/Sdk/build-tools/36.0.0/apksigner" verify --verbose "$APK"
```

### Reading a stack trace

A release build's stack trace names real classes and methods, since nothing is renamed, but its line numbers are R8's own, and a method that was merged into its caller is missing. The build's `mapping.txt` puts both back. It is not kept with a release (it is about 95 MB): the same commit builds the same file again.

1. Check out the commit the build came from: the `commit` in its `update.json`, or the release's `v*` tag.
2. Build the file: `./gradlew :app:minifyReleaseWithR8` writes `app/build/outputs/mapping/release/mapping.txt`. It needs no signing key.
3. Compare the ids: the trace has `r8-map-id-` and an id where a file name would be, and that id is the `pg_map_id` at the top of the right `mapping.txt`.
4. Translate the trace: `"$HOME/Android/Sdk/cmdline-tools/latest/bin/retrace" app/build/outputs/mapping/release/mapping.txt trace.txt`.

---

## 5. Signing & Versioning Rules

* **Persistent keystore**: releases are signed with `signing/rembrowse.jks` (alias `rembrowse`). Its passwords come from `signing/keystore.properties`:
  ```properties
  storePassword=...
  keyPassword=...
  ```
  or, when that file doesn't have them, from `REMBROWSE_STORE_PASSWORD` and `REMBROWSE_KEY_PASSWORD`. There is no default password in the build. Both files are gitignored: never commit, paste or upload them, and keep a copy of each off the build machine. The keystore is PKCS12, so the key password is always the same as the store password. `bash scripts/change-keystore-password.sh` changes it (it asks for the new one without showing it, or makes a random one with `--generate`) and writes `keystore.properties`. The key itself doesn't change, so later builds still update installed copies. Releases from 0.09 on are signed with the key whose certificate has the SHA-256 fingerprint `F1:A5:30:6A:47:E4:BE:78:AD:7F:B0:C1:41:88:71:E3:A6:C9:A8:35:13:49:E2:42:39:DB:20:B4:75:B2:BE:06`; check a build with `apksigner verify --print-certs`. Keeping this keystore stable lets installed builds upgrade in place.
* **Without the key or its passwords**, a release build (`assembleRelease`, `publishApk`) stops at once with an error saying what is missing. It never signs a release with another key, because such an APK can't update installed copies. Tests, lint and debug builds still work: debug builds are signed with that machine's debug key. Android won't install a debug build like that over a copy signed with a different key, so uninstall the old copy first. With the key set up, debug builds are signed with it too.
* **Version increments**: the one version setting is `releaseVersion` in `app/build.gradle.kts`, the last stable version (`X.Y.Z`, with `Y` and `Z` at most 99). For each stable release, bump it (`0.16.2` → `0.16.3` for a small fix or change, `0.17.0` for a bigger update) and tag the release commit `vX.Y.Z`. Don't edit `versionName` or `versionCode`: both follow from it (see buildSrc's `ReleaseVersions`). A stable build is named `X.Y.Z` with versionCode `(X*10000 + Y*100 + Z)*100 + 99`, so `0.16.3` is `160399`. The in-app update check compares `versionCode` only. APK names and `build/VERSION.txt` follow `versionName` automatically; update the version shown in the README's download section.
* **Nightlies**: work queued for the next stable release goes on the branch `next`. `scripts/publish-nightly.sh` (run each night by `deploy/nightly/`) builds its tip with `-Prembrowse.channel=nightly`. Nightly `N` (the count of commits on `next`'s own line since the tag `v<releaseVersion>`, 1 to 98) is named after the version it leads up to: `nextVersion` in `app/build.gradle.kts` (`0.17.0-nightly.N`), or `X.Y.(Z+1)-nightly.N` once a stable release has reached that. Its versionCode is that version's `(X*10000 + Y*100 + Z)*100 + N`, so it installs over the stable release before it, and the stable release of that version installs over all of them. A branch merged into `next` with `git merge --no-ff` counts once, however many commits it brings. It is published to `https://rembrowse.com/nightly/` and the GitHub pre-release tagged `nightly`. A nightly build stops if a tag `vX.Y.Z` newer than `releaseVersion` exists: a stable release was tagged without bumping it, so bump it (on `next` too) first. `scripts/publish-to-site.sh` refuses a nightly `update.json`. Nightlies are not scanned on VirusTotal unless the script is run with `--virustotal` (stable releases always are); a scan writes `virustotal.json` to `nightly/`, and a run without it removes an older one. A systemd user timer in `deploy/nightly/` runs the script at 03:30 each night; see `deploy/nightly/README.md`.
* **Processor types**: `arm64-v8a` covers ARM phones, tablets and laptops; `x86_64` covers Intel/AMD Android laptops.
