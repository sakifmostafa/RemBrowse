package com.termux.terminal

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TermuxFixesTest {

    @Test
    fun terminalRowClear_resetsLineWrap() {
        val row = TerminalRow(10, TextStyle.NORMAL)
        row.mLineWrap = true
        row.clear(TextStyle.NORMAL)
        assertFalse(row.mLineWrap)

        // When a ring buffer wraps around and reuses a previously wrapped row, copied text
        // should not join it onto the next line with trailing spaces.
        val buffer = TerminalBuffer(6, 3, 2)
        for (col in 0 until 6) buffer.setChar(col, 0, 'x'.code, TextStyle.NORMAL)
        buffer.setLineWrap(0)
        repeat(3) { buffer.scrollDownOneLine(0, 2, TextStyle.NORMAL) }
        buffer.setChar(0, 0, 'a'.code, TextStyle.NORMAL)
        buffer.setChar(1, 0, 'b'.code, TextStyle.NORMAL)
        buffer.setChar(0, 1, 'c'.code, TextStyle.NORMAL)
        buffer.setChar(1, 1, 'd'.code, TextStyle.NORMAL)
        assertFalse(buffer.getLineWrap(0))
        assertEquals("ab\ncd", buffer.getSelectedText(0, 0, 5, 1))
    }

    @Test
    fun keyHandler_returnsNullForSysrq() {
        assertNull(KeyHandler.getCode(KeyEvent.KEYCODE_SYSRQ, 0, false, false))
    }

    @Test
    fun wcWidth_matchesExpectedWidths() {
        for (cp in 0..31) {
            assertEquals("U+%04X".format(cp), 0, WcWidth.width(cp))
        }
        for (cp in 32..126) {
            assertEquals("U+%04X".format(cp), 1, WcWidth.width(cp))
        }
        for (cp in 127..159) {
            assertEquals("U+%04X".format(cp), 0, WcWidth.width(cp))
        }
        assertEquals(2, WcWidth.width(0x4E2D))
        assertEquals(0, WcWidth.width(0x0301))
    }
}
