package com.rembrowser.rembrowse.fakes

import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.IBinder
import android.view.Display
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import com.rembrowser.rembrowse.InterfaceScale
import com.rembrowser.rembrowse.R
import java.lang.ref.WeakReference
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.res.android.Registries
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/**
 * An activity whose window shows [content] in an interface of its own size, put there as
 * MainActivity does it, and which can be changed the way Android changes one.
 */
internal class InterfaceWindow(chosen: Int, content: @Composable () -> Unit) {

    private val controller: ActivityController<ComponentActivity>
    val activity: ComponentActivity
    val scale: InterfaceScale
    val view: ComposeView

    init {
        // By default Robolectric's activities share the application's resources. On a device
        // each has its own, which are what Android updates and what the interface's stand beside.
        val before = System.getProperty(ACTIVITY_CONTEXTS)
        System.setProperty(ACTIVITY_CONTEXTS, "true")
        try {
            controller = Robolectric.buildActivity(ComponentActivity::class.java)
        } finally {
            if (before == null) System.clearProperty(ACTIVITY_CONTEXTS) else System.setProperty(ACTIVITY_CONTEXTS, before)
        }
        activity = controller.get()
        activity.setTheme(R.style.Theme_RemBrowse)
        controller.create()
        scale = InterfaceScale(activity, chosen)
        view = ComposeView(scale.context).apply { setContent(content) }
        activity.setContentView(scale.host(view))
        controller.start().postCreate(null).resume().visible().topActivityResumed(true)
    }

    /** The screen's own density. */
    val realDensity: Float get() = activity.resources.displayMetrics.density

    /**
     * Changes the window as Android does: the values of every Resources object of the activity are
     * made anew from the window's, then the activity is told, then the views of each window.
     */
    fun change(change: Configuration.() -> Unit) {
        val config = resetResources(change)
        activity.onConfigurationChanged(config)
        for (root in WindowInspector.getGlobalWindowViews()) {
            ReflectionHelpers.callInstanceMethod<Unit>(
                root.parent, "updateConfiguration", from(Int::class.java, Display.INVALID_DISPLAY)
            )
        }
    }

    /** The first part of [change] alone, as for a change that Android finds of no interest to the app. */
    fun resetResources(change: Configuration.() -> Unit = {}): Configuration {
        val config = Configuration(activity.resources.configuration).apply(change)
        val managerClass = Class.forName("android.app.ResourcesManager")
        val manager = ReflectionHelpers.callStaticMethod<Any>(managerClass, "getInstance")
        ReflectionHelpers.callInstanceMethod<Unit>(
            manager,
            "updateResourcesForActivity",
            from(IBinder::class.java, ReflectionHelpers.callInstanceMethod<IBinder>(activity, "getActivityToken")),
            from(Configuration::class.java, config),
            from(Int::class.java, Display.DEFAULT_DISPLAY)
        )
        // From Android 16 on, the tests run Android's own code for resources (ResourcesMode.NATIVE)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
            moveThemes(activity.resources)
            moveThemes(scale.context.resources)
        }
        return config
    }

    /**
     * What Android does natively with the themes of resources that got new values, and Robolectric's
     * own resources leave out: without it, the first look at a theme fails.
     */
    private fun moveThemes(resources: Resources) {
        val assets = Registries.NATIVE_ASSET_MANAGER_REGISTRY.getNativeObject(field(resources.assets, "mObject"))
        for (reference in field<List<WeakReference<Resources.Theme>?>>(resources, "mThemeRefs")) {
            val theme: Any = field(reference?.get() ?: continue, "mThemeImpl")
            val styles: Any = field(theme, "mKey")
            val moved = assets.NewTheme()
            repeat(field(styles, "mCount")) { i ->
                moved.ApplyStyle(field<IntArray>(styles, "mResId")[i], field<BooleanArray>(styles, "mForce")[i])
            }
            Registries.NATIVE_THEME9_REGISTRY.update(field(theme, "mTheme"), moved)
        }
    }

    private fun <T> field(of: Any, name: String): T = ReflectionHelpers.getField(of, name)

    fun close() {
        controller.pause().stop().destroy()
    }

    private companion object {
        const val ACTIVITY_CONTEXTS = "robolectric.createActivityContexts"
    }
}
