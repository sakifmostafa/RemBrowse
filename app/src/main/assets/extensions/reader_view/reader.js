/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global browser, isProbablyReaderable, safeArticle, belongsInArticle, PAGE_STYLE, READER_STYLE, styleReader */

// The app's end of the channel (the session's WebExtensionController.setMessageDelegate).
const NATIVE_APP = "rembrowse_reader";

// The article is shown in the page's own document, with the rest of the page hidden, and not on a
// page of its own. So it has the site's rights and no others, the address stays the article's for
// everything that uses it (the address bar, bookmarks, history, sharing, sync, a restart), and
// find, zoom, printing and screenshots work on it as on any page.

// The largest page handed to the extractor: bigger ones are lists or whole books
const MAX_ELEMENTS = 30000;
const MAX_LENGTH = 6000000;

// How many paragraphs the quick look goes through: an article has its text among the first
const MAX_PARAGRAPHS = 1000;

// A page that builds itself with scripts may have its text only a moment later
const LOOK_AGAIN_MS = [1500, 4000];

// Things put into the open article that are taken out again before the reader gives up
const MAX_INTRUSIONS = 200;

// The extractor has a shorter limit of its own. This one is for no answer at all.
const MAX_WAIT_MS = 30000;
const RECONNECT_MS = 1000;
const RECONNECTS = 5;

// Sites that aren't articles though their pages read like one to a quick look
const NOT_ARTICLES = /(^|\.)(amazon\.[a-z.]+|mail\.google\.com|pinterest\.com|reddit\.com|x\.com|twitter\.com|youtube\.com|app\.slack\.com)$/;

let port = null;
let reconnects = 0;
let readable = false;
let opening = false;
let shown = null;
let timers = [];
// Changes with the page's address, so an article found for the page before isn't shown on this one
let visit = 0;

// ---- Which pages are articles

function mayBeArticle() {
  return (
    document.contentType === "text/html" &&
    location.pathname !== "/" &&
    !NOT_ARTICLES.test(location.hostname)
  );
}

// Only the first paragraphs are gone through: with tens of thousands, all of them take too long
const FIRST_PARAGRAPHS = {
  querySelectorAll: selector => Array.prototype.slice.call(document.querySelectorAll(selector), 0, MAX_PARAGRAPHS)
};

// A page full of moving parts may never be idle: it is looked at after this many milliseconds
const LONGEST_BUSY = 5000;

// A quick look at the page's paragraphs, which stops as soon as it has seen enough, and only once
// the page has nothing better to do. The article itself is looked for only when asked for. The
// page is looked at again only if it has grown or shrunk since, from [lastSize] elements.
function look(delays, lastSize = -1) {
  timers.push(
    requestIdleCallback(() => {
      if (readable || !mayBeArticle()) {
        return;
      }
      const size = document.getElementsByTagName("*").length;
      if (size > MAX_ELEMENTS) {
        return;
      }
      if (size !== lastSize && isProbablyReaderable(FIRST_PARAGRAPHS)) {
        readable = true;
        report();
      } else if (delays.length) {
        timers.push(setTimeout(() => look(delays.slice(1), size), delays[0]));
      }
    }, { timeout: LONGEST_BUSY })
  );
}

function lookAfresh() {
  // A handle of either kind is unknown to the other's clear, which ignores it
  for (const timer of timers) {
    clearTimeout(timer);
    cancelIdleCallback(timer);
  }
  timers = [];
  visit++;
  opening = false;
  leave();
  readable = false;
  report();
  look(LOOK_AGAIN_MS);
}

// ---- The app

function state() {
  if (shown) {
    return "open";
  }
  if (opening) {
    return "opening";
  }
  return readable ? "available" : "none";
}

// The app is told only of pages there is something to tell of. The port closes with the page, and
// the app then forgets it.
function report() {
  if (!port && state() !== "none") {
    connect();
  }
  if (port) {
    port.postMessage({ type: "state", state: state() });
  }
}

function connect() {
  const opened = browser.runtime.connectNative(NATIVE_APP);
  port = opened;
  opened.onMessage.addListener(message => {
    switch (message.type) {
      case "open":
        open(message.style);
        break;
      case "close":
        // Also one that is still being looked for
        visit++;
        opening = false;
        leave();
        report();
        break;
      case "style":
        if (shown) {
          styleReader(shown.paper, message.style);
        }
        break;
    }
  });
  opened.onDisconnect.addListener(() => {
    if (port !== opened) {
      return;
    }
    port = null;
    // The page restored first as RemBrowse starts can be there before the app listens
    if (reconnects < RECONNECTS) {
      reconnects++;
      setTimeout(() => {
        if (!port) {
          report();
        }
      }, RECONNECT_MS * reconnects);
    }
  });
}

// ---- The reader

function withinTime(answer) {
  return Promise.race([
    answer,
    new Promise((resolve, reject) => setTimeout(() => reject(new Error("No answer in time")), MAX_WAIT_MS))
  ]);
}

async function open(style) {
  if (shown || opening) {
    return;
  }
  opening = true;
  report();
  const forVisit = visit;
  let article = null;
  try {
    if (document.getElementsByTagName("*").length <= MAX_ELEMENTS) {
      const html = new XMLSerializer().serializeToString(document);
      if (html.length <= MAX_LENGTH) {
        article = await withinTime(browser.runtime.sendMessage({ type: "parse", url: document.baseURI, html }));
      }
    }
  } catch (e) {
    console.error("The article could not be read", e);
  }
  if (forVisit !== visit) {
    return;
  }
  opening = false;
  try {
    if (article) {
      show(article, style);
    }
  } catch (e) {
    console.error("The article could not be shown", e);
    leave();
  }
  if (!shown) {
    // The quick look was wrong: there is no article here after all
    readable = false;
    if (port) {
      port.postMessage({ type: "failed" });
    }
  }
  report();
}

function line(text) {
  const p = document.createElement("p");
  p.textContent = text;
  return p;
}

function show(article, style) {
  const content = safeArticle(article.content, document, document.baseURI);
  if (!content.textContent.trim()) {
    return;
  }

  const host = document.createElement("rembrowse-reader");
  // Closed, so the page's scripts can't simply write in what looks like the browser's own
  const root = host.attachShadow({ mode: "closed" });
  const sheet = document.createElement("style");
  sheet.textContent = READER_STYLE;

  const paper = document.createElement("div");
  styleReader(paper, style);
  const main = document.createElement("main");
  main.className = "column";
  main.lang = article.lang || document.documentElement.lang;
  main.dir = ["ltr", "rtl"].includes(article.dir) ? article.dir : getComputedStyle(document.body).direction;

  const header = document.createElement("header");
  const title = document.createElement("h1");
  title.textContent = article.title || document.title;
  header.append(title);
  if (article.byline) {
    header.append(line(article.byline));
  }
  header.append(line(article.siteName || location.hostname));

  // What is wider than the column scrolls on its own, by keyboard too
  for (const wide of content.querySelectorAll("table, pre")) {
    if (wide.parentNode.closest?.("table, pre")) {
      continue;
    }
    const box = document.createElement("div");
    box.className = "scrolls";
    box.tabIndex = 0;
    wide.replaceWith(box);
    box.append(wide);
  }

  main.append(header, content);
  paper.append(main);
  root.append(sheet, paper);
  root.addEventListener("click", followWithinArticle);

  const pageSheet = document.createElement("style");
  pageSheet.textContent = PAGE_STYLE;
  // A page made for a desktop's width would leave the article tiny on a phone. The last one counts.
  const viewport = document.createElement("meta");
  viewport.name = "viewport";
  viewport.content = "width=device-width, initial-scale=1";

  const scroll = [window.scrollX, window.scrollY];
  const parent = document.head || document.documentElement;
  parent.append(pageSheet, viewport);
  document.documentElement.append(host);
  // The page took the reader out, as a web app that draws itself anew may: the page is back
  const watcher = new MutationObserver(() => {
    if (!host.isConnected || !pageSheet.isConnected) {
      leave();
      report();
    }
  });
  watcher.observe(document.documentElement, { childList: true });
  watcher.observe(parent, { childList: true });
  // A closed root keeps the page's scripts out only so far: Gecko still names what is in it as an
  // event's explicitOriginalTarget. So a form, a frame or a script put in later is taken out
  // again. Text and plain elements stay: translating the article puts those in.
  let intrusions = 0;
  const guard = new MutationObserver(changes => {
    for (const change of changes) {
      for (const node of change.addedNodes) {
        if (!belongsInArticle(node)) {
          node.remove();
          intrusions++;
        }
      }
    }
    if (intrusions > MAX_INTRUSIONS && shown?.guard === guard) {
      leave();
      report();
    }
  });
  guard.observe(root, { childList: true, subtree: true });
  shown = { host, paper, root, pageSheet, viewport, watcher, guard, scroll };
  pauseMedia();
  window.scrollTo(0, 0);
  // Once the page is laid out with the viewport above
  requestAnimationFrame(() => requestAnimationFrame(fitForcedViewport));
}

// What plays on the page would go on with its controls out of sight
function pauseMedia() {
  for (const media of document.querySelectorAll("audio, video")) {
    if (!media.paused) {
      media.pause();
    }
  }
}

// With Desktop site on, a phone lays every page out for a desktop's width, whatever the page says,
// and shrinks it to fit. The article is made larger by as much.
function fitForcedViewport() {
  if (!shown) {
    return;
  }
  const view = window.visualViewport;
  const shrunk = document.documentElement.clientWidth / (view.width * view.scale);
  shown.paper.style.zoom = shrunk > 1.1 && shrunk < 5 ? shrunk : "";
}

window.addEventListener("resize", fitForcedViewport);

// A link to a footnote or a heading of the article itself: the page's own is out of sight
function followWithinArticle(event) {
  const link = event.target.closest?.("a[href]");
  if (!link || event.button !== 0 || event.ctrlKey || event.shiftKey || event.altKey || event.metaKey) {
    return;
  }
  const [page, fragment] = link.href.split("#");
  if (!fragment || page !== location.href.split("#")[0]) {
    return;
  }
  const target = shown?.root.getElementById(anchorName(fragment));
  if (target) {
    event.preventDefault();
    target.scrollIntoView();
  }
}

function anchorName(fragment) {
  try {
    return decodeURIComponent(fragment);
  } catch (e) {
    return fragment;
  }
}

function leave() {
  if (!shown) {
    return;
  }
  const { host, pageSheet, viewport, watcher, guard, scroll } = shown;
  shown = null;
  watcher.disconnect();
  guard.disconnect();
  host.remove();
  pageSheet.remove();
  // The engine goes by the viewport tag set last, and doesn't look at the others when that one is
  // gone. So it says what the page's own does before it goes, or nothing if the page has none.
  const own = [...document.querySelectorAll('meta[name="viewport" i]')].filter(tag => tag !== viewport).pop();
  if (!viewport.isConnected) {
    (document.head || document.documentElement).append(viewport);
  }
  viewport.content = own ? own.content : "";
  viewport.remove();
  window.scrollTo(...scroll);
}

// ---- The page's life

// A page of a web app can become another one without loading, and some have the part after the #
// say which. A # that names a place in the page is only a jump within it.
function isPlaceInPage(fragment) {
  const name = anchorName(fragment);
  return (
    name.toLowerCase() === "top" || !!document.getElementById(name) || document.getElementsByName(name).length > 0
  );
}

function pageAddress(before) {
  const [page, fragment] = location.href.split(/#(.*)/s);
  if (!fragment) {
    return page;
  }
  if (isPlaceInPage(fragment)) {
    return before?.split("#")[0] === page ? before : page;
  }
  return location.href;
}

let address = pageAddress();
window.navigation?.addEventListener("currententrychange", () => {
  const now = pageAddress(address);
  if (now !== address) {
    address = now;
    lookAfresh();
  }
});

// A page left may be kept as it is, for Back; the app is to forget it meanwhile
window.addEventListener("pagehide", () => {
  const leaving = port;
  port = null;
  leaving?.disconnect();
});
window.addEventListener("pageshow", event => {
  if (event.persisted) {
    reconnects = 0;
    report();
  }
});

look(LOOK_AGAIN_MS);
