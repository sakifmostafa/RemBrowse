/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global ChromeUtils, ExtensionAPI, Services */

// Mozilla's Readability finds the article. The engine carries it for Firefox's own reader view,
// with a worker to run it in, so that copy is used and it stays as new as the engine. A content
// script can't reach it; this script, in the extension process, can. So the work is done outside
// the page's process altogether, on a thread of its own.
const { ReaderWorker } = ChromeUtils.importESModule(
  "moz-src:///toolkit/components/reader/ReaderWorker.sys.mjs"
);

// Class names that say something is a caption, or is for screen readers only
const CLASSES_KEPT = ["caption", "sr-only", "visually-hidden", "visuallyhidden", "wp-caption-text"];

this.articleParser = class extends ExtensionAPI {
  getAPI() {
    async function parse(url, html) {
      const uri = Services.io.newURI(url);
      const article = await ReaderWorker.post("parseDocument", [
        {
          spec: uri.spec,
          prePath: uri.prePath,
          scheme: uri.scheme,
          host: uri.host,
          pathBase: Services.io.newURI(".", null, uri).spec
        },
        html,
        { classesToPreserve: CLASSES_KEPT }
      ]);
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
