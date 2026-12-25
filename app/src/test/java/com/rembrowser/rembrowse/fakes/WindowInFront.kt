package com.rembrowser.rembrowse.fakes

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.test.platform.app.InstrumentationRegistry
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * The window in front, looked at for what a low one does to a question: something of it may be out
 * of sight with no way to scroll to it, squeezed, or not there at all.
 */
internal class WindowInFront(
    private val composeRule: ComposeTestRule,
    /** The tag of the part of the window to look at; without one, all of it. */
    private val inside: String? = null
) {

    private val roots get() = rootsIn(WindowInspector.getGlobalWindowViews().last())
    private val density get() = roots.first().density.density
    private fun dp(px: Float) = "${(px / density).toInt()} dp"

    /** All that is looked at. */
    private val whole: Rect
        get() {
            val nodes = roots.flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }
            return nodes.first { inside == null || it.config.getOrNull(SemanticsProperties.TestTag) == inside }.boundsInRoot
        }

    private fun rootsIn(view: View): List<RootForTest> =
        listOfNotNull(view as? RootForTest) +
            ((view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { rootsIn(group.getChildAt(it)) } }.orEmpty())

    /** What there is to read, fill in or press, by its words; the second with the same words is "… (2)". */
    private fun parts(): Map<String, SemanticsNode> {
        val times = mutableMapOf<String, Int>()
        // Material's typed time has a second field for each part, which it leaves out of the layout
        val nodes = roots.flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }.filter { node ->
            node.layoutInfo.isPlaced &&
                (inside == null || generateSequence(node) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == inside })
        }
        return nodes.mapNotNull { node ->
            val said = node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.TestTag)?.takeIf { SemanticsActions.OnClick in node.config || SemanticsActions.SetText in node.config }
            said?.takeIf { it.isNotBlank() }?.let { words ->
                val time = times.merge(words, 1, Int::plus)!!
                (if (time == 1) words else "$words ($time)") to node
            }
        }.toMap()
    }

    /** Presses what has this [tag]. */
    fun press(tag: String) = act(tag) { config[SemanticsActions.OnClick].action!!() }

    /** Has [text] in the field with this [tag] in the place of what is in it. */
    fun type(tag: String, text: String) = act(tag) { config[SemanticsActions.SetText].action!!(AnnotatedString(text)) }

    /** Scrolls everything back to its start. */
    fun scrollBack() {
        val scrolling = roots.flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }.filter { SemanticsActions.ScrollBy in it.config }
        composeRule.runOnUiThread { scrolling.forEach { it.config[SemanticsActions.ScrollBy].action!!(0f, -100_000f) } }
        settle()
    }

    /** Without waiting for the window to be idle, as the rule's own ways to do it would ([settle]). */
    private fun act(tag: String, act: SemanticsNode.() -> Unit) {
        composeRule.runOnUiThread { parts().getValue(tag).act() }
        settle()
    }

    /** The size of every part, in a window with room for all of it. */
    fun sizes(): Map<String, Size> = parts().mapValues { it.value.size.toSize() }

    /**
     * What is wrong in this window with a question whose parts take [wanted] where there is room:
     * its [answers] have to be in sight at once and to stay there, [news] at once, and every part
     * has to have its size and to be in sight, or to come there by scrolling, through more than a
     * slit.
     */
    fun faults(answers: List<String>, wanted: Map<String, Size>, news: String? = null): List<String> {
        val faults = mutableListOf<String>()
        outOfSight(answers + listOfNotNull(news)).forEach { faults += "'$it' isn't in sight at first" }
        val parts = parts()
        (wanted.keys - parts.keys).forEach { faults += "'$it' is missing" }
        val besides = linkedMapOf<String, MutableList<String>>()
        val slits = linkedMapOf<String, MutableList<String>>()
        // Two lines of text, unless they would take more than a third of what there is
        val enough = minOf(with(roots.first().density) { 40.sp.toPx() }, whole.height / 3) - slack
        for ((name, part) in parts) {
            val full = wanted[name] ?: continue
            // Unless it is a text that needs fewer lines, having more width here
            if (part.size.height < full.height - slack && part.size.width <= full.width + slack) {
                faults += "'$name' is ${dp(part.size.height.toFloat())} of ${dp(full.height)} high"
                continue
            }
            val room = scrollTo(part)
            if (room < enough) slits.getOrPut(dp(room), ::mutableListOf) += "'$name'"
            val seen = parts().getValue(name).seen
            val drawn = part.drawn
            if (seen.height < minOf(drawn.height, room) - slack) faults += "only ${dp(seen.height)} of the ${dp(drawn.height)} of '$name' can be seen"
            if (seen.width < drawn.width - slack) faults += "'$name' is cut off at the side: ${dp(seen.width)} of ${dp(drawn.width)}"
            outOfSight(answers).forEach { besides.getOrPut(it, ::mutableListOf) += "'$name'" }
        }
        slits.mapTo(faults) { (height, names) -> "only $height to read ${names.joinToString(limit = 3)} through" }
        besides.mapTo(faults) { (answer, names) -> "'$answer' isn't in sight beside ${names.joinToString(limit = 3)}" }
        return faults.distinct()
    }

    /** Those of [names] that can't be seen, or not all of them, the way the window is scrolled now. */
    fun outOfSight(names: List<String>): List<String> = names.filterNot { parts()[it]?.isInSight() == true }

    /** Rounding, and what a field's label sticks out of it. */
    private val slack get() = density * 2.5f

    /** The part of it that nothing cuts off. */
    private val SemanticsNode.seen: Rect
        get() {
            val window = generateSequence(this) { it.parent }.last().size.toSize()
            return boundsInRoot.intersect(Rect(0f, 0f, window.width, window.height)).takeIf { it.width > 0 && it.height > 0 } ?: Rect.Zero
        }

    /** Its size as it is drawn, which for the calendar in a narrow window is smaller than its own. */
    private val SemanticsNode.drawn: Size
        get() {
            val inner = layoutInfo.coordinates
            if (inner.size.width == 0) return size.toSize()
            return size.toSize() * (inner.findRootCoordinates().localBoundingBoxOf(inner, clipBounds = false).width / inner.size.width)
        }

    private fun SemanticsNode.isInSight() = drawn.let { seen.height >= it.height - slack && seen.width >= it.width - slack }

    /** Scrolls until [part] is in sight, if anything around it scrolls, and returns the height there is for it there. */
    private fun scrollTo(part: SemanticsNode): Float {
        val around = generateSequence(part.parent) { it.parent }.firstOrNull {
            SemanticsActions.ScrollBy in it.config && (it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f
        } ?: return Float.MAX_VALUE
        val place = Rect(part.positionInRoot, part.drawn)
        val view = around.boundsInRoot
        val by = if (place.top < view.top || place.height > view.height) place.top - view.top else (place.bottom - view.bottom).coerceAtLeast(0f)
        val fromTheEnd = around.config[SemanticsProperties.VerticalScrollAxisRange].reverseScrolling
        composeRule.runOnUiThread { around.config[SemanticsActions.ScrollBy].action!!(0f, if (fromTheEnd) -by else by) }
        settle()
        return view.height
    }

    /**
     * Lets time pass until what was pressed or scrolled has had its effect. With a text field in a
     * dialog, [ComposeTestRule.waitForIdle] has no end: Android measures a dialog's window at two
     * widths, and what that changes in the field is left to the drawing of the next frame. Nothing
     * is drawn here, so Compose asks for the whole layout again instead, which leaves as much.
     */
    fun settle() = repeat(4) {
        ShadowLooper.idleMainLooper()
        // As waitForIdle does. Compose's own way to pass on what changed can be stuck after another test
        composeRule.runOnUiThread { Snapshot.sendApplyNotifications() }
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.runOnUiThread { WindowInspector.getGlobalWindowViews().flatMap(::rootsIn).forEach { it.measureAndLayoutForTest() } }
    }

    /** Taken when `-Prembrowse.screenshots` asks for them. */
    fun picture(name: String) {
        val dir = System.getProperty("rembrowse.screenshots")?.let(::File) ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir.apply { mkdirs() }, "low-${name.replace(' ', '-')}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
