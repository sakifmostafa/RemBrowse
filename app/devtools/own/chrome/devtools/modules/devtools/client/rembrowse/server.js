/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Connects the tools to one tab. Mozilla's server lists every tab, add-on, process and worker of
// the browser and lets its client attach to any of them; the one made here knows the page it was
// made for and nothing else.

const { RootActor } = require("resource://devtools/server/actors/root.js");
const {
  ActorRegistry,
} = require("resource://devtools/server/actors/utils/actor-registry.js");
const {
  TabDescriptorActor,
} = require("resource://devtools/server/actors/descriptors/tab.js");
const {
  ServiceWorkerRegistrationActor,
} = require("resource://devtools/server/actors/worker/service-worker-registration.js");
const {
  DevToolsServer,
} = require("resource://devtools/server/devtools-server.js");
const {
  DevToolsClient,
} = require("resource://devtools/client/devtools-client.js");
const {
  CommandsFactory,
} = require("resource://devtools/shared/commands/commands-factory.js");

const { XPCOMUtils } = ChromeUtils.importESModule(
  "resource://gre/modules/XPCOMUtils.sys.mjs"
);
const lazy = {};
XPCOMUtils.defineLazyServiceGetter(
  lazy,
  "serviceWorkers",
  "@mozilla.org/serviceworkers/manager;1",
  Ci.nsIServiceWorkerManager
);

/** The browser-wide helpers the tools use; those for settings, add-ons and the profiler stay out. */
const HELPERS = [
  "deviceActor",
  "heapSnapshotFileActor",
  "parentAccessibilityActor",
  "screenshotActor",
];

/** The one tab there is. It is gone when its window is: then the tools must let go of it. */
class OnePage {
  onListChanged = null;
  #connection;
  #browser;
  #window;
  #descriptor = null;

  constructor(connection, browser) {
    this.#connection = connection;
    this.#browser = browser;
    this.#window = browser.documentGlobal;
    this.#window.addEventListener("unload", this.#onGone);
  }

  #onGone = () => {
    const descriptor = this.#descriptor;
    this.destroy();
    descriptor?.destroy();
  };

  async getList() {
    return [await this.getTab({ browserId: this.#browser?.browserId })];
  }

  async getTab({ browserId }) {
    if (!this.#browser || browserId !== this.#browser.browserId) {
      throw { error: "noTab", message: "These tools are for another tab" };
    }
    this.#descriptor ??= new TabDescriptorActor(
      this.#connection,
      this.#browser
    );
    return this.#descriptor;
  }

  destroy() {
    this.#window?.removeEventListener("unload", this.#onGone);
    this.#window = this.#browser = this.#descriptor = null;
  }
}

/** The service workers of the page's own site, in its own (private or ordinary) storage. */
class PageRegistrations {
  #connection;
  #browser;
  #changed = null;

  constructor(connection, browser) {
    this.#connection = connection;
    this.#browser = browser;
  }

  async getList() {
    // With what keeps private and other separated storage apart, so more than scheme and host
    const { origin } = this.#browser.contentPrincipal;
    const all = lazy.serviceWorkers.getAllRegistrations();
    const own = [];
    for (let i = 0; i < all.length; i++) {
      const registration = all.queryElementAt(
        i,
        Ci.nsIServiceWorkerRegistrationInfo
      );
      if (registration.principal.origin === origin) {
        own.push(
          new ServiceWorkerRegistrationActor(this.#connection, registration)
        );
      }
    }
    return own;
  }

  set onListChanged(changed) {
    if (changed && !this.#changed) {
      lazy.serviceWorkers.addListener(this);
    } else if (!changed && this.#changed) {
      lazy.serviceWorkers.removeListener(this);
    }
    this.#changed = changed;
  }

  onRegister() {
    this.#changed?.();
  }

  onUnregister() {
    this.#changed?.();
  }
}

function createRootActor(connection, browser) {
  const helpers = {};
  for (const name of HELPERS) {
    helpers[name] = ActorRegistry.globalActorFactories[name];
  }
  const root = new RootActor(connection, {
    tabList: new OnePage(connection, browser),
    serviceWorkerRegistrationList: new PageRegistrations(connection, browser),
    globalActorFactories: helpers,
  });
  // For the helper that takes pictures: it is told which tab by an id (server/actors/screenshot.js)
  root.browserId = browser.browserId;
  return root;
}

/** For any other connection. The server keeps this one, so it must not know a page: that would stay, too. */
function refuse() {
  throw new Error("Only RemBrowse connects the tools to a page");
}

/**
 * Connects to the page shown in `browser`, inside this process (no socket is involved).
 *
 * @param {XULElement} browser
 * @returns {Promise<object>} the tools' commands for the page; they own the connection
 */
exports.connectTo = async function (browser) {
  DevToolsServer.init();
  DevToolsServer.registerActors({ browser: true, target: true });
  let transport;
  try {
    // The pipe asks for its root actor at once, so no other connection gets this one
    DevToolsServer.setRootActor(connection =>
      createRootActor(connection, browser)
    );
    transport = DevToolsServer.connectPipe();
  } finally {
    DevToolsServer.setRootActor(refuse);
  }
  const client = new DevToolsClient(transport);
  try {
    await client.connect();
    return await CommandsFactory.forRemoteTab(browser.browserId, { client });
  } catch (e) {
    await client.close();
    throw e;
  }
};
