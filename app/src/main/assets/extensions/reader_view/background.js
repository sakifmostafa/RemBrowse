/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global browser */

// Hides the rest of a page while its article is shown. A page's own script couldn't: only as the
// user's sheet does it outweigh everything the page says.
const PAGE_SHEET = { file: "page.css", cssOrigin: "user", runAt: "document_start" };

// A page's own script hands the page over and gets the article back, or null. The sheet is in the
// page by then, and is taken out again once the reader has closed.
browser.runtime.onMessage.addListener(async (message, { tab }) => {
  if (message.type === "closed") {
    await browser.tabs.removeCSS(tab.id, PAGE_SHEET);
    return null;
  }
  const article = await browser.articleParser.parse(message.url, message.html);
  if (article) {
    await browser.tabs.insertCSS(tab.id, PAGE_SHEET);
  }
  return article;
});
