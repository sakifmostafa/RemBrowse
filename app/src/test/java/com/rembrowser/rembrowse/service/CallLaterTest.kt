package com.rembrowser.rembrowse.service

import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.callLater
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The clock [MediaPlayback] gets on a device; its own tests use one of theirs. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CallLaterTest {
    private val main = Handler(Looper.getMainLooper())
    private var calls = 0

    private fun pass(minutes: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes))

    @Test
    fun itRunsOnce_whenItsTimeHasCome() {
        main.callLater(5 * 60_000L) { calls++ }
        pass(minutes = 4)
        assertEquals(0, calls)
        pass(minutes = 20)
        assertEquals(1, calls)
    }

    @Test
    fun calledOff_itNeverRuns_andTheNextOneKeepsItsTime() {
        val callOff = main.callLater(5 * 60_000L) { calls++ }
        pass(minutes = 4)
        callOff()
        main.callLater(5 * 60_000L) { calls += 10 }
        pass(minutes = 4)
        assertEquals("The one called off didn't run", 0, calls)
        pass(minutes = 2)
        assertEquals(10, calls)
    }
}
