package com.rembrowser.rembrowse.util

import java.util.Base64

/**
 * Builds the small self-contained page shown when a navigation fails (no network, unknown host,
 * certificate problem...). Without it a failed load simply does nothing, which looks like a hang.
 */
object ErrorPages {

    fun buildHtml(failedUrl: String, title: String, message: String): String {
        val retry = if (UrlResolver.isWebUrl(failedUrl)) {
            // Loaded again, not gone to: this page has that address, so with a # in it the link would
            // only look for that place in here. The link itself is for opening it in a new tab, say.
            """<a class="retry" href="${escapeHtml(failedUrl)}" onclick="location.reload(); return false">Try again</a>"""
        } else {
            ""
        }
        return page(failedUrl, title, message, retry)
    }

    /**
     * The page for a site with no https while only secure connections are allowed. Open anyway
     * asks the engine to let this site through until it is closed (`reloadWithHttpsOnlyException`,
     * which only an error page can call), and Go back leaves. As on Firefox's own page, Open
     * anyway answers only once the page has been in front for a second, so that the second click
     * of a double-click, or one aimed at whatever was there before, can't press it.
     *
     * @param openAtOnce for a server on the user's own network, which is let through without
     *   asking: the engine exempts local IP addresses itself, but not local names.
     */
    fun buildHttpsOnlyHtml(failedUrl: String, openAtOnce: Boolean): String {
        val actions = """
            <button class="retry" autofocus onclick="history.length > 1 ? history.back() : location.replace('about:blank')">Go back</button>
            <button class="other" id="open" aria-disabled="true">Open anyway</button>
            <p class="note">Open anyway lasts for this site until RemBrowse restarts.</p>
            <script>
              (function () {
                var open = document.getElementById('open'), timer;
                function hold() { clearTimeout(timer); open.setAttribute('aria-disabled', 'true'); }
                function wait() {
                  hold();
                  timer = setTimeout(function () { open.removeAttribute('aria-disabled'); }, $HOLD_MILLIS);
                }
                open.addEventListener('click', function () {
                  if (open.hasAttribute('aria-disabled')) wait(); else document.reloadWithHttpsOnlyException();
                });
                addEventListener('blur', hold);
                addEventListener('focus', function () { if (open.hasAttribute('aria-disabled')) wait(); });
                wait();
              })();
            </script>
        """
        val atOnce = if (openAtOnce) "<script>document.reloadWithHttpsOnlyException()</script>" else ""
        return page(
            failedUrl,
            "This site has no secure connection",
            "You asked RemBrowse to use secure connections only. Without one, others on the network " +
                "can read and change what you send and receive here.",
            actions + atOnce
        )
    }

    /** How long a button that lowers security waits before it answers. */
    private const val HOLD_MILLIS = 1_000

    private fun page(failedUrl: String, title: String, message: String, actions: String): String {
        val safeTitle = escapeHtml(title)
        val safeMessage = escapeHtml(message)
        val safeUrl = escapeHtml(failedUrl)
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>$safeTitle</title>
            <style>
              :root { color-scheme: light dark; --bg:#ffffff; --fg:#09090b; --muted:#52525b; --line:#e4e4e7; --accent:#2563eb; --on-accent:#ffffff; }
              @media (prefers-color-scheme: dark) {
                :root { --bg:#0f0f10; --fg:#fafafa; --muted:#a1a1aa; --line:#3f3f46; --accent:#60a5fa; --on-accent:#0b1220; }
              }
              html, body { height: 100%; margin: 0; }
              body { background: var(--bg); color: var(--fg); font: 16px/1.5 system-ui, sans-serif;
                     display: flex; align-items: center; justify-content: center; }
              main { max-width: 30rem; padding: 2rem 1.5rem; }
              h1 { font-size: 1.375rem; font-weight: 600; line-height: 1.3; margin: 0 0 .5rem; }
              p { color: var(--muted); margin: 0 0 1rem; }
              .url { border-top: 1px solid var(--line); padding-top: 1rem; font-size: .875rem;
                     overflow-wrap: anywhere; }
              .retry { display: inline-block; margin-top: .5rem; padding: .625rem 1.25rem; border-radius: 999px;
                       background: var(--accent); color: var(--on-accent); font-weight: 600; text-decoration: none; }
              .retry:focus-visible, .other:focus-visible { outline: 2px solid var(--fg); outline-offset: 2px; }
              button { font: inherit; cursor: pointer; min-height: 2.75rem; margin-right: .5rem; border: 0; }
              .other { margin-top: .5rem; padding: .625rem 1.25rem; border-radius: 999px; background: transparent;
                       color: var(--fg); border: 1px solid var(--muted); font-weight: 600; }
              button[aria-disabled] { opacity: .5; cursor: default; }
              .note { margin-top: 1rem; font-size: .875rem; }
            </style>
            </head>
            <body>
            <main>
              <h1>$safeTitle</h1>
              <p>$safeMessage</p>
              <p class="url">$safeUrl</p>
              $actions
            </main>
            </body>
            </html>
        """.trimIndent()
    }

    fun buildDataUrl(failedUrl: String, title: String, message: String): String =
        dataUrl(buildHtml(failedUrl, title, message))

    fun buildHttpsOnlyDataUrl(failedUrl: String, openAtOnce: Boolean): String =
        dataUrl(buildHttpsOnlyHtml(failedUrl, openAtOnce))

    private fun dataUrl(html: String): String {
        val encoded = Base64.getEncoder().encodeToString(html.toByteArray(Charsets.UTF_8))
        return "data:text/html;charset=utf-8;base64,$encoded"
    }

    /** The failed URL is attacker-influenced, so everything interpolated into the page is escaped. */
    fun escapeHtml(text: String): String = buildString(text.length + 16) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }
}
