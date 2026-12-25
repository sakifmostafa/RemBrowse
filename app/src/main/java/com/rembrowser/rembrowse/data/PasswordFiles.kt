package com.rembrowser.rembrowse.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log

private const val TAG = "PasswordFiles"

/** The files the user chose to import passwords from or export them to. For any thread but the main one. */
class PasswordFiles(private val resolver: ContentResolver) {

    /** What came of writing a file. */
    enum class Written {
        ALL,

        /** None of it is in the file, which is as it was or gone. */
        NOTHING,

        /** It broke off, and the file can't be deleted: some of it may be in there for anyone to read. */
        PARTLY
    }

    /** No more than [limit] bytes of [file]; null when it can't be read. */
    fun read(file: Uri, limit: Int): ByteArray? =
        trying { resolver.openInputStream(file)!!.use { it.readNBytes(limit) } }

    /** Puts [content] into [file], in place of what was in it. */
    fun write(file: Uri, content: ByteArray): Written {
        // "wt": a file written over is cut to the new length
        val out = trying { resolver.openOutputStream(file, "wt") }
        if (out == null) {
            deleteIfEmpty(file)
            return Written.NOTHING
        }
        return when {
            trying { out.use { it.write(content) } } != null -> Written.ALL
            // What got into it is no use, and readable; what was in it before is gone already
            trying { DocumentsContract.deleteDocument(resolver, file) } == true -> Written.NOTHING
            else -> Written.PARTLY
        }
    }

    /** Deletes [file] if it was made for an export that didn't come about; one the user chose to write over stays. */
    fun deleteIfEmpty(file: Uri) {
        if (read(file, limit = 1)?.isEmpty() == true) trying { DocumentsContract.deleteDocument(resolver, file) }
    }

    private fun <T : Any> trying(block: () -> T?): T? =
        runCatching(block).onFailure { Log.w(TAG, "The file couldn't be used: ${it.javaClass.name}") }.getOrNull()
}
