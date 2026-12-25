# Developer tools

RemBrowse's developer tools are Firefox's. GeckoView has the half that looks into a page; the half one sees comes from the Firefox release of the same build. The build downloads that release (`firefoxVersion` in `app/build.gradle.kts`), takes the tools out and packs them into the engine's `omni.ja`. So only what RemBrowse changes is here, under the Mozilla Public License 2.0 like the files it changes:

| | |
|---|---|
| `changes/` | Changes to Mozilla's files, a patch for each topic with its reason on top. They go in by number. `13-mozillas-mistakes` mends mistakes of Mozilla's own: with a new version, see which are still there. |
| `own/` | RemBrowse's own files, at their places in `omni.ja`. |
| `replaced.txt` | Which of them stand in for a file of Mozilla's, with that file's SHA-256. |
| `left-out.txt` | What isn't packed: tools RemBrowse doesn't offer, and what only they use. |
| `also-packed.txt` | What the tools use from other parts of Firefox. |
| `files.txt` | Every file in `changes/` and `own/`, so that none gets lost, and none gets in, unnoticed. |

`DevToolsClient` in `buildSrc` puts it together and stops the build when something doesn't fit: a tools release that isn't the engine's build, a patch or file of RemBrowse's that is missing or isn't in `files.txt`, a patch whose place isn't found exactly once, a replaced file that Mozilla has changed, a packed file that names one that isn't there.

Where to look first in `own/`:

* `client/rembrowse/tools-window.js` is the page's connection to the app: what it is told to do, what it reports, links and files.
* `client/rembrowse/server.js` offers the tools the one page they were opened for, and nothing else. Mozilla's requests can also name a window by its number; `15-only-the-inspected-tab.patch` turns down those of other tabs.
* `client/rembrowse/settings.js` and `memory-storage.js` hold the tools' settings, in memory for a private tab.
* `client/rembrowse/pages.js` is what every page of the tools gets: styles, menus, a finger that drags like a mouse.
* `skin/rembrowse.css` has the menus' looks, larger targets for a finger, and what a phone's small window needs.
* `client/framework/menu.js` and `client/rembrowse/xul-menus.js` are the menus, which Firefox draws with XUL that Android doesn't have.

To change a patch, or move all of them to a new engine version, use `scripts/devtools-changes.sh`. To try the tools, see `scripts/check-devtools`. Both are described in the [Build & Test Guide](../../docs/BUILD_AND_TEST_GUIDE.md).
