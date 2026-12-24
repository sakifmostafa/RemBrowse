package com.rembrowser.rembrowse

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.SharedContent

/**
 * Android's share sheet, for the browser's own Share and for a page's (`navigator.share`). Such a
 * page waits to hear whether an app was chosen; which one, it is not told.
 *
 * Owned by [BrowserSessionHolder], not the activity, for the same reason as the file picker's
 * request: an activity re-created while the sheet is open must neither open it a second time nor
 * lose the answer.
 */
class ShareSheet(
    context: Context,
    /** The page's request with this id, or null once the page has withdrawn it. */
    private val requestOf: (promptId: String) -> PagePrompt.Share?,
    /** The request has its answer and can go. */
    private val onAnswered: (promptId: String) -> Unit
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    /** The page's request the sheet is open for. */
    private var openFor: String? = null

    /** Told by Android that an app was chosen in the sheet. */
    private val chosen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_CHOSEN && intent.getStringExtra(EXTRA_PROMPT) == openFor) answer { it.onResult() }
        }
    }
    private var listening = false

    /** The sheet for something the user shares. */
    fun intentFor(content: SharedContent): Intent = chooserFor(content, null)

    /** The sheet for what a page shares; null while it is open for that [request] already. */
    fun intentFor(request: PagePrompt.Share): Intent? {
        if (openFor == request.id) return null
        answer { it.onDismiss() }
        openFor = request.id
        if (!listening) {
            listening = true
            ContextCompat.registerReceiver(
                appContext, chosen, IntentFilter(ACTION_CHOSEN), ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        val word = Intent(ACTION_CHOSEN).setPackage(appContext.packageName).putExtra(EXTRA_PROMPT, request.id)
        // Immutable: without the name of the app chosen, which only the user should know
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return chooserFor(SharedContent.of(request), PendingIntent.getBroadcast(appContext, 0, word, flags).intentSender)
    }

    /** The sheet has left the screen. Word that an app was chosen can arrive just after that. */
    fun onSheetClosed() {
        val closed = openFor ?: return
        main.postDelayed({ if (openFor == closed) answer { it.onDismiss() } }, CHOSEN_GRACE_MS)
    }

    /** The sheet couldn't be opened at all. */
    fun onSheetFailed() = answer { it.onFailure() }

    private fun answer(how: (PagePrompt.Share) -> Unit) {
        val id = openFor ?: return
        openFor = null
        requestOf(id)?.let(how)
        onAnswered(id)
    }

    private fun chooserFor(content: SharedContent, onChosen: IntentSender?): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, content.text)
        content.title?.let {
            send.putExtra(Intent.EXTRA_SUBJECT, it)
            // Shown at the top of the sheet
            send.putExtra(Intent.EXTRA_TITLE, it)
        }
        return Intent.createChooser(send, null, onChosen)
            // RemBrowse takes what other apps share, and would offer itself its own pages
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(appContext, MainActivity::class.java)))
    }

    internal companion object {
        const val ACTION_CHOSEN = "com.rembrowser.rembrowse.action.SHARE_APP_CHOSEN"
        const val EXTRA_PROMPT = "prompt"
        const val CHOSEN_GRACE_MS = 1_000L
    }
}
