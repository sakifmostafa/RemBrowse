package com.rembrowser.rembrowse.engine

import android.app.Application
import android.app.assist.AssistStructure
import android.graphics.Rect
import android.view.View
import android.view.ViewStructure
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.util.EventCallback
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.GeckoSession
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAutofillManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Hears when a view says that a field in it is in use: Android asks the autofill app then. */
@Implements(AutofillManager::class)
class HearingAutofillManager : ShadowAutofillManager() {

    @Implementation
    fun notifyViewEntered(view: View, virtualId: Int, absBounds: Rect) = onFieldInUse(view)

    companion object {
        var onFieldInUse: (View) -> Unit = {}
    }
}

/**
 * Which pages the device's autofill app hears of. It goes by what Android gathers from the window's
 * views, so that is what is looked at here, gathered by Android itself.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], shadows = [HearingAutofillManager::class])
class PageAutofillTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    // Two panes, nested in views that don't matter for autofill, as in the app
    private val first = page()
    private val second = page()
    private val window = FrameLayout(context).apply {
        addView(FrameLayout(context).apply { addView(first, FrameLayout.LayoutParams(200, 300)) })
        addView(FrameLayout(context).apply { addView(second, FrameLayout.LayoutParams(200, 300)) })
        measure(400, 300)
        layout(0, 0, 400, 300)
    }

    private fun page() = PaneGeckoView(context).apply {
        GeckoAppShell.setApplicationContext(context)
        setSession(GeckoSession())
        setAutofillEnabled(true)
    }

    /** What the pages tell is all under ids of their own, which begin with that of their view. */
    private fun pagesToldOf(includingUnimportantViews: Boolean = false): List<PaneGeckoView> {
        val root = ReflectionHelpers.callConstructor(AssistStructure.ViewNode::class.java)
        val builder = ReflectionHelpers.callConstructor(
            Class.forName("android.app.assist.AssistStructure\$ViewNodeBuilder"),
            ClassParameter.from(AssistStructure::class.java, ReflectionHelpers.callConstructor(AssistStructure::class.java)),
            ClassParameter.from(AssistStructure.ViewNode::class.java, root),
            ClassParameter.from(Boolean::class.javaPrimitiveType, false)
        ) as ViewStructure
        window.dispatchProvideAutofillStructure(builder, if (includingUnimportantViews) 1 else 0)
        val ofPages = mutableListOf<AutofillId>()
        fun look(node: AssistStructure.ViewNode) {
            node.autofillId?.takeIf { ReflectionHelpers.callInstanceMethod(it, "isVirtualInt") }?.let(ofPages::add)
            repeat(node.childCount) { look(node.getChildAt(it)) }
        }
        look(root)
        return listOf(first, second).filter { page -> ofPages.any { it.viewId == page.autofillId.viewId } }
    }

    private val AutofillId.viewId: Int get() = ReflectionHelpers.callInstanceMethod(this, "getViewId")

    /** Each time a field asked: the page it is on, and those that Android then tells the app of. */
    private val asked = mutableListOf<Pair<View, List<PaneGeckoView>>>()

    private fun hearFields() {
        HearingAutofillManager.onFieldInUse = { asked += it to pagesToldOf() }
    }

    @After
    fun tearDown() {
        HearingAutofillManager.onFieldInUse = {}
    }

    /** What the engine reports of a page with a login form and the cursor in its first field. */
    private fun PaneGeckoView.showsLoginFormWithItsFieldInUse() {
        val support = ReflectionHelpers.callInstanceMethod<Any>(checkNotNull(session), "getAutofillSupport")
        fun report(event: String, message: GeckoBundle) = ReflectionHelpers.callInstanceMethod<Any?>(
            support, "handleMessage",
            ClassParameter.from(String::class.java, event),
            ClassParameter.from(GeckoBundle::class.java, message),
            ClassParameter.from(EventCallback::class.java, null)
        )
        fun node(id: String, tag: String, vararg children: GeckoBundle) = GeckoBundle().apply {
            putString("uuid", id)
            putString("rootUuid", "form")
            if (id != "form") putString("parentUuid", "form")
            putString("tag", tag)
            putString("type", "text")
            putString("autofillhint", "")
            putString("origin", "https://login.example")
            putBundle("attributes", GeckoBundle())
            listOf("bounds", "screenRect").forEach { rect ->
                putBundle(rect, GeckoBundle().apply { listOf("left", "top", "right", "bottom").forEach { putDouble(it, 0.0) } })
            }
            putBundleArray("children", children)
        }
        report("GeckoView:StartAutofill", GeckoBundle().apply { putString("sessionId", "page") })
        report("GeckoView:AddAutofill", GeckoBundle().apply { putBundle("node", node("form", "FORM", node("name", "INPUT"))) })
        report("GeckoView:OnAutofillFocus", GeckoBundle().apply { putBundle("node", node("name", "INPUT")) })
    }

    @Test
    fun theAppHearsOfThePageBeingUsed_andOfNoOther() {
        first.requestFocus()
        assertEquals(listOf(first), pagesToldOf())
        second.requestFocus()
        assertEquals(listOf(second), pagesToldOf())
    }

    @Test
    fun withTheFocusInNoPage_itHearsOfNone() {
        first.requestFocus()
        first.clearFocus()
        second.clearFocus()
        window.isFocusableInTouchMode = true
        window.requestFocus()
        assertEquals(emptyList<PaneGeckoView>(), pagesToldOf())
    }

    @Test
    fun withRemBrowsesOwnPasswordsInUse_itHearsOfNone_evenIfAndroidAsksEveryView() {
        first.requestFocus()
        first.setAutofillEnabled(false)
        assertEquals(emptyList<PaneGeckoView>(), pagesToldOf())
        assertEquals(emptyList<PaneGeckoView>(), pagesToldOf(includingUnimportantViews = true))
        first.setAutofillEnabled(true)
        assertEquals(listOf(first), pagesToldOf())
    }

    @Test
    fun aFieldInUseBeforeItsPageHasTheFocus_isAskedForOnceMoreWhenThatComes() {
        second.requestFocus()
        hearFields()
        first.showsLoginFormWithItsFieldInUse()
        assertEquals("Too early", listOf(first to listOf(second)), asked)

        asked.clear()
        first.requestFocus()
        assertEquals(listOf(first to listOf(first)), asked)
    }

    @Test
    fun theFocusAlone_asksForNothing() {
        hearFields()
        first.requestFocus()
        assertEquals("No field in use", emptyList<Any>(), asked)

        second.showsLoginFormWithItsFieldInUse()
        asked.clear()
        second.setAutofillEnabled(false)
        second.requestFocus()
        assertEquals("RemBrowse's own passwords in use", emptyList<Any>(), asked)
    }
}
