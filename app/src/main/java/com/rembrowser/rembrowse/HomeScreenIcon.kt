package com.rembrowser.rembrowse

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.rembrowser.rembrowse.model.AccentColor
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.SiteIcons
import com.rembrowser.rembrowse.ui.theme.remColorScheme
import com.rembrowser.rembrowse.util.UrlResolver
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The picture of a page's shortcut, for an adaptive icon: a square on which the site's icon lies in
 * the middle, for the launcher to cut into its own shape. [isLetter] when the site's letter had to
 * stand in for an icon.
 */
class HomeScreenIcon(val bitmap: Bitmap, val isLetter: Boolean) {

    companion object {
        /** An adaptive icon's square, of which launchers show no more than [SHOWN_DP] in the middle. */
        const val SQUARE_DP = 108
        const val SHOWN_DP = 72

        /** A square this large still lies whole in the circle of 66dp that every launcher shows. */
        private const val SITE_ICON_DP = 46

        /** A small icon is enlarged this much, or up to this size: any more, and it is a blur. */
        private const val MAX_ENLARGED = 2f
        private const val SMALL_ICON_DP = 24

        private const val LETTER_DP = 36

        /** For one address, and for all of them: the user waits for it. */
        private const val ADDRESS_MILLIS = 2_000L
        private const val ALL_MILLIS = 5_000L

        /** How far the colours of an edge may differ and still be one colour, as in a JPEG. */
        private const val SAME_COLOR = 16
        private const val SOLID = 250

        /** The luminance from which a picture is lost on white. */
        private const val PALE = 0.8

        /** The picture for [page], from the best icon its site has that loads now, else its letter. */
        suspend fun load(
            context: Context,
            page: HomeScreenPage,
            declared: Map<String, List<DeclaredSiteIcon>>
        ): HomeScreenIcon {
            val density = context.resources.displayMetrics.density
            val side = (SITE_ICON_DP * density).roundToInt()
            val drawn = withTimeoutOrNull(ALL_MILLIS) {
                SiteIcons.addressesForHomeScreen(page.url, declared, side).firstNotNullOfOrNull { address ->
                    withTimeoutOrNull(ADDRESS_MILLIS) { iconAt(address, side, context) }?.let { draw(it, density) }
                }
            }
            return drawn?.let { HomeScreenIcon(it, isLetter = false) }
                ?: HomeScreenIcon(drawLetter(UrlResolver.monogram(page.url, page.name), density), isLetter = true)
        }

        /**
         * Through the loader the rail's icons come from, and so with its rules for what may be
         * fetched. An icon smaller than [side] comes as it is, for [draw] to enlarge.
         */
        private suspend fun iconAt(address: String, side: Int, context: Context): Bitmap? {
            val request = ImageRequest.Builder(context).data(address).size(side).precision(Precision.INEXACT)
                .allowHardware(false).build()
            return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }

        /** [icon] whole in the middle of a plain square, or null when there is nothing to see in it. */
        internal suspend fun draw(icon: Bitmap, density: Float): Bitmap? = withContext(Dispatchers.Default) {
            val around = colorAround(icon) ?: return@withContext null
            val longest = maxOf(icon.width, icon.height)
            val size = (longest * MAX_ENLARGED).coerceIn(SMALL_ICON_DP * density, SITE_ICON_DP * density)
            val halfWidth = size * icon.width / longest / 2
            val halfHeight = size * icon.height / longest / 2
            square(density, around) { center ->
                val place = RectF(center - halfWidth, center - halfHeight, center + halfWidth, center + halfHeight)
                drawBitmap(icon, null, place, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        }

        /** [letter] as the rail shows it. In the light theme's colours: the launcher's own theme is not known here. */
        internal fun drawLetter(letter: String, density: Float): Bitmap = square(density, colors.surfaceContainer.toArgb()) { center ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.onSurfaceVariant.toArgb()
                textAlign = Paint.Align.CENTER
                textSize = LETTER_DP * density
                typeface = Typeface.create(Typeface.DEFAULT, 500, false)
            }
            val bounds = Rect().also { paint.getTextBounds(letter, 0, letter.length, it) }
            drawText(letter, center, center - bounds.exactCenterY(), paint)
        }

        private val colors = remColorScheme(darkTheme = false, accent = AccentColor.MAROON)

        private inline fun square(density: Float, color: Int, draw: Canvas.(center: Float) -> Unit): Bitmap {
            val side = (SQUARE_DP * density).roundToInt()
            return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { bitmap ->
                Canvas(bitmap).apply { drawColor(color) }.draw(side / 2f)
            }
        }

        /**
         * What goes around [icon]: the colour of its edge where that is one solid colour, so that it
         * goes on without a seam, else white, or dark for a picture that would be lost on white.
         * Null when nothing of it shows.
         */
        private fun colorAround(icon: Bitmap): Int? {
            val width = icon.width
            val pixels = IntArray(width * icon.height).also { icon.getPixels(it, 0, width, 0, 0, width, icon.height) }
            val edge = pixels.filterIndexed { index, _ ->
                index < width || index >= pixels.size - width || index % width == 0 || index % width == width - 1
            }
            if (edge.all { Color.alpha(it) >= SOLID && isNear(it, edge.first()) }) {
                return ColorUtils.setAlphaComponent(edge.first(), 0xFF)
            }
            var shown = 0.0
            var light = 0.0
            for (pixel in pixels) {
                val alpha = Color.alpha(pixel) / 255.0
                if (alpha == 0.0) continue
                shown += alpha
                light += alpha * ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(pixel, 0xFF))
            }
            return when {
                shown < 1 -> null
                light / shown > PALE -> colors.inverseSurface.toArgb()
                else -> Color.WHITE
            }
        }

        private fun isNear(one: Int, other: Int): Boolean =
            abs(Color.red(one) - Color.red(other)) <= SAME_COLOR &&
                abs(Color.green(one) - Color.green(other)) <= SAME_COLOR &&
                abs(Color.blue(one) - Color.blue(other)) <= SAME_COLOR
    }
}
