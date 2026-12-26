#!/usr/bin/env python3
"""Tries the developer tools on an Android emulator.

    ./gradlew :app:assembleDebug
    python3 scripts/check-devtools/check.py [--apk <file>] [--keep] [<check> ...]

Opens each tool on the pages in site/ and does its main job, tries every kind of pop-up with a
finger, a mouse and keys, picks elements, tries each way to reach the tools' page from outside,
looks for what private pages leave on the disk, and measures memory. Without names it runs all
checks. --keep takes the debug app that an earlier run installed, and leaves it there.

RemBrowse and its data are removed from the emulator, before and after. The emulator needs root
access (a "Google APIs" image). The tools are reached through DevToolsBench, which only debug builds have.
"""

import argparse
import glob
import io
import json
import os
import re
import sys
import tarfile
import tempfile
import time
import zipfile
from urllib.parse import unquote

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from emulator import APP, HERE, Emulator, Engine, Failed, Keyboard, Site  # noqa: E402

CHECKS = {}


def check(function):
    CHECKS[function.__name__.replace("_", "-")] = function
    return function


def expect(condition, message, *details):
    if not condition:
        raise Failed(message + "".join(" %r" % (detail,) for detail in details))


class Bench:
    """RemBrowse with a page of the test site and the tools beside it."""

    def __init__(self, emulator, site):
        self.emulator = emulator
        self.site = site
        self.engine = None

    def begin(self, anew=False):
        """RemBrowse with no tab but the start page's, no extension of [install]'s, and the tools' settings as at first.
        `anew` also starts it again."""
        if anew or not self.engine or not self.engine.windows("chrome"):
            self.end()
            self.emulator.stop()
            self.emulator.start()
            self.engine = Engine(self.emulator)
        for tab in self.state()["tools"]:
            self.close(tab)
        self.engine.chrome("""
            Services.prefs.getChildList("devtools.").forEach(name => Services.prefs.clearUserPref(name));
            const { AddonManager } = ChromeUtils.importESModule("resource://gre/modules/AddonManager.sys.mjs");
            await (await AddonManager.getAddonByID("check@example.invalid"))?.uninstall();""")
        for tab in self.state()["tabs"]:
            self.emulator.bench("close-tab", tab=tab["id"])

    def end(self):
        """The next check starts RemBrowse again."""
        if self.engine:
            self.engine.close()
        self.engine = None

    def state(self):
        return self.emulator.bench("state")

    def tab(self):
        return self.state()["active"]

    def until(self, what, test, seconds=15):
        end = time.time() + seconds
        while True:
            result = test()
            if result:
                return result
            if time.time() > end:
                raise Failed("Waited in vain for " + what)
            time.sleep(0.2)

    def open(self, path="index.html", private=False, address=None):
        """Opens a page of the test site in a new tab, and waits until it has loaded."""
        address = address or self.site.address(path)
        self.emulator.bench("open", address, private=private)
        self.until("the page " + address, lambda: any(
            tab["url"] == address and tab["title"] and tab["id"] == state["active"]
            for state in [self.state()] for tab in state["tabs"]), 40)
        time.sleep(1)
        return self.tab()

    def install(self, files, **manifest):
        """Installs a small extension until the next check begins, and says where its pages are."""
        manifest = {"manifest_version": 2, "name": "check", "version": "1",
                    "browser_specific_settings": {"gecko": {"id": "check@example.invalid"}}, **manifest}
        return self.engine.chrome("""
            const { AddonManager } = ChromeUtils.importESModule("resource://gre/modules/AddonManager.sys.mjs");
            const folder = Services.dirsvc.get("TmpD", Ci.nsIFile);
            folder.append("check-devtools-extension");
            if (folder.exists()) folder.remove(true);
            folder.create(Ci.nsIFile.DIRECTORY_TYPE, 0o700);
            for (const [name, content] of Object.entries(args[0])) {
              await IOUtils.writeUTF8(PathUtils.join(folder.path, name), content);
            }
            const { id } = await AddonManager.installTemporaryAddon(folder);
            return WebExtensionPolicy.getByID(id).getURL();""", {**files, "manifest.json": json.dumps(manifest)})

    def said(self, start):
        """Waits until something has asked the test site for /said? with `start`, and returns what it said after that."""
        start = "/said?" + start
        path = self.until("word of " + start, lambda: next((path for path in list(self.site.asked) if path.startswith(start)), None))
        return unquote(path[len(start):])

    def show(self, task, tab=None):
        """Opens the tools, or gives the open ones another task, and waits until they are ready."""
        tab = tab or self.tab()
        self.emulator.bench("show", task, tab=tab)
        self.until("the tools", lambda: "isReady=true" in self.state()["tools"].get(tab, ""), 30)

    def close(self, tab=None):
        tab = tab or self.tab()
        self.emulator.bench("close", tab=tab)
        self.until("the tools to go", lambda: tab not in self.state()["tools"])
        self.tools("await until('the window to close', () => !toolsWindow());")

    def is_open(self):
        return self.tab() in self.state()["tools"]

    def ready(self):
        """Waits for the tools that a key or a menu has opened for the tab in front."""
        self.until("the tools", lambda: "isReady=true" in self.state()["tools"].get(self.tab(), ""), 30)

    def closed(self):
        self.until("the tools to close", lambda: not self.is_open())
        self.tools("await until('the window to close', () => !toolsWindow());")

    def choose(self, *names):
        """Selects rows and buttons of RemBrowse's own, one after the other, by what they say."""
        for name in names:
            self.emulator.tap(*self.until("“%s” in RemBrowse" % name, lambda: self.emulator.find(name)))

    def note_windows(self):
        """
        For [memory]: notes the windows that GeckoView puts around a session, a tab's or that of
        tools, from now on. The remote control these scripts come by has a list of its own, which
        keeps closed ones as long as anything is left of their page. So that list ends here.
        """
        self.engine.chrome("""
            const { windowManager } = ChromeUtils.importESModule("chrome://remote/content/shared/WindowManager.sys.mjs");
            windowManager.stopTracking();
            const noted = (Cu.getGlobalForObject(Services).windowsNoted = []);
            Services.obs.addObserver(window => {
              if (window.document?.documentURI.startsWith("chrome://geckoview/")) noted.push(Cu.getWeakReference(window));
            }, "chrome-document-global-created");""")

    def memory(self, complete=False):
        """
        What the main process and the others, those of the pages and extensions, keep after giving
        back what they can, in megabytes, and the windows of closed tools and tabs still there:
        GeckoView's only after [note_windows]. The engine's usual search for what nobody holds any
        more can miss a window for a minute and longer; a `complete` one finds all.
        """
        return self.engine.chrome("""
            if (args[0]) {
              const everything = Cu.createCCLogger().allTraces();
              everything.disableLog = true;
              Cu.forceCC(everything);
            }
            const manager = Cc["@mozilla.org/memory-reporter-manager;1"].getService(Ci.nsIMemoryReporterManager);
            // Not what the collector has free
            const notCounted = /unused|decommitted|nursery|\\/free/;
            Services.obs.notifyObservers(null, "child-mmu-request");
            await new Promise(resolve => manager.minimizeMemoryUsage(resolve));
            const kept = { main: 0, others: 0 };
            const windows = [];
            await new Promise(resolve => manager.getReports((process, path, kind, units, amount) => {
              if (path.startsWith("explicit/") && !notCounted.test(path)) kept[process ? "others" : "main"] += amount / 1e6;
              const window = path.match(/^explicit\\/window-objects\\/.*?(devtools[^/)]*)/)?.[1];
              if (window && !windows.includes(window)) windows.push(window);
            }, null, resolve, null, false));
            for (const window of Cu.getGlobalForObject(Services).windowsNoted ?? []) {
              if (window.get()?.closed) windows.push("GeckoView's");
            }
            return { main: Math.round(kept.main), others: Math.round(kept.others), unique: Math.round(manager.residentUnique / 1e6),
              ghosts: manager.ghostWindows, windows };""", complete)

    def settle(self, seconds):
        """[memory] once no closed window is left and it gets no less, or after so long. Those left then are held."""
        before, end = None, time.time() + seconds
        while time.time() < end:
            now = self.memory()
            if before and not now["windows"] and now["main"] >= before["main"]:
                return now
            before = now
            time.sleep(1)
        if before["windows"]:
            now = self.memory(complete=True)
            print("        left to a complete search:", [name for name in before["windows"] if name not in now["windows"]], flush=True)
        return now

    def is_picking(self):
        return "isPicking=true" in self.state()["tools"].get(self.tab(), "")

    def stop_picking(self):
        self.emulator.bench("stop-picking")
        self.until("the picker to end", lambda: not self.is_picking())

    def tools(self, script, *arguments):
        return self.engine.chrome(script, *arguments)

    def page(self, script, *arguments, **options):
        return self.engine.page(script, *arguments, **options)

    # Where things are

    def spot(self, selector, text=""):
        """Waits until an element of the tools is on screen and stays where it is, and says where."""
        while True:
            pane = self.state()["pane"]
            place = self.tools("""
                let last;
                let still = 0;
                return until(`${args[0]} ${args[1]}`, () => {
                  const element = find(args[0], args[1]);
                  element?.scrollIntoView({ block: "nearest", inline: "nearest" });
                  if (!element || !isOnTop(element)) {
                    return false;
                  }
                  const now = place(element);
                  still = last && now.x == last.x && now.y == last.y ? still + 1 : 0;
                  last = now;
                  return still == 6 && now;
                });""", selector, text)
            if pane and pane == self.state()["pane"]:
                return pane[0] + place["x"], pane[1] + place["y"]

    def page_spot(self, script, **options):
        """The same for the element of the page that `script` returns. Near its left, as the tools may be over the rest."""
        x, y = self.page("""
            const element = await (async () => { %s })();
            const { left, top, width, height } = element.getBoundingClientRect();
            return [(left + Math.min(width / 2, 40)) * devicePixelRatio, (top + height / 2) * devicePixelRatio];""" % script,
                         **options)
        left, top, _, _ = self.state()["page"]
        return left + x, top + y

    def tap(self, selector, text=""):
        self.emulator.tap(*self.spot(selector, text))

    def focus(self, selector, text=""):
        """Taps a field, and waits until the keyboard has come up and the tools have made room for it."""
        self.tap(selector, text)
        self.until("the on-screen keyboard", self.emulator.shows_keyboard)
        before = None
        while before != (before := self.state()["pane"]):
            time.sleep(0.4)

    def click(self, selector, text=""):
        self.emulator.click(*self.spot(selector, text))

    def hold(self, selector, text=""):
        self.emulator.hold(*self.spot(selector, text))

    def right_click(self, selector, text=""):
        self.emulator.right_click(*self.spot(selector, text))

    def select_all(self):
        """Ctrl+A in the field being edited; again if it was lost while the on-screen keyboard came up."""
        self.until("all of the text to be selected", lambda: self.key("CTRL_LEFT", "A") or self.tools("""
            const field = findAll("input, textarea").find(e => e === e.ownerDocument.activeElement);
            return !!field?.value && field.selectionEnd - field.selectionStart === field.value.length;"""))

    def key(self, *keys):
        self.emulator.key(*keys)

    def type(self, text):
        self.emulator.type(text)

    def see(self, selector, text=""):
        self.tools("await until(`${args[0]} ${args[1]}`, () => find(args[0], args[1]));", selector, text)

    def shows(self, selector, text=""):
        return self.tools("return !!find(args[0], args[1]);", selector, text)

    def gone(self, selector, text=""):
        self.tools("await until(`no ${args[0]} ${args[1]}`, () => !find(args[0], args[1]));", selector, text)

    def text(self, selector):
        return self.tools("return findAll(args[0]).map(element => element.textContent || element.value);", selector)


# The tools


@check
def nothing_before_the_first_use(bench):
    """An app that never opens the tools has loaded, registered and connected nothing of them."""
    bench.begin(anew=True)
    bench.open()
    found = bench.engine.chrome("""
        return {
          loader: Cu.isESModuleLoaded("resource://devtools/shared/loader/Loader.sys.mjs"),
          settings: ["devtools.toolbox.host", "devtools.toolbox.sidebar.width"].filter(name => Services.prefs.prefHasDefaultValue(name)),
          remote: Services.prefs.getBoolPref("devtools.debugger.remote-enabled", false),
        };""")
    expect(found == {"loader": False, "settings": [], "remote": False}, "Something of the tools is there:", found)


def settings_read_in(text):
    """The names of the settings a script reads without saying what it takes when there is no value."""
    constants = dict(re.findall(r"""\b(\w+)\s*=\s*["']([\w.-]+)["']""", text))
    for name in re.findall(r"""get\w+Pref\(\s*([\w"'.-]+)\s*,?\s*\)""", text):
        yield name.strip("\"'") if name[0] in "\"'" else constants.get(name)


@check
def settings(bench):
    """Every setting the tools read has a value: one without ends what they were doing."""
    names = {}
    with tempfile.TemporaryDirectory(prefix="check-devtools-") as folder:
        packed = os.path.join(folder, "base.apk")
        bench.emulator.adb("pull", bench.emulator.shell("pm path " + APP).strip().removeprefix("package:"), packed)
        with zipfile.ZipFile(packed) as apk, zipfile.ZipFile(io.BytesIO(apk.read("assets/omni.ja"))) as engine:
            for path in engine.namelist():
                if path.startswith("chrome/devtools/") and path.endswith(("js", "html")):
                    names.update((name, path) for name in settings_read_in(engine.read(path).decode()) if name)
    bench.begin()
    bench.open()
    bench.show("console")
    missing = bench.engine.chrome("""
        return args[0].filter(name => Services.prefs.getPrefType(name) == Services.prefs.PREF_INVALID);""", sorted(names))
    # Read after a look whether there is one, or with an answer to there being none
    safe = ("ui.caretBlinkTime", "devtools.toolsidebar-")
    missing = ["%s (%s)" % (name, names[name]) for name in missing if not name.startswith(safe)]
    expect(len(names) > 50 and not missing, "Without a value:", missing)


@check
def inspector(bench):
    """The tree shows the page, and an attribute, a text and a style change in the page as they are edited."""
    bench.begin()
    bench.open()
    bench.page("document.getElementById('text').style.MozOrient = 'inline'")
    bench.show("inspector")
    bench.see(".tag-line", "Words to inspect")
    bench.tap(".tag-line", "Words to inspect")
    bench.see(".ruleview-property", "rgb(20, 40, 60)")

    # A value in the style rules, with completion
    bench.focus(".ruleview-propertyvalue", "rgb(20, 40, 60)")
    bench.see("input, textarea", "rgb(20, 40, 60)")
    bench.select_all()
    # More than one colour begins so: a single one would only be completed in the field
    bench.type("re")
    bench.tap(".autocomplete-item", "rebeccapurple")
    bench.gone(".autocomplete-item")
    bench.key("ENTER")
    bench.until("the colour in the page",
                lambda: bench.page("return getComputedStyle(document.getElementById('title')).color") == "rgb(102, 51, 153)")
    bench.key("ESCAPE")

    # An attribute: two taps open its editor
    x, y = bench.spot(".attreditor .attr-value", "large")
    bench.emulator.shell("input tap %d %d; input tap %d %d" % (x, y, x, y))
    bench.see("input, textarea", "class=\"large\"")
    bench.select_all()
    bench.type('class="small"')
    bench.key("ENTER")
    bench.until("the class in the page", lambda: bench.page("return document.getElementById('title').className") == "small")

    # What only Firefox has, by the list of browsers that the build packs
    bench.engine.chrome("toolbox().getPanel('inspector').sidebar.select('compatibilityview');")
    bench.see(".compatibility-issue-item", "-moz-orient")


@check
def console(bench):
    """The console shows what the page logs, completes names and evaluates in the page."""
    bench.begin()
    bench.open()
    bench.show("console")
    bench.see(".message", "The page says hello")
    bench.focus(".jsterm-input-container")
    bench.type("document.getElementsByTagN")
    bench.see(".autocomplete-item", "getElementsByTagName")
    bench.key("TAB")
    bench.gone(".autocomplete-item")
    bench.type("('li').length")
    bench.key("ENTER")
    bench.see(".message.result", "60")


@check
def debugger(bench):
    """A breakpoint set in the margin stops the page, the tools ask to be seen, and the script goes on."""
    bench.begin()
    bench.open()
    bench.show("debugger")
    bench.see(".sources-list .node", "script.js")
    bench.tap(".sources-list .node", "script.js")
    bench.see(".cm-line, .CodeMirror-line", "const sum = a + b")
    bench.tap(".cm-lineNumbers .cm-gutterElement, .CodeMirror-linenumber", "3")
    bench.see(".breakpoint-marker, .new-breakpoint, .breakpoints-list .breakpoint")
    bench.tools("""
        const tools = toolsWindow().RemBrowse;
        const raise = tools.raise;
        tools.raise = function () { this.raised = true; raise.call(this); };""")
    bench.emulator.tap(*bench.page_spot("return document.getElementById('run')"))
    bench.see(".why-paused", "breakpoint")
    expect(bench.tools("return !!toolsWindow().RemBrowse.raised"), "RemBrowse isn't told that the page has stopped")
    bench.see(".scopes-list .node", "a: 2")
    bench.tap(".command-bar-button.resume")
    bench.gone(".why-paused")
    bench.until("the page to go on", lambda: bench.page("return document.getElementById('sum').textContent") == "2 + 3 = 5")


@check
def source_maps(bench):
    """A script shows as it was written, also from a page that forbids itself to load anything else."""
    for private in (False, True):
        bench.begin()
        bench.open("mapped.html", private=private)
        bench.show("debugger")
        bench.tap(".sources-list .node", "original.ts")
        bench.see(".cm-line, .CodeMirror-line", "const word: string")


@check
def network(bench):
    """The network tool lists the page's requests with their headers and answers."""
    bench.begin()
    bench.open()
    bench.show("network")
    bench.tap(".request-list-empty-notice button", "Reload")
    bench.see(".request-list-item", "data?first=1")
    bench.tap(".request-list-item", "data?first=1")
    bench.see("#headers-panel", "from the test site")
    bench.tap("#response-tab")
    bench.see("#response-panel", "42")


def choose_local_storage(bench):
    bench.tap(".tree-widget-item", "Local Storage")
    bench.tap("""li[data-id^='["localStorage","http://localhost'] > .tree-widget-item""")


@check
def storage(bench):
    """The storage tool shows what the site keeps, and changes it."""
    bench.begin()
    bench.open()
    bench.show("storage")
    choose_local_storage(bench)
    bench.see(".table-widget-cell", "green")
    x, y = bench.spot(".table-widget-cell", "green")
    bench.emulator.shell("input tap %d %d; input tap %d %d" % (x, y, x, y))
    bench.see("#storage-table input")
    bench.select_all()
    bench.type("blue")
    bench.key("ENTER")
    bench.until("the new value in the page", lambda: bench.page("return localStorage.getItem('colour')") == "blue")


@check
def style_editor(bench):
    """What is typed into a style sheet shows in the page."""
    bench.begin()
    bench.open()
    bench.show("style_editor")
    bench.tap(".stylesheet-name, .splitview-nav *", "style.css")
    bench.tap(".CodeMirror-line, .cm-line", "margin: 12px")
    bench.key("CTRL_LEFT", "MOVE_HOME")
    bench.type("#title{letter-spacing:7px} ")
    bench.until("the style in the page",
                lambda: bench.page("return getComputedStyle(document.getElementById('title')).letterSpacing") == "7px")


@check
def accessibility(bench):
    """The accessibility tool shows the page's tree as a screen reader gets it."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    # Another tool chosen while it loads must not keep it from coming later
    for tool in ("accessibility", "console", "accessibility"):
        bench.emulator.bench("show", tool)
    bench.see(".treeRow", "The page to inspect")
    bench.tap(".treeRow.hasChildren .theme-twisty")
    bench.see(".treeRow", "heading")


@check
def application(bench):
    """The application tool shows the site's manifest and its service worker, that it runs, and opens its script."""
    bench.begin()
    bench.open()
    bench.show("application")
    bench.tap(".sidebar-item", "Manifest")
    bench.see(".js-manifest-item", "The test site")
    bench.tap(".sidebar-item", "Service Workers")
    bench.see(".js-sw-container", "worker.js")
    # It may have gone to sleep since the page loaded
    if bench.shows(".js-start-button"):
        bench.tap(".js-start-button")
    bench.see(".js-sw-container", "Running")
    bench.tap(".js-inspect-link", "worker.js")
    bench.see(".cm-line, .CodeMirror-line", 'addEventListener("fetch"')


@check
def memory(bench):
    """The memory tool takes a picture of the page's memory, and leaves no file of it behind."""
    files = "find /data/data/%s /data/local/tmp -name '*fxsnapshot*'" % APP
    bench.begin()
    bench.open()
    bench.show("last")
    bench.tap("#tools-chevron-menu-button")
    bench.tap(".tooltip-visible .menuitem", "Memory")
    bench.tap("#take-snapshot")
    bench.see(".snapshot-list-item", "MB")
    bench.see(".tree-map-container canvas")
    bench.close()
    bench.until("its file to go", lambda: not bench.emulator.shell(files).strip())


# Pop-ups


@check
def menus(bench):
    """A menu opens under a finger, the mouse and by a key, for the row pressed, with submenus and ticks."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    row, menu = ".tag-line", ".rembrowse-menu-row"
    hovered = "return document.getElementById('title').matches(':hover')"

    bench.hold(row, "Words to inspect")
    bench.see(menu, "Delete Node")
    selected(bench, "Words to inspect")
    bench.tap(menu, "Change Pseudo-class")
    bench.tap(menu, "hover")
    bench.gone(menu)
    bench.until("the lock on :hover", lambda: bench.page(hovered))

    bench.right_click(row, "A box")
    bench.see(menu, "Delete Node")
    selected(bench, "A box")
    # Beside it, which an open menu covers too
    left, top = bench.state()["pane"][:2]
    bench.emulator.tap(left + 40, top + 200)
    bench.gone(menu)

    bench.right_click(row, "Words to inspect")
    bench.click(menu, "Change Pseudo-class")
    bench.see(menu + "[aria-checked=true]", "hover")
    bench.key("ESCAPE")
    bench.gone(menu, "hover")
    bench.see(menu, "Delete Node")
    bench.key("ESCAPE")
    bench.gone(menu)

    bench.key("SHIFT_LEFT", "F10")
    bench.see(menu, "Change Pseudo-class")
    # Up from the top is the last row; letters go to the rows that begin with them
    bench.key("DPAD_UP")
    bench.see(menu + "[data-active=key]")
    bench.tools("""
        const wanted = "Change Pseudo-class";
        globalThis.stepsTo = [...findAll(".rembrowse-menu-row")].reverse().findIndex(e => e.textContent == wanted);""")
    for _ in range(int(bench.tools("return globalThis.stepsTo"))):
        bench.key("DPAD_UP")
    bench.see(menu + "[data-active=key]", "Change Pseudo-class")
    bench.key("DPAD_RIGHT")
    bench.see(menu + "[data-active=key][aria-checked=true]", "hover")
    bench.key("ENTER")
    bench.gone(menu)
    bench.until("the lock to go", lambda: not bench.page(hovered))


@check
def panels_of_the_tool_bar(bench):
    """The "..." and ">>" menus open by finger, mouse and keys, and close by Escape and a tap outside."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    for button, item in (("#toolbox-meatball-menu-button", "Settings"), ("#tools-chevron-menu-button", "Storage")):
        row = ".tooltip-visible .menuitem"
        bench.tap(button)
        bench.see(row, item)
        bench.key("ESCAPE")
        bench.gone(row)
        bench.click(button)
        bench.see(row, item)
        # Below both menus, which lie over the tree
        bench.tap(".breadcrumbs-widget-item", "body")
        bench.gone(row)
        bench.tools("find(args[0]).focus()", button)
        bench.key("ENTER")
        bench.see(row, item)
        bench.key("ESCAPE")
        bench.gone(row)
    bench.tap("#tools-chevron-menu-button")
    bench.tap(".tooltip-visible .menuitem", "Storage")
    bench.see("#storage-tree")


@check
def swatches(bench):
    """The editors behind the colour, timing and filter swatches change the page, and Escape takes it back."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    bench.tap(".tag-line", "A box")
    box = "getComputedStyle(document.getElementById('box'))"

    bench.tap(".ruleview-property .inspector-colorswatch")
    x, y = bench.spot(".spectrum-color")
    bench.emulator.tap(x + 30, y - 20)
    bench.until("another colour", lambda: bench.page("return %s.backgroundColor" % box) != "rgb(51, 102, 153)")
    bench.key("ESCAPE")
    bench.gone(".spectrum-color")
    bench.until("the old colour", lambda: bench.page("return %s.backgroundColor" % box) == "rgb(51, 102, 153)")

    # The colour editor's own picker, stopped from RemBrowse and then used
    for used in (False, True):
        bench.tap(".ruleview-property .inspector-colorswatch")
        bench.tap("#eyedropper-button")
        bench.until("the colour picker", bench.is_picking)
        if used:
            bench.gone(".spectrum-color")
            bench.emulator.tap(*bench.page_spot("return document.getElementById('picture')"))
            bench.until("the picture's colour", lambda: bench.page("return %s.backgroundColor" % box) == "rgb(255, 255, 255)")
        else:
            bench.stop_picking()
            # Stopped before the editor made way for the picker, it is still open
            time.sleep(1)
            if bench.shows(".spectrum-color"):
                bench.key("ESCAPE")
                bench.gone(".spectrum-color")

    bench.click(".ruleview-property .inspector-bezierswatch")
    bench.see(".cubic-bezier-container")
    bench.click("#ease-in-out-sine")
    bench.until("another timing", lambda: "cubic-bezier" in bench.page("return %s.transitionTimingFunction" % box))
    # A tap outside keeps the change
    bench.tap(".tag-line", "<!DOCTYPE html>")
    bench.gone(".cubic-bezier-container")
    expect("cubic-bezier" in bench.page("return %s.transitionTimingFunction" % box), "The timing was taken back")

    bench.tap(".tag-line", "A box")
    bench.see(".ruleview-property .inspector-filterswatch")
    bench.tools("find('.ruleview-property .inspector-filterswatch').focus()")
    bench.key("ENTER")
    bench.see("#filter-container, .filters-list")
    bench.key("ESCAPE")
    bench.gone("#filter-container, .filters-list")


@check
def tooltips(bench):
    """A picture shows under the mouse, and an element's event listeners when its badge is pressed."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    x, y = bench.spot(".tag-line .attr-value .link, .tag-line .attr-value", "picture.svg")
    bench.emulator.bench("hover", x=x, y=y)
    bench.see(".tooltip-visible .devtools-tooltip-image-container, .tooltip-visible img")
    # A press outside would only close it
    bench.emulator.bench("hover", x=x, y=y + 200)
    bench.gone(".tooltip-visible")
    bench.tap(".tag-line .inspector-badge", "event")
    bench.see(".tooltip-visible", "DOMContentLoaded")
    bench.key("ESCAPE")
    bench.gone(".tooltip-visible")


@check
def menus_of_the_storage_tool(bench):
    """The menus Mozilla writes in XUL are the same ones, about the row pressed."""
    bench.begin()
    bench.open()
    bench.show("storage")
    choose_local_storage(bench)
    bench.hold(".table-widget-cell", "green")
    bench.tap(".rembrowse-menu-row", "Delete “colour”")
    bench.until("the item to go", lambda: bench.page("return localStorage.getItem('colour')") is None)


@check
def a_narrow_window(bench):
    """At the size of a small phone each panel has room, and a menu with more rows than fit scrolls, none cut off."""
    bench.begin(anew=True)
    bench.emulator.screen("1080x1500", 480)
    try:
        time.sleep(2)
        bench.open()
        bench.emulator.bench("share", "1")
        bench.show("inspector")
        bench.hold(".tag-line", "Words to inspect")
        bench.see(".rembrowse-menu")
        found = bench.tools("""
            const { left, top, right, bottom } = find(".rembrowse-menu").getBoundingClientRect();
            const { innerWidth, innerHeight } = toolsWindow();
            return left >= 0 && top >= 0 && right <= innerWidth && bottom <= innerHeight;""")
        expect(found, "The menu reaches out of the window")
        bench.tap(".rembrowse-menu-row", "Expand All")
        bench.gone(".rembrowse-menu")
        bench.hold(".tag-line", "Words to inspect")
        bench.tap(".rembrowse-menu-row", "Copy")
        bench.see(".rembrowse-menu-row", "Inner HTML")
        bench.key("ESCAPE")
        bench.key("ESCAPE")

        size = "const { width, height } = find(args[0]).getBoundingClientRect(); return [Math.round(width), Math.round(height)];"
        tree, rules = bench.tools(size, "#markup-box"), bench.tools(size, "#sidebar-panel-ruleview")
        expect(tree[1] >= 80 and rules[1] >= 80 and rules[0] >= 350, "No room for", tree, rules)
        x, y = bench.spot(".split-box.horz > .splitter")
        bench.emulator.shell("input swipe %d %d %d %d 600" % (x, y, x, y - 90))
        bench.until("the line to move", lambda: bench.tools(size, "#sidebar-panel-ruleview")[1] > rules[1] + 20)
        bench.show("accessibility")
        bench.tap(".accessibleRow", "The page to inspect")
        bench.show("network")
        bench.tap(".requests-list-filter-other-button")
        bench.see(".requests-list-filter-other-button[aria-pressed=true]")
        bench.show("console")
        bench.tap(".webconsole-filterbar-secondary button", "Requests")
        bench.see(".webconsole-filterbar-secondary button[aria-pressed=true]", "Requests")
    finally:
        bench.emulator.bench("share", "0.5")
        bench.emulator.screen()
        bench.end()


@check
def dragging_with_a_finger(bench):
    """What desktop Firefox drags with the mouse follows a finger: the line between two panes, and a colour."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    height = "return find('#markup-box').getBoundingClientRect().height;"
    before = bench.tools(height)
    x, y = bench.spot("#inspector-splitter-box .splitter, .split-box > .splitter")
    bench.emulator.shell("input swipe %d %d %d %d 600" % (x, y, x, y + 120))
    bench.until("the line to move", lambda: bench.tools(height) > before + 60)

    bench.tap(".tag-line", "A box")
    bench.tap(".ruleview-property .inspector-colorswatch")
    x, y = bench.spot(".spectrum-color")
    colour = "return getComputedStyle(document.getElementById('box')).backgroundColor"
    bench.emulator.shell("input swipe %d %d %d %d 600" % (x, y, x + 50, y - 40))
    seen = bench.until("another colour", lambda: bench.page(colour) != "rgb(51, 102, 153)" and bench.page(colour))
    bench.emulator.shell("input swipe %d %d %d %d 600" % (x + 50, y - 40, x - 50, y + 40))
    bench.until("a third colour", lambda: bench.page(colour) != seen)


@check
def what_a_finger_needs(bench):
    """After a tap the page isn't covered for long, and the keyboard comes for what one can type in, and only then."""
    bench.begin()
    bench.open()
    bench.show("inspector")
    highlighted = """return !!toolbox().getPanel("inspector").highlighters.getNodeForActiveHighlighter("BoxModelHighlighter");"""
    bench.tap(".tag-line", "A box")
    bench.until("the element to be marked in the page", lambda: bench.tools(highlighted))
    bench.until("the mark to go", lambda: not bench.tools(highlighted))

    keyboard = bench.emulator.shows_keyboard
    bench.show("console")
    bench.see(".CodeMirror-focused")
    expect(not keyboard(), "The keyboard is up before the first tap")
    bench.focus(".jsterm-input-container")
    bench.show("debugger")
    bench.tap(".sources-list .node", "script.js")
    bench.until("the keyboard to go", lambda: not keyboard())
    # A word, as the middle of a line may be further right than one sees
    bench.tap(".cm-line span", "sum")
    time.sleep(2)
    expect(not keyboard(), "The keyboard comes for text that can't be changed")


# Choosing an element


IN_FRAME = """
    const frame = document.getElementById(%r);
    return { getBoundingClientRect() {
      const { left, top } = frame.getBoundingClientRect();
      return { left: left + 20, top: top + 24, width: 20, height: 10 };
    } };"""
PLACES = {
    "the page": ("return document.getElementById('title')", "Words to inspect"),
    "a frame": (IN_FRAME % "near", "Words in a frame, the near one"),
    "a frame of another site": (IN_FRAME % "far", "Words in a frame, the far one"),
    "a shadow tree": ("return document.getElementById('host')", "In a shadow tree"),
}


def selected(bench, text):
    bench.see(".tag-line[selected]", text)


@check
def inspect_element(bench):
    """The tools open with the element pressed in the page, and go to the next one while they are open."""
    for place, (script, text) in PLACES.items():
        bench.begin()
        bench.open()
        bench.emulator.right_click(*bench.page_spot(script))
        bench.choose("Inspect element")
        selected(bench, text)
    for script, text in PLACES.values():
        # Anew each time: Android's row of buttons for the words selected may lie over the next place
        bench.begin()
        bench.open()
        bench.show("inspector")
        bench.emulator.hold(*bench.page_spot(script))
        time.sleep(1)
        bench.emulator.bench("show", "inspect")
        selected(bench, text)


@check
def pick_an_element(bench):
    """After "Pick an element" the next tap or click on the page chooses, and doesn't reach the page."""
    bench.begin()
    bench.open()

    def tap_reaches_the_page():
        said = "return document.getElementById('sum').textContent"
        bench.page("document.getElementById('sum').textContent = 'nothing yet'")
        bench.emulator.tap(*bench.page_spot("return document.getElementById('run')"))
        bench.until("the page to get the tap", lambda: bench.page(said) == "2 + 3 = 5")

    bench.show("pick")
    bench.until("the picker", bench.is_picking)
    bench.emulator.tap(*bench.page_spot("return document.getElementById('run')"))
    selected(bench, "Add")
    bench.until("the picker to end", lambda: not bench.is_picking())
    expect(bench.page("return document.getElementById('sum').textContent") == "nothing yet", "The page got the tap, too")

    for script, text in PLACES.values():
        bench.emulator.bench("show", "pick")
        bench.until("the picker", bench.is_picking)
        x, y = bench.page_spot(script)
        bench.emulator.bench("hover", x=x, y=y)
        time.sleep(0.5)
        bench.emulator.click(x, y)
        selected(bench, text)
        bench.until("the picker to end", lambda: not bench.is_picking())
    # A click without a move before it, as when the picker was started with the keyboard
    bench.emulator.bench("show", "pick")
    bench.until("the picker", bench.is_picking)
    bench.emulator.click(*bench.page_spot("return document.getElementById('box')"))
    selected(bench, "A box")
    bench.until("the picker to end", lambda: not bench.is_picking())

    bench.tap("#command-button-pick")
    bench.until("the picker", bench.is_picking)
    bench.stop_picking()
    tap_reaches_the_page()

    # A colour, which goes to the clipboard, and what the accessibility tool picks
    bench.tap("#inspector-eyedropper-toggle")
    bench.until("the colour picker", bench.is_picking)
    bench.emulator.tap(*bench.page_spot("return document.getElementById('box')"))
    bench.until("the colour picker to end", lambda: not bench.is_picking())
    colour = bench.tools("return toolsWindow().navigator.clipboard.readText()")
    expect(colour.lower() == "#336699", "The colour picked is", colour)
    for tool, button in (("inspector", "#inspector-eyedropper-toggle"), ("accessibility", "#command-button-pick.accessibility:not(:disabled)")):
        bench.show(tool)
        bench.tap(button)
        bench.until("the picker of " + tool, bench.is_picking)
        # At once: the picker may not even be ready
        bench.stop_picking()
        time.sleep(1)
        tap_reaches_the_page()
        # A second click before the page has answered the first
        bench.tools("find(args[0], '').click(); find(args[0], '').click();", button)
        time.sleep(1)
        expect(not bench.is_picking(), "Two clicks leave the picker on:", tool)
        tap_reaches_the_page()
    # Called off while the inspector is still loading, as with the console open and Escape right after the keys
    for millis in (0, 100, 300):
        bench.close()
        bench.show("console")
        bench.tools("""
            const { nodePicker } = toolbox();
            nodePicker.start(false);
            await sleep(args[0]);
            await nodePicker.stop({ canceled: true });""", millis)
        bench.see(".tag-line", "Words to inspect")
        time.sleep(1)
        tap_reaches_the_page()


# In RemBrowse's window


# Laid out for the part of the screen it is seen in, whatever is beside it, below it or over it
SEEN = "const v = visualViewport; return [v.width, v.height].map(length => Math.round(length * v.scale * devicePixelRatio));"


def page_fits(bench):
    bench.until("the page to be laid out for its place", lambda: all(
        abs(seen - there) <= 4 for seen, there in zip(bench.page(SEEN), bench.state()["page"][2:])))


@check
def opening_and_closing_with_keys(bench):
    """F12 and Ctrl+Shift+I open and close the tools, and the keyboard goes to them and back to the page."""
    bench.begin()
    bench.open()
    bench.page("document.body.style.height = '300vh'")
    whole = bench.state()["page"]
    for keys in (("F12",), ("CTRL_LEFT", "SHIFT_LEFT", "I")):
        bench.key(*keys)
        bench.ready()
        bench.until("the keyboard to be with the tools", lambda: bench.state()["keyboard"] == "tools")
        page_fits(bench)
        expect(bench.state()["page"] != whole, "The tools take no room")
        bench.key(*keys)
        bench.closed()
        bench.until("the keyboard to be with the page", lambda: bench.state()["keyboard"] == "page")
        expect(bench.state()["page"] == whole, "The page doesn't get its room back")
        page_fits(bench)
        bench.key("SPACE")
        bench.until("the page to scroll", lambda: bench.page("return scrollY") > 0)
        # Back only once it has come to rest: on its way, the engine just takes off what it has done so far
        before = None
        while before != (before := bench.page("return scrollY")):
            time.sleep(0.3)
        bench.page("scrollTo(0, 0)")
    # What the keys do in the tools is theirs
    bench.key("F12")
    bench.ready()
    bench.show("inspector")
    bench.key("CTRL_LEFT", "F")
    bench.until("the search of the inspector", lambda: bench.tools(
        "return [...documents()].some(document => document.activeElement?.id == 'inspector-searchbox');"))
    bench.emulator.click(*bench.page_spot("return document.getElementById('box')"))
    bench.until("the keyboard to be with the page", lambda: bench.state()["keyboard"] == "page")
    bench.key("CTRL_LEFT", "SHIFT_LEFT", "J")
    bench.see(".jsterm-input-container")
    bench.until("the keyboard to be with the tools", lambda: bench.state()["keyboard"] == "tools")
    bench.key("F12")
    bench.closed()


@check
def opening_from_the_menus(bench):
    """More, Page tools has them, and "Inspect element" in the page's menu shows what was pressed, wherever that is."""
    bench.begin()
    bench.open()
    bench.choose("More", "Page tools", "Developer tools")
    bench.ready()
    bench.choose("More", "Page tools", "Developer tools")
    bench.closed()
    for script, text in PLACES.values():
        bench.emulator.right_click(*bench.page_spot(script))
        bench.choose("Inspect element")
        bench.ready()
        selected(bench, text)
    bench.tap("#toolbox-close")
    bench.closed()
    bench.until("the keyboard to be with the page", lambda: bench.state()["keyboard"] == "page")
    # A finger's long press gives a link's menu
    bench.emulator.hold(*bench.page_spot("return document.getElementById('link')"))
    bench.choose("Inspect element")
    bench.ready()
    selected(bench, "link")


@check
def picking_with_keys(bench):
    """Ctrl+Shift+C opens the tools to pick, a click chooses, and Escape ends it at once, even on a page that hangs."""
    bench.begin()
    bench.open()
    pick = "CTRL_LEFT", "SHIFT_LEFT", "C"
    bench.key(*pick)
    bench.until("the picker", bench.is_picking, 30)
    bench.until("the bar over the page", lambda: bench.emulator.find("Cancel"))
    bench.emulator.click(*bench.page_spot("return document.getElementById('run')"))
    selected(bench, "Add")
    bench.until("the picker to end", lambda: not bench.is_picking())
    bench.until("the keyboard to be with the tools", lambda: bench.state()["keyboard"] == "tools")
    expect(bench.page("return document.getElementById('sum').textContent") == "nothing yet", "The page got the click, too")
    for ending in (lambda: bench.key("ESCAPE"), lambda: bench.key(*pick), lambda: bench.choose("Cancel")):
        bench.key(*pick)
        bench.until("the picker", bench.is_picking)
        ending()
        bench.until("the picker to end", lambda: not bench.is_picking())
    expect(bench.is_open(), "The tools closed with it")

    # After 10 s the engine would ask what to do with such a page
    limit = "dom.max_script_run_time"
    bench.engine.chrome("Services.prefs.setIntPref(args[0], 60);", limit)
    try:
        bench.page("setTimeout(() => { const end = Date.now() + 20000; while (Date.now() < end); }, 500);")
        time.sleep(1)
        for _ in range(2):
            bench.key(*pick)
            bench.until("the picker", bench.is_picking, 4)
            bench.key("ESCAPE")
            bench.until("the picker to end", lambda: not bench.is_picking(), 4)
        begun = time.time()
        bench.page("return 1")
        expect(time.time() - begun > 1, "The page didn't hang meanwhile")
    finally:
        bench.engine.chrome("Services.prefs.clearUserPref(args[0]);", limit)
    # Neither the tools nor the page are still at it
    bench.emulator.click(*bench.page_spot("return document.getElementById('run')"))
    bench.until("the page to get the click", lambda: bench.page("return document.getElementById('sum').textContent") == "2 + 3 = 5")


@check
def the_size_of_the_tools_text(bench):
    """Ctrl with + and - changes the text of whichever of the two has the keyboard, and of no other."""
    bench.begin()
    bench.open()
    bench.key("F12")
    bench.ready()
    of_tools = "return toolsWindow().devicePixelRatio;"
    before = bench.tools(of_tools), bench.page("return devicePixelRatio")
    bench.key("CTRL_LEFT", "EQUALS")
    bench.until("larger tools", lambda: bench.tools(of_tools) > before[0])
    expect(bench.page("return devicePixelRatio") == before[1], "The page has changed, too")
    bench.key("CTRL_LEFT", "KEYCODE_0")
    bench.until("tools as before", lambda: bench.tools(of_tools) == before[0])
    bench.emulator.tap(*bench.page_spot("return document.getElementById('text')"))
    bench.until("the keyboard to be with the page", lambda: bench.state()["keyboard"] == "page")
    bench.key("CTRL_LEFT", "EQUALS")
    bench.until("a larger page", lambda: bench.page("return devicePixelRatio") > before[1])
    expect(bench.tools(of_tools) == before[0], "The tools have changed, too")
    bench.key("CTRL_LEFT", "KEYCODE_0")


@check
def the_divider(bench):
    """It follows a mouse, and a finger beside it too, and the page is laid out for what is left to it."""
    bench.begin()
    bench.open()
    bench.key("F12")
    bench.ready()
    for beside in (0, 20):
        left, top, width, height = bench.state()["pane"]
        # Between the two, in the middle of the 8dp they are apart
        x, y = left - bench.emulator.dp(4 + beside), top + height / 2
        by = bench.emulator.dp(90 if beside else -90)
        bench.emulator.shell("input swipe %d %d %d %d 700" % (x, y, x + by, y))
        bench.until("the tools to be moved", lambda: abs(bench.state()["pane"][0] - left - by) < bench.emulator.dp(30))
        page_fits(bench)
    size = bench.state()["pane"]
    bench.key("F12")
    bench.closed()
    bench.key("F12")
    bench.ready()
    expect(bench.state()["pane"] == size, "They come back at another size:", size, bench.state()["pane"])


@check
def typing_with_the_on_screen_keyboard(bench):
    """The line typed in stays above the keyboard, and both are laid out for what one sees of them."""
    bench.emulator.screen("1080x2280", 420)
    try:
        bench.begin(anew=True)
        bench.open()
        bench.show("console")
        before = bench.state()
        bench.focus(".jsterm-input-container")
        now = bench.state()
        expect(now["pane"][3] == before["pane"][3], "The tools aren't as high as before", before["pane"], now["pane"])
        expect(now["page"][3] < before["page"][3], "The page didn't make room")
        page_fits(bench)
        inner = bench.tools("return Math.round(toolsWindow().innerHeight * toolsWindow().devicePixelRatio);")
        expect(abs(inner - now["pane"][3]) <= 4, "The tools are laid out for another height:", inner, now["pane"])
        bench.type("6*7")
        bench.key("ENTER")
        bench.see(".message.result", "42")
        bench.key("BACK")
        bench.until("the keyboard to go", lambda: not bench.emulator.shows_keyboard())
        bench.until("everything to be as before", lambda: bench.state()["pane"] == before["pane"])
        page_fits(bench)
        expect(bench.is_open(), "Back closed more than the keyboard")
    finally:
        bench.emulator.screen()
        bench.end()


@check
def typing_beside_a_mouse(bench):
    """The mouse moves over the other of the two, and what is typed in the tools or in the page arrives there, each letter once."""
    bench.begin()
    bench.open()
    bench.page("document.getElementById('box').innerHTML = '<input id=words>'")
    bench.show("console")

    def point_at(spot):
        x, y = spot
        bench.emulator.bench("hover", x=x, y=y)

    with Keyboard(bench.emulator) as keyboard:
        bench.tap(".jsterm-input-container")
        bench.until("the keyboard to be with the tools", lambda: bench.state()["keyboard"] == "tools")
        keyboard.type("5")
        point_at(bench.page_spot("return document.getElementById('title')"))
        keyboard.type("0-8\n")
        bench.see(".message.result", "42")
        typed = bench.text(".message.command .message-body")
        expect(typed == ["50-8"], "The console got", typed)

        bench.emulator.tap(*bench.page_spot("return document.getElementById('words')"))
        bench.until("the keyboard to be with the page", lambda: bench.state()["keyboard"] == "page")
        keyboard.type("some")
        point_at(bench.spot(".message.result"))
        keyboard.type("thing")
        typed = bench.page("return document.getElementById('words').value")
        expect(typed == "something", "The page got", typed)


@check
def on_a_phone(bench):
    """Below the page; Back closes a menu of theirs, then them; picking gives the page more room."""
    bench.emulator.screen("1080x2280", 420)
    try:
        bench.begin(anew=True)
        bench.open()
        bench.emulator.hold(*bench.page_spot("return document.getElementById('link')"))
        bench.until("the link's menu", lambda: bench.emulator.find("Copy link"))
        expect(not bench.emulator.find("Inspect element"), "The menu has a row for the tools that aren't open")
        bench.key("BACK")
        bench.choose("More", "Page tools", "Developer tools")
        bench.ready()
        state = bench.state()
        expect(state["pane"][1] > state["page"][1] and state["pane"][2] == state["page"][2], "They aren't below the page", state)
        page_fits(bench)

        bench.show("inspector")
        bench.hold(".tag-line", "Words to inspect")
        bench.see(".rembrowse-menu")
        bench.key("BACK")
        bench.gone(".rembrowse-menu")
        bench.emulator.bench("show", "pick")
        bench.until("the picker", bench.is_picking)
        bench.until("more room for the page", lambda: bench.state()["page"][3] > state["page"][3] * 1.2)
        page_fits(bench)
        bench.key("BACK")
        bench.until("the picker to end", lambda: not bench.is_picking())
        bench.until("the page as before", lambda: bench.state()["page"] == state["page"])
        expect(bench.is_open(), "Back did more than one thing")
        bench.key("BACK")
        bench.closed()
        expect(bench.page("return location.pathname") == "/index.html", "The page has gone back")
    finally:
        bench.emulator.screen()
        bench.end()


def will_stop(bench, millis, **options):
    """A script of the page's own stops at a `debugger` statement after that time."""
    # The debugger doesn't watch those Marionette runs: they are beside the page's, not among them
    bench.page("""
        const script = document.createElement("script");
        script.textContent = `setTimeout(() => { debugger; }, ${args[0]})`;
        document.body.append(script);""", millis, **options)


def stop(bench):
    will_stop(bench, 300)
    bench.see(".why-paused")


@check
def a_stopped_script(bench):
    """While one is stopped, reload, Back, closing the tools and closing the tab work at once, and nothing calls the page hung."""
    bench.begin()
    tab = bench.open()

    def shows(page):
        return any(t["url"].endswith(page) for t in bench.state()["tabs"] if t["id"] == tab)

    bench.page("location.href = 'plain.html'")
    bench.until("the second page", lambda: shows("plain.html"))
    bench.key("F12")
    bench.ready()

    stop(bench)
    begun = time.time()
    bench.key("CTRL_LEFT", "R")
    bench.gone(".why-paused")
    bench.until("the page again", lambda: bench.page("return performance.now()") < (time.time() - begun) * 1000 + 500)
    expect(time.time() - begun < 8, "Reload took", round(time.time() - begun))

    stop(bench)
    bench.choose("Back")
    bench.until("the first page", lambda: shows("index.html"), 5)
    bench.until("its script to run", lambda: bench.page("return document.readyState") == "complete")

    stop(bench)
    # Longer than the engine lets a script run before it asks (10 s), and Android an app (5 s)
    bench.emulator.tap(*[bench.state()["page"][i] + 60 for i in (0, 1)])
    time.sleep(25)
    state = bench.state()
    expect(tab in state["tools"] and not state["prompts"] and shows("index.html"), "While it waits:", state)
    bench.see(".why-paused")
    bench.key("F12")
    bench.closed()
    expect(bench.page("return 6 * 7") == 42, "The page doesn't go on")

    bench.key("F12")
    bench.ready()
    stop(bench)
    bench.key("CTRL_LEFT", "W")
    bench.until("the tab to close", lambda: tab not in [t["id"] for t in bench.state()["tabs"]], 5)
    expect(not bench.state()["tools"], "Its tools are still there")


@check
def tools_out_of_sight(bench):
    """Behind another tab they rest, and a script that stops there is said, with a way to it."""
    bench.begin()
    first = bench.open()
    bench.key("F12")
    bench.ready()
    active = "return toolsWindow().browsingContext.isActive;"
    bench.until("the tools to be awake", lambda: bench.tools(active))
    will_stop(bench, 6000, address="index.html")
    bench.open("plain.html")
    bench.until("the tools to rest", lambda: not bench.tools(active))
    expect(bench.state()["pane"] is None, "They show beside another page")
    said = "The debugger has stopped a script in “The page to inspect”."
    bench.until("the notice", lambda: bench.emulator.find(said))
    bench.choose("Show")
    bench.until("the first tab", lambda: bench.tab() == first)
    bench.until("the tools to be awake", lambda: bench.tools(active))
    bench.tap(".command-bar-button.resume")
    bench.gone(".why-paused")


@check
def a_window_that_changes(bench):
    """Turned, made small and large, dark and light, put away and brought back, the tools go on where they were."""
    bench.begin()
    bench.open()
    bench.key("F12")
    bench.ready()
    bench.show("inspector")
    window = bench.tools("return (Cu.getGlobalForObject(Services).toolsBefore = toolsWindow()) && true;")

    def works():
        expect(bench.tools("return toolsWindow() === Cu.getGlobalForObject(Services).toolsBefore;") and window, "They began again")
        bench.until("the tools on the screen", lambda: bench.state()["pane"])
        bench.tap(".tag-line", "Words to inspect")
        selected(bench, "Words to inspect")
        # Another one, as the first may have been chosen before. A row without a button in its middle
        bench.tap(".tag-line", "A box")
        selected(bench, "A box")
        page_fits(bench)

    try:
        for size, density in (("1080x2280", 420), ("2280x1080", 420), ("1600x2560", 320)):
            bench.emulator.screen(size, density)
            time.sleep(2)
            works()
    finally:
        bench.emulator.screen()
        time.sleep(2)
    works()
    for night in ("yes", "no"):
        bench.emulator.shell("cmd uimode night " + night)
        look = "dark" if night == "yes" else "light"
        bench.until("the %s look" % look, lambda: bench.tools(
            "return toolsWindow().document.documentElement.classList.contains(`theme-${args[0]}`);", look))
        works()
    bench.key("HOME")
    time.sleep(3)
    bench.emulator.start()
    works()
    bench.tools("delete Cu.getGlobalForObject(Services).toolsBefore;")


@check
def a_window_that_is_closed(bench):
    """When the window is closed and the app goes on, no tools come back, none stay behind, and new ones open."""
    bench.begin()
    bench.open()
    bench.key("F12")
    bench.ready()
    process = bench.emulator.process()
    bench.emulator.bench("close-window")
    time.sleep(3)
    bench.emulator.start()
    time.sleep(3)
    expect(bench.emulator.process() == process, "Android has ended the app, too: try again")
    bench.end()
    bench.engine = Engine(bench.emulator)
    expect(not bench.state()["tools"] and bench.state()["pane"] is None, "They have come back", bench.state())
    bench.until("the old tools to go", lambda: bench.tools("return !toolsWindow();"))
    bench.until("the page", lambda: bench.state()["page"])
    bench.key("F12")
    bench.ready()
    bench.show("inspector")
    bench.see(".tag-line", "Words to inspect")


@check
def a_page_in_fullscreen(bench):
    """It has the window to itself, and the tools are there again afterwards, as they were."""
    bench.begin()
    bench.open()
    bench.key("F12")
    bench.ready()
    bench.show("inspector")
    before = bench.state()
    # The engine grants it to a page with the keyboard only, so it takes a click like anybody's
    bench.page("document.getElementById('box').onclick = () => document.documentElement.requestFullscreen()")
    bench.emulator.click(*bench.page_spot("return document.getElementById('box')"))
    bench.until("the page alone", lambda: bench.state()["pane"] is None and bench.state()["page"][2] > before["page"][2])
    page_fits(bench)
    bench.key("ESCAPE")
    bench.until("everything to be as before", lambda: (bench.state()["page"], bench.state()["pane"]) == (before["page"], before["pane"]))
    bench.see(".tag-line", "Words to inspect")
    page_fits(bench)


@check
def what_a_keyboard_app_learns(bench):
    """It is told not to learn from what is typed in the tools of a private tab, and nothing of the kind for others."""
    for private in (False, True):
        bench.begin()
        bench.open(private=private)
        bench.show("console")
        bench.focus(".jsterm-input-container")
        options = int(re.search(r"imeOptions=0x([0-9a-f]+)", bench.emulator.shell("dumpsys input_method"))[1], 16)
        expect(bool(options & 0x1000000) == private, "Private: %s, but the keyboard app hears" % private, hex(options))


# What goes out of the tools, and what may come in


def downloads(emulator):
    return set(emulator.shell("ls /sdcard/Download").split("\n"))


def downloaded(bench, before, ending):
    """The file that has come to Downloads since `before`, and what is in it."""
    name = bench.until("a file in Downloads", lambda: next(
        (name for name in downloads(bench.emulator) - before if name.strip().endswith(ending)), None)).strip()
    path = "/sdcard/Download/" + name
    size = 0
    while size != (size := int(bench.emulator.shell("stat -c %%s '%s'" % path))) or not size:
        time.sleep(0.5)
    content = bench.emulator.raw("exec-out", "cat '%s'" % path)
    bench.emulator.shell("rm '%s'" % path)
    return name, content


@check
def links(bench):
    """A link chosen in the tools opens in a tab of RemBrowse, a private one from a private page."""
    for private in (False, True):
        bench.begin()
        tab = bench.open(private=private)
        bench.show("inspector")
        bench.tap(".tag-line", 'title="a note"')
        bench.key("DPAD_RIGHT")
        bench.hold(".tag-line .attr-value", "plain.html")
        bench.tap(".rembrowse-menu-row", "Open Link in New Tab")
        opened = bench.until("the new tab", lambda: next(
            (tab for tab in bench.state()["tabs"] if tab["url"] == bench.site.address("plain.html")), None))
        expect(opened["private"] == private, "The new tab isn't private like the page:", opened)
        expect(tab in bench.state()["tools"], "The first tab's tools have closed")


@check
def files(bench):
    """A style sheet, a picture of an element and the list of requests reach Downloads whole."""
    bench.begin()
    bench.open()
    bench.show("style_editor")
    before = downloads(bench.emulator)
    bench.tap(".stylesheet-name, .splitview-nav *", "style.css")
    bench.tap(".splitview-active .stylesheet-saveButton")
    _, content = downloaded(bench, before, ".css")
    with open(os.path.join(HERE, "site/style.css"), "rb") as file:
        expect(content == file.read(), "The style sheet has changed on its way")

    bench.show("inspector")
    bench.see(".tag-line", "A box")
    bench.hold(".tag-line", "A box")
    bench.tap(".rembrowse-menu-row", "Screenshot Node")
    _, content = downloaded(bench, before, ".png")
    expect(content.startswith(b"\x89PNG") and content.rstrip().endswith(b"IEND\xaeB`\x82"), "The picture isn't whole")

    bench.show("network")
    bench.tap(".request-list-empty-notice button", "Reload")
    bench.hold(".request-list-item .requests-list-file", "data?first=1")
    bench.tap(".rembrowse-menu-row", "Save All as HAR")
    _, content = downloaded(bench, before, ".har")
    expect(any("data?first=1" in entry["request"]["url"] for entry in json.loads(content)["log"]["entries"]),
           "The list has no request in it")


@check
def theme(bench):
    """The tools are light or dark with RemBrowse, also when that changes."""
    bench.begin()
    bench.emulator.bench("dark", "true")
    bench.open()
    bench.show("inspector")
    themes = "return [...documents()].map(document => document.documentElement.className.match(/theme-(dark|light)/)?.[1]).filter(Boolean);"
    expect(set(bench.tools(themes)) == {"dark"}, "Not all is dark:", bench.tools(themes))
    bench.emulator.bench("dark", "false")
    bench.until("the light look", lambda: set(bench.tools(themes)) == {"light"})


@check
def pages_that_are_not_from_the_web(bench):
    """On a page of the engine's own the tools say so and show nothing; on the web they go on."""
    bench.begin()
    # A page without an origin of its own, but from the web
    bench.open("plain.html?sandbox")
    bench.show("inspector")
    bench.see(".tag-line", "Another page")
    bench.close()

    tab = bench.open()
    page = bench.site.address("index.html")
    extensions = bench.engine.chrome("return WebExtensionPolicy.getActiveExtensions().map(policy => policy.getURL('manifest.json'));")

    def go(here, there):
        """By the engine's own hand, as no page can go to most of these."""
        bench.engine.chrome("""
            const browser = [...Services.wm.getEnumerator("navigator:geckoview")].map(w => w.browser)
              .find(browser => browser?.currentURI.spec == args[0]);
            browser.fixupAndLoadURIString(args[1], { triggeringPrincipal: Services.scriptSecurityManager.getSystemPrincipal() });""",
                            here, there)

    def says(what):
        return what in bench.state()["tools"].get(tab, "")

    def tags():
        """The tags the inspector shows, without the labels after them, which come a little later."""
        lines = bench.tools("return toolsWindow() ? findAll('.tag-line').map(e => e.textContent) : [];")
        return {tag for line in lines for tag in re.findall(r"^<[^/][^>]*>", line)}

    bench.show("inspector")
    bench.see(".tag-line", "Words to inspect")
    own = tags()
    # No tab opens a chrome: or resource: address by itself (see ways_in)
    for address in ("about:config", "about:support", extensions[0], "view-source:" + page):
        go(page, address)
        bench.until("the tools to notice " + address, lambda: says("isPageOutOfReach=true"))
        time.sleep(1)
        shown = bench.tools("return findAll('.tag-line').map(e => e.textContent)")
        expect(not shown, "The tools show %s:" % address, shown)
        go(address, page)
        bench.until("the tools to go on", lambda: says("isPageOutOfReach=false"))
        bench.see(".tag-line", "Words to inspect")
    # Picking waits for a page that one can pick in
    bench.emulator.bench("show", "pick")
    bench.until("the bar over the page", lambda: bench.emulator.find("Cancel"))
    go(page, "about:support")
    bench.until("the bar to go", lambda: not bench.emulator.find("Cancel"))
    go("about:support", page)
    bench.until("the bar again", lambda: bench.emulator.find("Cancel"))
    bench.emulator.tap(*bench.page_spot("return document.getElementById('run')", address="index.html"))
    selected(bench, "Add")
    bench.until("the picker to end", lambda: not bench.is_picking())
    bench.close()

    # They don't open there
    go(page, "about:support")
    time.sleep(1)
    try:
        bench.emulator.bench("show", "inspector", tab=tab)
        raise Failed("The tools opened for about:support")
    except Failed as refused:
        expect("no page from the web" in str(refused), refused)
    expect(not bench.is_open(), "They opened all the same:", bench.state()["tools"])
    go("about:support", page)
    time.sleep(1)
    # When the page goes there while they open they wait, for as long as it takes, and can be closed again at once
    for closed in (True, False):
        bench.emulator.bench("show", "inspector", tab=tab)
        go(page, "about:support")
        bench.until("the tools to notice where they are", lambda: says("isPageOutOfReach=true"))
        time.sleep(1)
        # What they had read of the page before it went can still be there, behind RemBrowse's word on it
        expect(tags() <= own, "The tools show about:support:", tags() - own)
        if closed:
            bench.close()
            go("about:support", page)
            time.sleep(1)
    go("about:support", bench.site.address("plain.html"))
    bench.until("the tools to open", lambda: says("isReady=true"), 30)
    bench.see(".tag-line", "Another page")


TOOLS_PAGE = "chrome://devtools/content/framework/toolbox.xhtml"

# What a page can do to have the address args[0] opened, in a tab or in a frame
WAYS_OF_A_PAGE = {
    "its own address": "location.href = args[0];",
    "another page in its place": "location.replace(args[0]);",
    "a link": "add('a', { href: args[0] }).click();",
    "a link to a new tab": "add('a', { href: args[0], target: '_blank' }).click();",
    "a window": "window.open(args[0]);",
    "a window it knows nothing of": "window.open(args[0], '_blank', 'noopener');",
    "a window sent there later": "window.open('about:blank').location = args[0];",
    "a form": "add('form', { action: args[0] }).submit();",
    "a form to a new tab": "add('form', { action: args[0], method: 'post', target: '_blank' }).submit();",
    "a refresh": "add('meta', { httpEquiv: 'refresh', content: `0;url=${args[0]}` });",
    "a redirect": "location.href = `/to?${args[0]}`;",
    "a refresh by the server": "location.href = `/later?${args[0]}`;",
    "a page of its own making": """
        const script = `<script>location.href = ${JSON.stringify(args[0])}</script>`;
        location.href = URL.createObjectURL(new Blob([script], { type: 'text/html' }));""",
    "a frame": "add('iframe', { src: args[0] });",
    "a frame with a redirect": "add('iframe', { src: `/to?${args[0]}` });",
    "a frame of its own making": """
        add('iframe', { srcdoc: `<script>location.href = ${JSON.stringify(args[0])}</script>` });""",
    "an object": "add('object', { data: args[0] });",
    "an embedded file": "add('embed', { src: args[0], type: 'text/html' });",
}


class Door:
    """Looks whether the tools' page has opened somewhere, after something tried to open it."""

    def __init__(self, bench):
        self.bench = bench
        bench.begin()
        # The tools have been used, so that everything of theirs is loaded. This tab stays
        bench.open()
        bench.show("inspector")
        bench.close()
        bench.engine.chrome("Services.prefs.setBoolPref('dom.disable_open_during_load', false);")
        self.kept = {tab["id"] for tab in bench.state()["tabs"]}
        expect(not self.shown(), "Before anything was tried there is", self.shown())

    def shown(self):
        """The documents in tabs, and in the frames in them, that are the engine's own or have the system's rights."""
        return self.bench.engine.chrome("""
            return [...Services.wm.getEnumerator("navigator:geckoview")]
              .flatMap(w => [...w.document.querySelectorAll("browser")])
              .flatMap(browser => browser.browsingContext?.getAllBrowsingContextsInSubtree() ?? [])
              .map(context => context.currentWindowGlobal)
              .filter(Boolean)
              .map(page => [page.documentURI.spec, page.documentPrincipal.isSystemPrincipal])
              .filter(([address, isSystem]) => isSystem && address != "about:blank" ||
                /^(view-source:)*(chrome:|resource:|moz-src:|about:devtools)/i.test(address));""")

    def in_a_new_tab(self, way, address):
        """A page of the web that goes this way to the address."""
        self.bench.open("plain.html")
        try:
            self.bench.page("const add = (name, what) => document.body.appendChild(Object.assign(document.createElement(name), what));"
                            + way, address, address="plain.html")
        except Failed:
            pass  # Refused with an error, or the page was gone before it could answer

    def tidy_up(self):
        for tab in self.bench.state()["tabs"]:
            if tab["id"] not in self.kept:
                self.bench.emulator.bench("close-tab", tab=tab["id"])

    def end(self):
        """
        RemBrowse refuses the page even to the engine. Where it isn't asked, in a frame put beside
        a page here, the tools' page does open, and stays empty: nobody gives it an order.
        """
        address = TOOLS_PAGE + "?type=process"
        self.bench.open("plain.html")
        window = """
            const window = [...Services.wm.getEnumerator("navigator:geckoview")].find(w => w.browser?.currentURI.spec.endsWith("plain.html"));
            const open = browser => browser.fixupAndLoadURIString(args[0], { triggeringPrincipal: Services.scriptSecurityManager.getSystemPrincipal() });"""
        self.bench.engine.chrome(window + "open(window.browser); await sleep(2000);", address)
        expect(not self.shown(), "The engine opened the tools in a tab", self.shown())
        empty = self.bench.engine.chrome(window + """
            const browser = window.document.createXULElement("browser");
            browser.setAttribute("type", "content");
            browser.setAttribute("disableglobalhistory", "true");
            window.document.documentElement.append(browser);
            open(browser);
            await until("the page", () => browser.currentURI.spec == args[0] && browser.contentDocument.readyState == "complete");
            await sleep(3000);
            return { tools: !!browser.contentWindow.RemBrowse, text: browser.contentDocument.documentElement.textContent.trim() };""", address)
        expect(empty == {"tools": False, "text": ""}, "Without an order the page isn't empty:", empty)
        # So this would have been noticed before
        expect(self.shown() == [[address, True]], "The page is open, but was not seen:", self.shown())


@check
def ways_in(bench):
    """Neither an address, a link pressed by hand, another app nor an extension opens the tools' page, or another of the engine's."""
    door = Door(bench)
    for address in (TOOLS_PAGE, TOOLS_PAGE + "?type=process", TOOLS_PAGE.upper(), " " + TOOLS_PAGE, "view-source:" + TOOLS_PAGE,
                    "view-source: View-Source:" + TOOLS_PAGE, TOOLS_PAGE.replace("//", "///"), TOOLS_PAGE.replace("dev", "%64ev"),
                    TOOLS_PAGE.replace("dev", "\uFF44ev"), TOOLS_PAGE.replace("dev", "x@dev"),
                    "resource://devtools/client/main.js", "about:devtools-toolbox?type=process&id=0",
                    # Nor any other of the engine's own files
                    "chrome://geckoview/content/config.xhtml", "resource://gre/modules/AppConstants.sys.mjs",
                    "view-source:resource://gre/modules/AppConstants.sys.mjs"):
        bench.emulator.bench("open", address)
        time.sleep(1)
        expect(not door.shown(), "Typed, %s opened" % address, door.shown())
        door.tidy_up()
    for address in (TOOLS_PAGE, TOOLS_PAGE + "?type=process", TOOLS_PAGE.replace("dev", "x@dev")):
        bench.emulator.view(address)
        time.sleep(1)
        expect(not door.shown(), "From another app, %s opened" % address, door.shown())
        door.tidy_up()

    # A link in a page, pressed by hand
    for method in ("click", "middle-click"):
        bench.open("plain.html")
        x, y = bench.page_spot("return document.getElementById('tools')", address="plain.html")
        bench.emulator.bench(method, x=x, y=y)
        time.sleep(1)
        expect(not door.shown(), "A link opened the tools with a", method, door.shown())
        door.tidy_up()

    # An extension may ask for more than a page, but not for this
    bench.install({"background.js": """
        (async () => {
          const urls = ADDRESSES;
          browser.webRequest.onBeforeRequest.addListener(
            () => ({ redirectUrl: urls[0] }), { urls: ["*://localhost/frame.html?extension"] }, ["blocking"]);
          const said = [];
          for (const url of urls) {
            for (const [name, way] of Object.entries({
              create: () => browser.tabs.create({ url }),
              update: () => browser.tabs.update({ url }),
              popup: () => browser.browserAction.setPopup({ popup: url }),
              fetch: () => fetch(url) })) {
              try { await way(); said.push(name + " did it"); } catch (e) { said.push(name + ": " + e); }
            }
          }
          await fetch(SITE + "said?ways" + encodeURIComponent(JSON.stringify(said)));
        })();""".replace("ADDRESSES", json.dumps([TOOLS_PAGE, TOOLS_PAGE + "?type=process"])).replace("SITE", json.dumps(bench.site.address()))},
                  permissions=["tabs", "webRequest", "webRequestBlocking", "<all_urls>"],
                  browser_action={}, background={"scripts": ["background.js"]})
    said = json.loads(bench.said("ways"))
    expect(len(said) == 8 and not any("did it" in line for line in said), "An extension got through:", said)
    bench.emulator.bench("open", bench.site.address("frame.html?extension"))
    time.sleep(2)
    expect("/frame.html?extension" not in bench.site.asked, "The extension redirected nothing")
    expect(not door.shown(), "An extension opened the tools", door.shown())
    door.tidy_up()
    door.end()


@check
def ways_in_from_a_page(bench):
    """No page opens the tools' page, whichever way it goes there."""
    door = Door(bench)
    # Each way leads to an ordinary page, and not to the tools
    for number, (name, way) in enumerate(WAYS_OF_A_PAGE.items()):
        ordinary = "may-keep/way-%d/" % number
        door.in_a_new_tab(way, bench.site.address(ordinary + "frame.html"))
        bench.until("a page to open with " + name, lambda: any(path.startswith("/" + ordinary) for path in list(bench.site.asked)))
        door.tidy_up()
        door.in_a_new_tab(way, TOOLS_PAGE)
        time.sleep(1)
        expect(not door.shown(), "A page opened the tools with %s:" % name, door.shown())
        door.tidy_up()
    for address in (TOOLS_PAGE + "?type=process", TOOLS_PAGE.replace("dev", "x@dev"), "view-source:" + TOOLS_PAGE,
                    "resource://devtools/client/main.js", "about:devtools-toolbox?type=process&id=0",
                    "intent:%s#Intent;package=%s;S.browser_fallback_url=%s;end" % (TOOLS_PAGE, APP, TOOLS_PAGE)):
        door.in_a_new_tab("".join("try { %s } catch {}" % WAYS_OF_A_PAGE[name] for name in
                                  ("a frame", "a window", "a link to a new tab", "its own address")), address)
        time.sleep(1.5)
        expect(not door.shown(), "A page opened %s:" % address, door.shown())
        door.tidy_up()
    door.end()


@check
def pages_that_still_open(bench):
    """The engine's own files are refused in a tab, and with them none of the pages it has for people."""
    bench.begin()
    theirs = bench.install({"page.html": "<!doctype html><title>Theirs</title><p>Words of an extension"})
    for address, owner in {
        "about:config": "system", "about:support": "system", bench.site.address("paper.pdf"): "resource://pdf.js",
        "view-source:" + bench.site.address("plain.html"): bench.site.address()[:-1], theirs + "page.html": theirs[:-1],
        # RemBrowse's own page takes the place of one that can't be reached
        "http://localhost:1/": "null"
    }.items():
        bench.emulator.bench("open", address)
        bench.until("%s to open" % address, lambda: bench.engine.chrome("""
            return [...Services.wm.getEnumerator("navigator:geckoview")].map(w => w.browser).some(browser => {
              const page = browser?.browsingContext?.currentWindowGlobal;
              const { isSystemPrincipal, isNullPrincipal, originNoSuffix } = page?.documentPrincipal ?? {};
              const owner = isSystemPrincipal ? "system" : isNullPrincipal ? "null" : originNoSuffix;
              return browser?.currentURI.spec == args[0] && page && !page.isInitialDocument && owner == args[1];
            });""", address, owner))


@check
def what_extensions_see(bench):
    """To an extension that may see every tab, the tools are none: it can't list them, follow them or load them again."""
    bench.begin()
    bench.open()
    bench.install({"background.js": """
        const seen = [];
        for (const [name, event] of Object.entries({ created: browser.tabs.onCreated, updated: browser.tabs.onUpdated,
            removed: browser.tabs.onRemoved, went: browser.webNavigation.onCommitted })) {
          event.addListener((what, _, tab) => {
            seen.push([what.id ?? what.tabId ?? what, name, tab?.url ?? what.url]);
          });
        }
        browser.webRequest.onBeforeRequest.addListener(async ({ url }) => {
          const question = url.split("?")[1];
          const tabs = await browser.tabs.query({});
          if (question == "reload") {
            await Promise.all(tabs.map(tab => browser.tabs.reload(tab.id)));
          }
          const said = JSON.stringify({ tabs: tabs.map(tab => tab.id), seen });
          await fetch(new URL("/said?" + question + encodeURIComponent(said), url));
        }, { urls: ["*://localhost/ask*"] });
        fetch("%s");""" % bench.site.address("said?listening")},
                  permissions=["tabs", "webNavigation", "webRequest", "<all_urls>"], background={"scripts": ["background.js"]})

    def ask(question):
        """A request of the page's tells the extension to look."""
        bench.page("fetch(`/ask?${args[0]}`);", question)
        return json.loads(bench.said(question))

    bench.said("listening")
    known = ask("before")["tabs"]
    expect(known, "The extension sees no tab at all")
    bench.show("inspector")
    bench.see(".tag-line", "Words to inspect")
    bench.tools("toolsWindow().wasThere = true;")
    listed = ask("open")["tabs"]
    expect(listed == known, "The tools are a tab to an extension:", known, listed)
    ask("reload")
    bench.until("the page to be loaded again", lambda: any(what == "updated" for _, what, _ in ask("again-%d" % time.time())["seen"]))
    time.sleep(3)
    bench.see(".tag-line", "Words to inspect")
    expect(bench.tools("return toolsWindow().wasThere === true"), "The extension loaded the tools again")
    bench.close()
    others = [event for event in ask("closed")["seen"] if event[0] not in known]
    expect(not others, "An extension hears of the tools:", others)


@check
def workers_of_a_page(bench):
    """The workers of a page can be inspected, but not one that an extension's frame in it has."""
    bench.begin()
    bench.install({
        "content.js": "document.body.append(Object.assign(document.createElement('iframe'), { src: browser.runtime.getURL('frame.html') }));",
        "frame.html": "<!doctype html><script src='frame.js'></script>",
        "frame.js": "window.theirs = new Worker('theirs.js');",
        "theirs.js": "onmessage = () => {}; fetch('%s');" % bench.site.address("said?theirs")
    }, content_scripts=[{"matches": ["*://localhost/*"], "js": ["content.js"]}], web_accessible_resources=["frame.html"],
                  permissions=["<all_urls>"])
    bench.open()
    bench.said("theirs")
    bench.page("""
        window.workers = ["worker.js?own", URL.createObjectURL(new Blob(["onmessage = () => {}"])),
          "data:text/javascript,onmessage = () => {}"].map(address => new Worker(address));""")
    bench.show("debugger")
    found = []

    def finds_the_pages():
        found[:] = bench.tools("""
            const { targetCommand } = toolbox().commands;
            return targetCommand.getAllTargets([targetCommand.TYPES.WORKER]).map(target => target.url);""")
        return all(any(address.startswith(start) for address in found) for start in (bench.site.address("worker.js?own"), "blob:", "data:"))

    bench.until("the page's own workers", finds_the_pages)
    time.sleep(2)
    finds_the_pages()
    expect(len(found) == 3, "Not only the page's own workers:", found)


@check
def requests_for_another_tab(bench):
    """No request the tools' page can send reaches another tab, or gives the page a file of the device."""
    bench.begin()
    bench.open("index.html?another")
    bench.open("index.html?own")
    bench.show("inspector")
    said = bench.tools("""
        const { commands } = toolbox();
        const target = commands.targetCommand.targetFront;
        const { walker } = await target.getFront("inspector");
        const pictures = await commands.client.mainRoot.getFront("screenshot");
        const network = await commands.watcherFront.getNetworkParentActor();
        // A page, and the frame in it that is of the same site
        const pages = name => {
          const { browsingContext } = [...Services.wm.getEnumerator("navigator:geckoview")].map(w => w.browser)
            .find(browser => browser?.currentURI.spec.endsWith(name));
          const near = browsingContext.children.find(frame => frame.currentWindowGlobal.documentURI.spec.endsWith("?near"));
          return [browsingContext, near].map(({ id, currentWindowGlobal: page }) =>
            ({ id, inner: page.innerWindowId, outer: String(page.outerWindowId), address: page.documentURI.spec }));
        };
        const requests = {
          picture: async ({ id }) => !!(await pictures.capture({ browsingContextID: id, snapshotScale: 1, disableFlash: true })).data,
          parent: async ({ id }) => (await commands.watcherFront.getParentBrowsingContextID(id), true),
          script: async ({ inner, address }) =>
            (await commands.scriptCommand.execute("location.href", { innerWindowID: inner })).result == address,
          element: async ({ outer }) => !!(await walker.getNodeActorFromWindowID(outer)),
          frame: async ({ outer }) => (await target.switchToFrame({ windowId: outer }), true),
          file: async ({ address }) => (await network.override(address, "/etc/hosts"), true),
          folder: async () => (await network.setLocalModeMappings({ "firefox.localhost": "/etc" }), true),
        };
        const answers = {};
        for (const [name, ask] of Object.entries(requests)) {
          answers[name] = [];
          for (const page of [...pages("?own"), ...pages("?another")]) {
            answers[name].push(await ask(page).catch(() => false));
          }
        }
        return answers;""")
    expect(said == {name: [name not in ("file", "folder")] * 2 + [False] * 2
                    for name in ("picture", "parent", "script", "element", "frame", "file", "folder")},
           "For the page, its frame, another tab's page and that one's frame:", said)


@check
def scripts_without_an_address(bench):
    """The tools fetch the text of a script that is gone. Without an address, or with an app's, that is refused at once."""
    bench.begin()
    bench.open()
    bench.show("console")
    bench.engine.chrome("Services.console.reset();")
    for address in ("", "webpack:///words.js", "tel:5550100"):
        said = bench.page("""
            const { require } = ChromeUtils.importESModule("resource://devtools/shared/loader/Loader.sys.mjs");
            const { fetch } = require("resource://devtools/shared/DevToolsUtils.js");
            return fetch(args[0], { window }).then(() => "loaded", () => "refused");""", address, sandbox="system")
        expect(said == "refused", "For “%s” the answer is" % address, said)
    time.sleep(1)
    # Mozilla's own looks for it at file://, which the engine refuses, and the page's console blames the page for that
    blamed = bench.engine.chrome("return Services.console.getMessageArray().map(String).filter(text => text.includes('may not load'));")
    expect(not blamed, "The page's console says:", blamed)


@check
def nothing_listens(bench):
    """The tools open no socket, and their settings have no switch for one."""
    bench.begin()

    def listening():
        user = bench.emulator.shell("stat -c %%u /data/data/%s" % APP).strip()
        found = set()
        for line in bench.emulator.shell("cat /proc/net/tcp /proc/net/tcp6").splitlines():
            fields = line.split()
            if len(fields) > 7 and fields[3] == "0A" and fields[7] == user:
                found.add(int(fields[1].split(":")[1], 16))
        return found, set(re.findall(r"@?\S*(?:debugger|firefox)\S*", bench.emulator.shell("cat /proc/net/unix")))

    before = listening()
    expect(before[0] <= {Emulator.PORT}, "RemBrowse listens already:", before)
    bench.open()
    bench.key("F12")
    bench.ready()
    bench.until("the keyboard to be with the tools", lambda: bench.state()["keyboard"] == "tools")
    bench.key("F1")
    bench.see("#options-panel, .options-panel, #devtools-options, .options-vertical-pane")
    switches = bench.tools("""
        return findAll("[data-pref]").map(e => e.dataset.pref).concat(findAll("input, select").map(e => e.id)).filter(Boolean);""")
    expect(switches and not [name for name in switches if re.search(r"remote|chrome\.enabled|prompt|listen|port", name)],
           "The settings can open a socket:", switches)
    expect(listening() == before, "Something listens:", listening())


@check
def no_requests_of_their_own(bench):
    """Opening and using every tool asks the network for nothing but what the page asks for."""
    bench.begin(anew=True)
    bench.open()
    bench.engine.chrome("""
        globalThis.checkRequests = { seen: [], observe(subject) {
          const channel = subject.QueryInterface(Ci.nsIHttpChannel);
          this.seen.push(`${channel.URI.spec} for ${channel.loadInfo.loadingPrincipal?.spec ?? "nobody"} by ${channel.loadInfo.triggeringPrincipal?.spec || "the engine"}`);
        } };
        Services.obs.addObserver(globalThis.checkRequests, "http-on-opening-request");""")
    for tool in ("inspector", "console", "debugger", "style_editor", "storage", "accessibility", "application", "network"):
        bench.show(tool)
        time.sleep(3)
    bench.tap(".request-list-empty-notice button", "Reload")
    bench.see(".request-list-item", "data?first=1")
    bench.close()
    time.sleep(2)
    seen = bench.engine.chrome("""
        Services.obs.removeObserver(globalThis.checkRequests, "http-on-opening-request");
        return globalThis.checkRequests.seen;""")
    # An extension may be fetching something of its own just then, as uBlock Origin does with its lists. It
    # does so with its own rights, which the tools never have
    own = r"http://(localhost|127\.0\.0\.1):%d/|\S+ for (moz-extension://[^/]+/)\S* by \2" % Site.PORT
    other = [line for line in seen if not re.match(own, line)]
    expect(seen and not other, "Asked for:", other)


# Private pages


def search(emulator, words):
    """The files of RemBrowse, and those in the shared storage, that have one of the words in them."""
    found = []
    for folder in ("/data/data/" + APP, "/sdcard", "/data/local/tmp"):
        archive = emulator.raw("exec-out", "tar -cf - '%s' 2>/dev/null" % folder)
        with tarfile.open(fileobj=io.BytesIO(archive), mode="r|", ignore_zeros=True) as files:
            for file in files:
                content = files.extractfile(file).read() if file.isfile() else b""
                for word in words:
                    if word in file.name or word.encode() in content or word.encode("utf-16-le") in content:
                        found.append("%s in %s" % (word, file.name))
    return found


@check
def private_pages(bench):
    """Of a private page's tools nothing is on the disk or in an ordinary tab's tools; an ordinary page's console history is."""
    words = {False: ("ordinaryaddress", "ordinarytyped"), True: ("secretaddress", "secrettyped")}
    bench.begin()
    for private, (address, typed) in words.items():
        bench.open("index.html?" + address, private=private)
        bench.show("console")
        bench.focus(".jsterm-input-container")
        bench.type("window.%s=1" % typed)
        bench.key("ESCAPE")
        bench.key("ENTER")
        bench.see(".message.result")
        bench.show("debugger")
        bench.tap(".sources-list .node", "script.js")
        bench.see(".cm-line, .CodeMirror-line", "const sum = a + b")
        bench.tap(".cm-lineNumbers .cm-gutterElement, .CodeMirror-linenumber", "3")
        bench.see(".breakpoints-list .breakpoint")
        for tool in ("inspector", "network", "storage", "style_editor", "accessibility", "application"):
            bench.show(tool)
            time.sleep(2)
        # The site's service worker, which each of the two has for itself
        bench.see(".js-sw-container", "worker.js")
        workers = bench.text(".js-sw-container")
        expect(len(workers) == 1, "Tools of a tab that is %sprivate show" % ("" if private else "not "), workers)
        if private:
            tools = bench.tools("return findAll('.devtools-tab').map(tab => tab.id)")
            expect(not any("memory" in tool for tool in tools), "The memory tool writes to the disk, and is offered")
        bench.close()
        # What the tools fetch themselves, from a server that lets the browser keep everything
        bench.open("may-keep/%s/mapped.html" % address, private=private)
        bench.show("debugger")
        bench.tap(".sources-list .node", "may-keep/")
        bench.key("DPAD_RIGHT")
        bench.tap(".sources-list .node", "original.ts")
        bench.see(".cm-line, .CodeMirror-line", "const word: string")
        bench.close()

    # The private console's history isn't in the ordinary tab's
    bench.open("index.html?again")
    bench.show("console")
    bench.focus(".jsterm-input-container")
    seen = []
    for _ in range(3):
        bench.key("DPAD_UP")
        seen += bench.text(".jsterm-input-container")
    expect(any("ordinarytyped" in line for line in seen), "The console forgot its history:", seen)
    expect(not any("secrettyped" in line for line in seen), "The private history shows:", seen)
    bench.close()

    for tab in bench.state()["tabs"]:
        bench.emulator.bench("close-tab", tab=tab["id"])
    time.sleep(5)
    bench.end()
    # The engine's own log would tell, too
    log = bench.emulator.shell("logcat -d")
    bench.emulator.stop()
    found = search(bench.emulator, sum(words.values(), ()))
    expect(any(line.startswith("ordinarytyped") for line in found), "The search finds nothing at all:", found)
    expect(any(line.startswith("ordinaryaddress") and "cache2" in line for line in found), "No page is in the cache on the disk:", found)
    expect(not [line for line in found if line.startswith("secret")], "On the disk:", found)
    said = [line for line in log.splitlines() if any(word in line for word in words[True])]
    # GeckoView notes the address of every page, which only a debug build lets through (app/proguard-rules.pro)
    said = [line for line in said if " D GeckoSession: handleMessage GeckoView:" not in line]
    expect(not said, "In the log:", said[:5])


# Closing


@check
def closing_a_page(bench):
    """A tab that closes, or whose page dies, takes its tools with it, and they don't keep its page alive."""
    left = """
        const { require } = ChromeUtils.importESModule("resource://devtools/shared/loader/Loader.sys.mjs");
        const { DevToolsServer } = require("resource://devtools/server/devtools-server.js");
        const pages = (await ChromeUtils.requestProcInfo()).children.flatMap(child => child.windows)
          .map(window => window.documentURI.spec).filter(address => address.includes("index.html"));
        return { server: !!DevToolsServer.initialized, tools: !!toolsWindow(), pages };"""
    nothing = {"server": False, "tools": False, "pages": []}

    # While a script has stopped at a breakpoint: that must not hold the page
    bench.begin()
    tab = bench.open()
    bench.show("debugger")
    bench.tap(".sources-list .node", "script.js")
    bench.see(".cm-line, .CodeMirror-line", "const sum = a + b")
    bench.tap(".cm-lineNumbers .cm-gutterElement, .CodeMirror-linenumber", "3")
    bench.see(".breakpoints-list .breakpoint")
    bench.emulator.tap(*bench.page_spot("return document.getElementById('run')"))
    bench.see(".why-paused", "breakpoint")
    bench.emulator.bench("close-tab", tab=tab)
    expect(tab not in bench.state()["tools"], "The tools are still there")
    bench.until("the page to go", lambda: bench.engine.chrome(left) == nothing, 20)

    # Closing the tools alone lets a stopped script go on
    bench.open()
    bench.show("debugger")
    bench.see(".breakpoints-list .breakpoint")
    bench.emulator.tap(*bench.page_spot("return document.getElementById('run')"))
    bench.see(".why-paused", "breakpoint")
    bench.close()
    bench.until("the page to go on", lambda: bench.page("return document.getElementById('sum').textContent") == "2 + 3 = 5")

    # The page's process dies
    bench.show("inspector")
    tab = bench.tab()
    pid = bench.engine.chrome("""
        const browser = [...Services.wm.getEnumerator("navigator:geckoview")].map(w => w.browser)
          .find(browser => browser?.currentURI.spec.includes("index.html"));
        return browser.browsingContext.currentWindowGlobal.osPid;""")
    bench.emulator.shell("kill -9 %d" % pid)
    bench.until("the tools to go", lambda: tab not in bench.state()["tools"])
    bench.until("their window to go", lambda: not bench.engine.chrome("return !!toolsWindow()"))


@check
def closing_while_they_open(bench):
    """Tools closed right after the order, or with their tab, end at once, whatever they were doing, and nothing of them stays."""
    bench.begin(anew=True)
    bench.note_windows()
    # The scripts need some window to run in
    bench.open("plain.html")
    tools = "inspector", "console", "debugger", "network", "style_editor", "storage"
    for number, millis in enumerate((0, 50, 150, 400, 900, 1800)):
        for way in ("close_tab_after", "close_tools_after"):
            tab = bench.open("index.html?closing", private=number % 2 == 1)
            bench.emulator.bench("show", tools[number], tab=tab, **{way: millis})
            # Not the 30 s that RemBrowse gives them at most
            bench.until("the tools to go (%s %d)" % (way, millis), lambda: tab not in bench.state()["tools"], 8)
            bench.until("their window to go (%s %d)" % (way, millis), lambda: not bench.engine.chrome("return !!toolsWindow()"), 8)
            if way == "close_tools_after":
                # The page is free again, for new tools too
                bench.show(tools[number], tab=tab)
                bench.close(tab)
                bench.emulator.bench("close-tab", tab=tab)
    left = bench.settle(20)["windows"]
    expect(not left, "Windows are still there:", left)


@check
def memory_after_twenty_rounds(bench):
    """Opening and closing the tools again and again leaves the memory where it was after the first time."""
    tools = "inspector", "console", "debugger", "network", "style_editor", "storage", "accessibility", "application"
    bench.begin(anew=True)
    bench.note_windows()
    bench.open()

    figures = []
    for cycle in range(4):
        for tool in tools:
            bench.show(tool)
            # To say later which one is still there, without keeping it there
            bench.tools("""
                const seen = (Cu.getGlobalForObject(Services).toolsSeen ??= []);
                seen.push([args[0], Cu.getWeakReference(toolsWindow())]);""", "%s, round %d" % (tool, cycle + 1))
            bench.close()
        # Closed again before they are open
        bench.emulator.bench("show", "inspector", tab=bench.tab(), close_tools_after=cycle * 150)
        bench.close()
        figures.append(bench.settle(40))
        print("        after %2d: %s" % ((cycle + 1) * (len(tools) + 1), figures[-1]), flush=True)
    left = bench.tools("return Cu.getGlobalForObject(Services).toolsSeen.filter(([, window]) => window.get()).map(([name]) => name);")
    expect(not left and not figures[-1]["windows"] and not figures[-1]["ghosts"], "Windows of the tools are still there:", left, figures[-1])
    # The code of each tool stays from its first time on, which every figure has in it; the first can have
    # more that goes later. A window kept is some 9 MB, so one tool that kept its own would show as 18 at least
    for where in ("main", "others"):
        expect(figures[-1][where] - min(figure[where] for figure in figures[:-1]) < 12, "The memory grows")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--apk")
    parser.add_argument("--keep", action="store_true")
    parser.add_argument("checks", nargs="*", metavar="check", help=", ".join(CHECKS))
    options = parser.parse_args()
    unknown = set(options.checks) - set(CHECKS)
    if unknown:
        parser.error("No such check: " + ", ".join(sorted(unknown)))
    apks = sorted(glob.glob(os.path.join(HERE, "../../app/build/outputs/apk/debug/*x86_64*.apk")))
    emulator = Emulator()
    if not options.keep:
        apk = options.apk or (apks and apks[-1])
        if not apk:
            parser.error("Build the debug app first, or name one with --apk")
        emulator.install(apk)
    bench = Bench(emulator, Site(emulator))
    pictures = tempfile.mkdtemp(prefix="check-devtools-")
    failed = []
    try:
        for name in options.checks or CHECKS:
            begun = time.time()
            try:
                CHECKS[name](bench)
                print("ok      %s (%d s)" % (name, time.time() - begun), flush=True)
            except Failed as problem:
                failed.append(name)
                emulator.picture(os.path.join(pictures, name + ".png"))
                bench.end()
                print("FAILED  %s: %s" % (name, str(problem).split("\n")[0]), flush=True)
    finally:
        if options.keep:
            emulator.animations(emulator.animations_before)
        else:
            emulator.leave()
    print("%d of %d failed; pictures in %s" % (len(failed), len(options.checks or CHECKS), pictures) if failed
          else "All %d passed" % len(options.checks or CHECKS))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
