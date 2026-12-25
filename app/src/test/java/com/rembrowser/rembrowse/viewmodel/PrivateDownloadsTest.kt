package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.model.DownloadRequest
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Files saved from private tabs stay on the device, but not in the downloads list. */
class PrivateDownloadsTest {

    private var privateTabsOpen = true
    private val storage = FakeDownloadStorage()
    private val history = FakeDownloadHistoryStore()
    private val downloads = DownloadsViewModel(
        storage = storage,
        history = history,
        scope = CoroutineScope(Dispatchers.Unconfined + Job()),
        ioDispatcher = Dispatchers.Unconfined,
        askBeforeDownloading = { false },
        privateTabsOpen = { privateTabsOpen }
    )

    private fun names() = downloads.uiState.value.items.map { it.fileName }

    private fun request(name: String, isPrivate: Boolean, body: InputStream = byteArrayOf(1, 2).inputStream()) = DownloadRequest(
        tabId = "t",
        url = "https://files.example/$name",
        fileName = name,
        mimeType = "application/pdf",
        contentLength = 2,
        skipConfirmation = false,
        body = body,
        isPrivate = isPrivate
    )

    private fun closePrivateTabs() {
        privateTabsOpen = false
        downloads.onPrivateTabsClosed()
    }

    @Test
    fun aPrivateDownload_isListedWhilePrivateTabsAreOpen_andNeverSavedToTheList() {
        downloads.onDownloadRequested(request("open.pdf", isPrivate = false))
        downloads.onDownloadRequested(request("secret.pdf", isPrivate = true))
        assertEquals(listOf("secret.pdf", "open.pdf"), names())
        assertEquals(listOf("open.pdf"), history.stored.map { it.fileName })

        downloads.dismissNotice()
        closePrivateTabs()

        assertEquals(listOf("open.pdf"), names())
        assertEquals("the file itself stays", setOf("open.pdf", "secret.pdf"), storage.saved.keys)
        assertTrue(storage.discarded.isEmpty())
    }

    @Test
    fun whileItsNoticeIsOnScreen_itCanStillBeOpened() {
        downloads.onDownloadRequested(request("secret.pdf", isPrivate = true))
        closePrivateTabs()
        assertEquals(listOf("secret.pdf"), names())
        downloads.dismissNotice()
        assertTrue(names().isEmpty())
    }

    @Test
    fun oneStillRunningWhenTheLastPrivateTabCloses_finishes_andThenGoes() {
        // Closes the tabs in the middle of the copy, on its first read
        var closed = false
        val body = object : InputStream() {
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (closed) return -1
                closed = true
                closePrivateTabs()
                assertEquals("still running, still listed", listOf("secret.pdf"), names())
                b[off] = 1
                return 1
            }
        }
        downloads.onDownloadRequested(request("secret.pdf", isPrivate = true, body = body))
        downloads.dismissNotice()
        assertTrue("secret.pdf" in storage.saved)
        assertTrue(names().isEmpty())
        assertTrue(history.stored.isEmpty())
    }
}
