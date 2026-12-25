/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global browser */

// The app's end of the channel (the session's WebExtensionController.setMessageDelegate).
const NATIVE_APP = "rembrowse_page_zoom";

// Ctrl and the mouse wheel zoom the page, as on a desktop. The engine leaves it to the browser
// and only tells a front end GeckoView doesn't have, so it is asked for here. A page with a use of
// its own for it (a map, a drawing) cancels the event, and keeps it: hence the look at the event
// once every listener has had it. The listener is passive, so scrolling never waits for it.
//
// A mouse wheel turns in notches. A touchpad sends many small movements, which are added up, so
// one swipe doesn't run through every level.
const NOTCH_PX = 40;
const NOTCH_LINES = 2;
const PAUSE_MS = 400;
const STEP_MS = 60;

let turned = 0;
let turnedAt = 0;
let steppedAt = 0;

function notches(event) {
  switch (event.deltaMode) {
    case WheelEvent.DOM_DELTA_LINE:
      return event.deltaY / NOTCH_LINES;
    case WheelEvent.DOM_DELTA_PAGE:
      return event.deltaY;
    default:
      return event.deltaY / NOTCH_PX;
  }
}

window.addEventListener("wheel", event => {
  if (!event.isTrusted || !event.ctrlKey || event.altKey || event.metaKey || !event.deltaY) {
    return;
  }
  const turn = notches(event);
  setTimeout(() => {
    if (event.defaultPrevented) {
      return;
    }
    const now = performance.now();
    if (now - turnedAt > PAUSE_MS || Math.sign(turn) !== Math.sign(turned)) {
      turned = 0;
    }
    turnedAt = now;
    turned += turn;
    if (Math.abs(turned) < 1 || now - steppedAt < STEP_MS) {
      return;
    }
    const larger = turned < 0;
    turned = 0;
    steppedAt = now;
    browser.runtime.sendNativeMessage(NATIVE_APP, { type: "zoomWheel", larger }).catch(() => {});
  }, 0);
}, { capture: true, passive: true });
