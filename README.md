<p align="center">
  <img src="docs/assets/rembrowse-logo.jpg" alt="RemBrowse" width="520">
</p>

# RemBrowse (`v0.18.0`)

**RemBrowse** (`com.rembrowser.rembrowse`) is a private, native browser made for Googlebook, where SSH is just another tab. It runs on Android laptops (Googlebook OS) and any Android device. It is written in Kotlin and Jetpack Compose on top of **Mozilla GeckoView**, and runs real Firefox **WebExtensions (`.xpi`)**.

## Download latest

**Version 0.18.0** — pick the file that matches your device's processor, open it on the device and confirm the install. Download it from [rembrowse.com](https://rembrowse.com/) or [GitHub Releases](https://github.com/sakifmostafa/RemBrowse/releases), where installed copies also get their updates. Every release is scanned by [VirusTotal](https://www.virustotal.com/); the reports are linked under each download and in each release. Nightly builds of the newest changes are on the [nightly pre-release](https://github.com/sakifmostafa/RemBrowse/releases/tag/nightly); the app switches to them under Settings → About → Update channel, and Stable is the default.

> **Updating from 0.08 or earlier:** from 0.09 on, RemBrowse is signed with a different key, so Android will not install it over 0.08 or older. Uninstall RemBrowse first; this removes its tabs, bookmarks and extensions. Updating from 0.09 works normally.

| Your device | Download |
| :--- | :--- |
| Intel or AMD processor (most Android laptops) | **[RemBrowse-x86_64.apk](https://rembrowse.com/RemBrowse-x86_64.apk)** · 109 MB |
| ARM processor (phones, tablets, ARM laptops) | **[RemBrowse-arm64-v8a.apk](https://rembrowse.com/RemBrowse-arm64-v8a.apk)** · 104 MB |

Requires Android 13 or newer (on Android 8 to 12, keep 0.15.0). If Android refuses to install over an existing copy, uninstall the old one first: builds signed with different keys cannot update each other (see the [Build & Test Guide](docs/BUILD_AND_TEST_GUIDE.md#5-signing--versioning-rules)).

---

## What it does

* **Quiet, single-row chrome**: a tab rail on the left (pinned sites, open tabs, new tab) and one toolbar (back, reload, an optional home button, address, bookmark, menu, split view). Light or dark as the device is set (or always one of them), with six accent colours.
* **Split view, your way**: up to four pages in any arrangement. Drag a tab from the rail onto the edge of a page to split it (left, right, above or below), or onto its middle to show it there. Every split has its own draggable divider, and side by side, stacked, grid, one left and two right, swap, sizes and closing a pane are in the **Split** menu. Pages are laid out at their pane's own width, so text keeps its normal size in a narrow pane. With **Open links beside**, each link you click on a page opens in the pane next to it. The one address bar at the top always acts on the focused pane.
* **Fullscreen video**: a page's fullscreen button fills the whole screen, even from a split, and Back or Esc returns to the same layout.
* **Tab switcher**: a searchable grid of every open tab.
* **Tab groups and workspaces**: tabs that belong together go under a heading with a name and a colour, which collapses them. A workspace is a set of tabs of its own, for work or for home, with its own groups and split view, and comes back as you left it.
* **Web panels**: a chat, a music player or your notes at the side of the window, one click on the tab rail away, whatever tab you are in. On a phone the panel comes up from below.
* **Private tabs** (`Ctrl+Shift+N`): no history, no sync, and their cookies and site data are forgotten when the last one closes. `Alt+Shift+T` brings back an ordinary tab you closed.
* **Right-click menus**: right-click a link, picture or the page itself, with a mouse or the touchpad, to open a link in a new tab or beside the page, copy a picture or an address, go back, reload, bookmark or find. Sites with their own menus keep them. Ctrl+click or middle-click a link to open it in a background tab (add Shift to open it in front).
* **SSH terminal tabs**: open a terminal like a tab (`Ctrl+Shift+T` or **More → New terminal**), connect to a saved host or any `user@host`, and keep it beside your pages in a split. Hosts, keys (generate or import) and trusted servers live in Settings → Terminal, with passwords and private keys encrypted by the device's keystore. Seven themes (including a green-on-navy Midnight Green), two bundled coding fonts, cursor styles, and fish-style suggestions from your own commands and common ones, taken with Tab. Copy and paste work as in other apps, in tmux and vim too: select with the mouse, a touchpad or a finger, `Ctrl+C` copies what you selected and `Ctrl+V` pastes.
* **Find in page** (`Ctrl+F`): a floating bar on the page you are searching, with every match highlighted, a running count, next and previous, and match case.
* **Reading**: a reader view with the text and pictures of an article alone (`F9`), a reading list for later, zoom that is remembered for each site, and pages in other languages translated in place, on the device.
* **Developer tools** (`F12`, or **Inspect element** in a page's right-click menu): Firefox's own Inspector, Console, Debugger, Network and more, beside the page or below it.
* **Music and videos**: what a page plays goes on while you use other apps, with controls in the notification shade and on the lock screen, and a video can play on in a small window (picture-in-picture).
* **Screenshots** (`Ctrl+Alt+S`, or Take screenshot in the menu): drag around part of the window, click a page, or take the whole page from top to bottom, and the picture is on the clipboard, ready to paste into a chat (Telegram included: `Ctrl+V` in its message box attaches the picture).
* **Print** (`Ctrl+P`, or Print… in the menu): RemBrowse's print screen shows the pages as they will print, then saves them as a PDF straight to Downloads or sends them to a printer. A page's own Print button opens it too, and a filled-in PDF form prints as filled in.
* **Go to address** (`Ctrl+G`): the address pops up over a blur of the page, ready to type over, with suggestions from your tabs and history, and browser commands too: type `ter` and Enter opens a terminal, or part of a saved server's name to connect to it.
* **Address suggestions**: type in the address bar and a list of matching open tabs and history pages opens under it, with the open-or-search row first; Up and Down choose, Enter goes, Esc closes it.
* **Command palette** (`Ctrl+K`): search the web, open an address, jump to a tab or run a browser command from the keyboard.
* **Home button**: on by default beside Reload, going to the start page or an address you choose (Settings → Tabs); Ctrl+click or middle-click opens it in a new tab, and Alt+Home works with or without the button.
* **Native start page**: an instant, offline new tab with a clock, instead of loading a website.
* **Its own settings page**: Settings open in a tab at `rem://settings`, with sections for appearance, search engine, tabs, privacy, history, downloads, extensions and about.
* **History** (`Ctrl+H`): the pages you have visited, grouped by day, searchable, and suggested in the command palette. It stays on the device unless you sync it, and can be cleared or switched off.
* **Updates itself**: Settings → About checks for a new version, downloads the one for your processor, verifies it and hands it to Android's installer, keeping your tabs and settings. A daily check (which you can turn off) lets you know when one is out. An update channel, **Stable** or **Nightly**, chooses which builds it looks for.
* **Site permissions and notifications**: when a site asks for your camera, microphone, location or notifications, or to connect to your local network or this device, a card in its tab asks Block, Allow this time or Allow, and Settings → Site permissions lists every answer. Sites you allow (Telegram, WhatsApp, Gmail…) post real Android notifications, with up to two buttons of their own, that open their tab when tapped.
* **Saved passwords**: RemBrowse offers to save a password after you sign in, and to fill it in when you select the field, only on the site it was saved on. They are encrypted on the device; other browsers' CSV files can be imported.
* **Uploads**: a page's upload button (Google Drive, Proton Drive, X…) opens the system file picker, for one file or several.
* **Downloads**: files a page offers are saved to the device's Downloads folder. You are asked first, with the file's name, size and site; recent downloads are listed in Settings → Downloads (`Ctrl+J`).
* **Ad blocking out of the box**: uBlock Origin is set up automatically on first launch and can be switched off or removed at any time (Settings → Privacy). Copies that came with AdGuard AdBlocker move to uBlock Origin once, with AdGuard kept but switched off.
* **Real WebExtensions, managed in Settings**: browse and install add-ons from Firefox Add-ons (addons.mozilla.org), or install a signed `.xpi` from a link or a file. Installed add-ons update themselves once a day (Settings → Extensions has a switch and **Check for updates**). Permission requests are reviewed on install, on update and when an extension asks for more, with the data the developer says the extension collects. Extension buttons sit at the bottom of the tab rail with their icons and badges, and popups open beside them at full size, sized to their content as in desktop Firefox. VPN and proxy extensions can take control of the browser's proxy setting, which the stock Android engine refuses them.
* **Works on a phone, too**: the address bar shows which site you are on, pulling a page down reloads it, and pages, links and pictures can be shared with other apps. On Android 17 the page in front can go on on your laptop, and back (Continue On).
* **Sync through your own server**: bookmarks, folders, open tabs and, if you like, the reading list, history and saved passwords on all your devices, and pages sent from one to another, encrypted so that the server can't read them. Off by default; [run the server yourself](deploy/sync-server/README.md).
* **Its own size**: Settings → Appearance makes the toolbar, tabs, menus and Settings larger or smaller, from 80% to 150%, while web pages keep theirs.
* **Built for a laptop**: freeform window resizing, keyboard shortcuts that you can change (Settings → Shortcuts), pointer hover states and resize cursors, touchpad right-clicks and two-finger scrolling that behave as on a desktop, with a compact layout for phone-sized windows.
* **Private by default**: tracking protection that does not break sites, an optional enhanced level, links shared without their tracking parts, secure connections only if you want that, each site's pages in a process of their own, no cloud backup of the browser profile, and only ordinary web links are accepted from other apps.

---

## Project Structure

```text
RemBrowse/
├── README.md
├── CHANGELOG.md
├── build/                      # Published APKs (./gradlew publishApk) linked from "Download latest"
├── docs/
│   ├── assets/                 # Logo artwork
│   ├── ARCHITECTURE.md         # State, engine lifecycle, terminal, extensions and design tokens
│   ├── BUILD_AND_TEST_GUIDE.md # Toolchain, tests, UI renders, publishing and signing
│   └── USER_GUIDE.md           # The interface, split view, settings, extensions, downloads, terminal
├── app/
│   ├── build.gradle.kts        # Android app config (compileSdk 37.2, targetSdk 36)
│   └── src/
│       ├── main/java/com/rembrowser/rembrowse/
│       │   ├── RemBrowseApplication.kt
│       │   ├── MainActivity.kt # Activity + BrowserSessionHolder (retains live tabs)
│       │   ├── model/          # Layout, tab, settings, extension and page-prompt models
│       │   ├── util/           # UrlResolver, KeyboardShortcuts, ErrorPages, DownloadFileNames
│       │   ├── engine/         # BrowserEngine interfaces + GeckoView implementations
│       │   ├── data/           # AMO catalog client, state store, download storage and history, terminal store
│       │   ├── terminal/       # SSH connection, terminal view, themes, command suggestions
│       │   ├── viewmodel/      # BrowserViewModel, ExtensionsViewModel, DownloadsViewModel, TerminalViewModel
│       │   └── ui/             # RemBrowseScreen, theme tokens and components
│       ├── main/java/com/termux/ # Termux's terminal emulator and renderer (Apache 2.0, vendored)
│       └── test/               # JVM unit, Robolectric and headless Compose UI tests
├── signing/                    # Signing keystore and its passwords (never committed)
├── scripts/                    # Build-server setup, keystore password, publishing to the site
├── site/                       # The download page at rembrowse.com
├── deploy/site-host/           # The site's server: nginx + Cloudflare Tunnel (Docker)
├── gradle/                     # Gradle 9.9.2 wrapper
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

---

## Documentation & Guides

* [User Guide](docs/USER_GUIDE.md) — the interface, split view, tab switcher, command palette, settings, extensions, downloads and keyboard shortcuts.
* [Architecture Guide](docs/ARCHITECTURE.md) — engine abstraction, tab lifecycle, extensions and the design tokens.
* [Build & Test Guide](docs/BUILD_AND_TEST_GUIDE.md) — toolchain setup, running the tests, rendering the UI without a device, publishing the APKs.
* [Changelog](CHANGELOG.md) — release history.

---

## Quick Build Commands

```bash
# Run the automated tests (unit + Robolectric + headless Compose UI)
./gradlew testDebugUnitTest
```

```bash
# Build the installable APKs and copy them to build/ for the "Download latest" links
./gradlew publishApk
```

```bash
# Build debug APKs (app/build/outputs/apk/debug/, one per processor type)
./gradlew assembleDebug
```
