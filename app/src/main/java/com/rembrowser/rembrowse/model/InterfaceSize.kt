package com.rembrowser.rembrowse.model

/**
 * How large RemBrowse's own interface is (toolbar, tab rail, menus, dialogs, Settings), in percent
 * of what Android's display size makes it. Web pages have a size of their own: [PageZoom].
 */
object InterfaceSize {
    const val STANDARD = 100

    /**
     * The sizes there are. Steps rather than any number, so that no typed or saved value can make
     * the interface unusable.
     */
    val STEPS = listOf(80, 90, 100, 110, 125, 150)

    /**
     * The width, in dp, that is always left to an enlarged interface: the narrowest one it is laid
     * out for, so that Settings, and with it the way back, stays in reach.
     */
    const val MIN_WIDTH_DP = 320

    /** The next step up from [percent], or [percent] when it is the largest. */
    fun larger(percent: Int): Int = STEPS.firstOrNull { it > percent } ?: percent

    /** The next step down from [percent], or [percent] when it is the smallest. */
    fun smaller(percent: Int): Int = STEPS.lastOrNull { it < percent } ?: percent

    /** [percent] if it is a step there is (a saved one may not be), otherwise null. */
    fun stepOrNull(percent: Int): Int? = percent.takeIf { it in STEPS }

    /**
     * Whether a window whose narrower side is [widthDp] has room for the interface at [percent].
     * It always has for the standard size and the smaller ones, which leave more than that.
     */
    fun fits(percent: Int, widthDp: Int): Boolean =
        percent <= STANDARD || widthDp * STANDARD >= MIN_WIDTH_DP * percent

    /** The size in force where [chosen] is set: the largest step up to it that [fits]. */
    fun inForce(chosen: Int, widthDp: Int): Int =
        STEPS.lastOrNull { it <= chosen && fits(it, widthDp) } ?: STANDARD
}
