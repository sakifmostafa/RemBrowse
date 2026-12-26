package com.rembrowser.rembrowse.engine

import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A file the developer tools save, handed over piece by piece while another thread reads it. */
class ToolsFileTest {

    private val file = ToolsFile()
    private val reader = Executors.newSingleThreadExecutor()
    private val asked = mutableListOf<Boolean>()

    @After
    fun stop() {
        reader.shutdownNow()
    }

    @Test
    fun pieces_areReadInOrder_andEachIsAskedForWhenTheLastIsRead() {
        val text = reader.submit(Callable { file.readBytes().decodeToString() })
        val pieces = ArrayDeque(listOf("one ", "two ", "three"))
        fun next() {
            val piece = pieces.removeFirst()
            file.offer(piece.toByteArray(), last = pieces.isEmpty()) { more ->
                asked += more
                if (more && pieces.isNotEmpty()) next()
            }
        }
        next()
        assertEquals("one two three", text.get(5, TimeUnit.SECONDS))
        assertEquals(listOf(true, true, true), asked)
        assertEquals(-1, file.read())
    }

    @Test
    fun aPieceReadInParts_isOneAnswer() {
        file.offer("abc".toByteArray(), last = true) { asked += it }
        assertEquals('a'.code, file.read())
        assertEquals(emptyList<Boolean>(), asked)
        assertEquals(2, file.read(ByteArray(10)))
        assertEquals(listOf(true), asked)
        assertEquals(-1, file.read(ByteArray(10)))
        assertEquals("the end is told once", listOf(true), asked)
    }

    @Test
    fun anEmptyFile_isRead_andAnswered() {
        file.offer(ByteArray(0), last = true) { asked += it }
        assertEquals(-1, file.read(ByteArray(10)))
        assertEquals(listOf(true), asked)
    }

    @Test
    fun aFileBrokenOff_failsForTheReaderWhoWaits() {
        val read = reader.submit(Callable { runCatching { file.read() }.exceptionOrNull() })
        assertFalse(read.isDone)
        file.breakOff()
        assertTrue(read.get(5, TimeUnit.SECONDS) is IOException)
        file.offer("more".toByteArray(), last = true) { asked += it }
        assertEquals("nobody reads it any more", listOf(false), asked)
    }

    @Test
    fun aFileThatWasWhole_isReadToItsEnd_alsoWhenTheToolsClose() {
        file.offer("whole".toByteArray(), last = true) { asked += it }
        file.breakOff()
        assertEquals("whole", file.readBytes().decodeToString())
    }

    @Test
    fun closedByItsReader_theToolsHearIt() {
        file.offer("abc".toByteArray(), last = false) { asked += it }
        file.close()
        assertEquals(listOf(false), asked)
        file.close()
        file.offer("def".toByteArray(), last = true) { asked += it }
        assertEquals(listOf(false, false), asked)
        assertThrows(IOException::class.java) { file.read() }
    }
}
