package com.rembrowser.rembrowse.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest

private const val TAG = "ImageClipboard"

/** Puts a picture from a page on the clipboard (the page menu's Copy image). */
fun interface ImageClipboard {
    /**
     * Copies the picture at [url] (http(s) or a `data:` address), shown on the page at [pageUrl].
     * For a private tab ([isPrivate]) it is fetched with that tab's cookies and not cached.
     */
    fun copyImage(url: String, pageUrl: String?, isPrivate: Boolean)
}

/** Puts a screenshot of the window on the clipboard, for pasting into a page or another app. */
interface ScreenshotClipboard {
    /**
     * Copies [png] (a PNG image) to the clipboard, then calls [onDone] on the main thread with the
     * `content:` address of the file on the clipboard, or null when it isn't there. The file stays
     * until something else is copied, so a whole page can be saved from it meanwhile. May be called
     * on any thread; the file is written on a thread of its own. [stillWanted] is asked before the
     * file replaces the last one and again, on the main thread, before the clipboard is touched: a
     * screenshot given up on meanwhile changes nothing.
     */
    fun copyScreenshot(png: ByteArray, stillWanted: () -> Boolean, onDone: (Uri?) -> Unit)

    /**
     * Has [write] write a PNG straight into a file, for a picture too large to hold in memory
     * as a PNG as well (a whole page). Returns the file, which is not on the clipboard yet
     * ([copyScreenshot] puts it there); null, with nothing left behind, when [write] answers
     * false or the file can't be written. Call it off the main thread: it returns when [write] has.
     */
    fun writeScreenshot(write: (OutputStream) -> Boolean): File?

    /**
     * Copies the PNG in [file] (from [writeScreenshot]) to the clipboard, as the other
     * [copyScreenshot] does a PNG in memory. The file is taken over: moved onto the clipboard,
     * or deleted when it doesn't get there.
     */
    fun copyScreenshot(file: File, stillWanted: () -> Boolean, onDone: (Uri?) -> Unit)
}

/**
 * Puts a picture a page copies itself (`navigator.clipboard.write` with a PNG, from its own copy
 * button) on the clipboard, which GeckoView can't do on Android.
 */
fun interface PageImageClipboard {
    /**
     * Copies the picture in [base64] (as the page menu helper sends it) once it is known to be a
     * PNG that Android can read, then calls [onDone] on the main thread with whether it is on the
     * clipboard. Read on a thread of its own, and one at a time: another picture handed over
     * before that is refused. May be called on any thread.
     */
    fun copyPageImage(base64: String, onDone: (Boolean) -> Unit)
}

/** Pixels decoded to check a page's picture; a larger one is checked at a reduced size. */
private const val CHECK_PIXELS = 4_000_000L

/**
 * Whether [bytes] are a PNG that Android can read, decoded whole (at a reduced size when large,
 * so a huge picture doesn't need its full memory). A page's picture is checked with this before
 * it goes on the clipboard. Off the main thread.
 */
internal fun isReadablePng(bytes: ByteArray): Boolean {
    if (ClipboardImages.sniff(bytes) != "image/png") return false
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
    var sample = 1
    while ((bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > CHECK_PIXELS) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
    bitmap.recycle()
    return true
}

/** A picture ready for the clipboard: its bytes and its type. */
class ClipboardImage(val bytes: ByteArray, val mimeType: String) {
    val extension: String get() = ClipboardImages.extensionFor(mimeType)
}

/** The parts of copying a picture that need no device: reading `data:` addresses and image types. */
object ClipboardImages {

    /** The largest picture copied; a bigger one is almost certainly not meant for the clipboard. */
    const val MAX_BYTES = 25 * 1024 * 1024

    /** The largest picture a page may copy itself; the page menu helper sends none bigger either. */
    const val PAGE_IMAGE_MAX_BYTES = 20 * 1024 * 1024

    /** [PAGE_IMAGE_MAX_BYTES] in base64: four characters for every three bytes. */
    const val PAGE_IMAGE_MAX_BASE64 = (PAGE_IMAGE_MAX_BYTES + 2) / 3 * 4

    /** The PNG in [base64] (a page's picture), or null if it isn't one or is too large. */
    fun pngFromBase64(base64: String): ByteArray? {
        // Checked first, so a too large picture isn't decoded
        if (base64.isEmpty() || base64.length > PAGE_IMAGE_MAX_BASE64) return null
        val bytes = try {
            java.util.Base64.getDecoder().decode(base64)
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (bytes.size > PAGE_IMAGE_MAX_BYTES || sniff(bytes) != "image/png") return null
        return bytes
    }

    /** The picture in a `data:image/…` address, or null if it isn't one or can't be read. */
    fun fromDataUrl(url: String): ClipboardImage? {
        if (!url.startsWith("data:", ignoreCase = true)) return null
        val comma = url.indexOf(',')
        if (comma < 0) return null
        val header = url.substring(5, comma)
        val parts = header.split(';')
        val mimeType = parts.first().trim().lowercase().ifEmpty { "text/plain" }
        if (!mimeType.startsWith("image/")) return null
        val data = url.substring(comma + 1)
        val bytes = try {
            if (parts.drop(1).any { it.trim().equals("base64", ignoreCase = true) }) {
                Base64.decode(data, Base64.DEFAULT)
            } else {
                URLDecoder.decode(data, Charsets.UTF_8.name()).toByteArray(Charsets.UTF_8)
            }
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        return ClipboardImage(bytes, sniff(bytes) ?: mimeType)
    }

    /**
     * What [bytes] are, from their first bytes: PNG, JPEG, GIF, WebP, BMP or AVIF; SVG by its
     * opening tag. Null when unknown. Servers often send a wrong or missing Content-Type.
     */
    fun sniff(bytes: ByteArray): String? {
        fun startsWith(vararg values: Int, at: Int = 0) =
            bytes.size >= at + values.size && values.indices.all { bytes[at + it].toInt() and 0xFF == values[it] }
        return when {
            startsWith(0x89, 0x50, 0x4E, 0x47) -> "image/png"
            startsWith(0xFF, 0xD8, 0xFF) -> "image/jpeg"
            startsWith(0x47, 0x49, 0x46, 0x38) -> "image/gif"
            startsWith(0x52, 0x49, 0x46, 0x46) && startsWith(0x57, 0x45, 0x42, 0x50, at = 8) -> "image/webp"
            startsWith(0x42, 0x4D) -> "image/bmp"
            startsWith(0x66, 0x74, 0x79, 0x70, at = 4) &&
                (startsWith(0x61, 0x76, 0x69, 0x66, at = 8) || startsWith(0x61, 0x76, 0x69, 0x73, at = 8)) -> "image/avif"
            String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8).let { head ->
                head.trimStart().startsWith("<svg") || (head.trimStart().startsWith("<?xml") && head.contains("<svg"))
            } -> "image/svg+xml"
            else -> null
        }
    }

    /**
     * Whether a picture of [mimeType] is pasted as it is. PNG, JPEG and GIF (animation kept) paste
     * into nearly anything; WebP, AVIF and BMP are turned into PNG first, as desktop browsers do.
     */
    fun keepsItsFormat(mimeType: String): Boolean =
        mimeType == "image/png" || mimeType == "image/jpeg" || mimeType == "image/gif" || mimeType == "image/svg+xml"

    fun extensionFor(mimeType: String): String = when (mimeType) {
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/bmp" -> "bmp"
        "image/avif" -> "avif"
        "image/svg+xml" -> "svg"
        else -> "img"
    }

    /** [input] read whole, or null past [MAX_BYTES]. */
    fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}

/**
 * The files behind the pictures RemBrowse puts on the clipboard (Copy image, screenshots), and how
 * they get there: saved in the app's cache and put on the clipboard as a `content:` address of the
 * manifest's FileProvider, which pasting apps (and GeckoView, pasting into a page) read. Only the
 * latest copy is kept, since older ones are no longer on the clipboard, so files never pile up.
 */
internal class ClipboardImageFiles(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.cacheDir, DIR)
    private val pendingDir = File(appContext.cacheDir, PENDING_DIR)

    /**
     * Saves [image] as the one file here, named after [name], and returns its `content:` address;
     * null, with nothing deleted, if it is no longer [wanted]. Off the main thread. Synchronized: a
     * picture and a screenshot copied at the same moment must not delete each other's file, and a
     * copy given up on can't delete a newer one.
     */
    @Synchronized
    fun save(image: ClipboardImage, name: String, wanted: () -> Boolean = { true }): Uri? {
        if (!wanted()) return null
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "$name-${System.currentTimeMillis()}.${image.extension}")
        file.writeBytes(image.bytes)
        return FileProvider.getUriForFile(appContext, "${appContext.packageName}.downloads", file)
    }

    /**
     * Has [write] write a picture into a new file with [extension], beside the one on the
     * clipboard and not yet in its place ([adopt] moves it there), so a picture that fails
     * half-written never replaces a good one. Returns the file; null, with nothing left behind,
     * when [write] answers false or the file can't be written. Anything else [write] throws,
     * running out of memory included, is passed on once the file is gone. Off the main thread.
     */
    fun writePending(extension: String, write: (OutputStream) -> Boolean): File? {
        pendingDir.mkdirs()
        // One left by a copy that never finished
        pendingDir.listFiles()?.forEach { it.delete() }
        val file = File(pendingDir, "pending-${System.currentTimeMillis()}.$extension")
        val written = try {
            file.outputStream().buffered().use(write)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't write a picture for the clipboard", e)
            false
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        if (!written) file.delete()
        return file.takeIf { written }
    }

    /**
     * Makes [pending] (from [writePending]) the one file here, named after [name], and returns
     * its `content:` address; null, with [pending] deleted and nothing else touched, if it is no
     * longer [wanted] or can't be moved. Off the main thread. Synchronized as [save] is.
     */
    @Synchronized
    fun adopt(pending: File, name: String, wanted: () -> Boolean = { true }): Uri? {
        if (!wanted() || !pending.isFile) {
            pending.delete()
            return null
        }
        dir.mkdirs()
        val file = File(dir, "$name-${System.currentTimeMillis()}.${pending.extension}")
        val others = dir.listFiles().orEmpty()
        if (!pending.renameTo(file)) {
            pending.delete()
            return null
        }
        others.forEach { it.delete() }
        return FileProvider.getUriForFile(appContext, "${appContext.packageName}.downloads", file)
    }

    /**
     * Puts [uri] on the clipboard under [label]. The clip's type comes from the FileProvider
     * (`image/png` for a `.png`), which is what lets GeckoView offer it to a page. On the main
     * thread. False when there is no clipboard.
     */
    fun putOnClipboard(uri: Uri, label: String): Boolean {
        val clipboard = appContext.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newUri(appContext.contentResolver, label, uri))
        return true
    }

    companion object {
        /** Under the cache directory; named in the FileProvider's paths (res/xml/download_paths.xml). */
        const val DIR = "clipboard"

        /** Under the cache directory too, and not handed out: pictures still being written. */
        const val PENDING_DIR = "clipboard-pending"
    }
}

/**
 * [PageImageClipboard] through [files]: the picture is read, checked and saved on a worker thread
 * ([startWorker]) and put on the clipboard on the main thread. One at a time, until it is on the
 * clipboard or has failed: pictures can be large, and a page could otherwise hand over many at
 * once and run the app out of memory, or have an earlier copy's file deleted by a later one's
 * just before it goes on the clipboard. Any failure, running out of memory included, is answered
 * with false, so the page's promise always settles.
 */
internal class PageImageCopier(
    private val files: ClipboardImageFiles,
    private val main: Handler = Handler(Looper.getMainLooper()),
    private val decode: (String) -> ByteArray? = ClipboardImages::pngFromBase64,
    private val readable: (ByteArray) -> Boolean = ::isReadablePng,
    private val startWorker: (Runnable) -> Unit = { Thread(it, "copy-page-image").start() }
) : PageImageClipboard {
    private val busy = AtomicBoolean(false)

    override fun copyPageImage(base64: String, onDone: (Boolean) -> Unit) {
        if (!busy.compareAndSet(false, true)) {
            main.post { onDone(false) }
            return
        }
        try {
            startWorker(Runnable { copy(base64, onDone) })
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't start copying a page's picture", e)
            busy.set(false)
            main.post { onDone(false) }
        }
    }

    /** On the worker thread. */
    private fun copy(base64: String, onDone: (Boolean) -> Unit) {
        val uri = try {
            val png = decode(base64)
            if (png != null && readable(png)) files.save(ClipboardImage(png, "image/png"), "image") else null
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't save a page's picture for the clipboard", e)
            null
        }
        main.post {
            val copied = uri != null && try {
                files.putOnClipboard(uri, "Image")
            } catch (e: Throwable) {
                Log.w(TAG, "Couldn't put a page's picture on the clipboard", e)
                false
            }
            busy.set(false)
            onDone(copied)
        }
    }
}

/**
 * [ImageClipboard], [ScreenshotClipboard] and [PageImageClipboard] for the device. A page's
 * picture is fetched through the engine's own network stack (GeckoView's GeckoWebExecutor), so it
 * comes with the site's cookies as on the page. All go through [ClipboardImageFiles].
 */
class GeckoImageClipboard(context: Context, runtime: GeckoRuntime) : ImageClipboard, ScreenshotClipboard, PageImageClipboard {
    private val appContext = context.applicationContext
    private val executor = GeckoWebExecutor(runtime)
    private val main = Handler(Looper.getMainLooper())
    private val files = ClipboardImageFiles(appContext)
    private val pageImages = PageImageCopier(files, main)

    override fun copyScreenshot(png: ByteArray, stillWanted: () -> Boolean, onDone: (Uri?) -> Unit) =
        copyScreenshot(stillWanted, onDone) { files.save(ClipboardImage(png, "image/png"), "screenshot", stillWanted) }

    override fun writeScreenshot(write: (OutputStream) -> Boolean): File? = files.writePending("png", write)

    override fun copyScreenshot(file: File, stillWanted: () -> Boolean, onDone: (Uri?) -> Unit) =
        copyScreenshot(stillWanted, onDone) {
            try {
                files.adopt(file, "screenshot", stillWanted)
            } finally {
                // Gone already when it was moved onto the clipboard
                file.delete()
            }
        }

    /** Puts the file [save] makes, on a thread of its own, on the clipboard if it is [stillWanted]. */
    private fun copyScreenshot(stillWanted: () -> Boolean, onDone: (Uri?) -> Unit, save: () -> Uri?) {
        Thread({
            val uri = try {
                save()
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't save a screenshot for the clipboard", e)
                null
            }
            main.post {
                // Asked again on the thread that gives up on a screenshot, so a late one never lands
                val copied = uri != null && stillWanted() && try {
                    files.putOnClipboard(uri, "Screenshot")
                } catch (e: Exception) {
                    Log.w(TAG, "Couldn't put a screenshot on the clipboard", e)
                    false
                }
                onDone(uri.takeIf { copied })
            }
        }, "copy-screenshot").start()
    }

    // No notice of its own: the page shows one when its promise settles
    override fun copyPageImage(base64: String, onDone: (Boolean) -> Unit) =
        pageImages.copyPageImage(base64, onDone)

    override fun copyImage(url: String, pageUrl: String?, isPrivate: Boolean) {
        ClipboardImages.fromDataUrl(url)?.let { image ->
            Thread({ finish(image) }, "copy-image").start()
            return
        }
        if (url.startsWith("data:", ignoreCase = true)) {
            failed(null)
            return
        }
        val request = WebRequest.Builder(url)
            .header("Accept", "image/avif,image/webp,image/png,image/svg+xml,image/*;q=0.8,*/*;q=0.5")
            .apply { pageUrl?.let { referrer(it) } }
            .build()
        val flags = if (isPrivate) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE
        executor.fetch(request, flags).accept({ response ->
            if (response == null) {
                failed(null)
                return@accept
            }
            // The body is a stream that must not be read on the main thread
            Thread({
                try {
                    val body = response.body
                    val bytes = body?.use(ClipboardImages::readLimited)
                    val contentType = response.headers.entries
                        .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                        ?.value?.substringBefore(';')?.trim()?.lowercase()
                    when {
                        response.statusCode !in 200..299 || bytes == null || bytes.isEmpty() -> failed(null)
                        else -> {
                            val type = ClipboardImages.sniff(bytes) ?: contentType?.takeIf { it.startsWith("image/") }
                            if (type == null) failed(null) else finish(ClipboardImage(bytes, type))
                        }
                    }
                } catch (e: Exception) {
                    failed(e)
                }
            }, "copy-image").start()
        }, { error -> failed(error) })
    }

    /** Off the main thread: makes the file and puts it on the clipboard. */
    private fun finish(image: ClipboardImage) {
        try {
            val ready = if (ClipboardImages.keepsItsFormat(image.mimeType)) image else toPng(image) ?: image
            val uri = files.save(ready, "image") ?: return
            main.post {
                // Android shows its own notice for anything copied
                files.putOnClipboard(uri, "Image")
            }
        } catch (e: Exception) {
            failed(e)
        }
    }

    /** WebP, AVIF or BMP as PNG, or null if Android can't read it (then it is copied as it is). */
    private fun toPng(image: ClipboardImage): ClipboardImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // A huge picture would not fit in memory as pixels: keep its own format
        if (bounds.outWidth.toLong() * bounds.outHeight > MAX_PIXELS) return null
        val bitmap = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size) ?: return null
        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            ClipboardImage(out.toByteArray(), "image/png")
        } finally {
            bitmap.recycle()
        }
    }

    private fun failed(error: Throwable?) {
        if (error != null) Log.w(TAG, "Couldn't copy an image", error)
        main.post { Toast.makeText(appContext, "Couldn't copy the image", Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        const val MAX_PIXELS = 40_000_000L
    }
}
