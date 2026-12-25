package com.rembrowser.rembrowse.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The developer tools' part of what they share with their page, kept apart for each of the two places they can be in. */
data class DevToolsShares(val beside: Float = BESIDE, val below: Float = BELOW) {

    fun of(isBeside: Boolean): Float = if (isBeside) beside else below

    fun with(isBeside: Boolean, share: Float): DevToolsShares {
        val sound = share.coerceIn(0f, 1f)
        return if (isBeside) copy(beside = sound) else copy(below = sound)
    }

    companion object {
        /** In the narrowest pane with the tools at the side, this gives either what it needs. */
        const val BESIDE = 400f / (480f + 400f)
        const val BELOW = 0.5f
    }
}

/** Who in a pane is typed into. */
enum class PaneTyping { PAGE, DEV_TOOLS, NEITHER }

/** How a pane is divided between its page and the page's developer tools, in pixels. */
data class DevToolsPlace(
    /** The tools are right of the page, or else below it. */
    val isBeside: Boolean,
    /** The width of the page beside the tools, or its height above them. */
    val page: Int,
    val tools: Int,
    /** What the on-screen keyboard has taken of the page's height. */
    val takenFromPage: Int,
    /** The tools' part is reckoned from this: what the two share while no keyboard is up. */
    private val shared: Int,
    private val toolsAtRest: Float,
    /** How much further the divider goes at rest than here. */
    private val stretch: Float
) {
    /** The tools' share once the divider has gone [travel] pixels to the right of here, or down. */
    fun shareAfter(travel: Float): Float =
        if (shared <= 0) 0f else ((toolsAtRest - travel * stretch) / shared).coerceIn(0f, 1f)

    companion object {
        /** In dp of the screen, whatever the size of RemBrowse's own interface: both are pages. */
        private const val PAGE_BESIDE = 480f
        private const val TOOLS_BESIDE = 400f

        /** How far the divider can be moved. */
        private const val LEAST_PAGE_BESIDE = 240f
        private const val LEAST_TOOLS_BESIDE = 320f
        private const val LEAST_PAGE_ABOVE = 96f
        private const val LEAST_TOOLS_BELOW = 160f

        /**
         * Divides a pane of [width] by [height] pixels with a divider of [gap].
         *
         * An on-screen keyboard that has taken [keyboard] pixels of the pane's height takes them from
         * whichever of the two isn't typed into ([typing]), as far as that has them: so the line
         * being typed stays where it was, above the keyboard.
         */
        fun of(
            width: Int,
            height: Int,
            gap: Int,
            /** Pixels in one dp of the screen. */
            density: Float,
            shares: DevToolsShares,
            keyboard: Int = 0,
            typing: PaneTyping = PaneTyping.NEITHER
        ): DevToolsPlace {
            if (width - gap >= (PAGE_BESIDE + TOOLS_BESIDE) * density) {
                val shared = width - gap
                val tools = toolsOf(shared, shares.beside, LEAST_PAGE_BESIDE * density, LEAST_TOOLS_BESIDE * density)
                return DevToolsPlace(true, shared - tools, tools, keyboard, shared, tools.toFloat(), 1f)
            }
            val left = max(height - gap, 0)
            val shared = left + keyboard
            val tools = toolsOf(shared, shares.below, LEAST_PAGE_ABOVE * density, LEAST_TOOLS_BELOW * density)
            val page = shared - tools
            return when (typing) {
                PaneTyping.DEV_TOOLS -> {
                    val now = min(tools, left)
                    DevToolsPlace(false, left - now, now, page - (left - now), shared, now.toFloat(), 1f)
                }
                PaneTyping.PAGE -> {
                    val now = min(page, left)
                    DevToolsPlace(false, now, left - now, page - now, shared, (shared - now).toFloat(), 1f)
                }
                PaneTyping.NEITHER -> {
                    val part = if (shared == 0) 1f else left.toFloat() / shared
                    val now = (page * part).roundToInt()
                    DevToolsPlace(false, now, left - now, page - now, shared, tools.toFloat(), if (part == 0f) 1f else 1f / part)
                }
            }
        }

        /** The tools' part of [shared], with at least so much for either where there is room for that. */
        private fun toolsOf(shared: Int, share: Float, leastPage: Float, leastTools: Float): Int {
            val least = leastPage + leastTools
            if (shared < least) return (shared * leastTools / least).roundToInt()
            return (shared * share).coerceIn(leastTools, shared - leastPage).roundToInt()
        }
    }
}
