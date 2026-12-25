package com.rembrowser.rembrowse.engine

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The picture a page names for what it plays: what is fetched, how, and how large it gets. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MediaArtworkTest {

    private val sent = mutableListOf<Pair<WebRequest, Int>>()

    private fun artwork(answer: (WebRequest) -> WebResponse) = MediaArtwork { request, flags ->
        sent += request to flags
        answer(request)
    }

    private fun png(width: Int, height: Int) = ByteArrayOutputStream().also {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun answer(request: WebRequest, body: ByteArray, code: Int = 200) =
        WebResponse.Builder(request.uri).statusCode(code).body(ByteArrayInputStream(body)).build()

    @Test
    fun aLargePicture_isFetchedWithoutCookies_andDecodedSmaller() = runTest {
        val picture = artwork { answer(it, png(3000, 1500)) }.load("https://music.example/", "https://cdn.example/cover.png")
        assertNotNull(picture)
        assertTrue("Was ${picture!!.width}", picture.width in 512..1024)
        assertTrue(sent.single().second and GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS != 0)
    }

    @Test
    fun aPageOnTheInternet_getsNothingFetchedFromTheLocalNetwork_orFromPlainHttpElsewhere() = runTest {
        val artwork = artwork { answer(it, png(8, 8)) }
        for (address in listOf(
            "http://192.168.1.1/cover.png",
            "https://localhost/cover.png",
            "http://cdn.example/cover.png",
            "https://user:pass@cdn.example/cover.png",
            "data:image/png;base64,AAAA",
            "blob:https://music.example/1",
            "file:///data/cover.png"
        )) {
            assertNull(address, artwork.load("https://music.example/", address))
        }
        assertEquals(0, sent.size)
    }

    @Test
    fun aPictureThatCantBeHad_isNoPicture() = runTest {
        val page = "https://music.example/"
        assertNull(artwork { answer(it, "<html>".toByteArray()) }.load(page, "${page}cover.png"))
        assertNull(artwork { answer(it, png(8, 8), code = 404) }.load(page, "${page}cover.png"))
        assertNull(artwork { throw IOException("offline") }.load(page, "${page}cover.png"))
        // What the engine really fails with, which is no IOException
        val unknownHost = WebRequestError(WebRequestError.ERROR_UNKNOWN_HOST, WebRequestError.ERROR_CATEGORY_URI)
        assertNull(artwork { throw unknownHost }.load(page, "${page}cover.png"))
    }

    @Test
    fun aFetchGivenUp_isNotTakenForAFailedOne() = runTest {
        val load = async { MediaArtwork { _, _ -> awaitCancellation() }.load("https://music.example/", "https://music.example/cover.png") }
        testScheduler.runCurrent()
        load.cancelAndJoin()
        assertTrue(load.isCancelled)
        val thrown = runCatching {
            artwork { throw CancellationException() }.load("https://music.example/", "https://music.example/cover.png")
        }.exceptionOrNull()
        assertTrue("Was $thrown", thrown is CancellationException)
    }
}
