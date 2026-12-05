// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.view.KeyEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShortcutKeyboardSwitcherShadow::class])
class PhysicalEmojiShortcutTest {
    private val ime = Robolectric.setupService(LatinIME::class.java)
    private val detector = EmojiAltPhysicalKeyDetector(ime.resources)

    @Before fun enableShortcut() {
        ShortcutKeyboardSwitcherShadow.actions.clear()
        ime.prefs().edit().putBoolean(Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, true).commit()
        Settings.getInstance().onSharedPreferenceChanged(ime.prefs(), null)
    }

    @Test fun metaPeriodSupportsEitherMetaKeyAndCapsLock() {
        for (meta in listOf(KeyEvent.META_META_ON, KeyEvent.META_META_LEFT_ON, KeyEvent.META_META_RIGHT_ON or KeyEvent.META_CAPS_LOCK_ON)) {
            assertTrue(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, meta)))
            assertTrue(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, meta)))
        }
        assertEquals(List(3) { KeyboardSwitcher.KeyboardSwitchState.EMOJI }, ShortcutKeyboardSwitcherShadow.actions)
    }

    @Test fun ctrlPeriodSupportsEitherControlKeyAndNumLock() {
        for (meta in listOf(KeyEvent.META_CTRL_ON, KeyEvent.META_CTRL_LEFT_ON,
                KeyEvent.META_CTRL_RIGHT_ON or KeyEvent.META_NUM_LOCK_ON)) {
            assertTrue(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, meta)))
            assertTrue(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, 0)))
        }
        assertEquals(List(3) { KeyboardSwitcher.KeyboardSwitchState.EMOJI }, ShortcutKeyboardSwitcherShadow.actions)
    }

    @Test fun repeatsAndReleasingMetaFirstDoNotToggleAgainOrLeakAPeriod() {
        assertTrue(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, KeyEvent.META_META_ON)))
        assertTrue(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, KeyEvent.META_META_ON, 1)))
        assertFalse(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_META_LEFT, 0)))
        assertTrue(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, 0, 2)))
        assertTrue(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, 0)))
        assertEquals(1, ShortcutKeyboardSwitcherShadow.actions.size)
        assertFalse(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, 0)))
        assertFalse(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, 0)))
    }

    @Test fun disabledShortcutAndOtherModifierCombinationsAreNotConsumed() {
        for (meta in listOf(0, KeyEvent.META_ALT_ON, KeyEvent.META_META_ON or KeyEvent.META_SHIFT_ON,
                KeyEvent.META_META_ON or KeyEvent.META_CTRL_ON)) {
            assertFalse(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, meta)))
            assertFalse(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, meta)))
        }
        ime.prefs().edit().putBoolean(Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, false).commit()
        Settings.getInstance().onSharedPreferenceChanged(ime.prefs(), null)
        assertFalse(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, KeyEvent.META_META_ON)))
        assertFalse(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, 0)))
        assertTrue(ShortcutKeyboardSwitcherShadow.actions.isEmpty())
    }

    @Test fun disablingBetweenDownAndUpStillConsumesTheMatchingRelease() {
        assertTrue(detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PERIOD, KeyEvent.META_META_ON)))
        ime.prefs().edit().putBoolean(Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, false).commit()
        Settings.getInstance().onSharedPreferenceChanged(ime.prefs(), null)
        assertTrue(detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PERIOD, 0)))
        assertEquals(1, ShortcutKeyboardSwitcherShadow.actions.size)
    }

    @Test fun canceledAltReleaseDoesNotToggle() {
        detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_LEFT_ON))
        detector.onKeyUp(KeyEvent.changeFlags(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT, 0), KeyEvent.FLAG_CANCELED))
        assertTrue(ShortcutKeyboardSwitcherShadow.actions.isEmpty())
    }

    @Test fun existingAltBindingsStillToggleOnReleaseAndCancelWhenUsedAsModifiers() {
        detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON))
        assertEquals(emptyList(), ShortcutKeyboardSwitcherShadow.actions)
        detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT, 0))
        detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.META_ALT_RIGHT_ON or KeyEvent.META_ALT_ON))
        detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_RIGHT, 0))
        assertEquals(listOf(KeyboardSwitcher.KeyboardSwitchState.EMOJI, KeyboardSwitcher.KeyboardSwitchState.SYMBOLS_SHIFTED), ShortcutKeyboardSwitcherShadow.actions)
        detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON))
        detector.onKeyDown(event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON))
        detector.onKeyUp(event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT, 0))
        assertEquals(2, ShortcutKeyboardSwitcherShadow.actions.size)
    }

    private fun event(action: Int, key: Int, meta: Int, repeat: Int = 0) = KeyEvent(1, 2, action, key, repeat, meta)
}

@Implements(KeyboardSwitcher::class)
class ShortcutKeyboardSwitcherShadow {
    @Implementation fun onToggleKeyboard(state: KeyboardSwitcher.KeyboardSwitchState) { actions.add(state) }
    companion object { val actions = mutableListOf<KeyboardSwitcher.KeyboardSwitchState>() }
}
