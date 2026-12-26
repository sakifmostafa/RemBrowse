/* This Source Code Form is part of RemBrowse. */

"use strict";

/* global ChromeUtils, Ci, ExtensionAPI, Services */

const { EventDispatcher } = ChromeUtils.importESModule("resource://gre/modules/Messaging.sys.mjs");

// "Open links beside": in the tabs the app names, a clicked link goes to the app instead of being
// followed (LinksBesideChild.sys.mjs), which has it opened in the pane beside
// (LinksBesideParent.sys.mjs).
//
// A content script could not do this. It would sit in every page, also of people who never turn
// this on; a page that was there first could take the click before it; and what a link says about
// the referrer is only known to scripts with the engine's own rights. So the engine is asked to
// hand the clicks over, outside the pages, for as long as a tab wants them and no longer.
// The engine adds Child and Parent to this, and looks for classes of those names
const ACTOR = "LinksBeside";
const TABS = "RemBrowse:LinksBeside";

// The engine loads such scripts from resource: addresses only, so the extension's folder gets one.
// Pages have no access to it, but could tell by its name that there is one. So it has another at
// each start.
const FOLDER = `links-beside-${Services.uuid.generateUUID().toString().slice(1, -1)}`;
const resources = Services.io.getProtocolHandler("resource").QueryInterface(Ci.nsIResProtocolHandler);
const script = name => ({ esModuleURI: `resource://${FOLDER}/${name}` });

this.linksBeside = class extends ExtensionAPI {
  onStartup() {
    resources.setSubstitution(FOLDER, this.extension.rootURI);
    EventDispatcher.instance.registerListener(this, "RemBrowse:LinksBeside");
    // Whatever the app said before this, nobody heard
    EventDispatcher.instance.sendRequest("RemBrowse:LinksBesideReady");
  }

  onShutdown(isAppShutdown) {
    if (isAppShutdown) {
      return;
    }
    EventDispatcher.instance.unregisterListener(this, "RemBrowse:LinksBeside");
    this.setTabs(new Set());
    resources.setSubstitution(FOLDER, null);
  }

  // The app names a tab by its window, of which each has its own
  onEvent(event, { windows }) {
    const browsers = windows.map(name => Services.ww.getWindowByName(name)?.browser);
    this.setTabs(new Set(browsers.filter(browser => browser).map(browser => browser.browserId)));
  }

  // The processes of the pages know them by an id that stays with the tab, wherever it goes
  setTabs(tabs) {
    Services.ppmm.sharedData.set(TABS, tabs);
    // At once: the next click may follow
    Services.ppmm.sharedData.flush();
    const isWanted = tabs.size > 0;
    if (isWanted === Boolean(this.isRegistered)) {
      return;
    }
    this.isRegistered = isWanted;
    if (!isWanted) {
      ChromeUtils.unregisterWindowActor(ACTOR);
      return;
    }
    ChromeUtils.registerWindowActor(ACTOR, {
      parent: script("LinksBesideParent.sys.mjs"),
      // Before the page's own listeners, whenever those were added
      child: { ...script("LinksBesideChild.sys.mjs"), events: { click: { capture: true } } },
      // Not the frames without an address, which are part of an app around them
      matches: ["http://*/*", "https://*/*"],
      allFrames: true,
      // Tabs only
      messageManagerGroups: ["browsers"],
      safeForUntrustedWebProcess: true
    });
  }
};
