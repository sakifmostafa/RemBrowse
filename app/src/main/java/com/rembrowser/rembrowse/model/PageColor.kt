package com.rembrowser.rembrowse.model

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A colour a page's colour field holds, as the three things the colour dialog's sliders set:
 * [hue] from 0 to 360, [saturation] and [brightness] from 0 to 1. Kept this way rather than as
 * red, green and blue, so a slider taken down to black or grey and up again finds its hue back.
 */
data class PageColor(val hue: Float, val saturation: Float, val brightness: Float) {

    /** The colour as `0xRRGGBB`. */
    val rgb: Int
        get() {
            val chroma = brightness * saturation
            val sixth = (hue % 360f) / 60f
            val second = chroma * (1 - abs(sixth % 2 - 1))
            val (red, green, blue) = when (sixth.toInt()) {
                0 -> Triple(chroma, second, 0f)
                1 -> Triple(second, chroma, 0f)
                2 -> Triple(0f, chroma, second)
                3 -> Triple(0f, second, chroma)
                4 -> Triple(second, 0f, chroma)
                else -> Triple(chroma, 0f, second)
            }
            val lift = brightness - chroma
            fun channel(value: Float) = ((value + lift) * 255).roundToInt().coerceIn(0, 255)
            return (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
        }

    /** What the field takes: `#rrggbb`. */
    val fieldValue: String get() = fieldValueOf(rgb)

    companion object {
        private val HEX = Regex("#?([0-9a-fA-F]{6})")

        fun fieldValueOf(rgb: Int): String = "#" + (rgb and 0xFFFFFF).toString(16).padStart(6, '0')

        /** The colour in [text], written `#rrggbb` as fields hold it, or typed without the `#`. */
        fun parse(text: String?): PageColor? =
            text?.trim()?.let(HEX::matchEntire)?.let { of(it.groupValues[1].toInt(16)) }

        fun of(rgb: Int): PageColor {
            val red = (rgb shr 16 and 0xFF) / 255f
            val green = (rgb shr 8 and 0xFF) / 255f
            val blue = (rgb and 0xFF) / 255f
            val most = maxOf(red, green, blue)
            val spread = most - minOf(red, green, blue)
            val sixth = when {
                spread == 0f -> 0f
                most == red -> ((green - blue) / spread + 6) % 6
                most == green -> (blue - red) / spread + 2
                else -> (red - green) / spread + 4
            }
            return PageColor(hue = sixth * 60, saturation = if (most == 0f) 0f else spread / most, brightness = most)
        }
    }
}
