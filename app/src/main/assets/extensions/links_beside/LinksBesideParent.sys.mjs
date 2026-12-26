/* This Source Code Form is part of RemBrowse. */

import { EventDispatcher } from "resource://gre/modules/Messaging.sys.mjs";
import { clearTimeout, setTimeout } from "resource://gre/modules/Timer.sys.mjs";

const lazy = {};

ChromeUtils.defineESModuleGetters(lazy, {
  E10SUtils: "resource://gre/modules/E10SUtils.sys.mjs"
});

const WINDOW_CREATED = "geckoview-window-created";

// A new window is there within a fraction of this. One closed before it was never comes.
const WINDOW_WAIT_MS = 20000;

export class LinksBesideParent extends JSWindowActorParent {
  // Whether the link opens beside. The app says where: it has the panes, and does for that tab what
  // it does for every page it sends one to. The page is then loaded here, as the engine loads the
  // page of a link: only here can it have the referrer and the policies that belong to it.
  async receiveMessage({ data: { url, referrerInfo, policyContainer } }) {
    const uri = Services.io.newURI(url);
    const window = this.browsingContext.topChromeWindow;
    if (!window || !(uri.schemeIs("http") || uri.schemeIs("https"))) {
      return false;
    }
    const options = {
      // What the page is comes from here, not from its process
      triggeringPrincipal: this.manager.documentPrincipal,
      triggeringRemoteType: this.manager.domProcess?.remoteType,
      referrerInfo: lazy.E10SUtils.deserializeReferrerInfo(referrerInfo),
      policyContainer: policyContainer ? lazy.E10SUtils.deserializePolicyContainer(policyContainer) : null,
      hasValidUserGestureActivation: true,
      textDirectiveUserActivation: true
    };
    let name;
    try {
      name = await EventDispatcher.for(window).sendRequestForResult("RemBrowse:LinkClicked", { url: uri.spec });
    } catch {
      // Nobody there who would open it
      return false;
    }
    if (typeof name !== "string") {
      return false;
    }
    // Without a name the app has seen to it itself
    const target = name && (await windowNamed(name));
    if (target) {
      target.browser.loadURI(uri, options);
    }
    return true;
  }
}

// The window the app calls that. One it has only just asked for is still to come.
function windowNamed(name) {
  const window = Services.ww.getWindowByName(name);
  if (window?.browser) {
    return window;
  }
  return new Promise(resolve => {
    const end = found => {
      Services.obs.removeObserver(observer, WINDOW_CREATED);
      clearTimeout(timer);
      resolve(found);
    };
    const observer = created => {
      if (created.name === name) {
        end(created);
      }
    };
    const timer = setTimeout(end, WINDOW_WAIT_MS, null);
    Services.obs.addObserver(observer, WINDOW_CREATED);
  });
}
