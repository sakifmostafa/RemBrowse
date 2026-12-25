package com.rembrowser.rembrowse

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inspector.WindowInspector
import android.widget.FrameLayout
import com.rembrowser.rembrowse.model.InterfaceSize
import com.rembrowser.rembrowse.util.InterfaceContext
import kotlin.math.roundToInt

/**
 * The size of RemBrowse's own interface (Settings, Appearance, "Interface size"): the one place
 * that decides it. The interface's root view is made with [context] and put in [host]; every menu,
 * dialog and tooltip opened from it then has the same size, though each is a window of its own.
 *
 * The size is the density of [context]'s resources, set in place, so that a change needs no new
 * view: it reaches the windows that are open as a changed display size would. Android sets the
 * resources back to the activity's whenever the window changes (resized, folded, on another
 * screen), and not always with a word to the app, so they are set again whenever the window hears
 * of a change, and looked at before every frame it draws.
 */
internal class InterfaceScale(private val activity: Activity, private var chosen: Int) {

    /** What the interface's root view is made with. */
    val context: Context = InterfaceContext(activity)

    private var percent = InterfaceSize.STANDARD
    private var host: Host? = null

    /** What the resources were last set to, and what they said then. */
    private var wanted: Configuration? = null
    private var applied = Configuration()

    init {
        refresh()
    }

    /** Shows the interface at [percent] from now on, or as large as the window has room for. */
    fun choose(percent: Int) {
        chosen = percent
        refresh()
    }

    /** [content], the interface's root view, in a layout that keeps it told of its own size. */
    fun host(content: View): ViewGroup = Host(activity).also {
        it.addView(content)
        host = it
    }

    /** Sets the size where it isn't as it should be, and tells every window of the interface. */
    private fun refresh(): Boolean {
        val real = activity.resources.configuration
        // A video on its own in a small window has the interface behind it, unseen and as it was
        // (PictureInPictureLayer). It stays that way, or the page would be laid out again twice.
        if (!activity.isInPictureInPictureMode || wanted == null) percent = InterfaceSize.inForce(chosen, real)
        val scaled = real.scaledTo(percent)
        val resources = context.resources
        if (scaled == wanted && resources.configuration == applied) return false
        // The two are apart (InterfaceContext) as far as Android 16. Should a later one share them,
        // this setting does nothing, rather than scale the pages too, and everything again each time
        if (resources.displayMetrics === activity.resources.displayMetrics) return false

        // Deprecated in favour of a new context for every configuration, but views keep the
        // resources they were made with
        @Suppress("DEPRECATION")
        resources.updateConfiguration(scaled, null)
        wanted = scaled
        applied = Configuration(resources.configuration)
        host?.tellContent()
        // The menus, dialogs and tooltips that are open
        for (window in WindowInspector.getGlobalWindowViews()) {
            if (window.resources === resources) window.dispatchConfigurationChanged(Configuration(applied))
        }
        return true
    }

    /** Whether Android has set the resources back to the activity's. Asked before every frame, so quick. */
    private fun isUndone(): Boolean = context.resources.configuration.let {
        it.densityDpi != applied.densityDpi || it.screenWidthDp != applied.screenWidthDp ||
            it.screenHeightDp != applied.screenHeightDp
    }

    @SuppressLint("ViewConstructor") // Only ever created in code
    private inner class Host(context: Context) : FrameLayout(context) {

        private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
            if (isUndone()) refresh()
            true
        }

        /**
         * A change of the whole device, such as dark mode, sets all resources back at once, and the
         * windows hear of it one by one, an open menu perhaps before the main one. The app hears
         * before any of them. (The activity's own callbacks come later, so not those.)
         */
        private val deviceChanges = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                refresh()
            }

            @Deprecated("Not called any more from Android 14 on")
            override fun onLowMemory() = Unit
        }

        fun tellContent() =
            super.dispatchConfigurationChanged(Configuration(this@InterfaceScale.context.resources.configuration))

        /** The window's own configuration ends here: what is inside hears of the interface's. */
        override fun dispatchConfigurationChanged(newConfig: Configuration) {
            if (!refresh()) tellContent()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnPreDrawListener(beforeDraw)
            activity.application.registerComponentCallbacks(deviceChanges)
        }

        override fun onDetachedFromWindow() {
            activity.application.unregisterComponentCallbacks(deviceChanges)
            viewTreeObserver.removeOnPreDrawListener(beforeDraw)
            super.onDetachedFromWindow()
        }
    }
}

/** The size in force in a window with this configuration where [chosen] is set. */
internal fun InterfaceSize.inForce(chosen: Int, window: Configuration): Int = inForce(chosen, window.narrowerSideDp)

/**
 * The narrower side of the window, in dp of the screen's own density. The limit goes by it rather
 * than by the width, so that turning a phone sideways doesn't change the size of everything, nor
 * leave a low window with room for little but the toolbar.
 */
internal val Configuration.narrowerSideDp: Int
    get() = minOf(screenWidthDp, smallestScreenWidthDp)

/** This configuration for an interface at [percent]: larger dots, and so fewer of them. */
private fun Configuration.scaledTo(percent: Int): Configuration = Configuration(this).also {
    if (percent == InterfaceSize.STANDARD) return@also
    it.densityDpi = (densityDpi * percent / 100f).roundToInt()
    // By the density as rounded, which is what the interface is measured with, and never more than there is
    fun scaled(dp: Int) = dp * densityDpi / it.densityDpi
    it.screenWidthDp = scaled(screenWidthDp)
    it.screenHeightDp = scaled(screenHeightDp)
    it.smallestScreenWidthDp = scaled(smallestScreenWidthDp)
}
