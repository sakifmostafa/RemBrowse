/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Some panels (storage, the style editor) have their menus as XUL in their pages: `<menupopup>`s,
// opened by code or by the `context` attribute of an element. Android shows no XUL pop-ups, so
// here each is shown as one of framework/menu.js instead: with the same rows, the "popupshowing"
// event in which the panel prepares them, and the "command" event when one is chosen.

const Menu = require("resource://devtools/client/framework/menu.js");
const MenuItem = require("resource://devtools/client/framework/menu-item.js");

/** Makes the XUL menus of a panel's page work. Does nothing to a page without any. */
exports.replaceMenus = function (window) {
  const { document } = window;
  if (!document.documentElement.matches("window")) {
    return;
  }
  window.XULPopupElement.prototype.openPopupAtScreen = function (x, y) {
    show(this, x, y);
  };
  document.addEventListener("contextmenu", event => {
    const id = event.target.closest?.("[context]")?.getAttribute("context");
    const popup = !event.defaultPrevented && id && document.getElementById(id);
    if (popup) {
      event.preventDefault();
      show(popup, event.screenX, event.screenY);
    }
  });
};

async function show(popup, screenX, screenY) {
  const { ownerDocument: document } = popup;
  const window = document.defaultView;
  const showing = new window.Event("popupshowing", {
    bubbles: true,
    cancelable: true,
  });
  if (!popup.dispatchEvent(showing)) {
    return;
  }
  // The panel may just have changed what the texts are about ("Delete <name>")
  await document.l10n?.translateFragment(popup);
  const menu = menuFrom(popup);
  menu.once("close", () =>
    popup.dispatchEvent(new window.Event("popuphidden", { bubbles: true }))
  );
  menu.popup(screenX, screenY, document);
}

function menuFrom(popup) {
  const menu = new Menu({ id: popup.id });
  for (const node of popup.children) {
    if (node.localName == "menuseparator") {
      menu.append(new MenuItem({ type: "separator", visible: !node.hidden }));
      continue;
    }
    // What a <command> says about itself holds for the rows that stand for it
    const command = popup.ownerDocument.getElementById(
      node.getAttribute("command")
    );
    const submenu = node.querySelector(":scope > menupopup");
    menu.append(
      new MenuItem({
        id: node.id,
        label: node.getAttribute("label"),
        accesskey: node.getAttribute("accesskey"),
        accelerator: node.getAttribute("acceltext"),
        type: node.getAttribute("type") || "normal",
        checked: isSet(node, "checked"),
        disabled: isSet(node, "disabled") || isSet(command, "disabled"),
        visible: !node.hidden,
        submenu: submenu && menuFrom(submenu),
        click: () => choose(node),
      })
    );
  }
  return menu;
}

function isSet(node, name) {
  return !!node?.hasAttribute(name) && node.getAttribute(name) != "false";
}

function choose(node) {
  if (node.getAttribute("type") == "checkbox") {
    node.toggleAttribute("checked", !isSet(node, "checked"));
  }
  node.doCommand();
}
