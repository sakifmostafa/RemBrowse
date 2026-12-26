package com.rembrowser.rembrowse.build

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Finding the methods that need too many registers for a release (buildSrc's DexRegisters). */
class DexRegistersTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun onlyMethodsAboveTheLimit_areNamed_withTheirClass() {
        val dex = dex(
            "Lcom/example/Screen;",
            direct = listOf("small" to 12, "draw" to 263),
            virtual = listOf("fits" to 256, "withoutCode" to null, "body" to 257)
        )
        assertEquals(
            listOf("com/example/Screen.draw (263 registers)", "com/example/Screen.body (257 registers)"),
            DexRegisters.above(dex, DexRegisters.MOST)
        )
    }

    @Test
    fun everyDexFileOfAnApk_isRead() {
        val apk = apk(
            "classes.dex" to dex("Lcom/example/One;", direct = listOf("one" to 300), virtual = emptyList()),
            "resources.arsc" to ByteArray(500),
            "classes2.dex" to dex("Lcom/example/Two;", direct = emptyList(), virtual = listOf("two" to 40_000)),
            // The app's own files can have any name
            "assets/classes3.dex" to "not code".toByteArray()
        )
        assertEquals(
            listOf("com/example/One.one (300 registers)", "com/example/Two.two (40000 registers)"),
            DexRegisters.above(apk, DexRegisters.MOST)
        )
    }

    @Test
    fun whatHoldsNoCode_isRefused_ratherThanFoundInOrder() {
        val error = assertThrows(IllegalStateException::class.java) { DexRegisters.above(apk("resources.arsc" to ByteArray(500)), DexRegisters.MOST) }
        assertTrue(error.message!!, "no code" in error.message!!)
        assertThrows(IllegalStateException::class.java) { DexRegisters.above(ByteArray(500), DexRegisters.MOST) }
    }

    private fun apk(vararg entries: Pair<String, ByteArray>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
    }

    /** A .dex file with one class, its methods given with their registers (null for one without code). */
    private fun dex(type: String, direct: List<Pair<String, Int?>>, virtual: List<Pair<String, Int?>>): ByteArray {
        val methods = direct + virtual
        val strings = listOf(type) + methods.map { it.first }
        val stringTable = 0x70
        val typeTable = stringTable + 4 * strings.size
        val methodTable = typeTable + 4
        val classTable = methodTable + 8 * methods.size
        val dex = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
        dex.put("dex\n039\u0000".toByteArray())
        dex.putInt(0x3c, stringTable).putInt(0x44, typeTable).putInt(0x5c, methodTable).putInt(0x60, 1).putInt(0x64, classTable)
        dex.position(classTable + 32)
        strings.forEachIndexed { index, text ->
            dex.putInt(stringTable + 4 * index, dex.position())
            dex.number(text.length).put(text.toByteArray()).put(0)
        }
        methods.indices.forEach { dex.putInt(methodTable + 8 * it + 4, 1 + it) }
        val code = methods.map { (_, registers) ->
            if (registers == null) 0 else dex.position().also { dex.putShort(registers.toShort()).put(ByteArray(14)) }
        }
        dex.putInt(classTable + 24, dex.position())
        dex.number(1).number(1).number(direct.size).number(virtual.size)
        // A field of the class and one of its objects: number and access
        repeat(2) { dex.number(3).number(200) }
        // Each method's number counts from the one before it in its list
        methods.indices.forEach { dex.number(if (it == direct.size) it else minOf(it, 1)).number(1).number(code[it]) }
        return dex.array()
    }

    /** DEX's uleb128. */
    private fun ByteBuffer.number(value: Int): ByteBuffer {
        var left = value
        while (left > 0x7f) {
            put((left and 0x7f or 0x80).toByte())
            left = left ushr 7
        }
        return put(left.toByte())
    }
}
