/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

const FIREFOX = require("resource://devtools/client/rembrowse/defaults.js");

/** Where RemBrowse's defaults differ from Firefox's. */
const REMBROWSE = {
  // The tools follow RemBrowse's theme, see setTheme
  "devtools.theme": "light",
  // A picture of the page goes to Downloads; there is no camera sound to play for it
  "devtools.screenshot.audio.enabled": false,
};

/**
 * Gives the tools' settings their defaults. The engine has none of them, and reading them at every
 * start of the app would be for nothing, so this comes with the first use, before the tools load.
 */
exports.applyDefaults = function () {
  const branch = Services.prefs.getDefaultBranch("");
  const all = { ...FIREFOX, ...REMBROWSE };
  for (const name in all) {
    if (Services.prefs.prefHasDefaultValue(name)) {
      continue;
    }
    const value = all[name];
    if (typeof value == "string") {
      branch.setStringPref(name, value);
    } else if (typeof value == "number") {
      branch.setIntPref(name, value);
    } else {
      branch.setBoolPref(name, value);
    }
  }
};

let panesChosen = false;

/**
 * The inspector shows the rules beside its other panes, if there is room: on a phone, or in a narrow
 * strip beside the page, they would get no more than a few letters' width, and are the first of the
 * tabs instead. The width of the first tools window decides, as an inspector already open relies on
 * this setting. What the user chooses goes before it, and stays.
 */
exports.choosePanes = function (window) {
  if (panesChosen) {
    return;
  }
  panesChosen = true;
  // A window that isn't shown yet has no width
  const width = window.innerWidth || window.screen.availWidth;
  Services.prefs
    .getDefaultBranch("")
    .setBoolPref("devtools.inspector.three-pane-enabled", width >= 900);
};

/** Tells every tools window, also those already open, which theme RemBrowse is in. */
exports.setTheme = function (dark) {
  Services.prefs
    .getDefaultBranch("")
    .setStringPref("devtools.theme", dark ? "dark" : "light");
};
