package com.rembrowser.rembrowse.ui.components

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rembrowser.rembrowse.model.BookmarkHtml
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Importing and exporting the bookmarks as a file, and what was last said about it. */
class BookmarkFiles(
    val import: () -> Unit,
    val export: () -> Unit,
    val message: String?,
    val clearMessage: () -> Unit,
    /** Takes back the import just made; null when there is none to take back. */
    val undo: (() -> Unit)? = null
)

/**
 * Android's file picker for [BookmarkFiles]. Kept by the screen rather than the bookmarks list,
 * so that the answer still finds its way when the window is re-created under the picker.
 */
@Composable
fun rememberBookmarkFiles(
    export: () -> String,
    import: (BookmarkHtml.Parsed) -> BookmarkHtml.Result,
    undoImport: () -> Unit
): BookmarkFiles {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saved: what there is to undo is only as long-lived as this
    var canUndo by remember { mutableStateOf(false) }
    val undoNow by rememberUpdatedState(undoImport)
    val exportNow by rememberUpdatedState(export)
    val importNow by rememberUpdatedState(import)
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) { readBookmarks(context, uri) }
            message = file.fold(
                onSuccess = { parsed -> importNow(parsed).also { canUndo = it.added > 0 }.message() },
                onFailure = { if (it is FileTooLarge) "That file is too large." else "Couldn't read that file." }
            )
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = exportNow()
        scope.launch {
            val written = withContext(Dispatchers.IO) { writeText(context, uri, text) }
            message = if (written) "Bookmarks exported." else "Couldn't save the file."
        }
    }
    // A device can be without a file picker
    fun pick(launch: () -> Unit) {
        message = null
        canUndo = false
        runCatching(launch).onFailure { message = "No file picker is available." }
    }
    return BookmarkFiles(
        import = { pick { open.launch(arrayOf("text/html", "text/plain", "application/octet-stream")) } },
        export = { pick { create.launch("bookmarks.html") } },
        message = message,
        clearMessage = {
            message = null
            canUndo = false
        },
        undo = {
            undoNow()
            canUndo = false
            message = "Import undone."
        }.takeIf { canUndo }
    )
}

private class FileTooLarge : Exception()

private fun readBookmarks(context: Context, uri: Uri): Result<BookmarkHtml.Parsed> = runCatching {
    val bytes = context.contentResolver.openInputStream(uri)!!.use { readLimited(it, BookmarkHtml.MAX_BYTES) }
    BookmarkHtml.parse(String(bytes ?: throw FileTooLarge(), Charsets.UTF_8).removePrefix("\uFEFF"))
}

/** All of [input], or null when there is more than [limit] bytes of it. */
internal fun readLimited(input: InputStream, limit: Int): ByteArray? {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return bytes.toByteArray()
        if (bytes.size() + count > limit) return null
        bytes.write(buffer, 0, count)
    }
}

private fun writeText(context: Context, uri: Uri, text: String): Boolean = runCatching {
    // "wt": a file written over is cut to the new length
    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}.isSuccess
