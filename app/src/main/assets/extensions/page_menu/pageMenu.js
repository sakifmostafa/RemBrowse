/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global browser */

// The app's end of the channel (the session's WebExtensionController.setMessageDelegate).
const NATIVE_APP = "rembrowse_page_menu";

// GeckoView shows nothing for a right click on a page's background or text: it reports links,
// pictures and media to the app itself, and nothing else. So the page's own menu (Back, Reload
// and so on) is asked for here, for a right click that nobody else took:
// - not the page, which shows a menu of its own by cancelling the event;
// - not GeckoView, which cancels it when it reports a link or picture, or shows the selection
//   toolbar for selected text.
// Both answer while the event is still being dispatched, so it is looked at once that is over.
// It is heard before the page hears it, as a page, or the reader view, may keep it to itself.
// A long press on a touchscreen ("touch") selects text instead, as on any Android browser.
function isEditable(event) {
  const target = event.composedPath()[0];
  if (!target || target.nodeType !== Node.ELEMENT_NODE) {
    return false;
  }
  return target.isContentEditable || !!target.closest("input, textarea, select");
}

window.addEventListener("contextmenu", event => {
  if (!event.isTrusted) {
    return;
  }
  if (event.pointerType && event.pointerType !== "mouse") {
    return;
  }
  if (isEditable(event)) {
    return;
  }
  setTimeout(() => {
    if (event.defaultPrevented) {
      return;
    }
    browser.runtime.sendNativeMessage(NATIVE_APP, { type: "pageMenu" }).catch(() => {});
  }, 0);
}, { capture: true });

// A Ctrl+click or a middle click on a link opens it in a new tab in the background, and with
// Shift as well in a new tab in front, as on a desktop. GeckoView does nothing with such a
// click: Gecko leaves it to the browser, and desktop Firefox opens the tab from its own front
// end, which GeckoView does not have. So it is asked for here, for a click the page left alone.
// A page that handles the click itself (a web app's own Ctrl+click) cancels it, and keeps it.
// The listeners capture, so a page that only stops the click from bubbling (a table row with
// its own click handler) still gets the tab, as in Firefox. The
// link can be inside a shadow root, a closed one too (see fullPath).
const XLINK_NS = "http://www.w3.org/1999/xlink";

// The path of an event from the innermost node out. composedPath leaves out what is in a closed
// shadow root, as RemBrowse's reader is; Gecko says separately where the event began.
function fullPath(event) {
  const path = event.composedPath();
  const inner = [];
  let node = event.explicitOriginalTarget;
  while (node && node !== path[0]) {
    inner.push(node);
    node = node.parentNode || node.host;
  }
  return node ? [...inner, ...path] : path;
}

// The link the click landed on, inside a shadow tree too. Found while the event is being
// dispatched: its path is gone once that is over.
function clickedLink(event) {
  for (const node of fullPath(event)) {
    if (node.nodeType === Node.ELEMENT_NODE && node.matches("a[*|href], area[href]")) {
      return node;
    }
  }
  return null;
}

// The link's address as it is now (a page may rewrite it while the click is handled). An HTML
// link resolves it itself, in the page's own encoding; an SVG link's href is not a string.
function linkAddress(link) {
  if (typeof link.href === "string") {
    return link.href;
  }
  const href = link.getAttribute("href") ?? link.getAttributeNS(XLINK_NS, "href");
  if (href === null) {
    return null;
  }
  try {
    return new URL(href, link.baseURI).href;
  } catch (e) {
    return null;
  }
}

function openInNewTab(event) {
  if (!event.isTrusted) {
    return;
  }
  const link = clickedLink(event);
  if (!link) {
    return;
  }
  const foreground = event.shiftKey;
  setTimeout(() => {
    if (event.defaultPrevented) {
      return;
    }
    const url = linkAddress(link);
    // Only web pages: not script, and not data:, file: or the browser's own pages
    if (!url || !/^https?:/i.test(url)) {
      return;
    }
    browser.runtime.sendNativeMessage(NATIVE_APP, { type: "openLink", url, foreground }).catch(() => {});
  }, 0);
}

// Alt+click is left alone: on a desktop it saves the link instead
window.addEventListener("click", event => {
  if (event.button === 0 && event.ctrlKey && !event.altKey) {
    openInNewTab(event);
  }
}, { capture: true });

window.addEventListener("auxclick", event => {
  if (event.button === 1 && !event.altKey) {
    openInNewTab(event);
  }
}, { capture: true });

// A plain click (or Enter) on a link to another host is told as it happens. In a web panel such a
// link opens in a tab, while a site that goes to another one itself, to sign the user in, stays;
// what the engine says of a load doesn't tell the two apart. It is told at once, before the page
// hears of the click, as the load may begin right after it. Whether this is a panel isn't known
// here: the app forgets the word where it has no use for it.
window.addEventListener("click", event => {
  if (!event.isTrusted || event.button !== 0 || event.ctrlKey || event.shiftKey || event.altKey || event.metaKey) {
    return;
  }
  const link = clickedLink(event);
  const url = link && linkAddress(link);
  if (!url || !/^https?:/i.test(url) || new URL(url).host === location.host) {
    return;
  }
  browser.runtime.sendNativeMessage(NATIVE_APP, { type: "linkClick", url }).catch(() => {});
}, { capture: true });

// A page's own button for copying a picture (navigator.clipboard.write with a PNG, as in an
// image viewer's Copy button) fails in GeckoView: Android's clipboard takes a picture only as a
// content: address, and GeckoView's clipboard handles text, HTML and web custom formats only, so
// the engine refuses the write. So a write with a PNG is taken over here: the picture is sent to
// the app, which puts it on the clipboard as its own Copy image does, and the page's promise
// settles with the app's answer, so the site shows its own message for it. A write with text as
// well copies the picture alone. Every other write goes to the engine unchanged.
// As in the real API, only a write the user has just asked for (a click or a key press a moment
// ago) may change the clipboard; otherwise any page could replace what the user copied. That is
// checked as the page calls, and the copy starts here and then, so nothing the page is handed
// can start another. One picture is copied at a time: each can be large.
const PNG = "image/png";

// The largest picture sent to the app, which refuses bigger ones too
const MAX_IMAGE_BYTES = 20 * 1024 * 1024;

// The page's own objects. Everywhere else the script sees the page through Xrays: the real
// properties and methods, whatever the page has changed.
const page = window.wrappedJSObject;

// Taken now, before the page's scripts run: a page that replaces its Promise or DOMException
// later must not be handed what settles the copy
const PagePromise = page.Promise;
const PageDOMException = page.DOMException;

const NO_ACTIVATION = ["NotAllowedError", "Clipboard write was blocked due to lack of user activation."];
const STILL_COPYING = ["NotAllowedError", "A picture is still being copied."];
const NOT_COPIED = ["DataError", "The picture could not be copied."];

// The first item with a PNG among those written, or null: then the write is the engine's, which
// also says what is wrong with anything that isn't a list of items.
function pngItem(items) {
  try {
    for (let i = 0; i < items.length; i++) {
      const types = items[i] && items[i].types;
      for (let j = 0; types && j < types.length; j++) {
        if (types[j] === PNG) {
          return items[i];
        }
      }
    }
  } catch (e) {
    // Not a list of items: the engine says what is wrong with it
  }
  return null;
}

// The picture's bytes in base64, read without the page's help
function base64Of(blob) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result.slice(reader.result.indexOf(",") + 1));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

let copying = false;

async function copyPng(item) {
  copying = true;
  try {
    const blob = await item.getType(PNG);
    if (!(blob.size > 0) || blob.size > MAX_IMAGE_BYTES) {
      throw NOT_COPIED;
    }
    const data = await base64Of(blob);
    const copied = await browser.runtime.sendNativeMessage(NATIVE_APP, { type: "copyImage", data });
    if (copied !== true) {
      throw NOT_COPIED;
    }
  } finally {
    copying = false;
  }
}

// A promise of the page's own (it can't use one of the script's) that settles as [done] does.
// It only passes on the outcome: calling what it is given again changes nothing.
function pagePromise(done) {
  return new PagePromise(exportFunction((resolve, reject) => {
    done.then(
      () => resolve(),
      error => {
        const [name, message] = error === NO_ACTIVATION || error === STILL_COPYING ? error : NOT_COPIED;
        reject(new PageDOMException(message, name));
      }
    );
  }, page));
}

function wrapClipboardWrite() {
  // Only a secure page (https, or a local one) has a clipboard
  if (!window.Clipboard || !page.Clipboard) {
    return;
  }
  // The engine's own method, through the Xray: never one the page put there, nor the one an
  // earlier copy of this script left on a page open while RemBrowse updated it (that one no
  // longer works)
  const engineWrite = window.Clipboard.prototype.write;
  exportFunction(function write(...args) {
    // Only for this page's own clipboard: the engine answers a call on anything else
    const item = this === window.navigator.clipboard ? pngItem(args[0]) : null;
    if (!item) {
      return Reflect.apply(engineWrite, this, args);
    }
    const activation = window.navigator.userActivation;
    if (!activation || !activation.isActive) {
      return pagePromise(Promise.reject(NO_ACTIVATION));
    }
    if (copying) {
      return pagePromise(Promise.reject(STILL_COPYING));
    }
    return pagePromise(copyPng(item));
  }, page.Clipboard.prototype, { defineAs: "write" });
}

wrapClipboardWrite();

// The icons the page names for itself in its <head> (<link rel="icon">, "shortcut icon",
// "apple-touch-icon"), for the app, which shows one of them as the site's icon on the tab rail,
// the pinned sites and in lists, and tries the site's /favicon.ico only after them: many sites
// keep their icon somewhere else, and some have no /favicon.ico at all. The app fetches the icon
// itself, without the page's cookies, and only from addresses it allows.
// Only the top page's icons are sent (a frame's belong to another site), once the document is
// parsed and again when the page changes them (a web app marking unread messages on its icon),
// at most once a second and only when they changed. A page that names none sends nothing.
const ICON_RELS = ["icon", "apple-touch-icon", "apple-touch-icon-precomposed"];
const MAX_ICONS = 16;
const MAX_ICON_ADDRESS = 1024;
const ICON_WAIT_MS = 1000;

function declaredIcons() {
  const icons = [];
  for (const link of document.querySelectorAll("link[rel][href]")) {
    const rels = (link.getAttribute("rel") || "").toLowerCase().split(/\s+/);
    const found = ICON_RELS.find(rel => rels.includes(rel));
    // An icon for another colour scheme or screen than this one (media="(prefers-color-scheme: dark)")
    const media = link.getAttribute("media");
    if (found && media && !window.matchMedia(media).matches) {
      continue;
    }
    // The address as the page resolves it: absolute, against the page's base. An empty href
    // would resolve to the page itself.
    const href = link.getAttribute("href").trim() ? link.href : null;
    if (!found || typeof href !== "string" || !/^https?:/i.test(href) || href.length > MAX_ICON_ADDRESS) {
      continue;
    }
    icons.push({
      rel: found === "icon" ? "icon" : "apple-touch-icon",
      href,
      sizes: (link.getAttribute("sizes") || "").slice(0, 200),
      type: (link.getAttribute("type") || "").slice(0, 100)
    });
    if (icons.length >= MAX_ICONS) {
      break;
    }
  }
  return icons;
}

let sentIcons = "";
let iconTimer = 0;
let iconRetries = 0;

// A page restored as RemBrowse starts can load before the app listens to it: a send that
// fails is tried again a few times, a little later each time.
const ICON_RETRIES = 3;

function sendIcons() {
  iconTimer = 0;
  const icons = declaredIcons();
  const sent = JSON.stringify(icons);
  if (icons.length === 0 || sent === sentIcons) {
    return;
  }
  sentIcons = sent;
  browser.runtime.sendNativeMessage(NATIVE_APP, { type: "siteIcons", icons }).catch(() => {
    if (sentIcons === sent) {
      sentIcons = "";
    }
    if (iconRetries < ICON_RETRIES && !iconTimer) {
      iconRetries++;
      iconTimer = setTimeout(sendIcons, ICON_WAIT_MS * 2 * iconRetries);
    }
  });
}

function watchIcons() {
  if (window !== window.top || !/^https?:$/.test(location.protocol)) {
    return;
  }
  const start = () => {
    sendIcons();
    if (!document.head) {
      return;
    }
    new MutationObserver(() => {
      if (!iconTimer) {
        iconTimer = setTimeout(sendIcons, ICON_WAIT_MS);
      }
    }).observe(document.head, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ["href", "rel", "sizes", "type"]
    });
  };
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", start, { once: true });
  } else {
    start();
  }
}

watchIcons();

// A touchpad's two-finger swipe sideways goes back or forward only when nothing under the fingers
// can scroll that way (the app's TouchpadSwipeNavigator). GeckoView tells the app how the page
// handles a touch, but for a scroll box that can't scroll down, such as a row of cards that
// scrolls sideways, it names the page instead of the box: the app went back where the row should
// have scrolled. So the page says it here, at the start of every touch: whether a scroll box under
// the finger, or the page itself, can still scroll sideways towards either side. A box whose
// overscroll-behavior-x stops a scroll at its edge keeps it both ways, as it keeps the swipe in
// Chrome. Sent for a touchscreen's touches as well, which the app leaves alone: a page can't tell
// the two apart. So the word comes with where the touch started, in the app's view's pixels, and
// the app heeds it only for a swipe that started there. Only the top page says it: a frame's
// places are its own, and a box inside a closed shadow root isn't in the touch's path.

// Whether the page itself scrolls sideways: not with overflow-x hidden or clip on the root, or on
// the body when the root leaves it visible (the body's then applies to the page)
function pageScrollsSideways() {
  const rootValue = getComputedStyle(document.documentElement).overflowX;
  const value = rootValue === "visible" && document.body ? getComputedStyle(document.body).overflowX : rootValue;
  return value !== "hidden" && value !== "clip";
}

// Whether a box scrolled to the start of its scrolling (scrollLeft 0) sits at its right edge, with
// scrollLeft running from 0 down to minus the range. It does when its content runs right to left
// (direction rtl, or a vertical-rl writing mode), and for a flex row reversed against it (a
// row-reverse row in a left to right box). The page goes by the body's direction and writing mode,
// as browsers do for the viewport (a <body dir=rtl> under a left to right <html>).
function startsAtRight(box, style, isPage) {
  const own = isPage && document.body ? getComputedStyle(document.body) : style;
  const mode = own.writingMode;
  if (mode.startsWith("vertical") || mode.startsWith("sideways")) {
    return mode.endsWith("rl");
  }
  const rtl = own.direction === "rtl";
  const reversedRow = !isPage && /flex$/.test(style.display) && style.flexDirection === "row-reverse";
  return rtl !== reversedRow;
}

// Whether a box that can scroll sideways by range can still scroll left and right
function scrollSides(box, style, isPage, range) {
  const x = box.scrollLeft;
  if (x > 0.5) {
    return { left: true, right: x < range - 0.5 };
  }
  if (x < -0.5) {
    return { left: x > -range + 0.5, right: true };
  }
  // At the start of its scrolling: the left edge, or the right one
  return startsAtRight(box, style, isPage) ? { left: true, right: false } : { left: false, right: true };
}

function sidewaysScroll(event) {
  const sides = { left: false, right: false };
  const page = document.scrollingElement;
  for (const node of fullPath(event)) {
    if (node.nodeType !== Node.ELEMENT_NODE) {
      continue;
    }
    const isPage = node === page;
    const style = getComputedStyle(node);
    if (!isPage && !/^(auto|scroll|overlay)$/.test(style.overflowX)) {
      continue;
    }
    const range = node.scrollWidth - node.clientWidth;
    const scrolls = range >= 1 && (!isPage || pageScrollsSideways());
    if (scrolls) {
      const can = scrollSides(node, style, isPage, range);
      sides.left = sides.left || can.left;
      sides.right = sides.right || can.right;
    }
    if ((scrolls || isPage) && style.overscrollBehaviorX !== "auto") {
      sides.left = true;
      sides.right = true;
    }
    if (isPage || (sides.left && sides.right)) {
      break;
    }
  }
  return sides;
}

// Where a touch started, in the app's view's pixels: client coordinates are the layout viewport's,
// in CSS pixels; the view shows the visual viewport, zoomed by its scale
function viewPoint(touch) {
  const visual = window.visualViewport;
  const scale = window.devicePixelRatio * (visual ? visual.scale : 1);
  return {
    x: (touch.clientX - (visual ? visual.offsetLeft : 0)) * scale,
    y: (touch.clientY - (visual ? visual.offsetTop : 0)) * scale
  };
}

if (window === window.top) {
  window.addEventListener(
    "touchstart",
    event => {
      if (!event.isTrusted || event.touches.length !== 1) {
        return;
      }
      const { left, right } = sidewaysScroll(event);
      const { x, y } = viewPoint(event.touches[0]);
      browser.runtime.sendNativeMessage(NATIVE_APP, { type: "sideScroll", left, right, x, y }).catch(() => {});
    },
    { capture: true, passive: true }
  );
}
