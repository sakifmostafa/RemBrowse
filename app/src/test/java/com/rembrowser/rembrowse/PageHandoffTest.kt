package com.rembrowser.rembrowse

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What can be handed over, and what is taken from another device. Android's own part needs Android 17. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PageHandoffTest {

    @Test
    fun onlyWebPages_goOnElsewhere() {
        assertTrue(PageHandoff.canGoOn("https://example.com/story?page=2#end"))
        listOf(null, "", "about:blank", "rem://settings/tabs", "file:///sdcard/a.html", "moz-extension://1/a.html").forEach {
            assertFalse("$it", PageHandoff.canGoOn(it))
        }
        assertFalse("Too long to carry over", PageHandoff.canGoOn("https://example.com/" + "a".repeat(20_000)))
    }

    @Test
    fun theHandedOverPage_isTakenFromTheIntent_andNothingButAWebPage() {
        fun taken(url: String?) = PageHandoff.urlIn(Intent().putExtra(PageHandoff.EXTRA_URL, url))
        assertEquals("https://example.com/story", taken("https://example.com/story"))
        listOf("javascript:alert(1)", "file:///sdcard/a.html", "rem://settings", "", null).forEach { assertNull("$it", taken(it)) }
        assertNull(PageHandoff.urlIn(null))
        assertNull("An ordinary start", PageHandoff.urlIn(Intent(Intent.ACTION_MAIN)))
    }
}
