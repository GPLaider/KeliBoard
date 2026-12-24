// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal

import android.text.TextUtils
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.utils.RecapitalizeMode
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class KeyboardStateTest {
    private lateinit var actions: RecordingSwitchActions
    private lateinit var state: KeyboardState

    @Before fun setUp() {
        Robolectric.setupService(LatinIME::class.java)
        actions = RecordingSwitchActions()
        state = KeyboardState(actions)
        actions.state = state
        state.onLoadKeyboard(Constants.TextUtils.CAP_MODE_OFF, null, false)
    }

    @Test fun enterFromSymbolsAfterPunctuationUpdatesAutoCaps() {
        // Reproduces HeliBoard #2873:
        // Alphabet (unshifted, e.g. after "Blabla ") -> Symbols -> '!' -> Enter.
        state.onPressKey(KeyCode.SYMBOL_ALPHA, 1, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onReleaseKey(KeyCode.SYMBOL_ALPHA, false, Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("SYMBOLS", actions.currentLayout)

        state.onEvent(Event.createSoftwareKeypressEvent('!'.code, Event.NOT_A_KEY_CODE, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("SYMBOLS", actions.currentLayout)

        // Enter commits newline; auto-caps is now CAP_MODE_SENTENCES, and space-to-alpha returns to alphabet.
        state.onEvent(Event.createSoftwareKeypressEvent(Constants.CODE_ENTER, Event.NOT_A_KEY_CODE, 0, 0, 0, false),
            TextUtils.CAP_MODE_SENTENCES, null)
        assertEquals("ALPHABET", actions.currentLayout)
        assertEquals(ShiftMode.AUTOMATIC, actions.currentShiftMode)
    }

    @Test fun manualReturnFromSymbolsAndUtilityLayoutsUpdatesAutoCaps() {
        state.onPressKey(KeyCode.SYMBOL_ALPHA, 1, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onReleaseKey(KeyCode.SYMBOL_ALPHA, false, Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("SYMBOLS", actions.currentLayout)

        // Pressing ABC after sentence-ending punctuation/newline must apply auto-caps.
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.ALPHA, 0, 0, 0, false),
            TextUtils.CAP_MODE_SENTENCES, null)
        assertEquals("ALPHABET", actions.currentLayout)
        assertEquals(ShiftMode.AUTOMATIC, actions.currentShiftMode)

        // Also verify returning from numpad toggle back to alphabet.
        state.onUpdateShiftState(Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals(ShiftMode.UNSHIFT, actions.currentShiftMode)
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.NUMPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("NUMPAD", actions.currentLayout)
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.NUMPAD, 0, 0, 0, false),
            TextUtils.CAP_MODE_SENTENCES, null)
        assertEquals("ALPHABET", actions.currentLayout)
        assertEquals(ShiftMode.AUTOMATIC, actions.currentShiftMode)
    }

    @Test fun switchingBetweenNumpadAndDpadReturnsToBaseLayout() {
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.NUMPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("NUMPAD", actions.currentLayout)
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("DPAD", actions.currentLayout)
        // Toggling the overlay again must close to the base layout, not bounce to Numpad.
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("ALPHABET", actions.currentLayout)

        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("DPAD", actions.currentLayout)
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.NUMPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("NUMPAD", actions.currentLayout)
        state.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.NUMPAD, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("ALPHABET", actions.currentLayout)
    }

    @Test fun spaceFromSymbolsControlAndManualShiftPreserved() {
        // Control: Space after '!' on symbols already triggers updateAlphabetShiftState because isLetterCode(' ') is true.
        state.onPressKey(KeyCode.SYMBOL_ALPHA, 1, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onReleaseKey(KeyCode.SYMBOL_ALPHA, false, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onEvent(Event.createSoftwareKeypressEvent('!'.code, Event.NOT_A_KEY_CODE, 0, 0, 0, false),
            Constants.TextUtils.CAP_MODE_OFF, null)
        state.onEvent(Event.createSoftwareKeypressEvent(Constants.CODE_SPACE, Event.NOT_A_KEY_CODE, 0, 0, 0, false),
            TextUtils.CAP_MODE_SENTENCES, null)
        assertEquals("ALPHABET", actions.currentLayout)
        assertEquals(ShiftMode.AUTOMATIC, actions.currentShiftMode)

        // Manual Shift and Caps Lock must remain preserved across language switch (#2830).
        state.onUpdateShiftState(Constants.TextUtils.CAP_MODE_OFF, null)
        state.onPressKey(KeyCode.SHIFT, 1, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onReleaseKey(KeyCode.SHIFT, false, Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals(ShiftMode.MANUAL, actions.currentShiftMode)
        state.onLoadKeyboard(Constants.TextUtils.CAP_MODE_OFF, null, false, preserveManualShift = true)
        assertEquals(ShiftMode.MANUAL, actions.currentShiftMode)

        // Manual Shift also survives tapping ?123 -> ABC when auto-caps is off.
        state.onPressKey(KeyCode.SYMBOL_ALPHA, 1, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onReleaseKey(KeyCode.SYMBOL_ALPHA, false, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onPressKey(KeyCode.SYMBOL_ALPHA, 1, Constants.TextUtils.CAP_MODE_OFF, null)
        state.onReleaseKey(KeyCode.SYMBOL_ALPHA, false, Constants.TextUtils.CAP_MODE_OFF, null)
        assertEquals("ALPHABET", actions.currentLayout)
        assertEquals(ShiftMode.MANUAL, actions.currentShiftMode)
    }

    private class RecordingSwitchActions : KeyboardState.SwitchActions {
        lateinit var state: KeyboardState
        var currentLayout = "NONE"
        var currentShiftMode = ShiftMode.UNSHIFT

        override fun setAlphabetKeyboard(shiftMode: ShiftMode) {
            currentLayout = "ALPHABET"
            currentShiftMode = shiftMode
        }
        override fun setEmojiKeyboard() { currentLayout = "EMOJI" }
        override fun setClipboardKeyboard() { currentLayout = "CLIPBOARD" }
        override fun setNumpadKeyboard() { currentLayout = "NUMPAD" }
        override fun setDpadKeyboard() { currentLayout = "DPAD" }
        override fun setSymbolsKeyboard() { currentLayout = "SYMBOLS" }
        override fun setSymbolsShiftedKeyboard() { currentLayout = "SYMBOLS_SHIFTED" }
        override fun toggleLayout(layout: LayoutDirective.Utility, autoCapsFlags: Int, recapitalizeMode: RecapitalizeMode?) {
            state.toggleLayout(layout, autoCapsFlags, recapitalizeMode)
        }
        override fun onLongPressAlphaSymbolForNumpad() { currentLayout = "NUMPAD" }
        override fun requestUpdatingShiftState(autoCapsFlags: Int, recapitalizeMode: RecapitalizeMode?) {
            state.onUpdateShiftState(autoCapsFlags, recapitalizeMode)
        }
        override fun startDoubleTapShiftKeyTimer() {}
        override fun popDoubleTapShiftKeyTimer() = false
        override fun cancelDoubleTapShiftKeyTimer() {}
        override fun setOneHandedModeEnabled(enabled: Boolean) {}
        override fun switchOneHandedMode() {}
        override fun setFloatingKeyboardEnabled(enabled: Boolean) {}
    }
}
