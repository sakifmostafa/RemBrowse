package com.rembrowser.rembrowse.model

/** One press of a zoom key, one turn of the wheel or one click of a zoom button. */
enum class ZoomChange { LARGER, SMALLER, RESET }

/**
 * How large web pages are laid out, in percent. A page is laid out again at its level, as in a
 * desktop browser; the pinch zoom on a touchscreen, which magnifies it, is apart from this.
 */
object PageZoom {
    const val STANDARD = 100

    /** The levels there are, as in desktop browsers. */
    val LEVELS = listOf(50, 67, 75, 80, 90, 100, 110, 125, 150, 175, 200)

    /** Sites with a level of their own that are kept; the ones set longest ago drop off. */
    const val MAX_SITES = 500

    /** The next level up from [percent], or [percent] when it is the largest. */
    fun larger(percent: Int): Int = LEVELS.firstOrNull { it > percent } ?: percent

    /** The next level down from [percent], or [percent] when it is the smallest. */
    fun smaller(percent: Int): Int = LEVELS.lastOrNull { it < percent } ?: percent

    /** [percent] if it is a level there is (a saved one may not be), otherwise null. */
    fun levelOrNull(percent: Int): Int? = percent.takeIf { it in LEVELS }

    /**
     * What a level is remembered under: the host of a web page's [url], the same for http and
     * https and for every port. Null for anything that is not a web page.
     */
    fun siteOf(url: String): String? {
        val origin = SiteOrigins.originOf(url) ?: return null
        val authority = origin.substringAfter("://")
        val host = if (authority.startsWith("[")) {
            authority.substring(1).substringBefore(']')
        } else {
            authority.substringBefore(':')
        }
        return host.lowercase().ifBlank { null }
    }
}

/** The zoom the page at [url] is shown at, in a private tab if [isPrivate]. */
fun BrowserUiState.zoomOf(url: String, isPrivate: Boolean = false): Int =
    (if (isPrivate) PageZoom.siteOf(url)?.let(privateZoom::get) else null) ?: settings.zoomFor(url)

/**
 * This state with the site of [url] zoomed by [change], or null when nothing changes. This is the
 * one place that decides where a site's level goes: into the settings, which are saved, or, from
 * a private tab, into [BrowserUiState.privateZoom], which is not.
 */
fun BrowserUiState.zoomed(change: ZoomChange, url: String, isPrivate: Boolean = false): BrowserUiState? {
    val site = PageZoom.siteOf(url) ?: return null
    val current = zoomOf(url, isPrivate)
    val next = when (change) {
        ZoomChange.LARGER -> PageZoom.larger(current)
        ZoomChange.SMALLER -> PageZoom.smaller(current)
        ZoomChange.RESET -> settings.pageZoom
    }
    if (next == current) return null
    // What the site has without a level here: not stored, so that it follows that one
    val without = if (isPrivate) settings.zoomFor(url) else settings.pageZoom
    val others = (if (isPrivate) privateZoom else settings.siteZoom) - site
    val sites = (if (next == without) others else others + (site to next))
        .entries.toList().takeLast(PageZoom.MAX_SITES).associate { it.toPair() }
    return if (isPrivate) copy(privateZoom = sites) else copy(settings = settings.copy(siteZoom = sites))
}
