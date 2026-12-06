// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.prefs
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class LongPressSettingsTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val preferences = activity.prefs()
    private val originals = listOf(Settings.PREF_KEY_LONGPRESS_TIMEOUT, "period_longpress_timeout", "toolbar_longpress_timeout")
        .associateWith { preferences.all[it] as Int? }

    @After fun cleanup() {
        preferences.edit().apply {
            originals.forEach { (key, value) -> if (value == null) remove(key) else putInt(key, value) }
        }.commit()
        Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        activity.finish()
    }

    @Before fun setup() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        KeyboardSwitcher.getInstance().onCreateInputView(ime, true)
        KeyboardSwitcher.getInstance().reloadMainKeyboard()
        preferences.edit().putInt(Settings.PREF_KEY_LONGPRESS_TIMEOUT, 500)
            .remove("period_longpress_timeout").remove("toolbar_longpress_timeout").commit()
        Settings.getInstance().onSharedPreferenceChanged(preferences, null)
    }

    private fun timeout(code: Int): Int = ReflectionHelpers.callInstanceMethod(
        PointerTracker.getPointerTracker(0), "getLongPressTimeout",
        ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType!!, code))

    @Test fun periodDelayCanBeShorterWithoutChangingLetterDelay() {
        preferences.edit().putInt("period_longpress_timeout", 50).commit()
        Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        assertEquals(50, timeout(Constants.CODE_PERIOD))
        assertEquals(500, timeout('a'.code))
        preferences.edit().putInt("period_longpress_timeout", 0).commit()
        Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        assertEquals(500, timeout(Constants.CODE_PERIOD))
    }

    @Test fun toolbarDelayCanBeShorterWithoutChangingLetterDelay() {
        preferences.edit().putInt("toolbar_longpress_timeout", 50).commit()
        val button = createToolbarKey(activity, ToolbarKey.COPY)
        activity.setContentView(button)
        button.layout(0, 0, 100, 100)
        var longClicks = 0
        var clicks = 0
        button.setOnClickListener { clicks++ }
        button.setOnLongClickListener { longClicks++; true }
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 50f, 50f, 0)
            try { button.onTouchEvent(event) } finally { event.recycle() }
        }
        try {
            touch(MotionEvent.ACTION_DOWN)
            // Test the custom delay away from the exact dispatch boundary.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(25))
            assertEquals(0, longClicks)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(75))
            assertEquals(1, longClicks)
            touch(MotionEvent.ACTION_UP)
            assertEquals(0, clicks)
            assertEquals(500, timeout('a'.code))
        } finally {
            button.cancelLongPress()
        }
    }
}
