/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// The tools' menus. Mozilla's are XUL pop-ups, windows of their own that never appear on Android,
// so these are HTML, drawn over the tools' page. The interface is that of Mozilla's file, which
// this one stands in for. The looks are in skin/rembrowse.css.

const EventEmitter = require("resource://devtools/shared/event-emitter.js");

loader.lazyRequireGetter(
  this,
  "toolsOf",
  "resource://devtools/client/rembrowse/tools-window.js",
  true
);
loader.lazyGetter(
  this,
  "strings",
  () => new Localization(["toolkit/global/textActions.ftl"], true)
);

/** The least room between a menu and the edge of the window, in CSS pixels. */
const EDGE = 4;
/** How long the mouse rests on a row before its submenu opens, or the one beside it closes. */
const SUBMENU_DELAY = 200;

/** The menu that is open in each tools window. */
const openMenus = new WeakMap();

class Menu extends EventEmitter {
  /**
   * @param {object} options
   * @param {string} [options.id] of the element, for tests
   */
  constructor({ id = null } = {}) {
    super();
    this.menuitems = [];
    this.id = id;
  }

  get items() {
    return this.menuitems;
  }

  append(menuItem) {
    this.menuitems.push(menuItem);
  }

  clear() {
    this.menuitems = [];
  }

  insert() {
    throw Error("Not implemented");
  }

  /** Shows the menu below `target`, or above it when there is more room. */
  popupAtTarget(target) {
    const { left, top, bottom } = target.getBoundingClientRect();
    const { mozInnerScreenX, mozInnerScreenY } = target.ownerDocument.defaultView;
    this.popup(
      left + mozInnerScreenX,
      bottom + mozInnerScreenY,
      target.ownerDocument,
      bottom - top
    );
  }

  /** Closes the menu that is open in the tools window `doc` is part of, if there is one. */
  hide(doc) {
    openMenus.get(toolsOf(doc.defaultView).window)?.close();
  }

  /**
   * @param {number} screenX in CSS pixels of `doc`
   * @param {number} screenY
   * @param {Document} doc the menu goes when this document does
   * @param {number} [anchorHeight] how much above `screenY` must stay free when the menu opens upwards
   */
  popup(screenX, screenY, doc, anchorHeight = 0) {
    this.hide(doc);
    const owner = doc.defaultView;
    const { window } = toolsOf(owner);
    const scale = owner.devicePixelRatio / window.devicePixelRatio;
    const top = screenY * scale - window.mozInnerScreenY;
    new OpenMenu(this, window, owner, {
      left: screenX * scale - window.mozInnerScreenX,
      top,
      above: top - anchorHeight * scale,
    });
  }
}

/** A menu on screen, with the submenus open in it. */
class OpenMenu {
  #menu;
  #window;
  #doc;
  #layer;
  #abort = new AbortController();
  /** The panels, the menu first and each open submenu after its parent. */
  #levels = [];
  #timer = null;

  constructor(menu, window, owner, place) {
    this.#menu = menu;
    this.#window = window;
    this.#doc = window.document;
    openMenus.set(window, this);
    toolsOf(window).popups.set(this, () => this.close());

    this.#layer = this.#create("div", "rembrowse-menu-layer");
    this.#doc.documentElement.append(this.#layer);
    this.#addLevel(menu, place);

    const { signal } = this.#abort;
    const on = (target, types, listener, capture = false) => {
      for (const type of types) {
        target.addEventListener(type, listener, { signal, capture });
      }
    };
    on(this.#layer, ["pointerdown"], event => {
      if (event.target === this.#layer) {
        this.close();
      }
    });
    // A menu leaves the focus where it is, as Mozilla's do: "Paste" goes where the caret is, and
    // the editors of the tools close when they lose the focus
    on(this.#layer, ["mousedown", "contextmenu"], event => {
      event.preventDefault();
      event.stopPropagation();
    });
    on(this.#layer, ["click"], event => this.#onClick(event));
    on(this.#layer, ["pointermove"], event => this.#onMove(event));
    // So the keys are caught on their way to whatever has it, in whichever frame
    on(
      window.docShell.chromeEventHandler,
      ["keydown", "keypress", "keyup"],
      event => this.#onKey(event),
      true
    );
    on(window, ["resize"], () => this.#placeAll());
    on(owner, ["unload"], () => this.close());
    menu.emit("open");
  }

  close() {
    this.#hide();
    this.#menu.emit("close");
  }

  #hide() {
    this.#window.clearTimeout(this.#timer);
    this.#abort.abort();
    this.#layer.remove();
    toolsOf(this.#window).popups.delete(this);
    if (openMenus.get(this.#window) === this) {
      openMenus.delete(this.#window);
    }
  }

  #create(name, className, text) {
    const element = this.#doc.createElementNS(
      "http://www.w3.org/1999/xhtml",
      name
    );
    element.className = className;
    if (text) {
      element.textContent = text;
    }
    return element;
  }

  #addLevel(menu, place) {
    const panel = this.#create("div", "rembrowse-menu");
    panel.setAttribute("role", "menu");
    if (menu.id) {
      panel.id = menu.id;
    }
    const level = { panel, place, rows: new Map(), active: null };
    for (const item of menu.items) {
      if (!item.visible) {
        continue;
      }
      const row = this.#createRow(item);
      panel.append(row);
      if (item.type != "separator") {
        level.rows.set(row, item);
      }
    }
    this.#levels.push(level);
    this.#layer.append(panel);
    this.#place(level);
  }

  #createRow(item) {
    if (item.type == "separator") {
      const line = this.#create("div", "rembrowse-menu-separator");
      line.setAttribute("role", "separator");
      return line;
    }
    const row = this.#create("div", "rembrowse-menu-row");
    const ticked = item.type == "checkbox" || item.type == "radio";
    row.setAttribute("role", ticked ? `menuitem${item.type}` : "menuitem");
    if (ticked) {
      row.setAttribute("aria-checked", !!item.checked);
    }
    if (item.disabled) {
      row.setAttribute("aria-disabled", "true");
    }
    if (item.submenu) {
      row.setAttribute("aria-haspopup", "menu");
    }
    if (item.id) {
      row.id = item.id;
    }
    const mark = this.#create("span", "rembrowse-menu-mark");
    if (item.image) {
      mark.style.backgroundImage = `url("${CSS.escape(item.image)}")`;
    }
    row.append(mark, this.#create("span", "rembrowse-menu-label", label(item)));
    if (item.accelerator) {
      row.append(
        this.#create("span", "rembrowse-menu-keys", item.accelerator)
      );
    }
    return row;
  }

  #placeAll() {
    this.#levels.forEach(level => this.#place(level));
  }

  /** Puts a panel where it was asked for, moved as far as it takes to be all in the window. */
  #place({ panel, place }) {
    const { innerWidth, innerHeight } = this.#window;
    panel.style.maxHeight = `${innerHeight - 2 * EDGE}px`;
    const { width, height } = panel.getBoundingClientRect();
    let { left, top } = place;
    if (place.beside) {
      const row = place.beside.getBoundingClientRect();
      const parent = place.beside.parentNode.getBoundingClientRect();
      top = row.top;
      if (parent.right + width <= innerWidth - EDGE) {
        left = parent.right;
      } else if (parent.left - width >= EDGE) {
        left = parent.left - width;
      } else {
        // No room on either side: over the menu, below the row it belongs to
        left = innerWidth;
        top = row.bottom;
      }
    } else if (
      top + height > innerHeight - EDGE &&
      place.above - height >= EDGE
    ) {
      top = place.above - height;
    }
    const within = (value, most) => Math.max(EDGE, Math.min(value, most - EDGE));
    panel.style.left = `${within(left, innerWidth - width)}px`;
    panel.style.top = `${within(top, innerHeight - height)}px`;
  }

  #find(event) {
    const row = event.target.closest?.(".rembrowse-menu-row");
    const index = this.#levels.findIndex(level => level.rows.has(row));
    return index < 0 ? null : { index, row };
  }

  #onClick(event) {
    const found = this.#find(event);
    if (found) {
      this.#setActive(found.index, found.row);
      this.#choose();
    }
  }

  #onMove(event) {
    // A finger that scrolls a long menu hasn't settled on anything
    if (event.pointerType == "touch") {
      return;
    }
    const found = this.#find(event);
    if (!found || this.#levels[found.index].active === found.row) {
      return;
    }
    // On the way to a submenu the mouse crosses other rows, so what is open waits a moment
    const { index, row } = found;
    this.#mark(index, row);
    this.#window.clearTimeout(this.#timer);
    this.#timer = this.#window.setTimeout(() => {
      if (this.#levels[index]?.active === row) {
        this.#setActive(index, row);
        this.#openSubmenu(false);
      }
    }, SUBMENU_DELAY);
  }

  #mark(index, row, by = "pointer") {
    const level = this.#levels[index];
    level.active?.removeAttribute("data-active");
    level.active = row;
    if (row) {
      row.setAttribute("data-active", by);
      row.scrollIntoView({ block: "nearest" });
      level.rows.get(row).hover();
    }
  }

  /** Makes `row` the current one of its panel, and that panel the last one open. */
  #setActive(index, row) {
    this.#closeSubmenus(index);
    this.#mark(index, row);
  }

  #closeSubmenus(index) {
    this.#window.clearTimeout(this.#timer);
    while (this.#levels.length > index + 1) {
      this.#levels.pop().panel.remove();
    }
  }

  get #current() {
    const level = this.#levels.at(-1);
    return level.active && level.rows.get(level.active);
  }

  #openSubmenu(byKey) {
    const item = this.#current;
    if (!item?.submenu || item.disabled) {
      return false;
    }
    this.#addLevel(item.submenu, { beside: this.#levels.at(-1).active });
    if (byKey) {
      this.#step(1);
    }
    return true;
  }

  #choose(byKey = false) {
    const item = this.#current;
    if (!item || item.disabled || this.#openSubmenu(byKey)) {
      return;
    }
    // Off the screen first, but "close" last: whoever waits for it may drop what the item needs
    this.#hide();
    try {
      item.click();
    } finally {
      this.#menu.emit("close");
    }
  }

  #step(by, from = this.#levels.at(-1).active) {
    const rows = [...this.#levels.at(-1).rows.keys()];
    if (rows.length) {
      const at = from ? rows.indexOf(from) + by : by > 0 ? 0 : -1;
      this.#mark(this.#levels.length - 1, rows.at(at % rows.length), "key");
    }
  }

  #onKey(event) {
    // While a menu is open every key is for it
    event.preventDefault();
    event.stopImmediatePropagation();
    if (event.type != "keydown") {
      return;
    }
    switch (event.key) {
      case "ArrowDown":
        this.#step(1);
        break;
      case "ArrowUp":
        this.#step(-1);
        break;
      case "Home":
        this.#step(1, null);
        break;
      case "End":
        this.#step(-1, null);
        break;
      case "ArrowRight":
        this.#openSubmenu(true);
        break;
      case "ArrowLeft":
        if (this.#levels.length > 1) {
          this.#closeSubmenus(this.#levels.length - 2);
        }
        break;
      case "Enter":
      case " ":
        this.#choose(true);
        break;
      case "Escape":
        if (this.#levels.length > 1) {
          this.#closeSubmenus(this.#levels.length - 2);
        } else {
          this.close();
        }
        break;
      case "Tab":
        this.close();
        break;
      default:
        if (event.key.length == 1 && !event.ctrlKey && !event.metaKey) {
          this.#onLetter(event.key.toLowerCase());
        }
    }
  }

  /** Chooses the item with this access key, or goes to the next one that starts with the letter. */
  #onLetter(letter) {
    const index = this.#levels.length - 1;
    const rows = [...this.#levels[index].rows];
    const byAccessKey = rows.filter(
      ([, item]) => accessKey(item)?.toLowerCase() === letter
    );
    if (byAccessKey.length == 1) {
      this.#mark(index, byAccessKey[0][0], "key");
      this.#choose(true);
      return;
    }
    const matching = byAccessKey.length
      ? byAccessKey
      : rows.filter(([, item]) => label(item).toLowerCase().startsWith(letter));
    if (matching.length) {
      const at = matching.findIndex(
        ([row]) => row === this.#levels[index].active
      );
      this.#mark(index, matching[(at + 1) % matching.length][0], "key");
    }
  }
}

function localized(item, name) {
  const [message] = strings.formatMessagesSync([{ id: item.l10nID }]);
  return message?.attributes?.find(attribute => attribute.name == name)?.value;
}

function label(item) {
  return (item.l10nID ? localized(item, "label") : item.label) || "";
}

function accessKey(item) {
  return item.l10nID ? localized(item, "accesskey") : item.accesskey;
}

module.exports = Menu;
