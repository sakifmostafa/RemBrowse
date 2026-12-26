package com.rembrowser.rembrowse.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PointF
import android.graphics.Rect
import android.provider.Settings
import android.text.InputType
import android.view.MotionEvent
import android.text.Selection
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.TextAttribute
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.SurroundingText
import android.view.KeyEvent
import android.view.WindowInsets
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.PointerIcon
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewStructure
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.forgetModifiersLetGo
import org.mozilla.geckoview.hasTextBox
import org.mozilla.geckoview.isTextBoxCutOff
import org.mozilla.geckoview.isTypedInHere
import org.mozilla.geckoview.sendKeyToWindow
import org.mozilla.geckoview.tellKeyboardHeight
import org.mozilla.geckoview.unanswered
import org.mozilla.geckoview.wantsNoKeyboardApp
import org.mozilla.geckoview.whenTextBoxChanges
import org.mozilla.geckoview.whenTextBoxIsDone
import com.rembrowser.rembrowse.util.KeyboardAppHabits
import com.rembrowser.rembrowse.util.PageKeyTarget
import com.rembrowser.rembrowse.util.PhysicalTyping
import com.rembrowser.rembrowse.util.unscaled

/**
 * How long a keyboard app may take to start anew, with plenty to spare: Gboard needs about 0.02 s. And
 * how long the typing has to pause for it to have the keys again.
 */
internal const val KEYBOARD_APP_STARTS_MS = 500L

/** For how long Android may still connect the keyboard app to a page because the focus is back there, with plenty to spare. */
private const val FOCUS_BACK_MS = 1_000L

/**
 * The web view of a pane. It shows the page's mouse cursor, except while the browser's chrome
 * has the pointer ([chromeHasPointer]): then it names none, and Android goes on to the cursor
 * of the screen around it. Without this the page's cursor shows wherever the pointer is over
 * the view, also under chrome drawn on top of its edge.
 *
 * Touchpad input goes through a [TouchpadInputFilter] first, so that a touchpad's right click
 * reaches the page as a right click and resting fingers mid-scroll are never a long press, and
 * then through a [TouchpadSwipeNavigator], so a two-finger sideways swipe the page has no use
 * for goes back or forward ([swipeNavigation]), with an arrow drawn by [swipeFeedback]. Hover
 * moves made up during a two-finger scroll are kept from the page ([TouchpadGestureHoverGuard]).
 * On a touchscreen, a page pulled down from its top is loaded again ([PullToReload]).
 *
 * It keeps the screen's own density whatever the interface's size, so that distances swiped and
 * scrolled are the same, GeckoView's among them: hence [unscaled], and [getContext] below.
 */
@SuppressLint("ViewConstructor") // Only ever created in code
class PaneGeckoView(
    context: Context,
    private val chromeHasPointer: () -> Boolean = { false },
    swipeFeedback: SwipeFeedback? = null,
    pullFeedback: PullFeedback? = null,
    private val keyboardHabits: KeyboardAppHabits = KeyboardAppHabits.ofAll
) : GeckoView(context.unscaled), PageKeyTarget {

    private val touchpad = TouchpadInputFilter(
        TouchpadInputFilter.scrollSlopPx(
            dpi = resources.displayMetrics.let { maxOf(it.densityDpi.toFloat(), it.xdpi, it.ydpi) },
            touchSlopPx = ViewConfiguration.get(getContext()).scaledTouchSlop
        )
    )

    private val swipe = TouchpadSwipeNavigator(
        density = resources.displayMetrics.density,
        touchSlopPx = ViewConfiguration.get(getContext()).scaledTouchSlop.toFloat(),
        sendDown = ::sendDownForResult,
        feedback = swipeFeedback,
        haptic = ::tickAtThreshold,
        fingersMoveWithPage = { touchpadNaturalScrolling(context) }
    )

    private val pull = PullToReload(
        density = resources.displayMetrics.density,
        touchSlopPx = ViewConfiguration.get(getContext()).scaledTouchSlop.toFloat(),
        longPressMs = ViewConfiguration.getLongPressTimeout().toLong(),
        sendDown = ::sendDownForResult,
        feedback = pullFeedback,
        haptic = ::tickAtThreshold
    )

    private val hoverGuard = TouchpadGestureHoverGuard()

    /** Where a two-finger swipe on this page goes; null leaves every swipe to the page. */
    var swipeNavigation: SwipeNavigation?
        get() = swipe.navigation
        set(value) {
            swipe.navigation = value
        }

    /** What pulling this page down does; null leaves every touch to the page. */
    var pullAction: PullAction?
        get() = pull.action
        set(value) {
            pull.action = value
        }

    /** A tick under the finger: letting go now does something. */
    private fun tickAtThreshold() {
        performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 34) {
                HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        )
    }

    private var pointerX = Float.NaN
    private var pointerY = Float.NaN

    /**
     * Where the pointer last pressed or hovered on this view, in pixels from its top-left corner;
     * null before it has been over the view. A context menu for the page opens here.
     */
    val lastPointerPosition: PointF?
        get() = if (pointerX.isNaN()) null else PointF(pointerX, pointerY)

    // Tells the page where it is on the screen, which GeckoView does by itself only for a page drawn
    // on a SurfaceView. Any other page kept the place its view had when it got the session: for the
    // first page after a start the window's corner, so what a screen reader outlined and pressed was
    // off by the toolbar and the tab rail. (gatherTransparentRegion is the call GeckoView looks in.)
    init {
        addOnAttachStateChangeListener(PlaceWatcher { gatherTransparentRegion(null) })
    }

    /**
     * Told before a screen reader, or whatever else works the window through Android's accessibility,
     * clicks something on the page: nothing in the window is pressed then.
     */
    var onAccessibilityClick: () -> Unit = {}

    private var clicksHeard: ClickHearingNodes? = null

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
        val ofPage = super.getAccessibilityNodeProvider() ?: return null
        return clicksHeard?.takeIf { it.nodes === ofPage }
            ?: ClickHearingNodes(ofPage) { onAccessibilityClick() }.also { clicksHeard = it }
    }

    /**
     * Whether the device's autofill app hears of the page's form. Android passes over a view that was
     * made in code, unless it says that it matters: the app was asked for a login then, and not told
     * what for.
     */
    override fun setAutofillEnabled(enabled: Boolean) {
        super.setAutofillEnabled(enabled)
        importantForAutofill = if (enabled) IMPORTANT_FOR_AUTOFILL_YES else IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }

    /**
     * Only the page being used tells of its form. Of two side by side, an app could offer one site's
     * login on the other. And some devices ask every view, whether it says that it matters or not.
     */
    override fun onProvideAutofillVirtualStructure(structure: ViewStructure, flags: Int) {
        if (autofillEnabled && hasFocus()) super.onProvideAutofillVirtualStructure(structure, flags)
    }

    // The keyboard app's connection to the page's focused text box, wrapped to see whether it
    // holds a word it is still composing
    @Volatile
    private var pageInput: ComposingAwareInputConnection? = null

    /**
     * What part of the height the on-screen keyboard takes from the window comes off this view, asked
     * each time the view gets a new size: all of it in the only pane, less in one of a stack. None as
     * long as nobody says: a page is then laid out for the size its view has.
     */
    var keyboardShare: () -> Float = { 0f }

    /**
     * Tells the page how much of this view's height the on-screen keyboard has. The page takes it in
     * when its size next changes, and when it is laid out for the first time.
     */
    fun tellPageOfKeyboard() = tellKeyboardHeight(keyboardShare())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        tellPageOfKeyboard()
        super.onSizeChanged(w, h, oldw, oldh)
    }

    /**
     * GeckoView would tell the page of the keyboard itself: of all of it, whatever this view loses,
     * and also while the page is being left. And not for long: each view puts its listener on the
     * window in the place of the last one's, and takes away whichever is there when it goes.
     */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeWindowInsetsListener("KEYBOARD_WINDOW_INSETS_LISTENER")
    }

    /**
     * Whether what is typed here is code, as in the developer tools. Keyboard apps then neither
     * suggest nor correct, and type letter by letter: a word still being composed comes without
     * key events, and fields there complete names on those.
     */
    var takesCode = false

    /** Whether GeckoView is having the keyboard app started anew, as for each text box the page's focus goes to. */
    internal var isRestartingInput = false

    private var isConnecting = false

    private val chosenKeyboardApp: String?
        get() = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)

    // The keyboard app there was when the window or this view last lost the focus
    private var keyboardAppLeft = chosenKeyboardApp
    private var focusBackAt = -FOCUS_BACK_MS

    /**
     * Whether the on-screen keyboard stays down though GeckoView wants it up: it does each time
     * Android connects the keyboard app to the page, for as long as a text box has the page's focus.
     * But Android does so by itself as well, whenever the window or this view gets the focus back.
     * After a menu was closed the keyboard the user had put away came up over the page, for Android
     * to take it down again a tenth of a second later.
     *
     * Another keyboard app than before is left alone, as is one that connects at any other time, after
     * a crash for example. The user has just chosen it from Android's list, or was typing with it, and
     * GeckoView is the only one to bring it up.
     */
    internal val keepsKeyboardDown: Boolean
        get() = isConnecting && !isRestartingInput &&
            SystemClock.uptimeMillis() - focusBackAt < FOCUS_BACK_MS && chosenKeyboardApp == keyboardAppLeft &&
            resources.configuration.keyboard != Configuration.KEYBOARD_QWERTY &&
            rootWindowInsets?.isVisible(WindowInsets.Type.ime()) != true

    private fun noteFocus(isHere: Boolean) {
        if (isHere) focusBackAt = SystemClock.uptimeMillis() else keyboardAppLeft = chosenKeyboardApp
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        noteFocus(hasWindowFocus)
        super.onWindowFocusChanged(hasWindowFocus)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        noteFocus(gainFocus)
        if (!gainFocus) betweenBoxes.forget()
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (gainFocus) askForFieldInUse()
    }

    /**
     * A page can put the cursor in its login field before this view has the focus, as one does that
     * opens in front. The autofill app was asked then, and told of nothing. The engine doesn't ask
     * again for the same field, not even when it is tapped.
     */
    private fun askForFieldInUse() {
        val session = session ?: return
        val form = session.autofillSession
        val field = form.focused ?: return
        session.autofillDelegate?.onNodeFocus(session, field, form.dataFor(field))
    }

    override fun setSession(session: GeckoSession) {
        super.setSession(session)
        val textInput = session.textInput
        if (textInput.delegate !is KeyboardCalls) textInput.setDelegate(KeyboardCalls(textInput.delegate))
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        // The keyboard app starts anew, and does so again once a box that was cut off is back. It isn't
        // asked here whether one is: each change from one box to the next looks like that for a moment
        if (SystemClock.uptimeMillis() < keyboardAppBackAt) {
            keyboardAppBackAt = SystemClock.uptimeMillis() + KEYBOARD_APP_STARTS_MS
        }
        isConnecting = true
        val connection = try {
            super.onCreateInputConnection(outAttrs)
        } finally {
            isConnecting = false
        }
        if (takesCode) {
            outAttrs.inputType = inputTypeForCode(outAttrs.inputType)
            // The engine says it of a page; the tools of a private one are a window of their own
            if (session?.settings?.usePrivateMode == true) {
                outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
        }
        val wrapped = connection?.let { target ->
            ComposingAwareInputConnection(
                target,
                onCalled = { if (it === pageInput) betweenBoxes.onKeyboardAppThere() },
                onTyped = { before, after -> keyboardHabits.onTyped(before, after, ::keyboardNow) }
            )
        }
        keyboardHabits.forgetPressed()
        pageInput = wrapped
        return wrapped
    }

    // What is typed while the caret goes from one text box of the page to the next
    private val betweenBoxes = KeysBetweenBoxes(object : KeysBetweenBoxes.Page {
        override val hasTextBox: Boolean
            get() = session?.hasTextBox == true
        override val wantsNoKeyboardApp: Boolean
            get() = session?.wantsNoKeyboardApp == true
        override val unanswered: Any?
            get() = session?.unanswered
        override val canDoWithoutKeyboardApp: Boolean
            get() = session?.isTypedInHere == true && keyboardHabits.typesPlainly(keyboardNow())

        override fun type(key: KeyEvent, byWindow: Boolean) {
            giveToPage(key, byWindow)
        }

        override fun whenDone(then: () -> Unit) {
            session?.whenTextBoxIsDone(then)
        }

        override fun whenChanged(then: (() -> Unit)?) {
            session?.whenTextBoxChanges(then)
        }
    })

    /** The tab is about to leave its page, or has another one: what was typed for the old page goes to no other. */
    internal fun dropWaitingKeys() = betweenBoxes.forget()

    override fun releaseSession(): GeckoSession? {
        betweenBoxes.forget()
        return super.releaseSession()
    }

    /** The keyboard app was told to start anew, for one of GeckoView's reasons. */
    internal fun onInputRestarted(reason: Int) {
        when (reason) {
            GeckoSession.TextInputDelegate.RESTART_REASON_BLUR -> betweenBoxes.onBoxLeft()
            GeckoSession.TextInputDelegate.RESTART_REASON_FOCUS -> betweenBoxes.onBoxThere()
        }
    }

    /**
     * Whether a physical key can go to the page past the keyboard app right now: there is a page,
     * and the keyboard app doesn't build characters from the letters (Chinese, Japanese, Korean).
     * Such a keyboard also keeps Enter while it is composing, since Enter confirms the characters.
     */
    override fun takesKeysPastKeyboardApp(enter: Boolean): Boolean {
        if (session == null) return false
        if (!keyboardComposesCharacters()) return true
        return enter && pageInput?.composing != true
    }

    /** The tab's session, which the engine gives each new view that shows the tab. */
    override val pageIdentity: Any?
        get() = session

    /**
     * Sends a physical keyboard's key (Shift, Alt and the rest included) to the page past the
     * keyboard app, through the session's own key path (`SessionTextInput.onKeyDown` and
     * `onKeyUp`), the one GeckoView uses itself for keys the keyboard app leaves alone. Used for
     * Enter: the page gets a real Enter keydown it can cancel, where the keyboard app typed a line
     * break. Gecko commits a word still being composed before it dispatches Enter. False without a
     * page. While the caret is on its way to another text box, the key waits for it ([KeysBetweenBoxes]).
     *
     * (0.13.8 checked `onCheckIsTextEditor()` first, which GeckoView never overrides, so it was
     * always false and Enter never came here.)
     */
    override fun sendKeyPastKeyboardApp(event: KeyEvent): Boolean =
        // Input events are recycled once handled; Gecko reads the key on its own thread
        betweenBoxes.take(event) || giveToPage(KeyEvent(event))

    private fun giveToPage(key: KeyEvent, byWindow: Boolean = false): Boolean {
        if (sendKeyPastTextBox(key, byWindow)) return true
        // Each new box brings the note back, so while a key is held it takes more than the router does as it is pressed
        if (key.action == KeyEvent.ACTION_DOWN) forgetModifiersLetGo(key)
        betweenBoxes.onGiven(key, byWindow = false)
        val textInput = session?.textInput ?: return false
        return when (key.action) {
            KeyEvent.ACTION_DOWN -> textInput.onKeyDown(key.keyCode, key)
            KeyEvent.ACTION_UP -> textInput.onKeyUp(key.keyCode, key)
            else -> false
        }
    }

    /**
     * The text box being typed in can lose the keyboard while this view has it: the mouse moved over
     * the page beside, or a tab opened there. GeckoView would drop every letter until the page is
     * clicked again; one that goes to the page's window instead is typed, and the box is back.
     *
     * The keyboard app starts anew then, and what it gets in that moment is lost as well. So the keys
     * go on past it until it is there and the typing pauses: what it types takes a shorter way to the
     * text box, and could land before the letter pressed last. Only one that builds characters from the
     * keys has them again at once.
     *
     * Between two text boxes of the page the keyboard app types into nothing as well ([KeysBetweenBoxes]).
     */
    override val losesWhatKeyboardAppTypes: Boolean
        get() = betweenBoxes.isOn || goesToWindow

    private val goesToWindow: Boolean
        get() {
            if (noteCutOff()) return true
            return SystemClock.uptimeMillis() < keyboardAppBackAt && !keyboardComposesCharacters()
        }

    override fun accentWaitsInKeyboardApp() {
        keyboardAppBackAt = 0
    }

    override val keepsAccents: Boolean
        get() = betweenBoxes.isOn

    override fun onLeftToKeyboardApp(key: KeyEvent) {
        betweenBoxes.onLeftToKeyboardApp(key)
        keyboardHabits.onPressed(key.unicodeChar)
    }

    override fun forgetModifiersLetGo(key: KeyEvent) {
        session?.forgetModifiersLetGo(key)
    }

    private var keyboardAppBackAt = 0L

    private fun noteCutOff(): Boolean {
        val isCutOff = session?.isTextBoxCutOff == true
        if (isCutOff) keyboardAppBackAt = SystemClock.uptimeMillis() + KEYBOARD_APP_STARTS_MS
        return isCutOff
    }

    // The keys whose press went to the window: their release goes there too, so the page has it whole
    private val pressedPastTextBox = HashSet<Int>()

    private fun sendKeyPastTextBox(event: KeyEvent, byWindow: Boolean = false): Boolean {
        val session = session ?: return false
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                val isCutOff = PhysicalTyping.worksInTextBox(event.keyCode, event.unicodeChar, event.isCtrlPressed, event.isMetaPressed) &&
                    goesToWindow
                val goesThere = (isCutOff || byWindow) && session.sendKeyToWindow(event)
                if (goesThere) {
                    pressedPastTextBox += event.keyCode
                    if (isCutOff) keyboardAppBackAt = SystemClock.uptimeMillis() + KEYBOARD_APP_STARTS_MS
                    betweenBoxes.onGiven(event, byWindow = true)
                }
                goesThere
            }
            KeyEvent.ACTION_UP -> pressedPastTextBox.remove(event.keyCode) &&
                session.sendKeyToWindow(event, whenDone = if (betweenBoxes.asksAbout(event)) betweenBoxes::onAnswered else null)
            else -> false
        }
    }

    // What no keyboard app took, and what an app or a remote control types without being a keyboard
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val isOfKeyboard = PhysicalTyping.isOfKeyboard(event)
        // The router sees nothing of an add-on's popup, which is a window of its own
        if (isOfKeyboard) forgetModifiersLetGo(event)
        if (betweenBoxes.takeBehind(event) || sendKeyPastTextBox(event)) return true
        if (isOfKeyboard) betweenBoxes.onGiven(event, byWindow = false)
        // GeckoView types what the key says for a keyboard app that leaves it to the text box
        val character = event.unicodeChar
        if (character >= ' '.code && session?.hasTextBox == true) {
            keyboardHabits.onTyped("", String(Character.toChars(character)), ::keyboardNow)
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        betweenBoxes.takeBehind(event) || sendKeyPastTextBox(event) || super.onKeyUp(keyCode, event)

    private val keyboardSubtype: InputMethodSubtype?
        get() = context.getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype

    private val InputMethodSubtype.language: String
        get() = languageTag.ifEmpty {
            @Suppress("DEPRECATION")
            locale
        }

    private fun keyboardNow(): KeyboardAppHabits.Keyboard {
        val subtype = keyboardSubtype
        return KeyboardAppHabits.Keyboard(chosenKeyboardApp.orEmpty(), subtype.hashCode(), subtype?.language.orEmpty())
    }

    /**
     * Whether Enter confirms what the keyboard app has built, and is its key while it does. Not for others that
     * build characters: for them Enter is Enter. ([KeyboardAppHabits] knows which can be passed over.)
     */
    private fun keyboardComposesCharacters(): Boolean {
        val language = keyboardSubtype?.language?.lowercase() ?: return false
        return language.startsWith("zh") || language.startsWith("ja") || language.startsWith("ko")
    }

    /**
     * A Back key (a keyboard's, or the three-button bar's) goes to the window's Back handlers
     * before any view sees it, and is then passed on to the views anyway, its press before the
     * handlers run. Compose takes that press as "leave this focus group" and moves the focus off
     * the page, and the engine then can't close the page's own dialog when the page is offered
     * Back: it closes only what the focused page has open. So the key stops here and the page
     * keeps its focus. GeckoView never sends Back to the page.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon? =
        if (chromeHasPointer()) null else super.onResolvePointerIcon(event, pointerIndex)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        super.dispatchTouchEvent(event).also { took -> hoverGuard.onTouchEvent(event, took) }

    // During a touchpad's two-finger scroll, a hover move is one Compose made up at the pretend
    // finger, not the mouse (see TouchpadGestureHoverGuard): the page doesn't get it
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        hoverGuard.drops(event) || super.dispatchGenericMotionEvent(event)

    @SuppressLint("ClickableViewAccessibility") // GeckoView handles the page's own clicks
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            notePointer(event)
            // The caret goes where the click is, and may well be there first
            betweenBoxes.forget()
        }
        // Without a page there is nothing to filter for; GeckoView declines the gesture. A swipe
        // whose page went away mid-way ends, so its arrow doesn't stay up.
        if (session == null) {
            swipe.cancel()
            pull.cancel()
            return super.onTouchEvent(event)
        }
        touchpad.filter(event) { filtered ->
            swipe.handle(filtered) { left -> pull.handle(left) { super.onTouchEvent(it) } }
        }
        // A held-back touchpad scroll, or a gesture taken from the page, is still this view's
        return true
    }

    /**
     * The page's own word on whether anything under the touch that just started can scroll
     * sideways, from RemBrowse's page helper: it decides, with GeckoView's answer, whether a
     * two-finger sideways swipe may go back or forward ([TouchpadSwipeNavigator.onPageSides]).
     */
    fun onPageSides(sides: PageSides) {
        swipe.onPageSides(sides)
    }

    /**
     * The press of a possible swipe or pull, handed to the page as `onTouchEvent` would, with word
     * back of how the page handles it: what decides whether the gesture may be taken from it.
     */
    private fun sendDownForResult(down: MotionEvent, result: (PageScroll) -> Unit) {
        onTouchEventForDetailResult(down).accept { detail ->
            if (detail != null) {
                result(PageScroll(detail.handledResult(), detail.scrollableDirections(), detail.overscrollDirections()))
            }
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_BUTTON_PRESS -> notePointer(event)
        }
        return super.onGenericMotionEvent(event)
    }

    private fun notePointer(event: MotionEvent) {
        if (event.pointerCount == 0) return
        pointerX = event.x
        pointerY = event.y
    }

    /**
     * The compositor could not use its surface and asks for a new one. GeckoView provokes it by
     * toggling the texture's visibility, which only produces a frame callback; with Standard
     * rendering frame callbacks are held back, so the next one is let through (see PageSurface).
     */
    override fun requestNewSurface() {
        letNextTextureFrameThrough()
        super.requestNewSurface()
    }
}

/**
 * What GeckoView wants of Android's keyboard app for a page, passed on to its [own] way of doing it:
 * all but bringing the on-screen keyboard up when nobody asked for it ([PaneGeckoView.keepsKeyboardDown]).
 * And when the keyboard app is started anew, the view hears why: a text box of the page has lost the keyboard,
 * or one has it. GeckoView tells nobody else.
 */
private class KeyboardCalls(private val own: GeckoSession.TextInputDelegate) : GeckoSession.TextInputDelegate {

    override fun restartInput(session: GeckoSession, reason: Int) {
        val view = session.textInput.view as? PaneGeckoView
        view?.isRestartingInput = true
        try {
            own.restartInput(session, reason)
        } finally {
            view?.isRestartingInput = false
        }
        view?.onInputRestarted(reason)
    }

    override fun showSoftInput(session: GeckoSession) {
        if ((session.textInput.view as? PaneGeckoView)?.keepsKeyboardDown != true) own.showSoftInput(session)
    }

    override fun hideSoftInput(session: GeckoSession) = own.hideSoftInput(session)

    override fun updateSelection(session: GeckoSession, selStart: Int, selEnd: Int, compositionStart: Int, compositionEnd: Int) =
        own.updateSelection(session, selStart, selEnd, compositionStart, compositionEnd)

    override fun updateExtractedText(session: GeckoSession, request: ExtractedTextRequest, text: ExtractedText) =
        own.updateExtractedText(session, request, text)

    override fun updateCursorAnchorInfo(session: GeckoSession, info: CursorAnchorInfo) = own.updateCursorAnchorInfo(session, info)
}

/**
 * Calls [onPlaced] each time the layout around a view is put somewhere, once the view is there.
 * That layout is the one Compose moves; the view itself stays in its corner.
 */
internal class PlaceWatcher(private val onPlaced: () -> Unit) : View.OnAttachStateChangeListener {

    private val placed = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> onPlaced() }
    private var surrounding: View? = null

    override fun onViewAttachedToWindow(view: View) {
        surrounding = (view.parent as? View)?.also { it.addOnLayoutChangeListener(placed) }
    }

    override fun onViewDetachedFromWindow(view: View) {
        surrounding?.removeOnLayoutChangeListener(placed)
        surrounding = null
    }
}

/**
 * Passes everything on to the page's input connection, noting whether a word is being composed,
 * with one change: a word that starts over selected text first deletes the selection.
 *
 * Keyboard apps (Gboard included, with a physical keyboard) type into a page as a word being
 * composed. Started over a selection, as after Ctrl+A, Android's replaceText collapses the caret
 * to the selection's end and Gecko then starts the composition over the selected text, which
 * rich-text editors (Telegram's, for one) answer by rewriting the box: one character appeared
 * and the caret landed before it. Deleting the selection first, in the same batch, starts the
 * word at a plain caret, exactly like typing into an empty box. (GeckoView already reorders
 * commitText this way; setComposingText it leaves alone.)
 *
 * Text committed over a selection ([replaceSelection]) is put in without naming a caret position
 * afterwards. GeckoView's own commitText replaces the selection and then sets the caret to
 * "selection start + text length", counted in the text as it was before. Gecko counts a line
 * break before every block element, so in an editor that keeps its text in a `<p>` (ProseMirror
 * editors such as Telegram's) the box reads "\naaa", Ctrl+A selects 0-4, typing "a" leaves "\na", and
 * caret position 0 + 1 is in front of the "a". Gboard commits every letter of a physical keyboard
 * this way.
 */
internal class ComposingAwareInputConnection(
    private val target: InputConnection,
    private val onCalled: (ComposingAwareInputConnection) -> Unit = {},
    private val onTyped: (before: String, after: String) -> Unit = { _, _ -> }
) : InputConnectionWrapper(target, true) {

    @Volatile
    var composing = false
        private set

    // The word being composed; null for one that was on the page before
    private var word: String? = ""

    /** Tells what the keyboard app has made of its word, or typed at once. */
    private fun noteTyped(text: CharSequence?, isWord: Boolean) {
        onCalled(this)
        val after = text?.toString().orEmpty()
        word?.let { onTyped(it, after) }
        word = if (isWord) after else ""
    }

    // With one of these a keyboard app begins at a text box. Android itself asks nothing of the connection

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = called { super.getTextBeforeCursor(n, flags) }

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = called { super.getTextAfterCursor(n, flags) }

    override fun getSelectedText(flags: Int): CharSequence? = called { super.getSelectedText(flags) }

    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? =
        called { super.getSurroundingText(beforeLength, afterLength, flags) }

    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? =
        called { super.getExtractedText(request, flags) }

    override fun getCursorCapsMode(reqModes: Int): Int = called { super.getCursorCapsMode(reqModes) }

    override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = called { super.requestCursorUpdates(cursorUpdateMode) }

    override fun requestCursorUpdates(cursorUpdateMode: Int, cursorUpdateFilter: Int): Boolean =
        called { super.requestCursorUpdates(cursorUpdateMode, cursorUpdateFilter) }

    override fun beginBatchEdit(): Boolean = called { super.beginBatchEdit() }

    private inline fun <T> called(call: () -> T): T {
        onCalled(this)
        return call()
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        noteTyped(text, isWord = true)
        return startingOverSelection(text) { super.setComposingText(text, newCursorPosition) }
    }

    override fun setComposingText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean {
        noteTyped(text, isWord = true)
        return startingOverSelection(text) { super.setComposingText(text, newCursorPosition, textAttribute) }
    }

    /** Runs [compose]; a new word over selected text deletes the selection first, in one batch. */
    private inline fun startingOverSelection(text: CharSequence?, compose: () -> Boolean): Boolean {
        val replacing = !composing && !text.isNullOrEmpty() && !getSelectedText(0).isNullOrEmpty()
        if (replacing) beginBatchEdit()
        // The batch is closed whatever happens: left open, the keyboard app would get no more updates
        return try {
            if (replacing) super.commitText("", 1)
            composing = !text.isNullOrEmpty()
            compose()
        } finally {
            if (replacing) endBatchEdit()
        }
    }

    override fun setComposingRegion(start: Int, end: Int): Boolean {
        noteRegion(start, end)
        return super.setComposingRegion(start, end)
    }

    override fun setComposingRegion(start: Int, end: Int, textAttribute: TextAttribute?): Boolean {
        noteRegion(start, end)
        return super.setComposingRegion(start, end, textAttribute)
    }

    private fun noteRegion(start: Int, end: Int) {
        onCalled(this)
        composing = start != end
        word = if (composing) null else ""
    }

    override fun finishComposingText(): Boolean {
        onCalled(this)
        composing = false
        word = ""
        return super.finishComposingText()
    }

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        noteTyped(text, isWord = false)
        composing = false
        return replaceSelection(text, newCursorPosition) || super.commitText(text, newCursorPosition)
    }

    override fun commitText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean {
        noteTyped(text, isWord = false)
        composing = false
        return replaceSelection(text, newCursorPosition) || super.commitText(text, newCursorPosition, textAttribute)
    }

    /**
     * Replaces the selected text with committed [text] and leaves the caret to the page, which
     * puts it after what it inserted. False, with nothing done, unless this is the plain case:
     * text to insert, the caret wanted right after it, a selection, and no word being composed
     * (a composing keyboard's commit replaces its word, not the selection).
     *
     * The selection is collapsed to its end first and the replaced range is then named outright,
     * as Android's own key listener does for a typed key (QwertyKeyListener.onKeyDown), which is
     * what GeckoView runs for a key no keyboard app took. Until the page answers, the caret
     * Android sees is after the new text, the same as before this change.
     */
    private fun replaceSelection(text: CharSequence?, newCursorPosition: Int): Boolean {
        if (text.isNullOrEmpty() || newCursorPosition != 1) return false
        // GeckoView's connection; null on a stale connection or with the page gone
        val editable = (target as? BaseInputConnection)?.editable ?: return false
        if (BaseInputConnection.getComposingSpanStart(editable) >= 0) return false
        val anchor = Selection.getSelectionStart(editable)
        val focus = Selection.getSelectionEnd(editable)
        if (anchor < 0 || focus < 0 || anchor == focus) return false
        val start = minOf(anchor, focus)
        val end = maxOf(anchor, focus)
        if (end > editable.length) return false
        beginBatchEdit()
        // The batch is closed whatever happens: left open, the keyboard app would get no more updates
        try {
            Selection.setSelection(editable, end)
            editable.replace(start, end, text)
        } finally {
            endBatchEdit()
        }
        return true
    }
}

/** The [nodes] a page shows to screen readers, with [onClick] told before one of them is clicked. */
private class ClickHearingNodes(val nodes: AccessibilityNodeProvider, private val onClick: () -> Unit) : AccessibilityNodeProvider() {

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (action == AccessibilityNodeInfo.ACTION_CLICK) onClick()
        return nodes.performAction(virtualViewId, action, arguments)
    }

    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? =
        nodes.createAccessibilityNodeInfo(virtualViewId)

    override fun addExtraDataToAccessibilityNodeInfo(
        virtualViewId: Int,
        info: AccessibilityNodeInfo,
        extraDataKey: String,
        arguments: Bundle?
    ) = nodes.addExtraDataToAccessibilityNodeInfo(virtualViewId, info, extraDataKey, arguments)

    override fun findAccessibilityNodeInfosByText(text: String, virtualViewId: Int): List<AccessibilityNodeInfo>? =
        nodes.findAccessibilityNodeInfosByText(text, virtualViewId)

    override fun findFocus(focus: Int): AccessibilityNodeInfo? = nodes.findFocus(focus)
}

/**
 * The touchpad's scroll direction (Settings → System → Touchpad → Reverse scrolling, stored as
 * `touchpad_natural_scrolling`, readable by apps): true, Android's default, when the page follows
 * the fingers. Read at every swipe, so a change applies at once; true if it can't be read.
 */
private fun touchpadNaturalScrolling(context: Context): Boolean =
    runCatching {
        android.provider.Settings.System.getInt(context.contentResolver, "touchpad_natural_scrolling", 1) != 0
    }.getOrDefault(true)

/** A text field's [type] with the look of a visible password, which every keyboard app types as it is. */
internal fun inputTypeForCode(type: Int): Int {
    if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return type
    val lines = type and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE)
    return InputType.TYPE_CLASS_TEXT or lines or
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
}
