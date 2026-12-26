/* This Source Code Form is part of RemBrowse. */

// In the process of a page, but outside of it: the page can neither see this nor reach it.

const lazy = {};

ChromeUtils.defineESModuleGetters(lazy, {
  E10SUtils: "resource://gre/modules/E10SUtils.sys.mjs"
});

const TABS = "RemBrowse:LinksBeside";
const XLINK = "http://www.w3.org/1999/xlink";

// A click that the app doesn't want is given back to the page, unless it was too long ago
const GIVE_BACK_MS = 2000;

// What may have a use of its own for a click: a menu's name, also where that is a link itself, or a
// link that asks first or sends more than its address (onclick, and what Rails goes by) …
const SWITCHES = `[aria-expanded], [aria-haspopup]:not([aria-haspopup="false"]), [role="checkbox"], [role="switch"], [role="tab"],
  [onclick], [data-confirm], [data-method], [data-turbo-confirm], [data-turbo-method]`;

// … and inside a link, "Watch later" on a film's picture
const CONTROLS = `${SWITCHES}, [role="button"], [role^="menuitem"], :read-write, [controls],
  button, input, label, select, summary, textarea`;

// Called after every listener of the page, whatever those have stopped
const LAST = { capture: true, mozSystemGroup: true };

export class LinksBesideChild extends JSWindowActorChild {
  // Called for every click on a page while any tab has its links open beside it, and only for the
  // user's: the engine leaves out those that a page makes itself
  handleEvent(event) {
    if (this.isLetThrough || !Services.cpmm.sharedData.get(TABS)?.has(this.browsingContext.browserId)) {
      return;
    }
    // As the engine has it: with a key held or another button, a click does something else
    if (event.button !== 0 || event.ctrlKey || event.shiftKey || event.altKey || event.metaKey) {
      return;
    }
    // What a sandbox keeps in or forbids would be free to go in another tab
    if (this.document.sandboxFlagsAsString !== null) {
      return;
    }
    const { link, isControl } = linkAround(event.composedTarget);
    const uri = link && addressOf(link);
    if (!uri) {
      return;
    }
    if (isControl) {
      this.takeWhatIsLeft(event, link, uri);
    } else {
      this.take(event, link, uri);
    }
  }

  take(event, link, uri) {
    event.preventDefault();
    event.stopImmediatePropagation();
    this.open(link, uri);
  }

  // First whoever has a use for the click: the page, and then the engine itself, for a form's
  // button, say. If it is to follow the link all the same, it says so with an event at the link.
  // That is listened for only while the engine deals with this click: later ones may be the page's.
  takeWhatIsLeft(click, link, uri) {
    const beforeFollowing = event => {
      if (event.composedTarget === link && !event.defaultPrevented) {
        this.take(event, link, uri);
      }
    };
    const afterPage = () => {
      link.addEventListener("DOMActivate", beforeFollowing, LAST);
      Services.tm.dispatchToMainThread(() => link.removeEventListener("DOMActivate", beforeFollowing, LAST));
    };
    click.currentTarget.addEventListener("click", afterPage, { ...LAST, once: true });
  }

  async open(link, uri) {
    const { policyContainer } = link.ownerDocument;
    const referrerInfo = Cc["@mozilla.org/referrer-info;1"].createInstance(Ci.nsIReferrerInfo);
    // By what the link says of it (rel, referrerpolicy), and else the page
    referrerInfo.initWithElement(link);
    const clicked = Date.now();
    let isTaken;
    try {
      isTaken = await this.sendQuery("LinkClicked", {
        url: uri.spec,
        referrerInfo: lazy.E10SUtils.serializeReferrerInfo(referrerInfo),
        policyContainer: policyContainer && lazy.E10SUtils.serializePolicyContainer(policyContainer)
      });
    } catch {
      // The page has gone meanwhile, or this was turned off
      return;
    }
    if (isTaken || Date.now() - clicked > GIVE_BACK_MS) {
      return;
    }
    this.isLetThrough = true;
    try {
      link.click?.();
    } finally {
      this.isLetThrough = false;
    }
  }
}

// The link that was clicked, also inside a closed shadow tree, and whether the click may be meant
// for a control in it instead
function linkAround(target) {
  let isControl = false;
  for (let node = target; node; node = node.flattenedTreeParentNode) {
    if (node.nodeType !== node.ELEMENT_NODE) {
      continue;
    }
    // The engine adds to the address where on the picture the click was
    if (node.matches("img[ismap]")) {
      return {};
    }
    if (node.matches(":any-link")) {
      return { link: node, isControl: isControl || node.matches(SWITCHES) };
    }
    isControl ||= node.matches(CONTROLS) && !isLookOfLink(node);
  }
  return {};
}

// A button that is all there is in a link, and has no form to send
function isLookOfLink(node) {
  return (
    node.matches(`:any-link > :is(button, [role="button"]):only-child:not(${SWITCHES})`) &&
    !node.form &&
    node.parentNode.textContent.trim() === node.textContent.trim()
  );
}

// Where a link leads, if that is a page to show beside this one
function addressOf(link) {
  // A file to save, or a link in a text being written, which the engine doesn't follow
  if (link.hasAttribute("download") || link.matches(":read-write")) {
    return null;
  }
  const written = link.getAttribute("href") ?? link.getAttributeNS(XLINK, "href") ?? "";
  // Many buttons are made of "#". Where the page has a <base>, that is the address of another page
  if (written.trim().startsWith("#")) {
    return null;
  }
  // SVG and MathML have links as well
  const address = typeof link.href === "string" ? link.href : written;
  let uri;
  try {
    uri = Services.io.newURI(address, null, link.baseURIObject);
  } catch {
    return null;
  }
  // Not a place in the page itself, nor the page itself
  return (uri.schemeIs("http") || uri.schemeIs("https")) && !uri.equalsExceptRef(link.ownerDocument.documentURIObject) ? uri : null;
}
