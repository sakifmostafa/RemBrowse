/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

const { replaceMenus } = require("resource://devtools/client/rembrowse/xul-menus.js");
const { toolsOf } = require("resource://devtools/client/rembrowse/tools-window.js");

/**
 * What each page of the tools (their own window and every panel in it) gets from RemBrowse beside
 * the theme. content/shared/theme-switching.js, which all of them load, calls this.
 */
exports.prepare = function (window) {
  const { document } = window;
  const sheet = document.createElementNS("http://www.w3.org/1999/xhtml", "link");
  sheet.setAttribute("rel", "stylesheet");
  sheet.setAttribute("href", "chrome://devtools/skin/rembrowse.css");
  (document.head ?? document.documentElement).append(sheet);
  window.addEventListener("contextmenu", pressAsRightButton, true);
  window.addEventListener("keydown", openMenuByKey);
  window.addEventListener("touchstart", dragAsMouse, { capture: true, passive: false });
  window.addEventListener("mousedown", noteMoved);
  window.addEventListener("keydown", noteMoved);
  window.addEventListener("click", askForKeyboard);
  window.addEventListener("resize", keepFieldInSight);
  replaceMenus(window);
};

/** What the tools let the mouse drag: splitters, the colour field, easing curves and the like. */
const HANDLES = [
  "splitter",
  ".splitter",
  ".devtools-side-splitter",
  ".column-resizer",
  ".spectrum-color",
  ".control-point",
  ".current-time-scrubber-area",
  // Those of the filter editor: the number behind the name, and the order
  ".devtools-draglabel",
  ".filter i",
].join();

/**
 * A finger brings no "mousemove", and some handles don't listen to it at all. On them it becomes
 * the mouse, by way of the engine, as XUL's splitters don't hear a script's events.
 */
function dragAsMouse(event) {
  const { target, touches, view } = event;
  if (touches.length != 1 || !target.closest?.(HANDLES)) {
    return;
  }
  const send = ({ changedTouches: [touch] }, type, buttons) =>
    view.synthesizeMouseEvent(
      type,
      touch.clientX,
      touch.clientY,
      {
        identifier: view.windowUtils.DEFAULT_MOUSE_POINTER_ID,
        button: 0,
        buttons,
        clickCount: 1,
        inputSource: view.MouseEvent.MOZ_SOURCE_MOUSE,
      },
      {}
    );
  const drag = new view.AbortController();
  const { signal } = drag;
  // Neither scrolls nor ends in a click of its own
  event.preventDefault();
  target.addEventListener(
    "touchmove",
    move => {
      move.preventDefault();
      send(move, "mousemove", 1);
    },
    { signal, passive: false }
  );
  for (const type of ["touchend", "touchcancel"]) {
    target.addEventListener(
      type,
      end => {
        drag.abort();
        send(end, "mouseup", 0);
      },
      { signal }
    );
  }
  send(event, "mousedown", 1);
}

/**
 * Until the user moves a splitter, a small window is shared out evenly (skin/rembrowse.css). That
 * must not end before the first move or key has given the panel its size, or it would jump.
 */
function noteMoved({ type, key, target, view }) {
  if (!target.matches?.(".split-box > .splitter")) {
    return;
  }
  const note = () => {
    target.parentNode.dataset.moved = "true";
  };
  if (type == "mousedown") {
    view.addEventListener("mousemove", move => move.buttons && note(), {
      capture: true,
      once: true,
    });
  } else if (key.startsWith("Arrow")) {
    note();
  }
}

/**
 * CodeMirror 5 cancels the press on its text and focuses its field itself. The on-screen keyboard
 * comes with the focus, but not for a line that has it already, as the console's has from the start.
 */
function askForKeyboard({ target, view, inputSource }) {
  const field = view.document.activeElement;
  if (
    inputSource == view.MouseEvent.MOZ_SOURCE_TOUCH &&
    target.closest?.(".CodeMirror")?.contains(field) &&
    !field.readOnly
  ) {
    toolsOf(view)?.showKeyboard();
  }
}

/** The on-screen keyboard takes a large part of the window away, often the one typed in. */
function keepFieldInSight({ target: { document } }) {
  const field = document?.activeElement;
  if (field?.matches("input, textarea")) {
    field.scrollIntoView({ block: "nearest", inline: "nearest" });
  }
}

/**
 * Before its menu, a right click brings the press of the button, and with that the panels choose
 * the row the menu is for. A long press has no such event: "Delete Node" would delete the element
 * chosen before, not the one under the finger.
 */
function pressAsRightButton(event) {
  const { composedTarget: target, view } = event;
  if (!event.isTrusted || event.inputSource != view.MouseEvent.MOZ_SOURCE_TOUCH) {
    return;
  }
  const { clientX, clientY, screenX, screenY } = event;
  for (const type of ["mousedown", "mouseup"]) {
    target.dispatchEvent(
      new view.MouseEvent(type, {
        bubbles: true,
        cancelable: true,
        composed: true,
        view,
        detail: 1,
        button: 2,
        buttons: type == "mousedown" ? 2 : 0,
        clientX,
        clientY,
        screenX,
        screenY,
      })
    );
  }
}

/** On a desktop the menu key and Shift+F10 make a "contextmenu" event; on Android nothing does. */
function openMenuByKey(event) {
  const { target, view } = event;
  if (
    event.defaultPrevented ||
    !(event.key == "ContextMenu" || (event.key == "F10" && event.shiftKey))
  ) {
    return;
  }
  event.preventDefault();
  const { left, top, width, height } = target.getBoundingClientRect();
  // Below the first letters of a row or a field, but within a large area that has the focus
  const clientX = left + Math.min(width / 2, 24);
  const clientY = top + Math.min(height, 24);
  target.dispatchEvent(
    new view.MouseEvent("contextmenu", {
      bubbles: true,
      cancelable: true,
      composed: true,
      view,
      clientX,
      clientY,
      screenX: clientX + view.mozInnerScreenX,
      screenY: clientY + view.mozInnerScreenY,
    })
  );
}
