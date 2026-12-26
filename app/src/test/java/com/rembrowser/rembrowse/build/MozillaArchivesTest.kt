package com.rembrowser.rembrowse.build

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading a Firefox release, as the build does it (buildSrc's MozillaArchives). */
class MozillaArchivesTest {

    @Test
    fun aTarsFiles_goToTheirReaders() {
        val found = mutableMapOf<String, String>()
        val tar = tar("firefox/" to null, "firefox/omni.ja" to "one", "firefox/libxul.so" to "x".repeat(1500), "firefox/browser/omni.ja" to "two")
        MozillaArchives.readTar(
            ByteArrayInputStream(tar),
            mapOf(
                "firefox/omni.ja" to MozillaArchives.FileReader { found["outer"] = String(it) },
                "firefox/browser/omni.ja" to MozillaArchives.FileReader { found["browser"] = String(it) }
            )
        )
        assertEquals(mapOf("outer" to "one", "browser" to "two"), found)
    }

    @Test
    fun aTar_isReadNoFurtherThanTheLastFileWanted() {
        val tar = tar("firefox/omni.ja" to "one") + ByteArray(100) { 'x'.code.toByte() }
        var read = ""
        MozillaArchives.readTar(ByteArrayInputStream(tar), mapOf("firefox/omni.ja" to MozillaArchives.FileReader { read = String(it) }))
        assertEquals("one", read)
    }

    @Test
    fun aTarWithoutTheFile_isRefused() {
        val error = assertThrows(IllegalStateException::class.java) {
            MozillaArchives.readTar(
                ByteArrayInputStream(tar("firefox/other" to "one") + ByteArray(1024)),
                mapOf("firefox/omni.ja" to MozillaArchives.FileReader { })
            )
        }
        assertTrue(error.message!!, "no firefox/omni.ja" in error.message!!)
    }

    @Test
    fun aTarThatEndsInTheMiddle_isRefused() {
        val tar = tar("firefox/omni.ja" to "x".repeat(2000)).copyOf(1000)
        assertThrows(IOException::class.java) {
            MozillaArchives.readTar(ByteArrayInputStream(tar), mapOf("firefox/omni.ja" to MozillaArchives.FileReader { }))
        }
    }

    @Test
    fun aJarWithItsTableAtTheFront_isRead() {
        val jar = jar("a.js" to "stored", "folder/b.js" to "deflated ".repeat(50), "c.txt" to "not wanted")
        val files = MozillaArchives.readJar(jar) { it.endsWith(".js") }
        assertEquals(listOf("a.js", "folder/b.js"), files.keys.toList())
        assertArrayEquals("stored".toByteArray(), files["a.js"])
        assertArrayEquals("deflated ".repeat(50).toByteArray(), files["folder/b.js"])
    }

    @Test
    fun aDamagedJar_isRefused() {
        val jar = jar("a.js" to "the content of the file")
        val at = String(jar, Charsets.ISO_8859_1).indexOf("the content")
        jar[at] = 'T'.code.toByte()
        val error = assertThrows(IllegalStateException::class.java) { MozillaArchives.readJar(jar) { true } }
        assertEquals("a.js is damaged in the jar", error.message)
        assertThrows(IllegalStateException::class.java) { MozillaArchives.readJar(ByteArray(100)) { true } }
    }

    private fun tar(vararg files: Pair<String, String?>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, content) in files) {
            val header = ByteArray(512)
            name.toByteArray().copyInto(header)
            "%011o".format(content?.length ?: 0).toByteArray().copyInto(header, 124)
            header[156] = (if (content == null) '5' else '0').code.toByte()
            "ustar".toByteArray().copyInto(header, 257)
            out.write(header)
            content?.let { out.write(it.toByteArray().copyOf((it.length + 511) / 512 * 512)) }
        }
        return out.toByteArray()
    }

    /** As Mozilla packs omni.ja: four bytes, the table of contents, then the files. */
    private fun jar(vararg files: Pair<String, String>): ByteArray {
        class Packed(val name: ByteArray, val data: ByteArray, val content: ByteArray, val method: Int)

        val packed = files.map { (name, text) ->
            val content = text.toByteArray()
            if (content.size < 100) {
                Packed(name.toByteArray(), content, content, 0)
            } else {
                val deflater = Deflater(9, true).apply { setInput(content); finish() }
                val buffer = ByteArray(content.size + 100)
                Packed(name.toByteArray(), buffer.copyOf(deflater.deflate(buffer)), content, 8)
            }
        }
        val tableSize = packed.sumOf { 46 + it.name.size }
        val out = ByteBuffer.allocate(4 + tableSize + 22 + packed.sumOf { 30 + it.name.size + it.data.size } + 22)
            .order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(4 + tableSize + 22)
        var at = 4 + tableSize + 22
        fun sizes(file: Packed) {
            out.putInt(CRC32().apply { update(file.content) }.value.toInt()).putInt(file.data.size).putInt(file.content.size)
        }
        for (file in packed) {
            out.putInt(0x02014b50).putShort(20).putShort(20).putShort(0).putShort(file.method.toShort()).putInt(0)
            sizes(file)
            out.putShort(file.name.size.toShort()).putShort(0).putShort(0).putShort(0).putShort(0).putInt(0).putInt(at)
            out.put(file.name)
            at += 30 + file.name.size + file.data.size
        }
        fun end() {
            out.putInt(0x06054b50).putShort(0).putShort(0).putShort(packed.size.toShort()).putShort(packed.size.toShort())
                .putInt(tableSize).putInt(4).putShort(0)
        }
        end()
        for (file in packed) {
            out.putInt(0x04034b50).putShort(20).putShort(0).putShort(file.method.toShort()).putInt(0)
            sizes(file)
            out.putShort(file.name.size.toShort()).putShort(0).put(file.name).put(file.data)
        }
        end()
        return out.array()
    }
}
