// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.Vibrator
import android.view.View
import android.widget.TextView
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AppearanceAndFeedbackTest {
    private val ime = Robolectric.setupService(LatinIME::class.java)
    private val prefs = ime.prefs()
    private fun reload() = Settings.getInstance().onSharedPreferenceChanged(prefs, null)
    private fun words(view: SuggestionStripView): List<TextView> {
        val field = SuggestionStripView::class.java.getDeclaredField("wordViews").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return field.get(view) as List<TextView>
    }

    @Test fun suggestionFontAndStripHeightScaleWithoutCompounding() {
        val baseline = SuggestionStripView(ime, null)
        val size = words(baseline).first().textSize
        val height = ResourceUtils.getSuggestionStripHeight(ime.resources)
        prefs.edit().putFloat(Settings.PREF_SUGGESTION_FONT_SCALE, 1.5f)
            .putFloat(Settings.PREF_SUGGESTION_HEIGHT_SCALE, 2f).commit()
        reload()
        repeat(2) {
            val scaled = SuggestionStripView(ime, null)
            assertTrue(words(scaled).all { it.textSize == size * 1.5f })
            assertEquals(height * 2, ResourceUtils.getSuggestionStripHeight(ime.resources))
        }
    }

    @Test fun toolbarSidePaddingUsesCurrentViewWidth() {
        prefs.edit().putFloat(Settings.PREF_TOOLBAR_SIDE_PADDING, 0.1f).commit(); reload()
        val view = SuggestionStripView(ime, null)
        view.layout(0, 0, 1000, 100)
        assertEquals(100, view.paddingLeft); assertEquals(100, view.paddingRight)
        view.layout(0, 0, 600, 100)
        assertEquals(60, view.paddingLeft); assertEquals(60, view.paddingRight)
    }

    @Test fun repeatHapticTogglePreservesInitialPressAndLongPress() {
        shadowOf(ime.getSystemService(Vibrator::class.java)).setHasVibrator(true)
        val feedback = AudioAndHapticFeedbackManager.getInstance()
        feedback.onRingerModeChanged(false)
        var events = 0
        val view = object : View(ime) {
            override fun performHapticFeedback(constant: Int, flags: Int): Boolean { events++; return true }
        }
        for (repeat in listOf(true, false)) {
            prefs.edit().putBoolean(Settings.PREF_VIBRATE_ON, true)
                .putBoolean(Settings.PREF_VIBRATE_ON_REPEAT, repeat)
                .putInt(Settings.PREF_VIBRATION_DURATION_SETTINGS, -1).commit()
            reload(); feedback.onSettingsChanged(Settings.getValues())
            events = 0
            feedback.performHapticFeedback(view, HapticEvent.KEY_PRESS)
            feedback.performHapticFeedback(view, HapticEvent.KEY_LONG_PRESS)
            feedback.performHapticFeedback(view, HapticEvent.KEY_REPEAT)
            assertEquals(if (repeat) 3 else 2, events)
        }
    }
}
