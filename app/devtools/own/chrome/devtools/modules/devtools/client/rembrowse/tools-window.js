/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// RemBrowse's end of a tools window: opens the tools for the page the app chose, does what the app
// asks of them and tells it what it needs to know. Both go over the event dispatcher of the
// window's own GeckoSession, which nothing from the web can reach and which ends with the window.
// The other end is engine/GeckoDevTools.kt.

const {
  applyDefaults,
  choosePanes,
  setTheme,
} = require("resource://devtools/client/rembrowse/settings.js");
const { MemoryStorage } = require("resource://devtools/client/rembrowse/memory-storage.js");
const asyncStorage = require("resource://devtools/shared/async-storage.js");
const { EYEDROPPER } = require("resource://devtools/shared/picker-constants.js");

const { isPageFromTheWeb } = ChromeUtils.importESModule(
  "resource://devtools/server/actors/watcher/browsing-context-helpers.sys.mjs"
);

const DO = "RemBrowse:Tools:Do";
const EVENT = "RemBrowse:Tools:Event";
const SAVE = "RemBrowse:Tools:Save";

/** How much of a file goes to the app at once. */
const CHUNK = 256 * 1024;

const INSPECT = "browser-context-menu";

/** The accessibility tool's own picker, beside those in devtools/shared/picker-constants.js. */
const ACCESSIBLE = "ACCESSIBLE";

/** The tools window the user last touched, clicked or typed in. */
let inUse = null;

class ToolsWindow {
  #app;
  #order;
  #input;
  #toolbox;
  #page;
  /** Whether the page is one from the web, and the wait for the first that is. */
  #web = null;
  #firstFromTheWeb = Promise.withResolvers();
  #isOpening = false;
  #pickers = new Set();
  #ended = false;

  constructor(window, app, order) {
    this.window = window;
    this.#app = app;
    this.#order = order;
    this.#toolbox = Promise.withResolvers();
    // Whoever waits for the tools is told below that they won't come
    this.#toolbox.promise.catch(() => {});
    this.isPrivate = window.browsingContext.usePrivateBrowsing;
    /** Whether a finger pressed last, which stays on nothing: what shows under a mouse has to go by itself. */
    this.byFinger = false;
    /** The menus and panels open over the tools, in that order, with what closes each. */
    this.popups = new Map();
    /** Where the panels keep what they note for the next time: the console's history, breakpoints. */
    this.storage = this.isPrivate ? new MemoryStorage() : asyncStorage;
  }

  async open() {
    const window = this.window;
    window.addEventListener("unload", this.#onUnload, { once: true });
    this.#app.registerListener(this, [DO]);
    this.#keepZoom();
    try {
      applyDefaults();
      setTheme(this.#order.dark);
      Services.scriptloader.loadSubScript(
        "chrome://devtools/content/shared/theme-switching.js",
        window
      );
      // Events of every panel pass here first, whatever frame they are for
      this.#input = window.docShell.chromeEventHandler;
      this.#input.addEventListener("pointerdown", this.#onInput, true);
      this.#input.addEventListener("keydown", this.#onInput, true);
      this.#watchPage(this.#findPage());
      // On any other page the tools would hang half open, waiting for one they can show
      await this.#firstFromTheWeb.promise;
      if (this.#ended) {
        return;
      }
      this.#isOpening = true;
      const toolbox = await this.#showToolbox();
      if (!toolbox) {
        this.#end("closed");
        return;
      }
      toolbox.once("destroyed", () => this.#end("closed"));
      toolbox.on("picker-started", () => this.picking(ACCESSIBLE, true));
      toolbox.on("picker-stopped", () => this.picking(ACCESSIBLE, false));
      this.#toolbox.resolve(toolbox);
      this.#tell("ready");
      if (this.#order.pick) {
        this.#pick(toolbox);
      }
    } catch (e) {
      // The page may have gone while the tools were opening. Of a private one nothing goes to the log
      console.error("The developer tools didn't open", this.isPrivate ? "" : e);
      this.#end("failed");
    }
  }

  /**
   * Keeps the engine from zooming the window as it zooms a page for a phone's screen: when its size
   * and the screen's density changed at once, it showed the tools as before, but every press landed
   * elsewhere.
   */
  #keepZoom() {
    const { document } = this.window;
    const viewport = document.createElementNS("http://www.w3.org/1999/xhtml", "meta");
    viewport.setAttribute("name", "viewport");
    viewport.setAttribute(
      "content",
      "width=device-width, minimum-scale=1, maximum-scale=1, user-scalable=no"
    );
    document.querySelector("linkset").append(viewport);
  }

  /** The `<browser>` of the tab the app chose. */
  #findPage() {
    const target = Services.ww.getWindowByName(this.#order.page);
    const own = this.window.browsingContext.topChromeWindow;
    if (!target?.browser || target === own) {
      throw new Error("The page is gone");
    }
    // The tools of a private tab keep nothing, and those of another tab do
    if (target.browser.browsingContext.usePrivateBrowsing !== this.isPrivate) {
      throw new Error("The page and its tools are not both private");
    }
    return target.browser;
  }

  async #showToolbox() {
    const { connectTo } = require("resource://devtools/client/rembrowse/server.js");
    const { gDevTools } = require("resource://devtools/client/framework/devtools.js");
    const { Toolbox } = require("resource://devtools/client/framework/toolbox.js");
    const window = this.window;
    const { tool, inspect } = this.#order;
    const [commands, pressed] = await Promise.all([
      connectTo(this.#page),
      inspect ? pressedElement(this.#page) : null,
    ]);
    if (this.#ended) {
      await commands.destroy();
      return null;
    }
    choosePanes(window);
    return gDevTools.showToolbox(commands, {
      toolId: inspect ? "inspector" : tool,
      toolOptions: pressed
        ? {
            defaultStartupNodeDomReference: pressed,
            defaultStartupNodeSelectionReason: INSPECT,
          }
        : undefined,
      hostType: Toolbox.HostType.PAGE,
      hostOptions: { customIframe: window.browsingContext.embedderElement },
    });
  }

  /** Follows the tab to know when it leaves the web: there the tools have nothing to show. */
  #watchPage(browser) {
    this.#page = browser;
    browser.addProgressListener(this, Ci.nsIWebProgress.NOTIFY_LOCATION);
    this.onLocationChange(browser.webProgress);
  }

  QueryInterface = ChromeUtils.generateQI([
    "nsIWebProgressListener",
    "nsISupportsWeakReference",
  ]);

  onLocationChange(webProgress) {
    if (!webProgress.isTopLevel) {
      return;
    }
    const web = isPageFromTheWeb(
      this.#page.browsingContext.currentWindowGlobal
    );
    if (web !== this.#web) {
      this.#web = web;
      this.#tell("page", { web });
    }
    if (web) {
      this.#firstFromTheWeb.resolve();
    }
  }

  /** What the app asks for, over the dispatcher. */
  onEvent(event, data, callback) {
    this.#do(data).then(
      answer => callback?.onSuccess(answer !== false),
      error => callback?.onError(String(error))
    );
  }

  async #do({ what, tool, dark }) {
    if (what == "theme") {
      setTheme(dark);
      return true;
    }
    if (what == "close") {
      await this.#close();
      return true;
    }
    if (what == "close-popup") {
      const [close] = [...this.popups.values()].slice(-1);
      close?.();
      return !!close;
    }
    const toolbox = await this.#toolbox.promise;
    switch (what) {
      case "inspect":
        await this.#inspect(toolbox);
        break;
      case "pick":
        await this.#pick(toolbox);
        break;
      case "stop-picking":
        // Not one after the other: each waits for the page to let go, and one that hangs doesn't
        await Promise.all([
          toolbox.nodePicker.stop({ canceled: true }),
          toolbox.getPanel("inspector")?.hideEyeDropper(),
          toolbox.getPanel("accessibility")?.cancelPicker(),
        ]);
        break;
      case "tool":
        await toolbox.selectTool(tool);
        break;
      default:
        throw new Error(`Unknown: ${what}`);
    }
    return true;
  }

  /** The app closes this window at the answer, so it waits until the tools have let go of all. */
  async #close() {
    if (!this.#isOpening) {
      this.#end("closed");
      return;
    }
    let toolbox;
    try {
      toolbox = await this.#toolbox.promise;
    } catch (e) {
      // They ended by themselves meanwhile, with the page
      return;
    }
    if (toolbox.isDestroying()) {
      await toolbox.once("destroyed");
    } else {
      await toolbox.destroy();
    }
  }

  async #inspect(toolbox) {
    const pressed = await pressedElement(this.#page);
    const inspector = await toolbox.selectTool("inspector", INSPECT);
    const node =
      pressed &&
      (await inspector.inspectorFront.getNodeActorFromContentDomReference(
        pressed
      ));
    if (node) {
      await inspector.selection.setNodeFront(node, { reason: INSPECT });
    }
  }

  #pick(toolbox) {
    return toolbox.nodePicker.start(false);
  }

  #onInput = event => {
    inUse = this;
    this.byFinger = event.pointerType == "touch";
  };

  #onUnload = () => {
    this.#end("closed");
  };

  /** The tools are gone, whoever ended them: nothing of the page may stay referenced here. */
  #end(what) {
    if (this.#ended) {
      return;
    }
    this.#ended = true;
    this.#firstFromTheWeb.resolve();
    this.#toolbox.reject(new Error("The tools are closed"));
    this.window.removeEventListener("unload", this.#onUnload);
    this.#input?.removeEventListener("pointerdown", this.#onInput, true);
    this.#input?.removeEventListener("keydown", this.#onInput, true);
    this.#app.unregisterListener(this, [DO]);
    try {
      this.#page?.removeProgressListener(this);
    } catch (e) {
      // Its window went first
    }
    this.#page = this.#input = null;
    this.popups.clear();
    if (inUse === this) {
      inUse = null;
    }
    this.#tell(what);
  }

  #tell(what, data = {}) {
    this.#app.dispatch(EVENT, { what, ...data });
  }

  /** The user has tapped a line to type in it, and the engine doesn't know. */
  showKeyboard() {
    this.#tell("typing");
  }

  /** The tools want to be seen: a breakpoint was reached, say. */
  raise() {
    this.#tell("raise");
  }

  /**
   * The next click or tap on the page chooses something, or not any more. One picker switches the
   * others off when it starts, so the app is told only what is new after both.
   *
   * @param {string} kind
   * @param {boolean} on
   */
  picking(kind, on) {
    const chosen = () =>
      [this.#pickers.size > 0, this.#pickers.has(EYEDROPPER)];
    const before = chosen();
    this.#pickers[on ? "add" : "delete"](kind);
    const [now, colour] = chosen();
    if (now !== before[0] || colour !== before[1]) {
      this.#tell("picking", { on: now, colour });
    }
  }

  /** Opens an address from the page or the tools' help in a tab beside the page's. */
  openLink(address) {
    this.#tell("link", { address: String(address) });
  }

  /**
   * Hands a file to the app, which puts it into Downloads.
   *
   * @param {string} name
   * @param {Uint8Array} bytes
   */
  async save(name, bytes) {
    const id = Services.uuid.generateUUID().toString();
    let at = 0;
    do {
      const chunk = bytes.slice(at, at + CHUNK);
      at += CHUNK;
      await this.#app.sendRequestForResult(SAVE, {
        id,
        name,
        size: bytes.length,
        bytes: chunk,
        last: at >= bytes.length,
      });
    } while (at < bytes.length);
  }
}

/**
 * The element the user right-clicked or long-pressed last in the page, in whichever of its frames
 * and shadow trees. The engine's own handler of that event notes it in each frame
 * (actors/ContentDelegateChild.sys.mjs).
 *
 * @param {XULElement} browser
 * @returns {Promise<object|null>} what the inspector finds it by
 */
async function pressedElement(browser) {
  const answers = await Promise.all(
    browser.browsingContext
      .getAllBrowsingContextsInSubtree()
      .map(async frame => {
        try {
          return await frame.currentWindowGlobal
            .getActor("ContentDelegate")
            .sendQuery("RemBrowse:PressedElement");
        } catch (e) {
          // The frame has just gone, or shows something the engine has no such handler in
          return null;
        }
      })
  );
  const last = answers
    .filter(answer => answer)
    .reduce((a, b) => (a && a.time > b.time ? a : b), null);
  return last?.reference ?? null;
}

exports.ToolsWindow = ToolsWindow;

/**
 * Where a link the user chose in the tools belongs. The code that opens links serves all tools
 * windows and isn't told which one asked; a link is always opened on a click or key, and that has
 * passed by here before.
 */
exports.toolsInUse = () => inUse;

/** The tools window that `window` belongs to: the tools' page itself or a panel in it. */
exports.toolsOf = function (window) {
  while (!window.RemBrowse && window.parent !== window) {
    window = window.parent;
  }
  return window.RemBrowse;
};
