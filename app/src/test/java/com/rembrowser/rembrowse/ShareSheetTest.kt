package com.rembrowser.rembrowse

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Looper
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.SharedContent
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ShareSheetTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val pending = mutableMapOf<String, PagePrompt.Share>()
    private val answers = mutableListOf<String>()
    private val sheet = ShareSheet(context, requestOf = pending::get, onAnswered = { pending.remove(it) })

    private fun request(id: String) = PagePrompt.Share(
        id = id,
        tabId = "t",
        title = "Title",
        text = "Words",
        url = "https://example.com/",
        onResult = { answers += "$id shared" },
        onFailure = { answers += "$id failed" },
        onDismiss = { answers += "$id not shared" }
    ).also { pending[id] = it }

    private fun idle(millis: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    /** What Android does when an app is chosen in [chooser]. */
    private fun chooseAnAppIn(chooser: Intent) {
        val sender = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER, IntentSender::class.java)!!
        sender.sendIntent(context, 0, null, null, null)
        idle()
    }

    @Test
    fun theUsersOwnShare_carriesTheAddress_andLeavesRemBrowseOut() {
        val chooser = sheet.intentFor(SharedContent.ofAddress("https://example.com/", "Example"))
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals("https://example.com/", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Example", send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(
            listOf(ComponentName(context, MainActivity::class.java)),
            IntentCompat.getParcelableArrayExtra(chooser, Intent.EXTRA_EXCLUDE_COMPONENTS, ComponentName::class.java)!!.toList()
        )
        assertNull("Nobody waits for an answer", chooser.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER, IntentSender::class.java))
    }

    @Test
    fun aPageHears_thatAnAppWasChosen_once_whetherWordOrTheClosingComesFirst() {
        chooseAnAppIn(sheet.intentFor(request("a"))!!)
        sheet.onSheetClosed()
        idle(5_000)

        val second = sheet.intentFor(request("b"))!!
        sheet.onSheetClosed()
        idle(300)
        chooseAnAppIn(second)
        idle(5_000)

        assertEquals(listOf("a shared", "b shared"), answers)
        assertEquals("Neither request is left waiting", emptySet<String>(), pending.keys)
    }

    @Test
    fun aSheetClosedWithoutAChoice_isNoShare() {
        assertNotNull(sheet.intentFor(request("a")))
        sheet.onSheetClosed()
        idle(300)
        assertEquals("Word can still come", emptyList<String>(), answers)
        idle(2_000)
        assertEquals(listOf("a not shared"), answers)
        assertEquals(emptySet<String>(), pending.keys)
    }

    @Test
    fun theSheet_isNotOpenedTwiceForOneRequest_andWordForAnOldOneIsNotTakenForANewOne() {
        val first = request("a")
        val old = sheet.intentFor(first)!!
        assertNull(sheet.intentFor(first))

        sheet.intentFor(request("b"))
        assertEquals("The first was left without a choice", listOf("a not shared"), answers)
        runCatching { chooseAnAppIn(old) }
        assertEquals(listOf("a not shared"), answers)
        assertEquals(setOf("b"), pending.keys)
    }

    @Test
    fun aRequestThePageWithdrew_isAnsweredToNobody_andADeviceWithoutASheetFails() {
        val chooser = sheet.intentFor(request("a"))!!
        pending.clear()
        chooseAnAppIn(chooser)
        assertEquals(emptyList<String>(), answers)

        sheet.intentFor(request("b"))
        sheet.onSheetFailed()
        assertEquals(listOf("b failed"), answers)
    }

    @Test
    fun whichAppWasChosen_isNotAskedFor() {
        val sender = IntentCompat.getParcelableExtra(
            sheet.intentFor(request("a"))!!, Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER, IntentSender::class.java
        )
        val broadcast = shadowOf(PendingIntent.getBroadcast(
            context, 0, Intent(ShareSheet.ACTION_CHOSEN).setPackage(context.packageName),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ))
        assertNotNull(sender)
        assertEquals(PendingIntent.FLAG_IMMUTABLE, broadcast.flags and PendingIntent.FLAG_IMMUTABLE)
    }
}
