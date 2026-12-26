package com.rembrowser.rembrowse.engine

import java.io.IOException
import java.io.InputStream

/**
 * A file on its way from the developer tools to Downloads. It comes in pieces, and the next one is
 * asked for only when the one before has been read, so that a large file is never in memory whole.
 */
internal class ToolsFile : InputStream() {

    private val lock = Object()
    private var piece = ByteArray(0)
    private var position = 0
    private var isLast = false
    private var onRead: ((wantsMore: Boolean) -> Unit)? = null
    private var isBrokenOff = false
    private var isClosed = false

    /**
     * Hands over the next piece. [onRead] is called once it has been read, on the reader's thread,
     * or with false when nobody will read it.
     */
    fun offer(bytes: ByteArray, last: Boolean, onRead: (wantsMore: Boolean) -> Unit) {
        val refused = synchronized(lock) {
            if (isClosed || isBrokenOff) return@synchronized true
            piece = bytes
            position = 0
            isLast = last
            this.onRead = onRead
            lock.notifyAll()
            false
        }
        if (refused) onRead(false)
    }

    /** The tools closed before the file was whole: reading it fails, so that no half of it is kept. */
    fun breakOff() = synchronized(lock) {
        isBrokenOff = true
        lock.notifyAll()
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        var tell: ((Boolean) -> Unit)? = null
        val count = synchronized(lock) {
            while (position == piece.size && !isLast && !isBrokenOff && !isClosed) lock.wait()
            if (isClosed) throw IOException("The file was closed")
            if (position == piece.size && !isLast) {
                throw IOException("The developer tools closed before the file was whole")
            }
            val count = minOf(length, piece.size - position)
            piece.copyInto(target, offset, position, position + count)
            position += count
            if (position == piece.size) {
                tell = onRead
                onRead = null
            }
            if (count == 0) -1 else count
        }
        tell?.invoke(true)
        return count
    }

    override fun close() {
        val tell = synchronized(lock) {
            isClosed = true
            lock.notifyAll()
            onRead.also { onRead = null }
        }
        tell?.invoke(false)
    }
}
