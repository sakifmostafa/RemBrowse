/* This Source Code Form is part of RemBrowse. */

"use strict";

/* exported PAGE_STYLE, READER_STYLE, styleReader */

// The page itself, while its article is shown: everything but the reader is out of sight, and
// nothing the page set on its root or its body reaches the reader (a root that doesn't scroll, a
// filter). Text that is in the body itself can't be hidden with the elements: it is made
// invisible, and takes no room.
// This sheet is put before all of the page's: of all "!important" rules, those in the first layer win.
const PAGE_STYLE = `
@layer rembrowse-reader {
  :root {
    all: revert !important;
    display: block !important;
    overflow: auto !important;
    background: none !important;
  }
  :root > body {
    all: revert !important;
    display: block !important;
    margin: 0 !important;
    visibility: hidden !important;
    font-size: 0 !important;
  }
  :root::before, :root::after, :root > body::before, :root > body::after { content: none !important; }
  :root > :not(body), :root > body > :not(rembrowse-reader) { display: none !important; }
}
`;

// Text on each background is at least 7:1, links at least 4.5:1. The article lies on top of what the
// page shows all the same: an element with a shadow root can insist on being seen.
const READER_STYLE = `
:host {
  all: initial !important;
  display: block !important;
  position: relative !important;
  z-index: 2147483647 !important;
}
.paper {
  --paper: #ffffff; --ink: #1f1f23; --faint: #55555e; --line: #d9d9de; --link: #7b1e3a; --block: #f3f3f5;
  color-scheme: light;
  box-sizing: border-box;
  min-height: 100vh;
  padding: 32px max(20px, env(safe-area-inset-right)) 96px max(20px, env(safe-area-inset-left));
  background: var(--paper);
  color: var(--ink);
  font-size: var(--size, 19px);
  line-height: 1.6;
  overflow-wrap: break-word;
  text-align: start;
}
.paper.sepia {
  --paper: #f5ecd9; --ink: #3b2f20; --faint: #65553f; --line: #dccdb0; --link: #7b1e3a; --block: #ebdfc6;
}
.paper.dark {
  --paper: #17181c; --ink: #e6e6ea; --faint: #a9a9b3; --line: #3a3b42; --link: #f0a5b8; --block: #23242a;
  color-scheme: dark;
}
@media (prefers-color-scheme: dark) {
  .paper.auto {
    --paper: #17181c; --ink: #e6e6ea; --faint: #a9a9b3; --line: #3a3b42; --link: #f0a5b8; --block: #23242a;
    color-scheme: dark;
  }
}
.paper.serif { font-family: "Noto Serif", Georgia, serif; }
.paper.sans { font-family: Roboto, "Noto Sans", system-ui, sans-serif; }
.column { margin: 0 auto; max-width: 36em; }
.narrow .column { max-width: 28em; }
.wide .column { max-width: 50em; }
header { margin-bottom: 1.6em; padding-bottom: 1.2em; border-bottom: 1px solid var(--line); }
header p { margin: .3em 0 0; font-size: .85em; color: var(--faint); }
h1, h2, h3, h4, h5, h6 { line-height: 1.25; margin: 1.5em 0 .5em; }
h1 { font-size: 1.6em; }
header h1 { font-size: 1.8em; margin: 0 0 .4em; }
h2 { font-size: 1.4em; }
h3 { font-size: 1.2em; }
h4, h5, h6 { font-size: 1em; }
p, ul, ol, dl, blockquote, figure, pre, table { margin: 0 0 1.1em; }
a { color: var(--link); text-decoration: underline; text-underline-offset: .15em; }
a:focus-visible, summary:focus-visible, .scrolls:focus-visible { outline: 2px solid var(--link); outline-offset: 2px; border-radius: 2px; }
img { max-width: 100%; height: auto; }
figure { margin-inline: 0; }
figure img, p > img:only-child { display: block; margin-inline: auto; }
figcaption, .caption, .wp-caption-text, caption { font-size: .8em; color: var(--faint); margin-top: .5em; }
blockquote { margin-inline: 0; padding-inline-start: 1em; border-inline-start: 3px solid var(--line); }
code, kbd, samp, pre { font-family: "Roboto Mono", monospace; font-size: .88em; background: var(--block); border-radius: 4px; }
code, kbd, samp { padding: .1em .3em; }
pre { padding: .9em 1em; white-space: pre; }
pre code { padding: 0; font-size: 1em; background: none; }
.scrolls { overflow-x: auto; margin-bottom: 1.1em; }
.scrolls > * { margin-bottom: 0; }
pre { width: max-content; min-width: 100%; box-sizing: border-box; }
table { border-collapse: collapse; font: inherit; font-size: .9em; color: inherit; white-space: inherit; }
th, td { padding: .4em .6em; border: 1px solid var(--line); text-align: start; vertical-align: top; }
hr { border: 0; border-top: 1px solid var(--line); margin: 2em 0; }
@media print {
  .paper { --paper: #fff; --ink: #000; --faint: #444; --line: #bbb; --link: #000; --block: #fff; color-scheme: light; padding: 0; }
}
`;

const SIZES = { min: 12, max: 40 };

// Puts the look the app names on the reader's page
function styleReader(paper, style) {
  const one = (value, choices) => (choices.includes(value) ? value : choices[0]);
  paper.className = [
    "paper",
    one(style.theme, ["auto", "light", "sepia", "dark"]),
    one(style.font, ["serif", "sans"]),
    one(style.width, ["normal", "narrow", "wide"])
  ].join(" ");
  const size = Number(style.size);
  if (size >= SIZES.min && size <= SIZES.max) {
    paper.style.setProperty("--size", `${size}px`);
  }
}
