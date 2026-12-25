/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global ChromeUtils, ExtensionAPI, Services */

// Mozilla's Readability finds the article. The engine carries it for Firefox's own reader view,
// with a script for a worker to run it in, so that copy is used and it stays as new as the engine. A content
// script can't reach it; this script, in the extension process, can. So the work is done outside
// the page's process altogether, on a thread of its own.
const { BasePromiseWorker } = ChromeUtils.importESModule("resource://gre/modules/PromiseWorker.sys.mjs");
const { setTimeout, clearTimeout } = ChromeUtils.importESModule("resource://gre/modules/Timer.sys.mjs");

const WORKER = "moz-src:///toolkit/components/reader/Reader.worker.js";

// Longer than any page small enough to be sent here should take
const MAX_PARSE_MS = 20000;

// Class names that say something is a caption, or is for screen readers only
const CLASSES_KEPT = ["caption", "sr-only", "visually-hidden", "visuallyhidden", "wp-caption-text"];

// Each page has a worker to itself, which ends with it. One that never finishes is stopped, and
// holds up no other tab meanwhile.
async function parseDocument(...args) {
  const worker = new BasePromiseWorker(WORKER);
  let timer;
  try {
    return await Promise.race([
      worker.post("parseDocument", args),
      new Promise((resolve, reject) => {
        timer = setTimeout(() => reject(new Error("The article took too long")), MAX_PARSE_MS);
      })
    ]);
  } finally {
    clearTimeout(timer);
    worker.terminate();
  }
}

this.articleParser = class extends ExtensionAPI {
  getAPI() {
    async function parse(url, html) {
      const uri = Services.io.newURI(url);
      const article = await parseDocument(
        {
          spec: uri.spec,
          prePath: uri.prePath,
          scheme: uri.scheme,
          host: uri.host,
          pathBase: Services.io.newURI(".", null, uri).spec
        },
        html,
        { classesToPreserve: CLASSES_KEPT }
      );
      if (!article || !article.content) {
        return null;
      }
      const text = value => (typeof value === "string" ? value : "");
      return {
        title: text(article.title),
        byline: text(article.byline),
        siteName: text(article.siteName),
        dir: text(article.dir),
        lang: text(article.lang),
        content: article.content
      };
    }

    return { articleParser: { parse } };
  }
};
