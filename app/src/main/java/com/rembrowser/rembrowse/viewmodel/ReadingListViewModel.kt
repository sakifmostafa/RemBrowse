package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.ReadingListStore
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListNotice
import com.rembrowser.rembrowse.model.inReadingOrder
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pages saved to read later. A page is in the list once, by its address. */
class ReadingListViewModel(
    private val store: ReadingListStore,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _entries = MutableStateFlow(store.load().inReadingOrder())

    /** Unread first; see [inReadingOrder]. */
    val entries: StateFlow<List<ReadingListEntry>> = _entries.asStateFlow()

    private val _notice = MutableStateFlow<ReadingListNotice?>(null)
    val notice: StateFlow<ReadingListNotice?> = _notice.asStateFlow()
    private var noticeSerial = 0L

    /** The entry removed last, for as long as its note offers to bring it back. */
    private var removed: ReadingListEntry? = null

    /** Saves a page or a link. One that was read becomes unread again; one still unread stays as it is. */
    fun add(url: String, title: String?) {
        val known = _entries.value.firstOrNull { it.url == url }
        if (known != null && !known.read) {
            show(ReadingListNotice.Kind.ALREADY_THERE)
            return
        }
        val now = clock()
        val name = title?.trim().orEmpty()
        val entry = known?.copy(
            title = name.ifEmpty { known.title },
            addedAtMillis = now,
            changedAtMillis = now,
            read = false
        ) ?: ReadingListEntry(id = idGenerator(), url = url, title = name, addedAtMillis = now)
        set(_entries.value.filterNot { it.id == entry.id } + entry)
        show(ReadingListNotice.Kind.ADDED)
    }

    fun setRead(id: String, read: Boolean) {
        val entry = _entries.value.firstOrNull { it.id == id } ?: return
        if (entry.read == read) return
        set(_entries.value.map { if (it.id == id) it.copy(read = read, changedAtMillis = clock()) else it })
    }

    fun remove(id: String) {
        val entry = _entries.value.firstOrNull { it.id == id } ?: return
        set(_entries.value - entry)
        show(ReadingListNotice.Kind.REMOVED)
        removed = entry
    }

    /** Brings back the entry removed last, unless its page was saved again meanwhile. */
    fun undoRemove() {
        val entry = removed ?: return
        dismissNotice()
        if (_entries.value.none { it.url == entry.url }) set(_entries.value + entry.copy(changedAtMillis = clock()))
    }

    fun dismissNotice() {
        _notice.value = null
        removed = null
    }

    private fun show(kind: ReadingListNotice.Kind) {
        removed = null
        _notice.value = ReadingListNotice(kind, ++noticeSerial)
    }

    private fun set(entries: List<ReadingListEntry>) {
        _entries.value = entries.inReadingOrder()
        store.save(_entries.value)
    }
}
