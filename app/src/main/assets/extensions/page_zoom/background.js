/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global browser */

// The app's end of the channel (GeckoView's WebExtension.setMessageDelegate) uses this name.
const NATIVE_APP = "rembrowse_page_zoom";

const RETRY_MS = 1000;

// The app sends the levels as soon as it is connected, and again whenever one changes. This page
// can end without the app (Android may stop the extension process); the levels in force stay, and
// a new one asks for them again.
function connect() {
  const port = browser.runtime.connectNative(NATIVE_APP);
  port.onMessage.addListener(levels => {
    browser.pageZoom.setLevels(levels).catch(console.error);
  });
  port.onDisconnect.addListener(() => setTimeout(connect, RETRY_MS));
}

connect();
