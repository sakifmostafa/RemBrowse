/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global browser */

// A page's own script hands the page over and gets the article back, or null.
browser.runtime.onMessage.addListener(message => {
  if (message.type !== "parse") {
    return undefined;
  }
  return browser.articleParser.parse(message.url, message.html);
});
