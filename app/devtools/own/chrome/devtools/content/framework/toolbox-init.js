/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Starts the tools in this window, and only on RemBrowse's order. The page has the system's full
// rights, so it takes nothing from its address (Mozilla's version of this file reads there what to
// attach to): it asks the app, over the window's own channel, which tab the window is for. In any
// window RemBrowse didn't open for the tools nobody answers, and the page stays empty.
(async function () {
  const { EventDispatcher } = ChromeUtils.importESModule(
    "resource://gre/modules/Messaging.sys.mjs"
  );
  const app = EventDispatcher.for(window.browsingContext.topChromeWindow);
  let order;
  try {
    order = await app.sendRequestForResult("RemBrowse:Tools:Order");
  } catch (e) {
    return;
  }

  // Nothing of the tools is loaded before this point
  const { require } = ChromeUtils.importESModule(
    "resource://devtools/shared/loader/Loader.sys.mjs"
  );
  const {
    ToolsWindow,
  } = require("resource://devtools/client/rembrowse/tools-window.js");
  window.RemBrowse = new ToolsWindow(window, app, order);
  await window.RemBrowse.open();
})();
