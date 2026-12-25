package com.rembrowser.rembrowse

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModelProvider
import com.rembrowser.rembrowse.engine.DevTool
import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.engine.PaneGeckoView
import java.lang.ref.WeakReference
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Drives the developer tools from a computer, for scripts/check-devtools. In debug builds only.
 *
 * `adb shell content call --uri content://com.rembrowser.rembrowse.devtoolsbench --method show --arg inspector`
 * and the like (see [run]) work on the tab in front. The clicks of a mouse, whose buttons
 * `adb shell input` doesn't name, are made here.
 */
class DevToolsBench : ContentProvider() {

    private val main = Handler(Looper.getMainLooper())
    private var window = WeakReference<Activity>(null)

    override fun onCreate(): Boolean {
        val application = context?.applicationContext as? Application ?: return false
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity is MainActivity) window = WeakReference(activity)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val work = FutureTask { run(method, arg.orEmpty(), extras ?: Bundle()) }
        main.post(work)
        val answer = runCatching { work.get(10, TimeUnit.SECONDS) }.getOrElse { "error: ${it.cause ?: it}" }
        return Bundle().apply { putString("answer", answer) }
    }

    private fun run(method: String, arg: String, extras: Bundle): String {
        val activity = window.get() as? MainActivity ?: error("RemBrowse has no window open")
        val holder = ViewModelProvider(activity)[BrowserSessionHolder::class.java]
        val tools = holder.engine.devTools
        val views = pageViews(activity.window.decorView)
        val state = holder.browser.uiState.value
        val tab = extras.getString("tab") ?: state.activeTabId.orEmpty()
        when (method) {
            // A tool's name, "" for the one used last, "inspect" for the element pressed last, "pick".
            // Another call takes adb a second or two, so what is to end sooner is said here
            "show" -> {
                val hasPage = tools.show(
                    tab,
                    when (arg) {
                        "inspect" -> DevToolsTask.InspectPressedElement
                        "pick" -> DevToolsTask.PickElement
                        else -> DevToolsTask.Show(DevTool.entries.firstOrNull { it.name.equals(arg, ignoreCase = true) })
                    }
                )
                check(hasPage) { "The tab has no page from the web" }
                fun soon(name: String, block: () -> Unit) {
                    if (extras.containsKey(name)) main.postDelayed(block, extras.getInt(name).toLong())
                }
                soon("close_tools_after") { tools.close(tab) }
                soon("close_tab_after") { holder.browser.closeTab(tab) }
            }
            "stop-picking" -> tools.stopPicking(tab)
            "dark" -> tools.setDark(arg == "true")
            "close" -> tools.close(tab)
            // How much of the pane they have, 1 for as much as the divider leaves them
            "share" -> listOf(true, false).forEach { holder.devTools.resize(isBeside = it, share = arg.toFloat()) }
            "open" -> holder.browser.openNewTab(arg, isPrivate = extras.getBoolean("private"))
            "close-tab" -> holder.browser.closeTab(tab)
            "select-tab" -> holder.browser.selectTab(arg)
            // As its close button does, where windows have one: the app itself goes on for a while
            "close-window" -> activity.finishAndRemoveTask()
            "hover" -> mouse(activity, extras, button = 0)
            "click" -> mouse(activity, extras, button = MotionEvent.BUTTON_PRIMARY)
            "right-click" -> mouse(activity, extras, button = MotionEvent.BUTTON_SECONDARY)
            "middle-click" -> mouse(activity, extras, button = MotionEvent.BUTTON_TERTIARY)
            "state" -> Unit
            else -> error("Unknown: $method")
        }
        return JSONObject()
            .put("active", holder.browser.uiState.value.activeTabId)
            .put(
                "tabs",
                JSONArray(
                    holder.browser.uiState.value.tabs.map {
                        JSONObject().put("id", it.id).put("url", it.url).put("title", it.title).put("private", it.isPrivate)
                    }
                )
            )
            .put("tools", JSONObject(tools.open.value.mapValues { it.value.toString() }))
            .put("prompts", JSONArray(holder.browser.uiState.value.pendingPrompts.map { it.toString() }))
            .put("page", placeOf(views.firstOrNull { !it.takesCode }))
            .put("pane", placeOf(views.firstOrNull { it.takesCode }))
            // Which of the two has the keyboard
            .put("keyboard", (activity.currentFocus as? PaneGeckoView)?.let { if (it.takesCode) "tools" else "page" } ?: JSONObject.NULL)
            .toString()
    }

    /** Where a view is on the screen: left, top, width and height in pixels. */
    private fun placeOf(view: View?): Any = view?.let {
        val at = IntArray(2).also(it::getLocationOnScreen)
        JSONArray(listOf(at[0], at[1], it.width, it.height))
    } ?: JSONObject.NULL

    private fun pageViews(view: View): List<PaneGeckoView> = when {
        view is PaneGeckoView -> listOf(view).filter { it.isShown }
        view is ViewGroup -> (0 until view.childCount).flatMap { pageViews(view.getChildAt(it)) }
        else -> emptyList()
    }

    /**
     * Moves the mouse to x and y of [extras] and, unless [button] is 0, presses and lets go of that
     * button: `adb shell input mouse tap` names none, and the engine then takes it for no click.
     */
    private fun mouse(activity: Activity, extras: Bundle, button: Int) {
        val x = extras.getInt("x").toFloat()
        val y = extras.getInt("y").toFloat()
        val start = SystemClock.uptimeMillis()
        val view = activity.window.decorView
        fun event(action: Int, buttons: Int, afterMillis: Long, beside: Float = 0f) {
            val pointer = arrayOf(
                MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
            )
            val at = arrayOf(MotionEvent.PointerCoords().apply { this.x = x - beside; this.y = y; pressure = 1f; size = 1f })
            val event = MotionEvent.obtain(
                start, start + afterMillis, action, 1, pointer, at, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
            )
            val isTouch = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP
            if (isTouch) view.dispatchTouchEvent(event) else view.dispatchGenericMotionEvent(event)
            event.recycle()
        }
        // The first event over a view only tells it that the mouse has come, the second that it moves
        if (button == 0) event(MotionEvent.ACTION_HOVER_MOVE, 0, 0, beside = 3f)
        event(MotionEvent.ACTION_HOVER_MOVE, 0, 0)
        if (button == 0) return
        event(MotionEvent.ACTION_DOWN, button, 10)
        event(MotionEvent.ACTION_BUTTON_PRESS, button, 10)
        main.postDelayed({
            event(MotionEvent.ACTION_BUTTON_RELEASE, 0, 70)
            event(MotionEvent.ACTION_UP, 0, 70)
        }, 60)
    }

    override fun query(uri: Uri, columns: Array<out String>?, where: String?, values: Array<out String>?, order: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, values: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, whereValues: Array<out String>?) = 0
}
