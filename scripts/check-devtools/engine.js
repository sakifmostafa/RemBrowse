// Helpers for the scripts of check.py, put before each of them. They run in the engine, not in a page.

const sleep = millis => new Promise(resolve => setTimeout(resolve, millis));

async function until(what, test, millis = 10000) {
  const end = Date.now() + millis;
  for (;;) {
    let error = "";
    try {
      const result = await test();
      if (result) {
        return result;
      }
    } catch (e) {
      error = `: ${e}`;
    }
    if (Date.now() > end) {
      throw new Error(`Waited in vain for ${what}${error}`);
    }
    await sleep(50);
  }
}

/** The page of the tools that were opened last. */
function toolsWindow() {
  const windows = [...Services.wm.getEnumerator("navigator:geckoview")].map(
    w => w.browser?.browsingContext?.window
  );
  return windows.filter(w => w?.RemBrowse).at(-1) ?? null;
}

function toolbox() {
  const { require } = ChromeUtils.importESModule(
    "resource://devtools/shared/loader/Loader.sys.mjs"
  );
  const { gDevTools } = require("resource://devtools/client/framework/devtools.js");
  return gDevTools.getToolboxes().at(-1);
}

/** The documents of the tools: their window's and those of the panels, with the frames in them. */
function* documents(window = toolsWindow()) {
  yield window.document;
  for (const frame of window.document.querySelectorAll("iframe, browser")) {
    if (frame.contentWindow && frame.getClientRects().length) {
      yield* documents(frame.contentWindow);
    }
  }
}

function isVisible(element) {
  const rect = element.getBoundingClientRect();
  return (
    rect.width > 0 &&
    rect.height > 0 &&
    element.checkVisibility({ visibilityProperty: true, opacityProperty: true })
  );
}

/** What is on screen and matches `selector`, with `text` in it. */
function findAll(selector, text = "") {
  const found = [];
  for (const document of documents()) {
    for (const element of document.querySelectorAll(selector)) {
      const content = element.textContent || element.value || "";
      if (isVisible(element) && content.includes(text)) {
        found.push(element);
      }
    }
  }
  return found;
}

const find = (selector, text) => findAll(selector, text)[0];

/** Whether a press in the middle of an element reaches it, and not something that covers it or cuts it off. */
function isOnTop(element) {
  const { left, top, width, height } = element.getBoundingClientRect();
  let x = left + width / 2;
  let y = top + height / 2;
  for (;;) {
    const { document } = element.ownerDocument.defaultView;
    const hit = document.elementFromPoint(x, y);
    if (!hit || !(element.contains(hit) || hit.contains(element))) {
      return false;
    }
    if (document === toolsWindow().document) {
      return true;
    }
    // The frame the document is in may be covered, too
    element = document.defaultView.browsingContext.embedderElement;
    const frame = element.getBoundingClientRect();
    x += frame.left + element.clientLeft;
    y += frame.top + element.clientTop;
  }
}

/** Where the middle of an element is in the tools' window, in the screen's pixels. */
function place(element) {
  const window = element.ownerDocument.defaultView;
  const top = toolsWindow();
  const { left, top: above, width, height } = element.getBoundingClientRect();
  const scale = window.devicePixelRatio;
  return {
    x: Math.round((left + width / 2 + window.mozInnerScreenX) * scale - top.mozInnerScreenX * top.devicePixelRatio),
    y: Math.round((above + height / 2 + window.mozInnerScreenY) * scale - top.mozInnerScreenY * top.devicePixelRatio),
    width: width * scale,
    height: height * scale,
  };
}
