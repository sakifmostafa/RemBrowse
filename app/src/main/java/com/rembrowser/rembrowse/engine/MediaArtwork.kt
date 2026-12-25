package com.rembrowser.rembrowse.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import coil3.annotation.ExperimentalCoilApi
import coil3.network.NetworkRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.Buffer

/**
 * Fetches the picture a page names for what it plays, the way site icons are fetched
 * ([GeckoImageNetworkClient]): through the engine, without cookies, and for a page on the
 * internet never from this device or the local network. Nothing is kept on disk.
 */
internal class MediaArtwork(engine: EngineFetch) {

    @OptIn(ExperimentalCoilApi::class)
    private val client = GeckoImageNetworkClient(engine, maxBytes = MAX_BYTES)

    /** The picture at [address] that the page at [pageUrl] named; null when it can't be had. */
    @OptIn(ExperimentalCoilApi::class)
    suspend fun load(pageUrl: String, address: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!mayFetch(pageUrl, address)) return@withContext null
        try {
            client.executeRequest(NetworkRequest(address)) { response ->
                if (response.code != 200) return@executeRequest null
                val received = Buffer()
                response.body?.writeTo(received)
                decode(received.readByteArray())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not only an IOException: the engine fails with a WebRequestError of its own
            Log.d(TAG, "Couldn't load a page's artwork", e)
            null
        }
    }

    companion object {
        private const val TAG = "MediaArtwork"
        private const val MAX_BYTES = 4L * 1024 * 1024

        /** Named by a page, an address is trusted as far as a redirect from that page would be. */
        internal fun mayFetch(pageUrl: String, address: String): Boolean {
            val page = pageUrl.toHttpUrlOrNull() ?: return false
            val picture = address.toHttpUrlOrNull() ?: return false
            if (picture.username.isNotEmpty() || picture.password.isNotEmpty()) return false
            return GeckoImageNetworkClient.refuseRedirect(page, picture) == null
        }

        /** Decoded no larger than needed: a page may name a picture of any size. */
        internal fun decode(bytes: ByteArray): Bitmap? {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            val longest = maxOf(options.outWidth, options.outHeight)
            if (longest <= 0) return null
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (longest / options.inSampleSize > GeckoTabMedia.ARTWORK_SIZE * 2) options.inSampleSize *= 2
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    }
}
