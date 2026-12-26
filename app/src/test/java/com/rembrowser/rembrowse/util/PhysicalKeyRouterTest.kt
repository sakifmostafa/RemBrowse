package com.rembrowser.rembrowse.util

import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowInputDevice
import org.robolectric.util.ReflectionHelpers

/** How a physical keyboard's key presses, repeats and releases follow each other to a page. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PhysicalKeyRouterTest {

    private class FakePage(
        var takes: Boolean = true,
        var sends: Boolean = true
    ) : PageKeyTarget {
        val sent = mutableListOf<Pair<Int, Int>>()
        val askedEnter = mutableListOf<Boolean>()
        override var losesWhatKeyboardAppTypes = false
        var accents = 0
        override fun accentWaitsInKeyboardApp() {
            accents++
        }
        override var keepsAccents = false
        val left = mutableListOf<Int>()
        override fun onLeftToKeyboardApp(key: KeyEvent) {
            left += key.keyCode
        }
        override fun takesKeysPastKeyboardApp(enter: Boolean): Boolean {
            askedEnter += enter
            return takes
        }
        override fun sendKeyPastKeyboardApp(event: KeyEvent): Boolean {
            sent += event.action to event.keyCode
            return sends
        }
    }

    /** A layout whose key left of 1 is a dead one, as on many outside the USA. */
    @Implements(KeyCharacterMap::class)
    class WithDeadKey {
        companion object {
            @JvmStatic
            @Implementation
            fun load(deviceId: Int): KeyCharacterMap = Shadow.newInstanceOf(KeyCharacterMap::class.java)

            @JvmStatic
            @Implementation
            fun nativeGetCharacter(map: Long, keyCode: Int, metaState: Int): Char =
                if (keyCode == KeyEvent.KEYCODE_GRAVE) '\u0300' else 'a' + (keyCode - KeyEvent.KEYCODE_A)
        }
    }

    private val router = PhysicalKeyRouter()
    private val page = FakePage()

    private fun key(
        action: Int,
        keyCode: Int,
        meta: Int = 0,
        repeat: Int = 0,
        deviceId: Int = KeyCharacterMap.BUILT_IN_KEYBOARD,
        flags: Int = 0
    ) = KeyEvent(0, 0, action, keyCode, repeat, meta, deviceId, 0, flags, 0)

    private fun down(code: Int, meta: Int = 0, repeat: Int = 0, deviceId: Int = KeyCharacterMap.BUILT_IN_KEYBOARD, flags: Int = 0) =
        key(KeyEvent.ACTION_DOWN, code, meta, repeat, deviceId, flags)

    private fun up(code: Int, meta: Int = 0) = key(KeyEvent.ACTION_UP, code, meta)

    /** The same from a keyboard that calls itself a gamepad as well, as some do. */
    private fun ofAGamepad(event: KeyEvent): KeyEvent = event.also {
        val device = ShadowInputDevice.makeInputDeviceNamed("Keyboard")
        ReflectionHelpers.setField(device, "mSources", InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_GAMEPAD)
        shadowOf(it).setDevice(device)
    }

    private fun route(
        event: KeyEvent,
        focused: PageKeyTarget? = page,
        isShortcut: () -> Boolean = { false },
        swallow: () -> Boolean = { false }
    ) = router.route(event, focused, isShortcut, swallow)

    private val enter = KeyEvent.KEYCODE_ENTER
    private val numpadEnter = KeyEvent.KEYCODE_NUMPAD_ENTER

    @Test
    @Config(shadows = [WithDeadKey::class])
    fun aDeadKey_isLeftToTheKeyboardApp_andThePageToldThatItsLetterGoesThereToo() {
        page.losesWhatKeyboardAppTypes = true
        assertTrue("A letter goes past it", route(down(KeyEvent.KEYCODE_S)))
        assertEquals(0, page.accents)
        assertFalse(route(down(KeyEvent.KEYCODE_GRAVE)))
        assertFalse(route(down(KeyEvent.KEYCODE_GRAVE, repeat = 1)))
        assertFalse(route(up(KeyEvent.KEYCODE_GRAVE)))
        assertEquals(1, page.accents)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_S), page.sent)
    }

    @Test
    @Config(shadows = [WithDeadKey::class])
    fun aDeadKey_goesToAPageThatKeepsAccents_andOtherKeysLeftAloneAreTold() {
        page.keepsAccents = true
        page.losesWhatKeyboardAppTypes = true
        assertTrue(route(down(KeyEvent.KEYCODE_GRAVE)))
        assertEquals("Nothing waits in the keyboard app", 0, page.accents)
        page.losesWhatKeyboardAppTypes = false
        assertFalse(route(down(KeyEvent.KEYCODE_S)))
        assertEquals(listOf(KeyEvent.KEYCODE_S), page.left)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_GRAVE), page.sent)
    }

    /** GeckoView tells the page of those as a gamepad's. */
    @Test
    @Config(shadows = [WithDeadKey::class])
    fun aGamepadsButtons_areNotTaken_butTheLettersOfAKeyboardThatIsOneTooAre() {
        page.losesWhatKeyboardAppTypes = true
        for (button in listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_LEFT)) {
            assertNotTaken(ofAGamepad(down(button)), ofAGamepad(up(button)))
        }
        for (code in listOf(KeyEvent.KEYCODE_S, enter)) assertTrue(route(ofAGamepad(down(code))))
    }

    @Test
    fun anEnterPress_isTakenAndSent_andItsRepeatAndReleaseFollow() {
        assertTrue(route(down(enter)))
        assertTrue(route(down(enter, repeat = 1)))
        assertTrue(route(up(enter)))
        assertEquals(
            listOf(
                KeyEvent.ACTION_DOWN to enter,
                KeyEvent.ACTION_DOWN to enter,
                KeyEvent.ACTION_UP to enter
            ),
            page.sent
        )
    }

    @Test
    fun aKeyWhoseReleaseWentMissing_isPressedAnew_forTheKeyboardAppAlone() {
        val a = KeyEvent.KEYCODE_A
        page.losesWhatKeyboardAppTypes = true
        assertTrue(route(down(a)))
        // Another window got its release
        page.losesWhatKeyboardAppTypes = false
        assertFalse(route(down(a)))
        assertFalse("The release belongs to the press before it", route(up(a)))
        assertEquals(listOf(KeyEvent.ACTION_DOWN to a), page.sent)
    }

    @Test
    fun whatIsTypedInATextBoxThatIsCutOff_goesThere_wholeThoughTheBoxIsBackMeanwhile() {
        val a = KeyEvent.KEYCODE_A
        assertFalse("The keyboard app has it otherwise", route(down(a)))

        page.losesWhatKeyboardAppTypes = true
        assertTrue(route(down(a)))
        page.losesWhatKeyboardAppTypes = false
        assertTrue(route(down(a, repeat = 1)))
        assertTrue(route(up(a)))
        assertEquals(listOf(KeyEvent.ACTION_DOWN to a, KeyEvent.ACTION_DOWN to a, KeyEvent.ACTION_UP to a), page.sent)
        assertTrue("Nobody asks whether the keyboard app builds characters", page.askedEnter.isEmpty())

        assertFalse("The next letter is the keyboard app's again", route(down(a)))
    }

    @Test
    fun aTextBoxThatIsCutOff_getsWhatWorksInIt_andNoShortcuts() {
        page.losesWhatKeyboardAppTypes = true
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        for (code in listOf(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_TAB)) {
            assertTrue(KeyEvent.keyCodeToString(code), route(down(code)))
        }
        assertTrue("Select all", route(down(KeyEvent.KEYCODE_A, ctrl)))
        for (event in listOf(
            down(KeyEvent.KEYCODE_SLASH, ctrl),
            down(KeyEvent.KEYCODE_C, KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON),
            down(KeyEvent.KEYCODE_SHIFT_LEFT), down(KeyEvent.KEYCODE_ESCAPE), down(KeyEvent.KEYCODE_F5),
            down(KeyEvent.KEYCODE_A, deviceId = KeyCharacterMap.VIRTUAL_KEYBOARD)
        )) assertFalse(event.toString(), route(event))
        assertFalse("One of the browser's own", route(down(KeyEvent.KEYCODE_T, ctrl), isShortcut = { true }))
    }

    @Test
    fun ctrlEnterAndMetaEnter_areTakenAndFollowed() {
        for (meta in listOf(
            KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON,
            KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        )) {
            page.sent.clear()
            assertTrue(route(down(enter, meta = meta)))
            assertTrue(route(up(enter, meta = meta)))
            assertEquals(2, page.sent.size)
        }
    }

    @Test
    fun numpadEnter_isTakenToo() {
        assertTrue(route(down(numpadEnter)))
        assertTrue(route(up(numpadEnter)))
        assertEquals(2, page.sent.size)
    }

    @Test
    fun repeatAndRelease_goToTheSamePage_evenIfFocusMovedOrIsGone() {
        val other = FakePage()
        assertTrue(route(down(enter)))
        assertTrue(route(down(enter, repeat = 1), focused = other))
        assertTrue(route(up(enter), focused = null))
        assertEquals(3, page.sent.size)
        assertTrue(other.sent.isEmpty())
    }

    @Test
    fun afterTheRelease_theKeyIsNoLongerFollowed() {
        route(down(enter))
        route(up(enter))
        assertFalse("A stray repeat", route(down(enter, repeat = 1)))
        assertFalse("A second release", route(up(enter)))
    }

    private fun assertNotTaken(press: KeyEvent, release: KeyEvent, focused: PageKeyTarget? = page) {
        assertFalse(route(press, focused))
        assertFalse("Its release is left alone", route(release, focused))
    }

    @Test
    fun letters_space_backspace_delete_tab_andArrows_areNotTaken_andNeitherIsTheirRelease() {
        assertNotTaken(down(KeyEvent.KEYCODE_A), up(KeyEvent.KEYCODE_A))
        assertNotTaken(down(KeyEvent.KEYCODE_SPACE), up(KeyEvent.KEYCODE_SPACE))
        assertNotTaken(down(KeyEvent.KEYCODE_DEL), up(KeyEvent.KEYCODE_DEL))
        assertNotTaken(down(KeyEvent.KEYCODE_FORWARD_DEL), up(KeyEvent.KEYCODE_FORWARD_DEL))
        assertNotTaken(down(KeyEvent.KEYCODE_A, meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON), up(KeyEvent.KEYCODE_A))
        assertNotTaken(down(KeyEvent.KEYCODE_TAB), up(KeyEvent.KEYCODE_TAB))
        assertNotTaken(down(KeyEvent.KEYCODE_DPAD_LEFT), up(KeyEvent.KEYCODE_DPAD_LEFT))
        assertNotTaken(down(KeyEvent.KEYCODE_F5), up(KeyEvent.KEYCODE_F5))
        assertTrue(page.sent.isEmpty())
        assertTrue("Not even asked", page.askedEnter.isEmpty())
    }

    @Test
    fun virtualKeyboardAndSoftKeyboardFlag_areNotTaken() {
        assertNotTaken(down(enter, deviceId = KeyCharacterMap.VIRTUAL_KEYBOARD), up(enter))
        assertNotTaken(down(enter, flags = KeyEvent.FLAG_SOFT_KEYBOARD), up(enter))
        assertTrue(page.sent.isEmpty())
    }

    @Test
    fun aPageThatRefuses_orFailsToSend_leavesTheKeyAndItsReleaseAlone() {
        page.takes = false
        assertNotTaken(down(enter), up(enter))
        assertTrue(page.sent.isEmpty())

        val failing = FakePage(sends = false)
        assertNotTaken(down(numpadEnter), up(numpadEnter), focused = failing)
        assertEquals("Tried once, on the press", 1, failing.sent.size)
    }

    @Test
    fun theKeyboardAppQuestion_isAskedAsEnter() {
        route(down(enter))
        route(down(KeyEvent.KEYCODE_A))
        assertEquals(listOf(true), page.askedEnter)
    }

    @Test
    fun noFocusedPage_nothingIsTaken() {
        assertNotTaken(down(enter), up(enter), focused = null)
    }

    @Test
    fun anEnterReleaseThatMustBeSwallowed_isSwallowedAndClearsTheTakenEntry() {
        assertTrue(route(down(KeyEvent.KEYCODE_ENTER)))
        assertTrue(route(up(KeyEvent.KEYCODE_ENTER), swallow = { true }))
        assertEquals("The page got only the press", 1, page.sent.size)
        assertFalse("Cleared: a later release finds nothing", route(up(KeyEvent.KEYCODE_ENTER)))
    }

    @Test
    fun anEnterReleaseThatIsNotSwallowed_followsItsPress() {
        assertTrue(route(down(KeyEvent.KEYCODE_ENTER)))
        assertTrue(route(up(KeyEvent.KEYCODE_ENTER)))
        assertEquals(2, page.sent.size)
    }

    @Test
    fun swallowEnterRelease_isNotAskedForOtherKeys_orForPresses() {
        var asked = 0
        val swallow = { asked++; false }
        route(down(KeyEvent.KEYCODE_A), swallow = swallow)
        route(up(KeyEvent.KEYCODE_A), swallow = swallow)
        route(down(KeyEvent.KEYCODE_ENTER), swallow = swallow)
        route(down(KeyEvent.KEYCODE_ENTER, repeat = 1), swallow = swallow)
        assertEquals(0, asked)
        route(up(KeyEvent.KEYCODE_ENTER), swallow = swallow)
        assertEquals(1, asked)
    }

    @Test
    fun anEnterReleaseWithNothingTaken_isStillSwallowedWhenAsked() {
        // The Enter that submitted the address bar: its press never reached a page
        assertTrue(route(up(KeyEvent.KEYCODE_ENTER), focused = null, swallow = { true }))
        assertTrue(page.sent.isEmpty())
    }

    @Test
    fun severalKeysHeldAtOnce_eachFollowItsOwnPress() {
        val first = FakePage()
        val second = FakePage()
        // Shift held (not taken), Enter on one page, numpad Enter on another, released crosswise
        assertFalse("Shift alone types nothing", route(down(KeyEvent.KEYCODE_SHIFT_LEFT), first))
        assertTrue(route(down(enter, meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON), first))
        assertTrue(route(down(numpadEnter), second))
        assertFalse("A letter in between is left alone", route(down(KeyEvent.KEYCODE_A), second))
        assertTrue(route(up(enter), second))
        assertTrue(route(up(numpadEnter), first))
        assertFalse("Shift's release is left alone", route(up(KeyEvent.KEYCODE_SHIFT_LEFT), first))
        assertFalse("The letter's release too", route(up(KeyEvent.KEYCODE_A), second))

        assertEquals(listOf(KeyEvent.ACTION_DOWN to enter, KeyEvent.ACTION_UP to enter), first.sent)
        assertEquals(listOf(KeyEvent.ACTION_DOWN to numpadEnter, KeyEvent.ACTION_UP to numpadEnter), second.sent)
    }
}
