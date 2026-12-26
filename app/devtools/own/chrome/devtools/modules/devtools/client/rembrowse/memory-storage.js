/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

/**
 * Stands in for shared/async-storage.js, which writes to disk, in the tools of a private page:
 * what they note is seen by no other tools window and goes with this one.
 */
class MemoryStorage {
  #items = new Map();

  async getItem(name) {
    return this.#items.get(name) ?? null;
  }

  async setItem(name, value) {
    // A copy, as from disk: the caller may go on changing its own
    this.#items.set(name, Cu.cloneInto(value, {}));
  }
}

exports.MemoryStorage = MemoryStorage;
