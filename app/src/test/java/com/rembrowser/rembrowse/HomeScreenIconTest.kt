package com.rembrowser.rembrowse

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.ImageRequest
import com.rembrowser.rembrowse.engine.EngineFetch
import com.rembrowser.rembrowse.engine.TestIcons
import com.rembrowser.rembrowse.engine.iconImageLoader
import com.rembrowser.rembrowse.model.AccentColor
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.ui.theme.remColorScheme
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.hypot
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebResponse
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The picture of a page's shortcut: which of its site's icons it is, and that no launcher's shape cuts it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenIconTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Each test's own host, so none finds another's icons in the disk cache. */
    private val site = "https://site-${UUID.randomUUID()}.test"
    private val asked = CopyOnWriteArrayList<String>()
    private val light = remColorScheme(darkTheme = false, accent = AccentColor.MAROON)

    @OptIn(DelicateCoilApi::class)
    @After
    fun tearDown() = SingletonImageLoader.reset()

    /** Serves a square of the colour given at each of [found], see [servePictures]. */
    private fun serve(vararg found: Pair<String, Int>, silent: String? = null) =
        servePictures(found.associate { (address, color) -> address to TestIcons.png(64, color) }, silent)

    /** Serves each of [found]; nothing ever comes from [silent], and a 404 from anywhere else. */
    @OptIn(DelicateCoilApi::class)
    private fun servePictures(found: Map<String, ByteArray>, silent: String? = null) {
        val engine = EngineFetch { request, _ ->
            asked += request.uri
            if (request.uri == silent) awaitCancellation()
            val picture = found[request.uri]
            WebResponse.Builder(request.uri)
                .statusCode(if (picture != null) 200 else 404)
                .header("Content-Type", if (picture != null) "image/png" else "text/html")
                .body(ByteArrayInputStream(picture ?: "Not found".toByteArray()))
                .build()
        }
        SingletonImageLoader.setUnsafe(iconImageLoader(context, engine))
    }

    private fun load(vararg declared: DeclaredSiteIcon) = runBlocking(Dispatchers.IO) {
        HomeScreenIcon.load(context, HomeScreenPage("$site/page", "Page"), mapOf(site to declared.toList()))
    }

    private fun drawn(icon: Bitmap): Bitmap? = runBlocking { HomeScreenIcon.draw(icon, DENSITY) }

    /** An icon [width] by [height] pixels: [color], with [edge] as its outermost pixels. */
    private fun icon(width: Int, height: Int, color: Int, edge: Int = Color.TRANSPARENT): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(edge)
            Canvas(this).drawRect(1f, 1f, width - 1f, height - 1f, Paint().apply { this.color = color })
        }

    private val Bitmap.corner get() = getPixel(0, 0)
    private val Bitmap.middle get() = getPixel(width / 2, height / 2)

    /** Where [bitmap] differs from the colour around the icon. */
    private fun iconIn(bitmap: Bitmap): Rect {
        val found = Rect(bitmap.width, bitmap.height, 0, 0)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            if (bitmap.getPixel(x, y) != bitmap.corner) found.union(Rect(x, y, x + 1, y + 1))
        }
        return found
    }

    @Test
    fun theSitesTouchIcon_isTheOne() {
        serve("$site/apple.png" to Color.RED, "$site/32.png" to Color.BLUE, "$site/favicon.ico" to Color.GREEN)
        val icon = load(DeclaredSiteIcon("$site/32.png", sizes = listOf(32)), DeclaredSiteIcon("$site/apple.png", isTouchIcon = true))
        assertFalse(icon.isLetter)
        assertEquals(Color.RED, icon.bitmap.middle)
        assertEquals(listOf("$site/apple.png"), asked.toList())
    }

    @Test
    fun anIconThatFails_givesWayToTheNext_andAtLastToFaviconIco() {
        serve("$site/favicon.ico" to Color.GREEN)
        val icon = load(DeclaredSiteIcon("$site/a.png", sizes = listOf(192)), DeclaredSiteIcon("$site/b.png"))
        assertFalse(icon.isLetter)
        assertEquals(Color.GREEN, icon.bitmap.middle)
        assertEquals(listOf("$site/a.png", "$site/b.png", "$site/favicon.ico"), asked.toList())
    }

    @Test
    fun anAddressThatNeverAnswers_isNotWaitedForLong() {
        serve("$site/favicon.ico" to Color.GREEN, silent = "$site/a.png")
        assertEquals(Color.GREEN, load(DeclaredSiteIcon("$site/a.png", sizes = listOf(192))).bitmap.middle)
    }

    @Test
    fun withoutAnIcon_itIsTheSitesLetter() {
        serve()
        val icon = load()
        assertTrue(icon.isLetter)
        assertEquals(light.surfaceContainer.toArgb(), icon.bitmap.corner)
        assertFits(iconIn(icon.bitmap))
        val colors = IntArray(icon.bitmap.width * icon.bitmap.height)
            .also { icon.bitmap.getPixels(it, 0, icon.bitmap.width, 0, 0, icon.bitmap.width, icon.bitmap.height) }
        assertTrue("Drawn in the letter's colour", light.onSurfaceVariant.toArgb() in colors)
    }

    /** Android shows no more than the middle 72dp, and always the circle of 66dp within it. */
    private fun assertFits(icon: Rect) {
        val center = SQUARE / 2f
        val farthest = hypot(
            max(center - icon.left, icon.right - center),
            max(center - icon.top, icon.bottom - center)
        )
        assertTrue("$icon reaches $farthest", farthest <= 33 * DENSITY)
        assertFalse("Nothing drawn", icon.isEmpty)
    }

    @Test
    fun theWholeIcon_liesInTheCircleEveryLauncherShows() {
        val square = drawn(icon(138, 138, Color.BLACK))!!
        assertEquals(SQUARE, square.width)
        assertEquals(SQUARE, square.height)
        assertFits(iconIn(square))
        assertFits(iconIn(drawn(icon(512, 512, Color.BLACK))!!))
    }

    @Test
    fun anIconThatIsNotSquare_keepsItsShape() {
        val wide = iconIn(drawn(icon(200, 100, Color.BLACK))!!)
        assertEquals(2.0, wide.width().toDouble() / wide.height(), 0.1)
        assertFits(wide)
    }

    @Test
    fun aSmallIcon_isNotBlownUpIntoABlur() {
        val small = iconIn(drawn(icon(16, 16, Color.BLACK))!!)
        val usual = iconIn(drawn(icon(138, 138, Color.BLACK))!!)
        assertTrue("$small beside $usual", small.width() in 60..72 && usual.width() in 130..138)
    }

    /** How wide the site's icon of [side] pixels comes out by way of the loader. */
    private fun widthThroughLoader(side: Int): Int {
        val icon = load(DeclaredSiteIcon("$site/$side.png", sizes = listOf(side)))
        assertFalse("No icon of $side", icon.isLetter)
        return iconIn(icon.bitmap).width()
    }

    private fun serveOwnIcons(vararg sides: Int) = servePictures(
        sides.associate { side ->
            val png = ByteArrayOutputStream().also { icon(side, side, Color.BLACK).compress(Bitmap.CompressFormat.PNG, 100, it) }
            "$site/$side.png" to png.toByteArray()
        }
    )

    @Test
    fun theLoader_doesNotBlowUpASmallIconEither() {
        serveOwnIcons(16, 192)
        val small = widthThroughLoader(16)
        val large = widthThroughLoader(192)
        assertTrue("$small beside $large", small in 60..72 && large in 130..138)
    }

    @Test
    fun aCopyShrunkForTheRail_isNotUsedForTheShortcut() {
        serveOwnIcons(192)
        val forRail = ImageRequest.Builder(context).data("$site/192.png").size(55).build()
        val shown = runBlocking(Dispatchers.IO) { SingletonImageLoader.get(context).execute(forRail) }
        assertEquals(55, shown.image?.width)
        assertTrue(widthThroughLoader(192) in 130..138)
    }

    @Test
    fun aSolidEdge_goesOnAroundTheIcon() {
        val blue = Color.rgb(20, 60, 160)
        assertEquals(blue, drawn(icon(138, 138, Color.WHITE, edge = blue))!!.corner)
    }

    @Test
    fun aroundAnyOtherIcon_itIsWhite_orDarkWhereWhiteWouldHideIt() {
        assertEquals(Color.WHITE, drawn(icon(138, 138, Color.BLACK))!!.corner)
        val pale = drawn(icon(138, 138, Color.WHITE))!!
        assertEquals(light.inverseSurface.toArgb(), pale.corner)
        assertEquals(Color.WHITE, pale.middle)
        // Half of it red, half blue: no one colour to go on with
        val twoColors = icon(100, 100, Color.RED, edge = Color.RED).apply {
            Canvas(this).drawRect(50f, 0f, 100f, 100f, Paint().apply { color = Color.BLUE })
        }
        assertEquals(Color.WHITE, drawn(twoColors)!!.corner)
    }

    @Test
    fun anEmptyPicture_isNoIcon() = assertNull(drawn(icon(32, 32, Color.TRANSPARENT)))

    private companion object {
        const val DENSITY = 3f
        const val SQUARE = 324
    }
}
