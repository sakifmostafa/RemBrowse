/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global ChromeUtils, ExtensionAPI */

const { ExtensionParent } = ChromeUtils.importESModule("resource://gre/modules/ExtensionParent.sys.mjs");

// GeckoView has no zoom of its own for a page: only a text size for all of them, and the pinch
// zoom, which magnifies the page without laying it out again. The engine underneath has the one
// desktop Firefox uses, a browsing context's fullZoom: the page gets a larger or smaller CSS
// pixel, so its viewport, vh units, media queries and devicePixelRatio all follow. It can only be
// set from the browser's own process, which is where this script runs.
//
// It belongs to the tab, not to the page, so it is set again each time the tab arrives at another
// address, as desktop Firefox does. That needs no script in the page and asks nothing of it.
this.pageZoom = class extends ExtensionAPI {
  onShutdown(isAppShutdown) {
    if (this.windowTracker && !isAppShutdown) {
      this.windowTracker.removeListener("progress", this.arrivals);
    }
  }

  // The tab's address says which site it is: a frame's site has no say
  apply(browser, uri) {
    let percent = 100;
    const context = browser.browsingContext;
    if (this.levels && (uri.schemeIs("http") || uri.schemeIs("https"))) {
      const { standard, sites, privateSites } = this.levels;
      const host = uri.asciiHost;
      percent = (context?.usePrivateBrowsing ? privateSites.get(host) : undefined) ?? sites.get(host) ?? standard;
    }
    if (context && Math.abs(context.fullZoom - percent / 100) > 0.001) {
      context.fullZoom = percent / 100;
    }
  }

  setLevels({ standard, sites, privateSites }) {
    this.levels = {
      standard,
      sites: new Map(Object.entries(sites)),
      privateSites: new Map(Object.entries(privateSites))
    };
    if (!this.windowTracker) {
      // Each of RemBrowse's tabs is a window to the engine. Extension popups are not counted.
      this.windowTracker = ExtensionParent.apiManager.global.windowTracker;
      this.arrivals = {
        onLocationChange: (browser, webProgress, request, uri) => {
          if (webProgress.isTopLevel) {
            this.apply(browser, uri);
          }
        }
      };
      this.windowTracker.addListener("progress", this.arrivals);
    }
    for (const window of this.windowTracker.browserWindows()) {
      const browser = window.browser;
      if (browser?.currentURI) {
        this.apply(browser, browser.currentURI);
      }
    }
  }

  getAPI() {
    return {
      pageZoom: {
        setLevels: async levels => this.setLevels(levels)
      }
    };
  }
};
