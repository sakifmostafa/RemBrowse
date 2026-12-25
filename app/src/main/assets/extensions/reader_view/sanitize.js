/* This Source Code Form is part of RemBrowse. */

"use strict";

/* exported safeArticle, belongsInArticle */

// What the extractor returns is still the page's own markup, and the extractor is no sanitiser.
// So nothing of it is used as it is: it is parsed in a document without a window, where nothing
// runs or loads, and the article is built anew from the elements and attributes listed here.
// What isn't listed can't get through, whatever it is: scripts, event handlers, styles, frames,
// forms, plugins.

const HTML_NS = "http://www.w3.org/1999/xhtml";
const MATHML_NS = "http://www.w3.org/1998/Math/MathML";

const ATTRIBUTES = {
  a: ["href", "referrerpolicy"],
  img: ["src", "alt", "width", "height", "referrerpolicy", "crossorigin"],
  ol: ["start", "reversed", "type"],
  li: ["value"],
  td: ["colspan", "rowspan"],
  th: ["colspan", "rowspan", "scope"],
  time: ["datetime"],
  abbr: ["title"]
};
const EVERYWHERE = ["id", "lang", "dir"];

const ELEMENTS = new Set([
  "a", "abbr", "article", "aside", "b", "bdi", "bdo", "blockquote", "br", "caption", "cite", "code", "dd",
  "del", "details", "dfn", "div", "dl", "dt", "em", "figcaption", "figure", "h1", "h2", "h3", "h4", "h5",
  "h6", "hr", "i", "img", "ins", "kbd", "li", "mark", "ol", "p", "pre", "q", "rp", "rt", "ruby", "s",
  "samp", "section", "small", "span", "strong", "sub", "summary", "sup", "table", "tbody", "td", "tfoot",
  "th", "thead", "time", "tr", "u", "ul", "var", "wbr"
]);

const MATH_ELEMENTS = new Set([
  "math", "mfrac", "mi", "mn", "mo", "mover", "mpadded", "mroot", "mrow", "ms", "mspace", "msqrt",
  "mstyle", "msub", "msubsup", "msup", "mtable", "mtd", "mtext", "mtr", "munder", "munderover", "semantics"
]);

// Left out with everything inside. Any other element that isn't listed is replaced by what is in it.
const DROPPED = new Set([
  "annotation", "annotation-xml", "applet", "audio", "base", "button", "canvas", "embed", "frame", "frameset",
  "iframe", "input", "link", "meta", "noembed", "noframes", "noscript", "object", "option", "script", "select",
  "style", "svg", "template", "textarea", "title", "video", "xmp"
]);

const LINK_SCHEMES = new Set(["http:", "https:", "mailto:", "tel:"]);
// What a link's rel says about what the next page may know
const LINK_RULES = new Set(["noopener", "noreferrer"]);
const INLINE_PICTURE = /^data:image\/(png|jpeg|gif|webp|avif);/i;

// Deeper than any article; a page nested further would overrun the stack
const MAX_DEPTH = 256;

function resolved(address, base) {
  try {
    return new URL(address, base);
  } catch (e) {
    return null;
  }
}

function safeLink(address, base) {
  const url = resolved(address, base);
  return url && LINK_SCHEMES.has(url.protocol) ? url.href : null;
}

function safePicture(address, base) {
  const url = resolved(address, base);
  if (!url) {
    return null;
  }
  const isWeb = url.protocol === "http:" || url.protocol === "https:";
  return isWeb || INLINE_PICTURE.test(url.href) ? url.href : null;
}

// A picture that names itself only for several sizes of screen
function firstOfSet(set) {
  return (set || "").trim().split(/\s+/)[0].replace(/,$/, "");
}

function copyAttributes(from, to, name, base) {
  for (const attribute of [...EVERYWHERE, ...(ATTRIBUTES[name] || [])]) {
    const value = from.getAttribute(attribute);
    if (value === null || attribute === "href" || attribute === "src") {
      continue;
    }
    to.setAttribute(attribute, value);
  }
  if (name === "a") {
    const href = from.hasAttribute("href") ? safeLink(from.getAttribute("href"), base) : null;
    if (href) {
      to.setAttribute("href", href);
    }
    const rel = (from.getAttribute("rel") || "").toLowerCase().split(/\s+/).filter(token => LINK_RULES.has(token));
    if (rel.length) {
      to.setAttribute("rel", rel.join(" "));
    }
  }
}

// An address set by this script would be loaded with the extension's rights, past the page's own
// content policy. A copy of the element carries the same address without them, so the page's rules
// say what is loaded. The first one is made in [from]'s document, where nothing loads.
function picture(from, base) {
  const src = safePicture(from.getAttribute("src") || firstOfSet(from.getAttribute("srcset")), base);
  if (!src) {
    return null;
  }
  const img = from.ownerDocument.createElementNS(HTML_NS, "img");
  copyAttributes(from, img, "img", base);
  img.setAttribute("loading", "lazy");
  img.setAttribute("src", src);
  return img.cloneNode();
}

function copyChildren(from, to, target, base, depth) {
  for (const child of from.childNodes) {
    if (child.nodeType === Node.TEXT_NODE) {
      to.appendChild(target.createTextNode(child.data));
      continue;
    }
    if (child.nodeType !== Node.ELEMENT_NODE || depth > MAX_DEPTH) {
      continue;
    }
    const name = child.localName;
    if (DROPPED.has(name)) {
      continue;
    }
    if (name === "img" && child.namespaceURI === HTML_NS) {
      const img = picture(child, base);
      if (img) {
        to.appendChild(img);
      }
      continue;
    }
    let copy = null;
    if (child.namespaceURI === HTML_NS && ELEMENTS.has(name)) {
      copy = target.createElementNS(HTML_NS, name);
      copyAttributes(child, copy, name, base);
    } else if (child.namespaceURI === MATHML_NS && MATH_ELEMENTS.has(name)) {
      copy = target.createElementNS(MATHML_NS, name);
      if (name === "math" && child.getAttribute("display") === "block") {
        copy.setAttribute("display", "block");
      }
    }
    copyChildren(child, copy || to, target, base, depth + 1);
    if (copy) {
      to.appendChild(copy);
    }
  }
}

// Whether [node], with all that is in it, is made of what an article may have
function belongsInArticle(node) {
  if (node.nodeType !== Node.ELEMENT_NODE) {
    return true;
  }
  return [node, ...node.querySelectorAll("*")].every(element =>
    element.namespaceURI === MATHML_NS
      ? MATH_ELEMENTS.has(element.localName)
      : element.namespaceURI === HTML_NS && ELEMENTS.has(element.localName)
  );
}

// The article in [html] as a fragment for [target], made only of what is listed above
function safeArticle(html, target, base) {
  const inert = new DOMParser().parseFromString(html, "text/html");
  const fragment = target.createDocumentFragment();
  copyChildren(inert.body, fragment, target, base, 0);
  return fragment;
}
