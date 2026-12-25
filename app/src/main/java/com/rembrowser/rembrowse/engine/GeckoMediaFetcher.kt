package com.rembrowser.rembrowse.engine

import android.util.Log
import android.webkit.MimeTypeMap
import com.rembrowser.rembrowse.data.ClipboardImages
import com.rembrowser.rembrowse.model.DownloadRequest
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest

private const val TAG = "MediaFetcher"

/**
 * Fetches a picture, video or sound shown on a page as a file to save (the page menu's Save
 * image). Through the engine's own network stack, so it comes with the site's cookies as on the
 * page, and as a stream, so a long video is never held in memory.
 */
class GeckoMediaFetcher(runtime: GeckoRuntime) {
    private val executor = GeckoWebExecutor(runtime)

    /**
     * Fetches [url] (http(s), or a picture in a `data:` address), shown on the page at [pageUrl]
     * in tab [tabId], and hands it to [onReady], or calls [onFailed]. Main thread, both ways. For a
     * private tab ([isPrivate]) it goes with that tab's cookies, and leaves nothing in the cache.
     */
    fun fetch(
        url: String,
        pageUrl: String?,
        tabId: String,
        isPrivate: Boolean = false,
        onReady: (DownloadRequest) -> Unit,
        onFailed: () -> Unit
    ) {
        if (url.startsWith("data:", ignoreCase = true)) {
            val image = ClipboardImages.fromDataUrl(url) ?: return onFailed()
            onReady(
                DownloadRequest(
                    tabId = tabId,
                    url = "data:",
                    fileName = "image.${image.extension}",
                    mimeType = image.mimeType,
                    contentLength = image.bytes.size.toLong(),
                    skipConfirmation = true,
                    body = image.bytes.inputStream(),
                    isPrivate = isPrivate
                )
            )
            return
        }
        val request = try {
            WebRequest.Builder(url).apply { pageUrl?.let { referrer(it) } }.build()
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Not an address to fetch", e)
            return onFailed()
        }
        val flags = if (isPrivate) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE
        executor.fetch(request, flags).accept({ response ->
            val body = response?.body
            if (response == null || body == null || response.statusCode !in 200..299) {
                runCatching { body?.close() }
                onFailed()
                return@accept
            }
            val types = MimeTypeMap.getSingleton()
            fun file(skipConfirmation: Boolean) = downloadRequestFrom(
                tabId = tabId,
                url = response.uri,
                headers = response.headers,
                skipConfirmation = skipConfirmation,
                body = body,
                isPrivate = isPrivate,
                extensionForMime = types::getExtensionFromMimeType
            )
            // Asked for from the menu: asking again would be one question too many. But the site
            // can answer this request with another file than the one on the page.
            onReady(file(skipConfirmation = isMedia(file(false), types::getMimeTypeFromExtension)))
        }, { error ->
            Log.w(TAG, "Couldn't fetch a file from a page", error)
            onFailed()
        })
    }

    companion object {
        private val MEDIA = Regex("(image|video|audio)/.+")

        /** Whether [file] is a picture, video or sound both by its type and by the ending of its name. */
        internal fun isMedia(file: DownloadRequest, mimeOf: (extension: String) -> String?): Boolean {
            val byName = mimeOf(file.fileName.substringAfterLast('.', "").lowercase())
            return MEDIA.matches(file.mimeType) && byName != null && MEDIA.matches(byName)
        }
    }
}
