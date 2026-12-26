# RemBrowse User Guide (`v0.17.0`)

RemBrowse is a minimal, tiled web browser with Firefox extension support, built for Android laptops (Googlebook OS) and Android devices.

---

## 1. The window at a glance

**Tab rail (left edge)**, top to bottom:

* **Menu (☰)** — expands the rail to show each tab's title beside its icon, and collapses it again (see [The expanded tab rail](#the-expanded-tab-rail) below).
* **Workspace** — there once you have two or more [workspaces](#workspaces): the icon of the one in front, and its name when the rail is expanded. It opens the list of them all.
* **Tab switcher** — opens a grid of every open tab. On a short window, such as a phone held sideways, it scrolls with the pinned sites and tabs below it, so they keep their room, and so does the workspace button.
* **Pinned sites** — your first six bookmarks, together on a soft shelf at the top so they never look like open tabs. A small dot marks a pinned site that is open in a tab. Selecting one takes you to its open tab (one on the bookmarked page or a page under it, preferring a tab already on screen in split view) instead of opening another; if you are already in that tab on another page under it, it takes you back to the bookmarked page. Only when none is open does it open the site. Right-click or long-press it for **Open**, **Open in new tab** and **Remove bookmark**; a middle click opens it in a new tab. When a pinned site that has the keyboard's focus is removed, the focus moves to the next pinned site, else the one before it, else the first tab. The bookmarks list (**More → Bookmarks**) opens bookmarks the same way, and its rows have the same menu and middle click.
* **Open tabs** — each on its own tile below the shelf. A tab shown in a split pane is a step brighter; the focused tab is brightest and has a marker on its left edge. Right-click or long-press a tab for **Close tab**, **Close other tabs** and, in split view, **Show in pane…** and **Close pane**. Middle-click a tab to close it. Drag a tab up or down the rail to change its place, or onto the pages to build a split (see [Split view](#5-split-view)). Tabs that belong together can stand in a group with a name and a colour (see [Tab groups](#tab-groups)). The rail keeps the active tab in sight: on a short window, or when you move to a tab further down with `Ctrl+Tab`, it scrolls to it, and only as far as it needs to. A list you scroll by hand stays where you leave it.
* **+** — opens a new tab.
* **Web panels** — there once you have one: an icon for each site you keep at the side of the window, and **Add a panel** below them (see [Web panels](#web-panels)).
* **Extensions (bottom)** — the buttons of your extensions, such as uBlock Origin or a VPN, with their icon and badge (an ad blocker's count, for example). Select one to open its popup, which appears beside the button. Right-click or long-press one for **Manage extensions**. With more than fit (four at most; fewer on a short window, such as a phone in landscape), the last button lists the rest.

**Toolbar (top)**, left to right:

* **Back**, and **Forward** when there is somewhere to go forward to. In a tab a link opened (one that opens in a new tab), Back closes it and shows the page it came from. On a laptop, Back with nothing to go back to does nothing, so a three-finger swipe on the touchpad no longer minimizes RemBrowse. Android's Back (the gesture, button or key) first puts the on-screen keyboard away (or the keyboard app's toolbar, such as Gboard's with a physical keyboard), and does nothing else; the next Back closes what is in front, even if the keyboard didn't go. With nothing else for Back to close, it goes to the keyboard app itself, as before, which may close its own emoji or clipboard panel first. Back then closes things in this order: the screenshot overlay, a fullscreen video, the tab rail open over the page, the tab switcher, the find bar, the web panel you are in (once there is nothing left to go back to in it), the page's developer tools (on a laptop only a menu open in them); then a dialog or pop-up the page itself has open, such as a sign-in box or a menu, and the next Back goes back as the Back button does. A page with nothing open goes back at once. Pressing Back twice quickly closes the page's dialog and then goes back one page. The page's dialog closes this way while the page has the focus, as after you tap or type in it; with the address bar in use, Back goes back past it, and on a tab's first page it stays open. The toolbar's Back button, `Alt+←` and the touchpad's two-finger swipe always go straight back, as on a desktop. A slow Back swipe previews where it goes: Android's home screen when there is nothing left to go back to on a phone, or the tab switcher shrinking away; move your finger back to cancel.
* **Reload** (becomes **Stop** while a page loads).
* **Home** (optional, on by default) — goes to your home page, the start page unless you chose an address. See [The Home button](#the-home-button).
* **Address bar** — type an address (`github.com`, `localhost:3000`, `about:config`) or a search and press Enter. Searches use Google unless you choose another engine in Settings. Clicking into the bar selects the whole address, ready to replace; click again to place the cursor, double-click a word to select it (it stops at dots, slashes and hyphens, so double-clicking `example` in `www.example.com` selects just `example`), drag to select part of the address, or triple-click to select all of it. Right-click the bar for **Cut**, **Copy**, **Paste**, **Paste and go** and **Select all**. All of this works the same with a mouse and with the touchpad. Suggestions open as you type (see [Address suggestions](#address-suggestions)). Esc cancels the edit, and so does going to another tab. After Enter or Esc, keyboard focus moves to the page. The bar shows the address of the page on screen. One you typed shows at once, and gives way again if no page comes of it (a file to download, say). A lock means the connection is verified secure; an open red lock means it is not.
* **Star** — bookmarks the current page.
* **More (⋯)** — new tab, new private tab, new terminal, close tab, reopen closed tab, command palette, find in page, print, take screenshot, bookmarks, history, downloads, extensions, desktop site, clear cookies and site data for the site you are on (see [Clearing a site's cookies and data](#clearing-a-sites-cookies-and-data)), [developer tools](#developer-tools), keyboard shortcuts (with a keyboard attached), settings. A row that is also a command in the command palette has the icon the palette shows for it.
* **Split** — opens the current tab beside another one. While a split is open the button is filled, and its menu holds the split's controls.

### The expanded tab rail

Select **Menu (☰)** at the top of the rail, or **Expand tab rail** in the command palette, to widen the rail with each tab's, pinned site's and extension's name beside its icon, as Android's newer apps do with their navigation rail. Select it again (its icon turns to a collapse arrow), or **Collapse tab rail** in the palette, to go back to the narrow strip of icons. Everything works as on the narrow rail: select, right-click or long-press, middle-click and drag tabs; the pinned sites keep their open dot and the extensions their badge. The names replace the tooltips; a name too long to fit still shows whole in its tooltip.

* **On a wide window** (840dp and wider, such as a laptop's or a tablet's held sideways) the expanded rail sits beside the page, which moves over to make room, and RemBrowse remembers it: it opens expanded next time too. **Settings → Tabs → Show tab titles** does the same.
* **On a narrower window** (a phone held sideways, or a small desktop window) it would leave the page too little room, so it opens over the page, which is dimmed, and only for a moment: click or tap outside it, press **Esc** or **Back**, or choose a tab or a site in it, and it closes. A keyboard shortcut that opens or goes somewhere closes it too (`Ctrl+T`, `Ctrl+L`, `Ctrl+F`, `Ctrl+Tab`, `Ctrl+K` and the rest), so you can type straight away; `Ctrl+W` and `Ctrl+D` leave it open, as closing a tab from its menus does. When it closes, the keyboard goes back to where it was before you opened it: the address bar (with what you had typed) or the page. Dragging a tab off the rail also closes it, so the whole page shows for the drop; while you move a tab along the rail, it stays open. While it is open, `Tab` and `Shift+Tab` go round the rail's buttons and tabs and never into the dimmed page, and screen readers read only the rail (and "Close the tab rail" for the dimmed page). A notice at the bottom of the window (a new version, a download, a screenshot) is dimmed with the page meanwhile, and a click on it closes the rail; it is back as it was once the rail closes. In the dark theme a thin line marks its edge and the page is dimmed a little more, so it stands out from the dark toolbar.

**Closing a tab from the expanded rail.** A tab's row has a close button (**×**, "Close tab") at its end, as in a desktop browser's vertical tabs. With a mouse or touchpad it shows while the pointer is over the row; with the keyboard, while the row has the focus (`Tab` moves on to it and `Shift+Tab` comes back through it, `Enter` closes the tab and the focus moves to the next row); once you have touched the rail with a finger, every row shows its button until you use a mouse there again. Tap it to close the tab; touching and holding it opens the tab's menu instead, as anywhere else on the row. Right-click menus, middle click and dragging a row work as before. With a screen reader such as TalkBack, each tab on the rail, expanded or not, has a **Close tab** action of its own (in TalkBack's actions menu), so you don't need to find the button.

There is no keyboard shortcut for it: the usual ones (`Ctrl+B`, `Ctrl+Shift+,`) belong to the page or to text editors on it.

On a phone-sized window the rail is replaced by a **tab counter** in the toolbar, and reload, bookmark, split view and the extension buttons move into the **More** menu, as do your [web panels](#web-panels) once you have one. The toolbar is a little taller there, so the address bar is a full-size touch target.

**More → Page tools** holds what you can do with the page in front, besides finding, zooming and reading: add it to the reading list, translate it, share it, copy a clean link, send it to another device, put it on the Home screen, make it a [web panel](#web-panels), print it, take a screenshot, ask for its desktop site, or clear what its site has saved. The arrow at the top goes back to the menu.

**In a desktop window** (a Googlebook, or Android's desktop windowing on a tablet), the window's header, with its minimise, maximise and close buttons, takes the toolbar's colour, so the window reads as one piece; the buttons are dark in the light theme and light in the dark theme.

**Start page** — a new tab shows a clock and the date instead of loading a website. Just start typing in the address bar.

### Go to address (`Ctrl+G`)

`Ctrl+G` opens the address in the middle of the window, over a blur of everything behind it (a darkened window where the device has blur turned off, as in battery saver). It starts with the current page's address selected, so you can type over it. As you type, it offers the address or search, browser commands, your saved SSH hosts, open tabs and pages from your history. When what you type is the start of a word in a command's name (three letters or more), or one of its keywords, and not an address, that command comes first and Enter runs it: `ter` or `terminal` opens a new terminal, `pri` or `pdf` prints, `screenshot` takes one, `set` opens Settings. Commands that close or rearrange things (Close tab, split view) are listed but never come first. Of those for groups and workspaces, only the one that makes a new one is here, and comes first for `group` and `new group`, or `workspace` and `new workspace`; the command palette has the others. The start of a saved host's name, or `ssh`, puts **Connect to** that host first; other matches with its address are listed below the search. Searching the web for the same word is one row down. Up and Down choose, **Enter** goes there in the focused pane, **Alt+Enter** opens it in a new tab, and Esc, a click outside or `Ctrl+G` again closes it. It is also in the command palette as **Go to address…**. In a terminal, use `Ctrl+Shift+G`.

### Screenshots (`Ctrl+Alt+S`)

`Ctrl+Alt+S`, **More → Page tools → Take screenshot**, or **Take screenshot** in the command palette dims the RemBrowse window and turns the pointer into a crosshair.

* **Drag** around any part of the window (pages, toolbar and tabs) to capture it; a label shows its size as you drag.
* **Click** a page to capture all of it.
* **Whole page**, the button beside the instructions (under them on a phone), captures the whole page in the focused pane, top to bottom, with the parts scrolled out of view. `P` does the same; with a mouse, it captures the page under the pointer instead. It is offered for web pages, not for the start page, Settings or a terminal. **Screenshot whole page** in the command palette captures the focused page's whole page without the overlay.
* **Esc**, Back or a right-click cancels.

The picture is copied to the clipboard straight away, and a small notice with a thumbnail confirms it. Paste it with `Ctrl+V` into a chat (Telegram, WhatsApp…) in RemBrowse or in any other app. Only RemBrowse's own window is captured, never other apps, and only the latest screenshot is kept on the device.

A long page takes a moment: a notice says the whole page is being captured, and its **×** cancels it. Then the notice shows the top of the page and has **Save**, which also puts it in Downloads as a PNG named after the time ("Screenshot 2026-11-25 at 14.03.22.png"), since a long page is too large to paste into most sites. A picture is at most 64 megapixels (about 25,000 pixels tall on a laptop's 2,560-pixel-wide page), and less when the device has little memory free, so that capturing a page never makes Android close other apps or your other tabs. A page longer than that is captured smaller, so you still get all of it: the notice shows the picture's size in pixels. A page too long even at its plainest size (one pixel for each of the page's own pixels, as on an ordinary monitor) is not captured: the notice says "This page is too long to capture whole", and you can drag over part of it instead. When it is only the device's free memory that rules a page out, the notice says "Not enough free memory for the whole page" instead: closing other apps or tabs and trying again may well capture it.

### Printing (`Ctrl+P`)

`Ctrl+P`, **More → Page tools → Print…**, **Print…** in the page's right-click menu or the command palette, or a page's own Print button opens RemBrowse's print screen. It shows the pages as they will print, the document's name, page count and paper size, and a file name you can change.

* **Save as PDF** puts the file in Downloads straight away, listed with your other downloads.
* **Print…** opens Android's print dialog to choose a printer.
* **Cancel**, Esc, Back or a click outside closes the screen.

A PDF form prints with what you typed into it. The buttons inside a PDF form (such as "Print Form" or "Clear Form") do nothing, because the built-in PDF viewer doesn't run the form's own scripts; use `Ctrl+P` instead. A page can't keep reopening the print screen: while it is open, and for a few seconds after it closes, a page's own print requests are ignored. Only web pages can be printed, not the start page, Settings or a terminal.

### Page zoom

`Ctrl + Plus` and `Ctrl + Minus` make the page larger and smaller, `Ctrl + 0` puts it back; the number pad's keys do the same, and so does `Ctrl` with the mouse wheel. Without a keyboard, use **More → Zoom**: minus, plus, and the size between them. There are eleven sizes, from 50% to 200%.

The page is laid out again at the new size, so its text still fits the window. That is different from pinching on a touchscreen, which magnifies the page as it is; you can do both. RemBrowse remembers the zoom for each site and uses it on all of that site's pages, in every tab. The zoom for every other site is in **Settings → Appearance → Page zoom**, where you can also put all sites back to it. Some pages, such as maps, use `Ctrl` with the wheel themselves; there it does what the page wants.

In a terminal tab, the same keys change the terminal's text size.

### Interface size

If RemBrowse itself is too small or too large for you, choose another size in **Settings → Appearance → Interface size**: 80, 90, 100, 110, 125 or 150%. The toolbar, the tabs, menus, dialogs, Settings and the other pages of RemBrowse's own all change together, at once, on top of the display and font size set in Android. Web pages stay as they are, as they have [Page zoom](#page-zoom), and so does the text in a terminal, which has its own setting.

A larger interface needs room. A size that would leave too little of it can't be chosen, and a line below the sizes says so; on most phones the largest is 110 or 125%. If you chose a larger one in a larger window, RemBrowse uses the largest that fits, and yours again as soon as there is room.

The command palette has **Interface larger**, **Interface smaller** and, at any other size, **Interface size 100%**. Each of your devices keeps its own size.

### Reader view

On a page that is an article, a small page icon appears at the end of the address bar. Click it, press `Ctrl + Alt + R` or `F9`, or use **More → Reader view**, and the article is shown alone: its title, author, text and pictures, without menus, adverts and videos.

The **text** button in the corner of the page changes the text size, the font (serif or sans), the width of the text on a wide window, and the colours: light, sepia, dark, or **Auto**, which is light or dark as RemBrowse is. Your choices are kept for every article. **Back**, the **×** beside it, or the address bar's button shows the page again, where you left it.

Sound and video playing on the page pause when the reader opens (a player embedded from another site may go on).

The address stays the article's own, so bookmarks, history and sharing work as usual, and links, find in page, zoom, printing and screenshots work on the article. Reloading the page leaves the reader. RemBrowse goes by a quick look at the page, so now and then the button is missing on an article, or there is no article behind it; then it says so and the page stays.

### Reading list

**More → Page tools → Add to reading list** saves the page you are on to read later, and **Add link to reading list** in a link's menu saves the link without opening it. The command palette has both the list and **Add to reading list**.

The list is beside the bookmarks: open **More → Bookmarks** and choose **Reading list**. Unread pages come first, the newest at the top, then the ones you have read. Click a page to open it, which also marks it as read (not from a private tab); the round button beside it marks it as read or unread yourself, and the bin removes it. **Undo** brings a removed page back for ten seconds. Saving a page you have read makes it unread again.

The list holds addresses and titles only, not copies of the pages, so you need a connection to read them. It stays on this device unless you turn it on in **Settings → Sync** (see [What is synced](#what-is-synced)). When you remove a page, its title and address are gone. While the list is synced, a number that stood for it and the time are kept for a year, so that the page is removed from your other devices too.

### A page on the Home screen

**More → Page tools → Add to Home screen…**, or the same in the command palette, puts the page you are on beside your apps, with its site's icon, or the site's letter when it has none. Change the name if you like and choose **Add**; Android then asks once more. Its address is kept without tracking parts, as when you share it (see [Clean links](#clean-links)).

Opening it shows the tab that has the page, or opens the page in a new tab. It is a way to the page in RemBrowse, not an app of its own. To give it another name, add the page again: the one you have is renamed, and there is no second one.

**To remove it**, touch and hold it on the Home screen (right-click it on a laptop) and remove it there. RemBrowse can't do that for you, and clearing the history or a site's data doesn't either: its name, icon and address stay until you remove it.

It is there for web pages only, not in private tabs, and not when your Home screen app doesn't take such shortcuts.

### Address suggestions

Type in the address bar and a list opens under it. The first row opens what you typed (or searches the web for it, when it isn't an address); then come your other open tabs that match, as **Switch to …** (with the name of its [workspace](#workspaces) for one that is in another), and pages from your history that aren't open. Commands and saved SSH hosts are not offered here; use [Go to address](#go-to-address-ctrlg) or the command palette for those.

* **Down** and **Up** move the highlight. Past either end it goes back to your typed text. **Enter** opens the highlighted row, or, with none highlighted, goes where the typed text goes. Selecting a row with the mouse, the touchpad or a finger does the same.
* The first **Esc** closes the list and keeps your text; a second one abandons the edit. A click or a tap anywhere else in the window closes the list too, and it returns when you type again.
* It opens only after you change the text: clicking into the bar shows nothing. Nothing is offered for empty text.
* There are up to 8 rows, 5 in a narrow window, and fewer when the on-screen keyboard leaves little room (never fewer than 2). The list is as wide as the address bar, or 480 dp where the window has room, and stays inside the window.
* The list never takes focus, so the caret, the selection and the keyboard stay as they were.

### The Home button

A **Home** button sits after **Reload**. It is on by default.

* **Click** it (or press **Alt+Home**) to take the tab in the focused pane to your home page. The page you left stays in the tab's history, so Back returns to it. An address you were typing is dropped.
* **Ctrl+click** or **middle-click** it (a mouse's middle button, a touchpad's three-finger tap) to open the home page in a new background tab instead.
* On a terminal tab or in Settings, Home opens the home page in a new tab beside it and shows it, so a terminal's connection isn't ended and Settings stays open.
* In a narrow, phone-width window the toolbar has no room, so **Home** is in the **More** menu beside **Reload**.
* **Alt+Home** works even with the button turned off.

Choose the page, or turn the button off, in **Settings → Tabs → Home button**: **Show home button**, then **Start page** (RemBrowse's clock and new tab page, the default) or **Custom address**. Type a custom address and select **Save** (or press Enter). It must be a web address: `example.com` is saved as `https://example.com` (`http://` for `localhost` and IP addresses). Words to search for, or addresses such as `rem://…`, `file:…` or `javascript:…`, are refused with a message under the field, and the last good address is kept. Until one is saved, Home opens the start page.

---

### Showing a password

A password field on a web page has an eye button at its end: select it to show what you typed, and again to hide it. It is the browser engine's own button, and there is no setting for it.

### Saved passwords

RemBrowse can keep your passwords and put one into a page when you choose it. They stay on the device, encrypted with a key that Android's keystore holds, unless you turn them on in **Settings → Sync** (see [What is synced](#what-is-synced)). They are never backed up: if you don't sync them, export them before you move to another device, remove RemBrowse or clear its data.

* **Saving one.** After you sign in to a site, a card at the top of the page asks whether to save the password, or to update the one you have. **Not now** leaves it for another time, and **Never for this site** stops it asking there. The question stays while you go on browsing in that tab, and leaves by itself after five minutes. When a page gives no username and you have several accounts on the site, the card asks which one the password is for.
* **Using one.** Select the username or password field of a site while it is empty. What you have saved for the site is listed at the bottom of the page: tap one, or mark it with the arrow keys and press `Enter`. `Esc` closes the list. RemBrowse never fills in anything by itself, and a page can't tell that there is something to choose from.
* **Where it can be used.** Only on the exact site it was saved on. A password saved on `example.com` isn't offered on `www.example.com`, on another port, or on the same site over `http://`; nor in a part of a page that belongs to another site. On an `http://` page the list warns you that others on the network could read the password.
* **Which field to choose in.** In the username field, your choice fills in the username and the password. In the password field it fills in the password alone, so choose the one for the username that is there. The list only comes up while the field is empty: to choose again, clear it first.
* **Codes.** Many sites ask for a code after the password. RemBrowse doesn't ask about a short number (up to eight digits) that you enter soon after a password, nor does it offer to put one in place of any other kind of password you have saved. It can't tell codes with letters, or longer ones, from passwords: if the card comes up after you entered one of those, choose **Not now**. If you change a password to a short number, change it in Settings → Passwords as well.
* **In a private tab** you can use your saved passwords, but RemBrowse never offers to save one. Nor does it when a site has you sign in in a window of its own that then closes.
* **With a password manager.** If an app such as Google, Bitwarden or 1Password fills in passwords on your device (Android's autofill service), RemBrowse leaves sign-in forms to it, or two lists would come up for one field. To use RemBrowse's passwords, turn on **Settings → Passwords → Use RemBrowse instead of your autofill app**. That app is then told nothing of web pages, so it doesn't fill in addresses or cards on them either.
* **Not covered**: the small sign-in box some servers bring up before any page (nor does a password manager fill it in), and sign-in windows that close themselves as soon as you are signed in.

**Settings → Passwords** lists what is saved, with a search for sites and usernames. Select one to see it, copy it, edit it or delete it. To show, copy, edit or export passwords you need the device's screen lock: your fingerprint, face or PIN. It then stays open for a minute, or until you leave RemBrowse. A device without a screen lock needs one first. A copied password leaves the clipboard after a minute; if you have left RemBrowse by then, the clipboard is emptied even if you copied something else meanwhile. The sites never asked for are at the end of the list, each with a button to be asked again.

**Import and export.** The menu beside **Saved passwords** reads and writes the CSV file that Chrome, Firefox and other browsers use. **Anyone who can open such a file can read every password in it**, so delete it as soon as you have used it. An import first tells you how many passwords are new, how many would replace one you have, and how many are left out: those for apps, those that aren't for a web page, and those older than the one you have. Files from Firefox and RemBrowse say when each password was last changed, as far as they know. Those from Chrome and most others don't, so an old one can replace a newer password; the import tells you when that may happen. Nothing is saved until you select **Import**.

If Android loses the key, for example after a fault, the passwords can't be opened any more by anyone. Settings → Passwords then says so and offers to start again. It never does that by itself, and when Android is only busy it says that you can try again. If you sync your passwords, they come back once you have started again.

### Clearing a site's cookies and data

When a site keeps failing on something it saved, such as a "Verify you are human" check that comes back every time, clear what it stored and start again: **More → Page tools → Clear cookies and site data for x.com** (the row names the site you are on). It clears that site's cookies, the data its pages stored (local storage, databases, offline files), its sign-ins and what the browser cached for it, then reloads the page, and a short note at the bottom says "Cleared cookies and site data for x.com". It covers the whole site, not just the page's address: on `www.x.com` it clears `x.com` and every address under it, such as `api.x.com`. It also clears what the site stored while embedded in other sites' pages, and what other sites stored while embedded in its pages, such as a bot check's own cookies. A site under a shared address, such as `you.github.io`, is cleared alone, without the other sites under `github.io`. You are signed out of that site. Your history, bookmarks and the site's permissions (camera, notifications and so on) stay. To clear every site at once, use **Settings → Privacy → Clear cookies and site data**. The row isn't offered on the start page, Settings or a terminal, nor on an address that is itself a shared one, such as `vercel.app` opened directly, since that would clear every site under it.

### Translating a page

When a page is in a language that isn't one of your device's languages, a **translate button** appears at the end of the address bar. Nothing opens by itself. Select it, or **More → Page tools → Translate page…** on any web page:

1. **From** is the language RemBrowse found the page to be in, and **To** is the language you last translated into, or your device's own. Change either if you like.
2. A line says how much has to be downloaded first. Each language's files are often 20 to 50 MB and stay on your device; between two languages other than English, both languages' files are needed. On a connection that may cost money, RemBrowse asks before this download. The very first one also brings the translator itself, about 1 MB more than the line says.
3. Select **Translate**. The page changes in place, the part on screen first and the rest as you scroll. You can close the window meanwhile; the button in the address bar is coloured while the page is translated.

**Show original** (or **Stop**, while it is being translated) loads the page again as it was, and so does choosing another language for a page already translated; what you typed into the page is lost then. If the page asks whether to leave it and you choose **Stay**, it stays as it is, translated. If it leads to another address when it is loaded again, RemBrowse says so and doesn't translate that one by itself. The next page you open is not translated by itself. Each tab is translated on its own, also in a split. The page's address, your history and your bookmarks stay as they are.

If nothing on the page changes for half a minute, RemBrowse says that there seems to be nothing to translate. If the translator doesn't get going, it says that too, and should the translation come after all, it still shows. A download that takes long is mentioned and goes on; **Stop** ends the wait.

**Never translate this site** and **Never offer for German** (or whichever language it is) keep the button away; **More → Page tools → Translate page…** still works. Undo either in **Settings → Translation**.

When a page can't be translated, the row under **Page tools** is grey and says why: RemBrowse's own pages, PDFs and error pages can't be (with the offer turned off, a note says so when you try), and a few older processors can't run the translations at all.

**What is sent and what isn't.** Pages are translated on your device, by the browser engine. No text of a page, and no address, is sent to anyone for it. What is contacted are Mozilla's servers: for the list of languages, when you first open a web page, for a language's files, when you translate with it for the first time, and for the translator itself, with the first of them. With **Offer to translate pages** turned off, the list is only fetched when you open Translate page (or select **List languages** in Settings → Translation). Once the list is on your device, the browser engine checks it for changes about once a day, with the rest of its own data, whether the offer is on or off. **When Mozilla has improved a language you have downloaded, the engine may replace its files, or the translator, at that check: without asking, and also on a connection that may cost money.** RemBrowse can't prevent that, but a language you remove in Settings → Translation is left alone. The engine also counts translations and their languages, never text, for statistics of Mozilla's; RemBrowse keeps their sending turned off. Like any server you download from, they see your IP address, and which files you ask for.

### Developer tools

Look into a page: what it is built of, what it loads, and what goes wrong in it. RemBrowse has Firefox's own tools for this: Inspector, Console, Debugger, Network, Style Editor, Storage, Memory, Accessibility and Application. [Mozilla's guide to them](https://firefox-source-docs.mozilla.org/devtools-user/) applies here too.

* **Open and close** them with `F12` or `Ctrl + Shift + I`, or with **More → Page tools → Developer tools**, which has a tick while they are open. The **×** at the end of their bar closes them too, and so does Back on a phone.
* **One element.** Right-click it and select **Inspect element**, the last row of the page's menu. Or press `Ctrl + Shift + C`, which does the same as the arrow at the start of the tools' bar, and click the element; **Cancel** or Esc ends that. On a web page that is itself a terminal, too, these keys pick an element, and don't copy. On a phone, **Inspect element** is in the menu of a link or picture you long-press while the tools are open.
* **Straight to a tool.** `Ctrl + Shift + J` shows the page's console. The command palette has **Page console** and **Network requests**.
* **Where they are.** Right of the page when there is room for both side by side, else below it. Drag the divider between the two to move it; a double click puts it back. RemBrowse remembers its place. In a split, the tools share the pane of their page, and the other panes stay as they are.
* **They belong to their tab.** Another tab is shown without them, and they are there again when you come back. They close with the tab, and no tab has them open after a restart.
* **Keys.** While you type in the tools, most keys are theirs: `Ctrl + F` searches in them, `Ctrl + Plus` and `Ctrl + Minus` change the size of their text, and `F8` and `F10` go on in the debugger. New tab, close tab, next and previous tab, the address bar, the command palette and Settings stay RemBrowse's, and `Ctrl + R` loads the page again.
* **A script stopped by the debugger** keeps its page still until you let it go on. Loading the page again and closing the tools do that too. When it happens in a tab you don't see, a notice says so and leads there.

They work on web pages. On the start page, in Settings, in a terminal and on an extension's page there is nothing for them to look into, so the row in the menu is grey, and a note says so when you press the keys. For a page in a [web panel](#web-panels), a note offers to open it as a tab first. Only in a terminal there is no note: `F12` and the tools' other keys go to the program there, and `Ctrl + Shift + C` copies. When a page with the tools open leads to such a place, they say so there, or close with the page.

**With a screen reader** such as TalkBack the tools can't be used yet. The page beside them can be read as always.

**What is kept.** What the tools note for the next time, such as the console's history or your breakpoints, stays on the device, and of a private tab nothing is kept: only how wide the parts of the tools are, and which one you used last. A link you open from the tools of a private tab opens in a private tab. The tools use nothing until you open them, ask the network for nothing of their own, and no other computer can connect to them.

## 2. Find in page

Press `Ctrl+F` (or **More → Find in page**) to search the page you are on. A bar drops into the top corner of that page, in a split on the page you are searching, and every match is highlighted as you type.

* **The count** — "3/12" is the third of twelve matches. It turns red with **No results** when nothing matches.
* **Next and previous** — Enter or `F3` for the next match, Shift+Enter or `Shift+F3` for the one before, or the arrows in the bar. (`Ctrl+G` is now [Go to address](#go-to-address-ctrlg).) Past the last match it starts again from the top.
* **Aa** — match upper and lower case exactly.
* **Close** — Esc or the **×**; the highlighting goes with it. Esc works whether the focus is in the bar or on the page, and puts you back on the page; Back closes the bar too, before going back in the page. Moving to another tab closes it too. `Ctrl+F` while the bar is open selects its text, ready for a new search.

Only web pages can be searched, not the start page or Settings.

---

## 3. Right-click menus

Right-click on a page, with a mouse or the touchpad (a two-finger tap, or a click in the pad's bottom-right corner), for a menu of what is under the pointer:

* **A link** — **Open link in new tab** (it opens in the background, next to the page it came from, and starts loading), **Open link in private tab** (the same, in a private tab; see [Private tabs](#private-tabs)), **Open link beside** (in the pane beside this page; see [Links that open beside](#links-that-open-beside)), **Open link in split view** (in a pane of its own beside this page, which keeps focus; offered while there is room for another pane), **Copy link**, **Copy link text**, **Share link…** and **Add link to reading list**. When the link carries tracking parts, **Copy clean link** copies it without them (see [Clean links](#clean-links)).
* **A picture, video or sound** — **Open image in new tab**, **Copy image** and **Copy image address** (or video, or audio, which have no Copy). **Copy image** puts the picture itself on the clipboard, ready to paste into a document, a chat or an image editor; it is fetched again as the page loaded it, with the site's sign-in, and WebP and AVIF pictures are turned into PNG so other apps can paste them. A linked picture gets both the link's and the picture's rows. A site's own button for copying a picture, such as an image viewer's **Copy**, puts it on the clipboard the same way. As in other browsers, a site can do this only right after you click or press a key. PNG pictures up to 20 MB are copied; if the site copies text with the picture, only the picture is copied.
* **A video** also has **Picture-in-picture**, where the device can do it; see [Picture-in-picture](#picture-in-picture).
* **Anywhere else on the page** — **Back**, **Forward**, **Reload**, **Bookmark this page**, **Copy page address** (and **Copy clean link** when the address carries tracking parts), **Find in page** and **Print…**.
* **Inspect element** is the last row of each of these. It opens the page's [developer tools](#developer-tools) with the element you clicked. On a phone it is there only while the tools are open.

The menu opens where you clicked; select a row, or click anywhere else (or press Esc) to close it. Sites with their own right-click menus, such as Google Docs, keep showing theirs. With text selected, a right-click shows the toolbar for the selection (Copy, Select all and so on) instead. In a page's text fields, right-click does nothing; use `Ctrl+C`, `Ctrl+X` and `Ctrl+V` (the address bar has its own right-click menu). On a touchscreen, long-press a link or picture for the same menu; long-pressing text selects it, as in any Android browser.

**Ctrl+click** or **middle-click** a link to open it in a new tab in the background; **Ctrl+Shift+click** opens it in front. A web app that handles Ctrl+click itself keeps doing so.

**In RemBrowse's own lists**, right-click (or long-press, on a touchscreen) a tab or a group's heading on the rail or in the tab switcher, a pinned site, a web panel's icon, a bookmark or a page in History for its menu. An empty part of the rail or the tab switcher has one too: **New tab**, **Reopen closed tab** and **New workspace…**. A middle click closes a tab or a card, and opens a pinned site, a bookmark or a page in History in a new tab: a mouse's middle button, or a three-finger tap on the touchpad, which Android sends as a middle click (as in Chrome on a Chromebook). Other touchpad clicks and taps do what they did.

**The touchpad is a mouse everywhere.** Touchpad clicks work like mouse clicks in pages and in RemBrowse's own fields and buttons: double-click selects a word, click-and-drag selects text, triple-click selects a line, and the pointer shows hover highlights and resize cursors.

**Touchpad scrolling.** Two fingers resting on the pad, or moving only a little, never count as a press on the page: scrolling then pausing no longer opens menus or selects words, and a small nudge no longer clicks whatever is under the pointer. A page starts to scroll once the fingers have moved about 2.5 mm.

**Swipe to go back and forward.** On the touchpad, swipe two fingers to the right to go back, and to the left to go forward. A round arrow slides in from the side of the page; it fills with your accent colour when letting go will navigate (or flick quickly). Lift early, or move back, and nothing happens. It works only when the page has nothing to scroll that way: a wide table, a carousel or a map keeps the swipe until it reaches its own edge. In a tab a link opened, swiping back closes it and shows the page it came from, as the Back button does. The direction follows your fingers whichever way the touchpad scrolls (Android's **Reverse scrolling** setting); if it still feels backwards, turn on **Settings → Tabs → Swipe the other way**. Turn swipes off in **Settings → Tabs → Swipe with two fingers to go back**. Three-finger swipes belong to Android and can't be used by apps.

---

### Importing and exporting bookmarks

In the bookmarks list (**More → Bookmarks**), the **⋮** button has **Import from a file…** and **Export to a file…**. The file is the bookmarks HTML file that Chrome, Firefox, Brave and Vivaldi read and write. An export holds your folders and their bookmarks. An import adds what you don't have yet, after your own bookmarks, and says how many were added and skipped. Folders inside folders become one folder each, named by the way to it (such as **Work / Docs**); what another browser keeps in its bookmarks bar or other bookmarks comes in loose. Only web addresses are taken, up to 5,000 bookmarks from a file of up to 16 MB, and fewer when their names and addresses are unusually long, so that they can still be synced. **Undo import**, next to the message, removes what that import added; it is there until you close the list. The tab rail shows your first 12 folders and the first 40 sites of each; **more** there opens the bookmarks list, which has them all.

### Clean links

Many links carry extra parts that only say where a click came from, such as `utm_source=…` or `fbclid=…`. **Copy clean link**, in the menu of a link, of the page, of the address bar and in **More → Page tools**, copies the address without them. It appears only when there is something to remove. **Share page…** and **Share link…** remove them too, unless you turn that off in **Settings → Privacy**. Only known tracking parts are taken out; the rest of the address stays exactly as it was, and a signed link (such as a temporary download) is never changed.

## 4. Tabs

* **Tab switcher**: select **Tab switcher** under the menu button at the top of the rail (or the tab counter). It opens where the tab you are on is. Type to filter by title or address (tabs in collapsed groups and in other workspaces are found too), press Enter to open the first match, select a card to switch to it, or use **×** on a card to close it. Right-click or long-press a card for **Close tab**, **Close other tabs** (the tabs on screen stay) and **Reopen closed tab**, or middle-click it to close it.
* `Ctrl+Tab` / `Ctrl+Shift+Tab` move to the next or previous tab, in the order of the rail.
* Tabs in the background keep running at a slower pace, as in a desktop browser, so a chat or mail app open in another tab keeps working (and Telegram open in several tabs no longer hangs). They stop drawing until you show them again. When Android closes a background tab to free memory, it is reloaded when you return to it, and tabs are restored after a restart.
* While RemBrowse is minimised its pages keep running as long as it is the last app you used; once you use other apps, Android pauses RemBrowse until you come back. To keep the pages on screen running while you use other apps, turn on **Settings → Tabs → In the background → Keep pages running in the background** (off by default, as it uses more battery). A notification, "RemBrowse: pages kept running", shows while it is at work; tapping it brings RemBrowse back. Tabs that weren't on screen pause as before.
* **Music and videos play on** while you use other apps or the screen is off, in whichever tab they are. Play, pause, previous, next and the position are in your notifications and on the lock screen, as far as the page offers them, and headset buttons and the keyboard's media keys work too. With several tabs playing, the controls are for the one that last began; tap them to go to its tab. They go away five minutes after you pause, or a minute after the last track ends. A few sites, such as YouTube's mobile site, pause by themselves when you leave. To keep them playing, leave them on screen and turn on **Settings → Tabs → In the background → Keep pages running in the background**; a playing video then keeps the screen on too. A call pauses what plays and lets it go on after; unplugging headphones pauses it until you press play. To have everything pause when you leave RemBrowse, turn off **Settings → Tabs → In the background → Keep playing in the background**. A private tab's controls say only "Private tab".
* **Tabs that make sound** have a small speaker on their icon in the rail and beside their title in the tab switcher. Right-click or long-press the tab for **Mute tab** and **Unmute tab**. A muted tab stays muted until you unmute or close it. Very short sounds, and the sound of some games, don't count.
* Some pages ask before you leave them with something unsaved, such as a message you were writing: **Leave** goes on, **Stay** keeps you on the page. Reloading a page that came in answer to a form asks as well, because that sends the form again.
* If a tab's page crashes, it is reloaded for you. After repeated crashes it shows a **Reload** button instead.
* Your extensions run in a process of their own. If Android keeps ending it, for example to free memory while RemBrowse is in the background, RemBrowse starts it again as soon as you come back, or after a few seconds if you are using RemBrowse at the time, so a VPN or ad blocker carries on. If it keeps stopping while you are using RemBrowse, it waits longer before each try (up to half an hour) until it stays up.
* **Site icons**: tabs, pinned sites, bookmarks and History show each site's icon: the one the site names for itself in its pages, sharp at the rail's size where the site has one, or else its `/favicon.ico`, or its first letter when neither loads. A pinned site shows the icon its pages name once you have visited the site. Sites whose only icon is an SVG drawing show their `/favicon.ico` or letter, as RemBrowse can't draw SVG icons. Icons are fetched through the browser engine without your cookies for that site, and never from your device or home network for a site on the internet.
* Each site's pages run in a process of their own, as in desktop Firefox and Chrome, so a page can't read another site's data through attacks such as Spectre. With several sites open, as in a split view, this takes more memory.

### Tab groups

Tabs that belong together can stand in a group, with a name and a colour. They are always next to each other, under the group's heading on the rail and in the tab switcher, with a line in its colour beside them.

* **Make a group**: right-click or long-press a tab and choose **Add to new group…** (once there are groups, **Add to group → New group…**). Give it a name and one of six colours. The name may stay empty; the group is then called by its colour, such as "Blue group".
* **Add a tab, or take it out**: a tab's menu has **Add to group** (**Move to group** for one that is in a group) and **Remove from group**. On the rail you can also drag the tab: a line shows where it will go, and in which group. Below the last tab it goes to the end of the list, in no group. Dropped on the heading of a collapsed group, which lights up, it goes into that group. Where nothing shows what would happen, on the menu button for one, letting go changes nothing. `Esc` ends a drag and leaves everything as it was.
* **Collapse and expand**: select the heading to hide the group's tabs, and again to show them. Tabs you have on screen stay in sight. The number on the heading counts them all. When you go to a hidden tab some other way, such as with `Ctrl+Tab`, the command palette or a notification, its group expands.
* **The heading's menu** (right-click or long-press it, or the **⋮** beside it in the tab switcher): **New tab in group**, **Rename**, **Change colour**, **Ungroup**, which leaves the tabs open, and **Close tabs in group**. **Reopen closed tab** then brings the group back, one tab at a time.
* **Change the order**: drag a tab up or down the rail, or a heading to move its whole group. With a finger, long-press first and drag without lifting. Held near the end of a long list, it scrolls.
* **Without dragging**: the command palette does all of this for the tab in front and its group (`group`), and moves them one place at a time with **Move tab up** and **Move tab down** (`move`). On a phone it is in the **More** menu. With a screen reader, tabs and headings have **Move up** and **Move down** actions, on the rail and in the tab switcher.

A tab that a page opens from a tab in a group joins that group: beside the tab it came from when it is shown at once, and at the group's end when it opens in the background. With **Open new tabs → Next to the current tab** (Settings → Tabs), links opened in the background follow the tab they came from, in the order you opened them. A new tab (`Ctrl+T`), a bookmark, a link from another app or a tab from another device doesn't join.

A group whose last tab is closed is gone. When you reopen a closed tab it goes back to its place in its group, and a group that is gone comes back with it, with its name and colour.

Groups are kept with your tabs, on this device. Private tabs can have groups of their own, never together with other tabs.

### Workspaces

A workspace is a set of tabs of its own, with its own groups and split view, so that work, home and reading don't get mixed up. One of them is in front: the rail and the tab switcher show its tabs, and `Ctrl+Tab` goes through them. Until you make a second one, there is nothing to see of them.

* **Make one**: right-click or long-press an empty part of the rail or of the tab switcher and choose **New workspace…**, or type `workspace` in the command palette. Give it a name and one of sixteen icons. It opens with a start page. The tabs you had stay together in the first one, which is called Main until you rename it.
* **Go to another**: the button at the top of the rail, and at the top of the tab switcher, shows the workspace in front. It lists them all, with a tick at the one in front and the number of tabs in each. A speaker marks one in which something plays, on the button too, and a crossed-out eye one with private tabs open. Each comes back as you left it, with the same pages on screen.
* **Move tabs**: a tab's menu and a group's have **Move to workspace**, with the others and **New workspace…** (with only one workspace, a tab's menu has **Move to new workspace…**). What you look at stays in front. If the tab was on screen, another one takes its place, or a start page when there is none.
* **Rename**, **Change icon** and **Delete workspace** are in the same list, for the one in front. Deleting it closes its tabs, and asks first when pages are open in them. **Reopen closed tab** then brings them back one at a time: to a workspace of the same name if you have made one again, else to the one in front. The only workspace you have can't be deleted.
* **In the command palette**, `workspace` finds all of this, and **Next workspace** and **Previous workspace**. They have no keyboard shortcut.

Searching the tab switcher, the command palette, Go to address and the address bar find tabs in every workspace, and say which one a tab is in. Choosing it goes there. So do a notification, a page on the Home screen and the reading list when the page is open in another workspace.

New tabs, bookmarks, links from other apps and pages sent from another device open in the workspace in front. Your pinned sites and bookmarks are the same in all of them, and go to an open tab only in the one in front. A tab that a page opens stays with that page, in its workspace and its group.

Workspaces only keep your tabs apart. You are signed in to the same accounts in all of them, and they share one history. They are kept on this device, and their names are not synced. Private tabs can be in any of them, and nothing of those is kept.

### Reopening a closed tab

`Alt+Shift+T`, **More → Reopen closed tab**, the command palette (`reopen`) or a tab's own menu brings back the tab you closed last, at its old place, in its group and its workspace, and loads its address again. Do it again for the one before that, so **Close other tabs** and **Close tabs in group** can be undone one tab at a time. What you had typed in the page and its Back history don't come back.

* The last 100 are remembered, also after a restart. **Settings → History** lists the latest five under **Recently closed**; select one to open it again.
* A terminal on a host is remembered too, and connects again when you reopen it. Start pages, settings pages and private tabs are not remembered.
* **Clear history** empties the list, and removing a page from the history removes its closed tabs. With **Keep browsing history** off, closed tabs can be reopened until RemBrowse closes, but nothing is written down.

### Private tabs

`Ctrl+Shift+N`, **More → New private tab**, the command palette (`private`) or **Open link in private tab** in a link's menu opens a private tab. In a terminal `Ctrl+Shift+N` opens an ordinary tab, as before. A crossed-out eye and the word "Private" mark it in the address bar and the tab switcher (a phone's address bar shows the eye alone, to leave room for the site's name); the rail shows the eye, and the word when it is expanded. Pages a private tab opens are private too. When you close an ordinary tab, or split the window beside one, another ordinary tab is shown, even if a private one is nearer: a private page comes on screen by itself only when there is no other.

* **What RemBrowse doesn't keep**: the tab's address and title are left out of the history and its suggestions, closed tabs, saved tabs, sync, Continue On and the site icons kept on the device. Cookies and other site data are kept apart from your other tabs, so you start signed out, and are gone when you close the last private tab, in whichever [workspace](#workspaces) it is. Private tabs don't come back after a restart, and a group of them, with its name, is gone with the last of its tabs.
* **Permissions**: private pages can't use the camera, the microphone or your location, or show notifications.
* **What stays**: files you download (they leave the downloads list when the last private tab closes, but the files stay in Downloads), bookmarks you make, pages you add to the reading list, anything you share or send to another device yourself, and the last picture or screenshot you copied, until you copy another. A site you let through with **Open anyway** (see **Use secure connections only**) stays let through in private tabs until RemBrowse restarts.
* **What private doesn't mean**: the sites you visit, and whoever runs your network, can still see what you do.
* Your keyboard is asked not to learn from what you type, and Android not to show the window's picture among recent apps while a private tab is open.
* **Password managers**: one you have set up in Android works in private tabs too. It is told which site you are on when you select a sign-in field, and may offer to save what you type. RemBrowse's own [saved passwords](#saved-passwords) can be used there as well, but it never offers to save one.
* **Extensions**: uBlock Origin, AdGuard AdBlocker and VPN or proxy extensions work in private tabs, others don't until you allow it. Until then their buttons are off on a private page; see [Extensions](#9-extensions-xpi).

### Web panels

A web panel keeps a site at the side of the window: a chat, a music player, notes, a dictionary. A click on its icon shows it beside the page you are on, and another click hides it. It isn't one of your tabs, and it is the same in every [workspace](#workspaces).

* **Add one**: open the site in a tab and choose **More → Page tools → Add to web panels**, or type `add to web` in the command palette. The tab stays open. Once you have a panel, you can also drag a tab onto the panels' icons, or select **Add a panel** below them and type an address and, if you like, a name. There is room for eight.
* **Show and hide**: each panel has an icon at the foot of the tab rail. One panel is shown at a time. The icon has a small speaker while the panel makes sound, and a number while the page's title begins with one in brackets, as many chats do to count unread messages. In a low window, the last button lists the panels whose icons don't fit, and has their speaker and number.
* **Where it stands**: between the tab rail and your pages, which make room for it. Drag its edge to make it wider or narrower; a double click there puts it back. With the keyboard, `Tab` goes to the edge, and `←` and `→` move it. RemBrowse remembers the width of each panel. If the pages would be left with less than 480dp, the panel lies over them instead. It then makes way when you go to another tab, type an address, look for something in the page under it or split the window.
* **On a phone**, **More → Web panels** lists them, and so does the button at the top of the tab switcher. The panel comes up from below, over the page. Back goes back in the panel first, and then hides it. A swipe down on its bar, or a tap above it, hides it at once.
* **Its bar** has **Back**, **Reload**, **Open as a tab**, a menu and **Hide panel**. Where it is narrow, as on a small phone, **Reload** and **Open as a tab** are in the menu, to leave room for the name of the site. The menu has **Mute** while there is sound, **Desktop site** and **Remove panel**. A panel asks for a site's phone version, which suits its width; **Desktop site** changes that for this panel. After **Remove panel**, **Undo** brings it back. While the panel is on another site, where some leave you after signing out, the menu also has **Go to** and the panel's name, which opens its own page again.
* **Its icon has the same menu**, with **Open as a tab** in it: right-click it, long-press it, or hold down `Enter` on it. The panel needn't be shown for that.
* **Links** to the panel's own site stay in it. A link to another site opens in a tab, and so does whatever the page opens in a window of its own. **Open link beside** in a link's menu opens it among your pages. If a site sends you to another one to sign in, that happens in the panel, and the bar names the site you are on.
* **Hidden, it goes on**, as a tab in the background does: music plays, a call continues and messages arrive. Tap a notification from it, and the panel is shown. After a restart, a panel loads when you show it for the first time.
* **Keys**: while you are in the panel, reload, back, zoom, find and print are about its page, and `Ctrl+W` hides it. New tab, the address bar and the command palette are the window's, as always. In the palette, **Find in page** and **Print…** are about the page you are in, too. Type a panel's name there for **Show** and that name, or `hide panel`. **Show or hide web panel**, for the one you used last, has no keys until you [give it some](#your-own-shortcuts).

You are signed in to the same accounts in panels and in ordinary tabs, and an ad blocker works in both. What you open in a panel isn't in the history, and your other devices don't see it among your open tabs. With **Keep browsing history** on, the addresses of the sites you visit in a panel, though not of their pages, are kept for their icons, and **Clear history** removes them. A private page can't become a panel. Your panels are kept on this device: sync doesn't carry them to the others.

---

## 5. Split view

Up to four pages can share the window, in any arrangement: side by side, stacked, a grid, or for example one tall page beside two stacked ones. Nothing is added above the pages, so they keep the full height of the window.

### Drag tabs to build a layout

Drag a tab from the rail onto the pages. A highlight shows where it will land before you let go:

* **Near an edge of a page** (its outer quarter) — that page is split, and the tab opens **left**, **right**, **above** or **below** it. To put a third page under YouTube, drag the tab to the bottom edge of the YouTube page.
* **In the middle of a page** — the tab is **shown there** instead; the page that was there stays open in the rail.

With a mouse or touchpad, press on a tab and drag it. With a finger, long-press the tab until its menu opens, then drag without lifting (the menu closes); a quick swipe still scrolls the rail. Dragging a tab that is already on screen moves it, and the place it left closes up. With four pages on screen, only the middle of a page is offered, unless you are moving one of the four.

### The Split menu

The **Split** menu, beside **More** in the toolbar, has buttons for the common layouts. With one page on screen it offers:

| Choice | What you get |
| :--- | :--- |
| **Split right** | The current tab on the left, another tab on the right |
| **Split left** | The current tab on the right, another tab on the left |
| **Stacked** | Two panes, top and bottom |
| **Grid** | Four panes |
| **One left, two right** | The current tab full height on the left, two more stacked on the right |
| **Open links beside** | The split comes with the first link you click; see [Links that open beside](#links-that-open-beside) |

"Another tab" is one of your background tabs if you have any, otherwise a new start page. Tabs hidden in a collapsed group come after the others and, beside an ordinary tab, private ones last. Focus stays on the page you were on.

While a split is open, the **Split** button is filled and the same menu holds its controls:

* **Swap panes** — exchanges the focused pane with the next one. Focus follows your page.
* **Open links beside** — links you click in the focused pane open in the pane beside it. Ticked while it is on.
* **Size** — **50 / 50** or **70 / 30** for the first pane. The current size is highlighted and ticked. Offered when there are two panes.
* **Layout** — **Side by side**, **Stacked**, **Grid** or **One left, two right**, highlighted and ticked when the current arrangement is one of them. Choosing a two-pane layout while three or four pages are on screen keeps the first two and the focused one.
* **Close this pane** — the focused pane goes and its neighbour takes the room. Its tab stays open in the rail.
* **Close split** — back to a single page: the focused one. Your other tabs stay open in the rail.

On a phone-sized window the same menu is under **More → Split view**.

Working in a split:

* **One address bar.** The address bar and the back, reload and bookmark buttons at the top always act on the **focused pane**, the one with the accent outline. Select anywhere inside a pane to focus it, or select its tab in the rail. Tabs that are on screen are highlighted in the rail.
* **Pages fit their pane.** On a tablet or laptop screen a page is laid out at the width of its pane, as in a desktop browser whose window has been made narrow: text keeps its normal size and the page rearranges itself, or scrolls sideways if it cannot get any narrower. (On a phone, a desktop site is still fitted to the screen as a whole.)
* **Resize**: every split has its own grip; drag it (20%–80%), or **double-tap** or **double-click** it to even out that split alone. With a mouse or touchpad the resize arrows show over the whole grip and stay while you drag, even when the pointer runs past a limit; the grip moves again once the pointer comes back to it.
* **Rearrange**: drag tabs from the rail, use **Swap panes**, or **Show in pane…** from a tab's menu in the rail.
* **Close a pane, keep its tab**: **Close pane** from the tab's menu in the rail, or **Split → Close this pane**.
* **Close a page in the split**: `Ctrl+W`, **More → Close tab**, or **Close tab** from its menu in the rail. Its pane is refilled with another tab.
* `Ctrl+\` toggles the split; `Ctrl+1`–`5` pick single, side by side, stacked, grid, and one left, two right.
* Your layout, its sizes and which tab is where come back the next time RemBrowse starts.

On a phone-sized window there is no rail to drag from, but any layout is shown, and panes can be closed from the menu.

### Links that open beside

Going through a list of results, a feed or a news page? Turn on **Split → Open links beside** (on a phone **More → Split view → Open links beside**, or type `links beside` in the command palette). Each link you click on that page then opens in the pane beside it, one after the other, and the list stays as it is.

* **To see that it is on, and to turn it off**: while the pane is the focused one, the address bar has an icon at its end, an arrow going into a window. Select it, or choose the menu's row again.
* **Where a link opens**: in the next pane, and from the last pane in the first. Without a split, the first link makes one: on the right, or below your page on a phone held upright.
* **Back** there returns to the link before. From the first link in a new tab it closes that tab: the pane made for it goes again, or shows what was there before.
* **A terminal or Settings** in the next pane is passed over for the next page on screen. If there is none, a new tab takes its place there, and the terminal stays open among your tabs. The one you are using keeps its pane, and the link gets a new one.
* **A private page's links** open beside it in a private tab, and an ordinary page's in an ordinary one. If the pane beside shows the other kind, a new tab takes its place there and the old one stays open.
* **It belongs to the tab.** It stays on when the tab goes to another page, another pane or another workspace, and after a restart, until you turn it off.
* **A link that turns out to be a file** is saved as always. If a pane was made for it, that goes again.
* **What works as always**: `Ctrl+click` and middle click, links to another place on the same page, links the page itself marks as a download, forms, and buttons inside a link.

To open just one link this way, choose **Open link beside** in its [right-click menu](#3-right-click-menus). Nothing needs to be turned on for that.

### Fullscreen video

A page's fullscreen button (a video's, for example) gives it the whole screen: the rail, the toolbar, the other panes and Android's status and navigation bars are hidden. On a Googlebook with Android 15 or newer, a RemBrowse window that is not already full-screen is enlarged to fill the screen, and returns to its size afterwards. Swipe from the edge of the screen to see the system bars for a moment.

To leave, press **Back** or **Esc**, or the page's own button. The split comes back exactly as it was. Going to another tab, with `Ctrl+Tab` say, ends fullscreen too.

### Picture-in-picture

Leave RemBrowse while a video plays in fullscreen, and it shrinks into a small window over your other apps, with a play and pause button. A private tab's video doesn't do so by itself. For a video that isn't fullscreen, right-click it (or long-press it) while it plays and choose **Picture-in-picture**. Sites with a right-click menu of their own, such as YouTube, show theirs instead: use fullscreen there.

Open the small window up again and RemBrowse is as you left it, split and all. Closing the window pauses the video. When a fullscreen video ends, the window stays for the next one in a playlist.

---

## 6. Command palette

Press `Ctrl+K` (or **More → Command palette**), then type:

* words to **search the web**, or an address to **open it** (a command whose name or keyword starts with what you type, three letters or more, comes first, as in Go to address: `ter` + Enter opens a terminal);
* part of a tab's title to **switch to that tab**, in whichever [workspace](#workspaces) it is;
* part of a page's title or address to **open it again from your history** (up to five matches, below the open tabs);
* a command name: new tab, new private tab, close tab, reopen closed tab, find in page, print, take screenshot, screenshot whole page (with a web page in the focused pane), split view, open links beside (`links beside`; ticked while it is on), expand or collapse the tab rail (`rail`), the commands for [tab groups](#tab-groups) (`group`) and [workspaces](#workspaces) (`workspace`), your [web panels](#web-panels) by name, hide panel, add to web panels, interface larger or smaller, developer tools, pick an element to inspect, page console, network requests, bookmarks, history, downloads, extensions, passwords, keyboard shortcuts, change keyboard shortcuts (`customise`), settings.

Use ↑/↓ to move, Enter to run, Esc to close.

---

## 7. Settings

Settings are a page of their own. **More → Settings** (or `Ctrl+,`) opens them in a tab, or switches to that tab if it is already open; an empty new tab is reused. Changes apply as soon as you make them, and you close the page like any other tab.

Sections are listed down the left side (across the top on a phone-sized window):

* **Appearance** — **Theme**: **System** (light or dark as the device is set, switching when it does; the default for new installs), **Light** or **Dark**, side by side as one row of buttons; the chosen one is filled and ticked. Then the theme colour (six choices) and **Use system colors**, which takes the colours from your wallpaper (Material You) instead; it is off by default, and the six colours are dimmed while it is on. **Interface size** is how large RemBrowse itself is shown, web pages aside (see [Interface size](#interface-size)). **Page zoom** is how large pages are shown on sites you haven't zoomed yourself (see [Page zoom](#page-zoom)); once you have, a button there puts those sites back to it. Last, **Page rendering**, how web pages are put on the screen:
  * **Standard** (the default) — pages are drawn inside the window, set up once rather than again for every frame as before 0.13.3.
  * **Direct (experimental)** — pages go straight to the screen, which may scroll more smoothly still; a pane may flicker while it is resized or opens.
  * **As in 0.13.2 and earlier** — the old way, to compare against if scrolling is still not smooth, or if pages ever stay blank on the others.

  Open pages switch at once.
* **Search** — the search engine used when you type words into the address bar or the command palette: Google (the default), DuckDuckGo, Bing, Brave Search or Startpage.
  * **Your own search engines** — **Add search engine** takes a name and the address of a search with `%s` where your words go: search on the site, copy the address, and put `%s` in place of the words, as in `https://example.com/search?q=%s`. The address must start with `https://`; `http://` works only for a server on your own network. Pick the engine in the list to use it. Its row has buttons to edit and remove it; if you remove the one in use, searches go back to Google.
* **Tabs**
  * **When RemBrowse starts** — **Continue where you left off** (the default) reopens last time's tabs and layout. **Open a new tab** starts on a single empty tab instead (one in each [workspace](#workspaces), if you have several): the previous tabs are closed, including when Android stopped the browser in the background. Bookmarks and settings are kept either way.
  * **Open new tabs** — **At the end of the tab list** (the default) or **Next to the current tab**. A tab that a page opens goes next to that page.
  * **Swipe with two fingers to go back** — on by default. A touchpad's two-finger swipe right goes back and left goes forward, when the page has nothing to scroll that way.
  * **Swipe the other way** — off by default, shown while swipes are on. Left goes back and right goes forward instead.
  * **Keep playing in the background** — on by default. Music and videos go on while you use other apps; see [Tabs](#4-tabs).
  * **Keep pages running in the background** — off by default. The pages on screen keep running while you use other apps, with a notification saying so; see [Tabs](#4-tabs).
  * **Ask for desktop sites** — on by default on tablets and laptops, off on phones (a screen whose shorter side is under 600 dp). New tabs ask websites for their desktop version; turn it off to get mobile sites. On a phone updated from 0.15.0 or older it is turned off once, the first time 0.16.0 starts, since it was on there only as the old default; turn it back on and it stays on. It applies to new tabs and to tabs with no site in them yet. To change a single tab, use **More → Page tools → Desktop site**, which is highlighted and ticked while that tab asks for desktop sites.
  * **Show tab titles** — off by default. On a wide window the tab rail is expanded, with each tab's title beside its icon, and the page moves over to make room; the rail's menu button does the same. On a narrower window the rail stays narrow, and its menu button opens it over the page for a moment. See [The expanded tab rail](#the-expanded-tab-rail).
  * **Home button** — **Show home button** (on by default) and, while it is on, **Home page**: **Start page** (the default) or **Custom address**, typed and saved with **Save**. See [The Home button](#the-home-button).
* **Privacy**
  * **Block ads and trackers** — turns the built-in ad blocker (uBlock Origin) on or off. See [Ad blocking](#8-ad-blocking).
  * **Enhanced privacy** — standard tracking protection is always on. This adds blocking of known fingerprinters, cryptominers and email trackers, and clears the cookies and site data that redirect trackers leave: sites a link sent you through on the way to the page you wanted, which you never used yourself. It is off by default; turn it off again if a site stops working.
  * **Remove tracking parts from shared links** — on by default. See [Clean links](#clean-links).
  * **Use secure connections only** — off by default. Every site is loaded over `https`. For a site that has none, RemBrowse shows a page with **Go back** and **Open anyway**; the latter lets that site through until RemBrowse restarts. A page that fails this way offers **Open anyway** again after a reload, Back, Forward or a restart, though not for an address you typed with `https://`. **Open anyway** answers a second after the page appears, so a double-click can't press it by accident. A server that never answers over `https` takes a while to show the page. `localhost` and servers on your own network keep working without asking: type an IP address such as `192.168.1.10` as it is, but put `http://` in front of a name such as `nas.local`, as a name typed on its own is loaded over `https` whether or not this setting is on.
  * **Clear cookies and site data** — clears the cookies and stored data of every site, which signs you out of all of them. It asks first; **Clear** goes ahead and **Cancel** leaves everything as it was. Your history, bookmarks, saved passwords and SSH hosts, extensions and site permissions stay. Open pages aren't reloaded; each one starts afresh the next time it loads. To clear only the site you are on, use **More → Clear cookies and site data for …** (see [Clearing a site's cookies and data](#clearing-a-sites-cookies-and-data)).
* **Passwords** — whether RemBrowse offers to save them, the ones you have saved, and the sites never asked for. See [Saved passwords](#saved-passwords).
* **Site permissions** — what you allowed or blocked for each site. See [Site permissions](#12-site-permissions-and-notifications).
* **History** — the web pages you have visited, newest first, grouped by day. See [History](#history) below.
* **Downloads** — whether to ask before saving a file, where files go, and your recent downloads. See [Downloads](#10-downloads).
* **Extensions** — your installed extensions and the Firefox Add-ons catalog. See [Extensions](#9-extensions-xpi).
* **Translation** — **Offer to translate pages** (on by default), the languages downloaded to this device with their size and a button to remove each, and the languages and sites never to offer. See [Translating a page](#translating-a-page).
* **Shortcuts** — every command that has a keyboard shortcut, with its keys, which you can change. See [Your own shortcuts](#your-own-shortcuts).
* **Sync** — keeps your bookmarks and their folders the same on all your devices, and your reading list, history and passwords if you like, and shows the tabs open on the others. See [What is synced](#what-is-synced). It needs a sync server of your own; [its guide](../deploy/sync-server/README.md) says how to run one. On the first device choose **First device** and type the server's address and key. There, **Add a device** shows a code that works once, for ten minutes: type it on the other one under **Add this device**. **More → Page tools → Send to your device…** opens the page in front on another device, the next time RemBrowse is on screen there (within 30 days); **Tabs on other devices** lists what is open on them. Devices sync while RemBrowse is on screen. All of it is encrypted before it leaves the device. **Turn off sync** takes what this device sent off the server; what you have on the device stays. It asks first, and says so if something would be lost.
* **Terminal** — your SSH hosts and keys, the servers you trust, how terminals look and suggest commands, and how copy and paste work in them. See [Terminal](#11-terminal).
* **About** — the version you have, and updates. See [Updates](#updates) below.

Each section has an address, shown in the address bar: `rem://settings/appearance`, `rem://settings/search`, `rem://settings/tabs`, `rem://settings/privacy`, `rem://settings/passwords`, `rem://settings/history`, `rem://settings/downloads`, `rem://settings/extensions`, `rem://settings/translation`, `rem://settings/shortcuts`, `rem://settings/terminal`, `rem://settings/sync` and `rem://settings/about`. Typing one takes you straight there. If a website is open in the current tab, it stays open and Settings appear in a tab of their own. Websites and extensions cannot open these addresses.

### What is synced

**Settings → Sync** has a switch for each of these, and each device has its own:

* **Bookmarks** and **Open tabs** are on from the start. Your other devices see the open tabs of all your [workspaces](#workspaces), but never the private ones.
* **Reading list** is off until you turn it on. Every device then has the same pages, read or unread as you last left them. A page saved on two devices is there once. If one you removed comes back from a device that was offline for a while, remove it again.
* **History** is off until you turn it on. Every device then lists the pages you visited on any of them, the newest 1,000. New ones arrive within 20 minutes, or when you leave RemBrowse on the other device. A device on mobile data sends its own once an hour at most, and only while RemBrowse is open, unless pages were removed. What you remove goes at once, and **Sync now** doesn't wait either. This is what uses the most data: with a full list, a phone you pick up 40 times a day while a laptop is in use needs 5 to 7 MB a day on mobile data, and 7 to 8 MB on Wi-Fi. Addresses longer than 2,000 characters, or with a password in them, stay on the device they were opened on.
* **Passwords** is off until you turn it on. Every device then has the same saved passwords, and what you save, change or delete on one changes on the others. Of two passwords for the same site and username, the one saved last counts, and one imported from a file that didn't say how old it is counts as the older one. The other one isn't shown, and is deleted with it. You may see it again, perhaps with an outdated password, if you change or delete the login on a device that hasn't synced for a while, or if you take its username away: without one nobody can tell whose the passwords are, so both are shown. The sites never asked for stay each device's own.

**Turning something on** removes nothing but the oldest pages of a long history (see below): all your devices get what any of them has, even if you removed it on one of them while it was off, or before the device got through to the server. From then on, what you change or remove on one device changes on the others. If two devices changed the same thing before they heard from each other, the later change counts.

The history is stricter. It keeps the newest 1,000 pages of all your devices together, so turning it on can take the oldest ones off a device. And a page you remove from it, or everything up to the time you clear it, goes from all devices that sync it, and from one where you turn it on later, too. Clear it on a device whose clock is right: one that is ahead also takes pages you have opened on the others since.

**Turning something off** takes what this device sent of it off the server. What you have on the device stays, and your other devices go on without it. What you remove while it is off is removed on this device alone, and something you removed just before may stay on the others until you turn it on again. If this device has lost what it sent, for example because Android lost the key to your passwords, that stays on the server: there may be no other copy.

**Passwords need a screen lock.** Whoever adds a device to yours gets everything that is synced. So RemBrowse asks for the screen lock before it turns passwords on, and each time before it shows the code for a new device. If you leave that page or RemBrowse, the code is hidden, but you can still use it: **Show code** asks for the screen lock again. Android's question names your sync server. If it names another one, go back and choose **Turn off sync**, as somebody has connected your device to theirs. A device without a screen lock can't sync passwords, and shows no code while another of your devices syncs them. Keep a screen lock on every device you sync: on one without it, anybody who picks it up can set one of their own.

Before you turn passwords on, update RemBrowse on all your devices, as version 0.17 shows the code without asking. If one of them was lost or given away since you set sync up, [set it up anew](../deploy/sync-server/README.md#a-lost-device) first. A device that was only removed from the list can still read what the others send.

**Remove** (the bin beside a device) and **Turn off sync** delete what that device sent. If this device doesn't have all of it, RemBrowse says so and asks: when a phone breaks, what it sent may be the only copy of its passwords. To keep them, turn **Passwords** on here first, and remove the phone once they have arrived. Both look on the server first. If it can't be reached, **Remove** does nothing, and **Turn off sync** says that it can't tell.

If something can't be synced, for example because the server is full, the page says why, at its switch or at the top, and the rest goes on.

A device that still has RemBrowse 0.17 goes on syncing bookmarks and tabs only. Terminal hosts and keys are never synced, and neither are [web panels](#web-panels).

Back, reload and bookmark do nothing on the settings page. Typing a web address or a search into the address bar while on it loads that page in the same tab.

### History

**More → History** (`Ctrl+H`, or **History** in the command palette) opens **Settings → History**: every web page you have opened, newest first, under a heading for each day, with the time of your last visit. A page visited again moves to the top rather than being listed twice. The newest 1,000 pages are kept.

* **Open a page**: select it, or middle-click it. It opens in a new tab. Right-click or long-press it for **Open** and **Remove from history**.
* **Search**: type in **Search history**; pages whose title or address contain every word you type are listed.
* **Remove one page**: its **×** button. **Clear history** removes everything, after asking, together with the recently closed tabs, the site icons kept on this device and which icons sites named for themselves.
* **Stop recording**: turn off **Keep browsing history**. What is already listed stays until you clear it. While it is off, the site icons kept from the last time are deleted each time RemBrowse starts.

Private tabs, the start page, RemBrowse's own pages and extension pages are never recorded.

History is kept only on this device, unless you turn it on in **Settings → Sync** (see [What is synced](#what-is-synced)). Then removing a page or clearing the history does the same on the other devices that sync it, and **Clear history** says so before it goes ahead. Of a page you remove, only a number that stands for it and the time are kept, for a year, so that it can be removed there. With **Keep browsing history** off, what you open on this device is listed nowhere, but the pages from your other devices still arrive.

### Updates

RemBrowse can update itself. **Settings → About** shows the version you have and, under **Updates**:

* **Check for updates** looks for a newer version straight away.
* **Download and install** fetches the new version for your device's processor, with its progress and a **Cancel** button. Once it has arrived and checks out, Android's installer asks you to confirm. Your tabs, bookmarks, extensions and settings are kept.
* The first time, Android asks you to **allow RemBrowse to install apps**. Allow it and come back: the update continues by itself.
* **Check for updates automatically** (on by default) checks once a day when RemBrowse starts. When there is a new version, a notice at the bottom of the window offers it: **Update** downloads it, **×** hides the notice until the next version. Nothing is downloaded until you choose to.

Under **Update channel**, **Stable** (the default) looks for finished releases and **Nightly** for the newest changes, built most nights and possibly buggy. Choosing one checks it right away, and a nightly build starts on Nightly. Android can't install an older version over a newer one, so choosing Stable while a nightly is installed changes nothing at first: a note says you'll move to Stable when a stable version newer than the installed one comes out. A channel never offers a version numbered lower than yours.

Stable updates come from the same place as the [download links in the README](../README.md#download-latest), the RemBrowse repository on GitHub; nightlies come from `rembrowse.com/nightly/`. Before installing, RemBrowse checks that the file is exactly the one published (its size and SHA-256 fingerprint), that it is RemBrowse, newer than your copy, and signed with the same key. A file that fails any check is deleted and not installed. A version that needs a newer Android than your device has is not offered.

---

## 8. Ad blocking

RemBrowse sets up **uBlock Origin** for you. The first time the browser starts with an internet connection it downloads the extension from addons.mozilla.org and turns it on; no prompt is shown. If you were offline, it tries again on the next start. It blocks ads (search ads included), trackers and malware sites, and unmasks trackers that hide behind a site's own address.

* **Turn it off or on**: **More → Settings → Privacy → Block ads and trackers**.
* **Its own settings and per-site controls**: select its button at the bottom of the tab rail. The big power button turns it off for the site you're on.
* **Remove it**: **Settings → Extensions → Installed**. A removed blocker stays removed; flipping the switch in Settings installs it again.

**Coming from AdGuard AdBlocker** (the built-in blocker up to 0.13.8): if AdGuard was on, the update installs uBlock Origin and switches AdGuard off. AdGuard stays in **Settings → Extensions → Installed**, with its settings, if you want it back; remove it there if you don't. If you had switched blocking off or removed AdGuard, nothing is installed.

Like any content blocker, uBlock Origin can read and change the pages you visit in order to filter them. If a site misbehaves, switch it off for that site from its popup.

---

## 9. Extensions (`.xpi`)

Extensions are managed in **Settings → Extensions** (`rem://settings/extensions`). **More → Extensions** opens the same place.

1. **Installed** — turn an extension on or off, open its popup or options, or remove it (you are asked to confirm). Above the list are the add-on updates (see below).
2. **Firefox Add-ons** — search the catalog at addons.mozilla.org (uBlock Origin, Dark Reader, Bitwarden…). Select **Add**, review the permissions, then confirm. Add-ons you already have are marked **Added**.
3. **From file** — paste an `https://` link to a `.xpi`, or choose a `.xpi` file already on the device.

Enabled extensions with a toolbar button appear at the bottom of the tab rail, with their icon and badge; on a phone-sized window they are in the **More** menu.

**Popups.** An extension's popup opens beside its button and closes when you select anything outside it, press Esc or use **×**. Most popups are written for desktop Firefox and leave out the setting that tells a phone browser how wide to lay them out, which used to make them appear shrunk to under half size. RemBrowse now lays them out at the popup's own width at full size; a popup that already sets its own width is left as it is. Like desktop Firefox, RemBrowse sizes each such popup to its content, up to 800 × 600 and within the window: a narrow popup shrinks to fit and a wide one (Proton Pass) gets its full width instead of being shrunk. A popup whose page stretches to fill whatever room it gets settles after a resize or two and keeps that size, rather than growing each time it is made bigger. Popups made for phones keep the standard size.

**Tabs from extensions.** An extension may open tabs, bring one to the front, give it a new address and close it, as in Firefox. A tab an extension closes goes as if you had closed it.

**VPN and proxy extensions.** Extensions such as Proton VPN work by taking control of the browser's proxy setting. Firefox's engine refuses that on Android; RemBrowse ships the engine with that refusal removed, so these extensions can connect. Firefox also requires that they are allowed in private tabs, so RemBrowse allows it for them from the start (see below). Site and add-on icons are fetched through the browser engine's own network stack, as pages are, without your cookies for that site; notification icons are still fetched by RemBrowse itself.

**In private tabs.** uBlock Origin works in private tabs from the start, and so do VPN and proxy extensions, as a private tab would otherwise go round the VPN. So does AdGuard AdBlocker, for those who still use it. Other extensions don't, because they could remember or send what they see there; on a private page their buttons are off and say so. With a private tab on screen, a tab opened by an extension that works there is private too, and what you sign in to there is signed out when the last private tab closes. To change it, use **Works in private tabs** under the extension in **Installed**. An extension that was allowed automatically by an earlier version is set to this once; your own choice is kept after that.

**Updates.** Add-ons keep themselves up to date, as in desktop Firefox. Shortly after RemBrowse starts, if a day has passed since the last check or RemBrowse itself was updated since then (the first start after an update always checks), and then once a day while it keeps running, every add-on you installed (on or off) is checked on addons.mozilla.org and a newer version is installed. Nothing is checked while RemBrowse is closed; without a connection, the check waits until there is one. RemBrowse's own built-in helpers come with the app and are never checked.

* **Update add-ons automatically** (on by default) switches the daily check off or on.
* **Check for updates** checks every add-on straight away, whatever the switch says, and then says which add-ons were updated, which weren't and why, or that the check couldn't be made. Before that, and again after the next daily check, the line above the button says when add-ons were last checked.
* An update that needs **new permissions** shows the permission review first. If you don't allow it, the add-on stays on its current version and the daily check doesn't ask about that version again; **Check for updates** asks again, and a later version is asked about as usual.
* A few add-ons, such as uBlock Origin, wait to finish an update until RemBrowse next starts, as they do in desktop Firefox; **Check for updates** says so, and the list shows the new version after that start.
* If addons.mozilla.org can't be reached while the device is online, the engine can't tell that apart from "no newer version", so the check says the add-ons are up to date; the next day's check tries again.

You are also asked whenever an extension requests **additional permissions**.

**What an extension collects.** Under the permissions, the review lists the data the developer says the extension collects and sends them, in plain words ("Your location", "What you search for"), or says "The developer says this extension doesn't collect data". Extensions made before Firefox asked developers to say so show nothing there. Some extensions also ask to collect **technical and interaction data** (your device and browser versions, the extension's settings and how you use it) only if you agree: that one has its own checkbox, unticked, and the extension installs either way. Updates and additional permission requests list any new kinds of data the same way.

A page on the list of sites that spread harmful add-ons is blocked with a page that says **Dangerous add-on blocked**.

> **Signing note**: extensions must be signed by Mozilla (everything on addons.mozilla.org is).

---

## 10. Downloads

When a page offers a file the browser cannot show (an archive, an installer, a document), RemBrowse asks **Download this file?** and names the file, its size and the site it comes from. Choose **Download** to save it or **Cancel** to drop it. Nothing is fetched until you answer. A PDF's own save button skips the question, since you have already chosen to save.

* **Where files go**: the device's **Downloads** folder. If a file with the same name is already there, the new one is numbered (`report (1).pdf`); nothing is overwritten.
* **While it downloads**: a line at the bottom of the window says the download has started, and again when it has finished, with **Open**. It disappears by itself after a few seconds.
* **The list**: **More → Downloads** (`Ctrl+J`) opens **Settings → Downloads**, which shows recent downloads with their progress. From there you can **cancel** one that is running (what was saved so far is removed), **Open** a finished one, or take an entry off the list. **Clear list** removes every finished entry. Removing an entry never deletes the file.
* **Open folder** shows the device's downloaded files.
* **Turn the question off**: **Settings → Downloads → Ask before downloading**. Files are then saved as soon as a page offers them.

Good to know:

* Downloads run while RemBrowse is open. If you close it, or Android stops it in the background, a download that was still running ends and is marked **Couldn't download**; start it again from the page.
* A download that receives nothing for 30 seconds is treated as failed.
* A link that opens an empty tab only to hand over a file has that tab closed once the download is over.

**Uploading files.** A page's upload button (Google Drive, Proton Drive, X…) opens the system file picker. Pick one file, or several when the page allows it; the picker shows the kinds of file the page accepts. Cancelling sends nothing. RemBrowse hands the page a private copy of each file, which is removed the next time the browser starts, or for a private tab when the last private tab closes. Uploading a whole folder is not supported yet.


---

## 11. Terminal

A terminal tab connects to a server over SSH, like a page in its own tab. It sits in the tab rail, splits beside pages, and keeps its connection while you work in other tabs.

### Opening one

`Ctrl+Shift+T` (or **More → New terminal**, **New terminal** in the command palette, or the address `rem://terminal`) opens a new terminal, also from inside another one. It lists your saved hosts; select one to connect, or type an address in **Connect to**: `user@host`, `user@host:2222`, or a whole `ssh user@host -p 2222` command. Saved hosts are added and edited in **Settings → Terminal**.

The first time you connect to a server, RemBrowse shows its **key fingerprint** (`SHA256:…`, as `ssh-keygen -lf` prints it) and asks whether to trust it. If a trusted server's key ever changes, you are warned before anything is sent and nothing connects until you choose. A server that asks for a password gets a password box, with **Remember on this device**.

### Working in it

* Everything you type goes to the server. The shell keeps its own keys (`Ctrl+C` when nothing is selected, `Ctrl+R`, `Ctrl+L`, `Ctrl+D`, Tab completion…), so most of the browser's shortcuts move to `Ctrl+Shift` while a terminal has the keyboard. `Ctrl+T` (new tab) and `Ctrl+W` (close the tab) stay the browser's, so delete the previous word with `Alt+Backspace`; see [Keyboard shortcuts](#13-keyboard-shortcuts).
* **Copy and paste** work as in other apps. Select by dragging with the mouse or touchpad, double-click a word or path, or triple-click a line, and it is copied as soon as you let go. `Ctrl+C` copies the selection too, if you can see it, and clears it, so the next `Ctrl+C` interrupts the program as usual; with nothing selected, `Ctrl+C` goes straight to the program. `Ctrl+V` pastes. `Ctrl+Shift+C` or `Ctrl+Insert` and `Ctrl+Shift+V` or `Shift+Insert` always copy and paste. Right-click for **Copy**, **Paste**, **Select all**, and **Disconnect** or **Reconnect**.
* **With a finger or a stylus**, long-press a word to select it, and keep your finger down to drag over more, a word at a time. Drag the handles at either end to move it a letter at a time; near the top or bottom of the terminal, more output scrolls into view. The bar beside the selection has **Copy**, **Paste** and **Select all**; long-press an empty spot for **Paste** and **Select all** alone. A tap, typing, Back or moving to another pane puts the selection away; a tap with nothing selected brings up the keyboard, and a drag without the long-press scrolls, as before. A long-press never goes to the program, so this works in tmux too. The on-screen keyboard's own **Select all**, **Copy** and **Paste** buttons, such as those in Gboard's text editing panel, work as well.
* **In tmux, vim and other programs that use the mouse**, a drag or a click goes to the program, which does the selecting. What it copies reaches the clipboard, as long as it comes within 10 seconds of you typing, clicking or scrolling in that terminal. tmux sends its copies when its `set-clipboard` option is `external` (the default) or `on`. A server can't change your clipboard at any other time, and can never read it. Hold **Shift** to select with RemBrowse instead, or for RemBrowse's right-click menu.
* **Settings → Terminal → Copy and paste** turns each of these off: copying as you select, programs copying, and `Ctrl+V` pasting. With that last one off, `Ctrl+V` goes to the program, for vim's block selection or nano's next page.
* **Scroll back** through earlier output with the mouse wheel, two fingers on the touchpad, or `Shift+Page Up` / `Shift+Page Down`. Typing returns to the bottom. In full-screen programs (`less`, `man`, `htop`, `vim`), the wheel scrolls the program instead.
* The **bar above the terminal** shows the host and whether it is connected (green), connecting (yellow) or disconnected (red), with buttons for the theme and text size (one menu), disconnecting or reconnecting, and the terminal's settings.
* When the connection ends, the last screen stays. Press **Enter** or **Reconnect** to connect again.
* **Sessions stay connected in the background.** While any terminal is connected, RemBrowse keeps running when you switch to other apps, with a notification such as "RemBrowse: 2 SSH sessions open". Tap it to come back, or use its **Disconnect all** button to end every session and keep the tabs. It goes away when the last session ends.
* A quiet session asks the server for an answer every 30 seconds while the device is awake, so idle connections aren't closed by routers or servers. If the server stops answering for 90 seconds, the session ends with "The server stopped answering." and **Reconnect** is offered.
* Closing the tab disconnects.

### Command suggestions

As you type at the prompt, dimmed text after the cursor suggests how the command might end: first from the commands you have run before (most recent first), then from a built-in list of common ones (`git status`, `docker compose up -d`, `sudo systemctl restart`…). A small **Tab** key after it shows how to take it: press **Tab** or **→**. With no suggestion showing, Tab is the shell's own completion, as usual.

Suggestions only appear when the screen shows what you typed, so nothing is suggested at a password prompt or inside full-screen programs, and what you type at a password prompt is never remembered. As in most shells, a command you type with a **space in front** is not remembered either. Remembered commands stay on the device. Both settings can be turned off in **Settings → Terminal → Suggestions**, where **Forget remembered commands** clears the list.

### How it looks

Pick a **theme** from the palette button on the terminal's bar (its menu also has the text size), or in **Settings → Terminal → Appearance**: **RemBrowse** (the default, with the cursor in your accent colour), **Midnight Green** (green on navy, like Ubuntu's terminal), **Dracula**, **Nord**, **Solarized Dark**, **Gruvbox Dark**, or **Paper** (light). Every terminal changes at once. Appearance also has the **font** (JetBrains Mono, the default; Fira Mono; or the system's monospace font) and the **cursor** (block, bar or underline; programs such as vim can still change it while they run), each a row of buttons with the chosen one filled and ticked, and the **text size**.

### Hosts and keys

In **Settings → Terminal**:

* **Hosts** — **Add host** with a name, the address, port and username, and whether it signs in with a **password** (saved on the device or asked each time) or a **key**. Each host can be connected to, edited or deleted from here.
* **Keys** — **Generate key** makes an Ed25519 key; **Public key** shows the line to add to the server's `~/.ssh/authorized_keys`, with a button to copy it. **Import a private key…** takes a pasted OpenSSH (`BEGIN OPENSSH PRIVATE KEY`) or PEM private key (Ed25519, ECDSA or RSA), with its passphrase if it has one. The passphrase is needed only then: the key is kept encrypted on the device, as passwords are (below).
* **Trusted servers** — the servers whose keys you accepted, with their fingerprints. **Forget** one to be asked again next time.

Passwords and private keys are encrypted with a key held by Android's keystore, which never leaves the device; they are not backed up and cannot be read from a copy of the app's data. Host names, public keys and fingerprints are stored as ordinary settings.

### Limits

* SSH only: no local shell, Mosh, Telnet or serial connections.
* No port forwarding, SFTP file transfer or SSH agent forwarding yet.
* Commands you run through the shell's own history or Tab completion are not remembered for suggestions, because the terminal can't see the finished line.
* Not yet tried on a device.

---

## 12. Site permissions and notifications

When a site asks to use your camera, microphone or location, to show notifications, to play protected (DRM) video, to connect to your local network or to this device, or (for a site embedded in another) to use its cookies, a card drops in at the top of that site's tab: "**web.telegram.org** wants to Show notifications", with **Block**, **Allow** and, for the camera, microphone, location and the local network, **Allow this time**.

* **Allow** and **Block** are remembered for that site; it is not asked again.
* **Allow this time** lasts while the tab stays on that site, and ends when it moves to another site, closes, or RemBrowse restarts.
* **×** or Esc (with the card focused) answers no for now, without remembering anything.
* The buttons ignore taps in the first half second after the card appears or moves, or after something in front of it closes. Each tap in that time, on the card or on the page beside it, starts the half second again. So clicks meant for something else can't answer it by accident, however fast they come.
* The card names the site in the address bar, even when the request comes from something embedded in that page. A site you allowed is not let in through another site's page.
* The first time, Android also asks whether RemBrowse itself may use the camera, microphone, location or notifications.

**Local network and this device.** A site on the internet now asks before it connects to a device on your home or office network, such as a router's settings page or a media server (Plex's web app reaching your Plex server), or to an app or service running on this device (`localhost`): "**app.plex.tv** wants to Connect to devices on your local network" or "… Connect to apps and services on this device". Until you allow it, those connections fail and the site may say it can't find the device. Typing a local address such as `192.168.1.1` into the address bar is not asked about, and neither is a page on your local network reaching this device. In Settings → Site permissions these decisions are listed as **Devices on your local network** and **Apps and services on this device**. On Android 17 and later, a page that Android itself doesn't let RemBrowse reach on your local network shows **Local network access blocked** instead of the general "This page couldn't be loaded".

Some requests are answered without asking: sites may keep their data on the device (persistent storage) and play silent video; video with sound waits until you press play.

**Settings → Site permissions** lists every site you have answered, with a switch for each decision (Allowed or Blocked), **×** to forget one (the site asks again next time) and **Reset** to forget all of a site's. Blocking the camera or microphone there stops a page that is using it. If Android's notifications are off for RemBrowse, a notice there says so and opens Android's settings.

**Notifications** from sites you allowed appear as Android notifications, with the site's name. Tapping one goes to the tab or [web panel](#web-panels) it came from and lets the page react, for example Telegram opening the chat. If no tab has that page any more, another one on the site comes up, and with none the page opens again. A site can add up to two buttons of its own, such as **Reply** or **Mark as read**, shown when you expand the notification; tapping one also opens the site's tab, tells the page which button it was and takes the notification away. Sites can notify while their tab is open, also in the background, and while RemBrowse is the last app you used; once Android pauses RemBrowse they wait until you come back. Icons from addresses on your own device or home network are not fetched.

---

## 13. Keyboard shortcuts

These are the standard keys, which this guide names everywhere. You can choose others in Settings: see [Your own shortcuts](#your-own-shortcuts).

| Shortcut | Action |
| :--- | :--- |
| `Ctrl + T` | New tab |
| `Ctrl + Shift + N` | New private tab |
| `Ctrl + Shift + T` | New terminal |
| `Ctrl + W` | Close tab |
| `Alt + Shift + T` | Reopen closed tab |
| `Ctrl + Tab` / `Ctrl + Shift + Tab` | Next / previous tab |
| `Ctrl + L` or `Alt + D` | Focus the address bar |
| `Ctrl + G` | Go to address (a popup over the page) |
| `Ctrl + K` | Command palette |
| `Ctrl + F` | Find in page (Esc closes it) |
| `Ctrl + P` | Print or save as PDF |
| `Ctrl + Plus` / `Ctrl + Minus` / `Ctrl + 0` | Zoom in / out / back to the usual size (also `Ctrl` + mouse wheel) |
| `Ctrl + Alt + R` or `F9` | Reader view, on articles |
| `Ctrl + Alt + S` | Screenshot to the clipboard (drag an area, click a page, or `P` for the whole page) |
| `Ctrl + click` / middle click | Open a link in a background tab (`Ctrl + Shift + click`: in front) |
| `F3` / `Shift + F3` | Next / previous match |
| `↑` / `↓`, then `Enter` | Choose from the saved passwords listed for a sign-in field (`Esc` closes the list) |
| `Ctrl + R` or `F5` | Reload / stop |
| `Alt + ←` / `Alt + →` | Back / forward (a mouse's Forward button goes forward too) |
| `Alt + Home` | Your home page |
| `Ctrl + D` | Bookmark this page |
| `F12` or `Ctrl + Shift + I` | Developer tools, open or closed |
| `Ctrl + Shift + C` | Pick an element to inspect (`Esc` ends it) |
| `Ctrl + Shift + J` | The page's console |
| `Ctrl + ,` | Settings |
| `Ctrl + H` | History |
| `Ctrl + J` | Downloads |
| `Ctrl + \` | Toggle split view |
| `Ctrl + 1` … `Ctrl + 5` | Single pane, side by side, stacked, grid, one left and two right |

These work anywhere in the window, also while you are typing in a web page's text box.

**The list on screen.** Android's Keyboard Shortcuts sheet (`Meta + /` on most keyboards) lists RemBrowse's shortcuts in six groups: Tabs, Navigation, Page, Developer tools, Split view and RemBrowse, and the screenshot overlay's own keys (`Enter`, `P` and `Esc`) in a seventh, **While taking a screenshot**. It also opens from **More → Keyboard shortcuts** (shown when a keyboard is attached) and from **Keyboard shortcuts** in the command palette. It names the keys you chose, if you did. While a terminal has the keyboard, it lists the keys that work there, such as `Ctrl + Shift + L` for the address bar (see below), and while the developer tools have it, those that stay RemBrowse's.

**Moving around with the keyboard.** `Tab` and `Shift + Tab` move between the toolbar's buttons, the tabs and group headings in the rail and the tab switcher, the rows in Settings, History and Bookmarks, and the choices in dialogs; `Enter` presses the one with the focus and, held down, opens the menu of a tab, a group's heading, a pinned site or a web panel on the rail. It is marked with Android's focus ring: two thin lines just inside its edge, the accent colour outside and a contrasting one inside, so it shows on any background. A control with an outline of its own (the **Split** button, the tabs and buttons on the rail, the cards in the tab switcher, the Settings sections, the command palette's rows) gets an accent ring just outside its outline instead, with a small gap, which shows even when the outline is already the accent colour. The ring shows only while you are using the keyboard; touching the screen hides it.

**Filling in a form.** You can type on right after `Tab`: what you type waits until the next field is ready and then goes into it, in order. Codes with a field for each digit work the same way. RemBrowse has to know that your keyboard app types each key as it is, and does so once you have typed a letter into a page with it. With one that builds characters, for Chinese, Japanese, Korean or Vietnamese for example, wait after `Tab` until the cursor is in the next field. And look over what you typed into the card fields of a payment form if the page was very slow: they are a site of their own inside the page, and a letter can still get lost there or, rarely, end up in the field beside it.

**In a terminal**, the shell keeps `Ctrl` and `Alt`, so the browser's other shortcuts take `Ctrl+Shift` instead. `Ctrl + T` (new tab), `Ctrl + W` (close the tab) and `Ctrl + Tab` work as everywhere else, so to delete the previous word in the shell use `Alt + Backspace`:

| Shortcut | Action |
| :--- | :--- |
| `Ctrl + Shift + T` | New terminal (as everywhere else) |
| `Ctrl + T` or `Ctrl + Shift + N` / `Ctrl + W` or `Ctrl + Shift + W` | New tab / close tab |
| `Ctrl + Tab` / `Ctrl + Shift + Tab` | Next / previous tab |
| `Ctrl + Shift + L` / `Ctrl + Shift + G` / `Ctrl + Shift + K` | Address bar / Go to address / command palette |
| `Ctrl + Shift + ,` / `Ctrl + Shift + \` | Settings / toggle split view |
| `Ctrl + Plus` / `Ctrl + Minus` / `Ctrl + 0` | Larger / smaller / usual text size |
| `Ctrl + C` (with text selected) / `Ctrl + V` | Copy / paste (`Ctrl + V` can go to the program instead, in Settings) |
| `Ctrl + Shift + C` or `Ctrl + Insert` / `Ctrl + Shift + V` or `Shift + Insert` | Copy / paste, always |
| `Shift + Page Up` / `Shift + Page Down` | Scroll back through earlier output |
| `Tab` or `→` | Take the suggested command |

### Your own shortcuts

**Settings → Shortcuts**, or **Change keyboard shortcuts** in the command palette, lists the commands in the same groups, each with the keys it has now. Connect a keyboard, choose a command and press the keys you want for it. **Use these keys** or `Enter` keeps them, `Esc` leaves everything as it was. They work at once, and the menus, the command palette, the tooltips and the list on screen name them. With a terminal in front they name the keys that work there, and none where there are none.

* **Which keys**: `Ctrl` or `Alt`, with or without `Shift`, and another key; or `F1` to `F12`, alone or with any of those. RemBrowse says why when it can't take what you pressed. Copying, pasting, undoing and selecting everything keep their keys, and Android has `Alt + Tab` and everything with `Meta` for itself. The letter printed on the key counts, whatever language your keyboard is for. Signs go by their names on an American keyboard, which on yours may not be what is printed on the key.
* **Keys that another command has**: RemBrowse says which. **Move them here** gives them to this one, and the other has to do without them.
* **No keys** leaves a command without any, so that a website can use them. **Show or hide web panel** has none to begin with.
* **Standard keys** brings back what the command came with, and **Bring back all standard keys**, at the end of the page, does so for all of them. That one asks first.

New keys take the place of all the old ones: with `Ctrl + M` for Reload, neither `Ctrl + R` nor `F5` reloads any more. Where a command has several, RemBrowse names those that will stop working before you confirm.

In a terminal the shell comes first. Keys you choose work there only with two of `Ctrl`, `Alt` and `Shift`, or if RemBrowse has them there anyway, as `Ctrl + T`. Programs in the terminal then no longer get them, and some have a use for such keys: Bash undoes with `Ctrl + Shift + Minus`, and `Ctrl + Alt + F` is Emacs's. RemBrowse says so before you confirm. A command's row says when its keys don't work in a terminal, or which ones do. In the developer tools, the commands that stay RemBrowse's do so with the keys you chose.

Your choices are kept on this device. Sync doesn't carry them to the others.
