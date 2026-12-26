package com.rembrowser.rembrowse.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.view.ContextThemeWrapper

/**
 * The [activity]'s context for RemBrowse's own interface: the same but for its resources, whose
 * density, and with it the size of everything given in dp or sp, can be set apart from the
 * activity's ([com.rembrowser.rembrowse.InterfaceScale] does).
 *
 * Android makes a window of its own for every menu, dialog and tooltip, and Compose gives such a
 * window the density of the context of the view it was opened from, not an overridden LocalDensity
 * (https://issuetracker.google.com/issues/288127938). So the size is set here, in the context the
 * interface's root view is made with, and all of them have it.
 *
 * What has to keep the screen's own density, a web page above all, is made with [unscaled].
 */
class InterfaceContext(activity: Activity) : ContextThemeWrapper(activity, 0) {

    init {
        // A Resources object of its own. Android still counts it as the activity's, and brings it
        // up to date with every change of the window.
        applyOverrideConfiguration(Configuration())
        // Android shares the values behind Resources objects that load the same things. With this
        // one, which loads nothing, these are shared with no other, so setting them can't change
        // the activity's.
        resources.addLoaders(ResourcesLoader())
    }

    /** Keeps the activity's theme: without one of its own, Android would apply its default theme over it. */
    override fun onApplyThemeResource(theme: Resources.Theme, resid: Int, first: Boolean) = Unit
}

/**
 * This context with the screen's own density, whatever the interface's size: the activity's, for
 * one that comes from an [InterfaceContext], and otherwise the context itself.
 */
val Context.unscaled: Context
    get() {
        var context = this
        while (context is ContextWrapper) {
            val base = context.baseContext ?: break
            if (context is InterfaceContext) return base
            context = base
        }
        return this
    }
