package com.rembrowser.rembrowse.model

/** What the reader view can do with the page in a tab, as the page's own script last said. */
enum class ReaderState {
    /** The page isn't an article, or hasn't been looked at yet. */
    NONE,

    /** The page is an article; the reader can show it. */
    AVAILABLE,

    /** The article is being found. */
    OPENING,

    /** The article is shown alone, in the page's place. */
    OPEN
}

enum class ReaderFont { SERIF, SANS }

/** How wide the article's column may get; a narrow window is filled in any case. */
enum class ReaderWidth { NARROW, NORMAL, WIDE }

/** The reader's colours; [AUTO] is light or dark as the app is. */
enum class ReaderTheme { AUTO, LIGHT, SEPIA, DARK }

/** How the reader view shows articles, on every site. [size] is one of [SIZES], in CSS pixels. */
data class ReaderStyle(
    val size: Int = STANDARD_SIZE,
    val font: ReaderFont = ReaderFont.SERIF,
    val width: ReaderWidth = ReaderWidth.NORMAL,
    val theme: ReaderTheme = ReaderTheme.AUTO
) {
    /** The next size up, or down; the same style at either end. */
    fun larger(): ReaderStyle = copy(size = SIZES.firstOrNull { it > size } ?: size)
    fun smaller(): ReaderStyle = copy(size = SIZES.lastOrNull { it < size } ?: size)

    companion object {
        const val STANDARD_SIZE = 19
        val SIZES = listOf(15, 17, STANDARD_SIZE, 21, 24, 28, 32)

        /** A saved size, or null when it isn't one of [SIZES]. */
        fun sizeOrNull(size: Int): Int? = size.takeIf { it in SIZES }
    }
}
