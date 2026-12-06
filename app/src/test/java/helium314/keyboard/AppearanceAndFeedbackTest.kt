// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.Vibrator
import android.os.VibrationAttributes
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.TextView
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.PointerTrackerQueue
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import org.mockito.Mockito
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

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

    @Config(sdk = [33])
    @Test fun customVibrationUsesTouchAttributes() {
        val vibrator = Mockito.mock(Vibrator::class.java)
        val feedback = AudioAndHapticFeedbackManager.getInstance()
        ReflectionHelpers.setField(feedback, "mVibrator", vibrator)
        feedback.vibrate(25)
        val attributes = org.mockito.ArgumentCaptor.forClass(VibrationAttributes::class.java)
        Mockito.verify(vibrator).vibrate(Mockito.any(android.os.VibrationEffect::class.java), attributes.capture())
        assertEquals(VibrationAttributes.USAGE_TOUCH, attributes.value.usage)
    }

    @Config(sdk = [34])
    @Test fun repeatedNavigationTintRestoresTheOriginalColor() {
        val window = ime.window!!.window!!
        window.navigationBarColor = Color.MAGENTA
        prefs.edit().putBoolean(Settings.PREF_NAVBAR_COLOR, true).commit()
        reload()
        repeat(2) { ReflectionHelpers.callInstanceMethod<Unit>(ime, "setNavigationBarColor") }
        prefs.edit().putBoolean(Settings.PREF_NAVBAR_COLOR, false).commit()
        reload()
        ReflectionHelpers.callInstanceMethod<Unit>(ime, "clearNavigationBarColor")
        assertEquals(Color.MAGENTA, window.navigationBarColor)
    }

    @Test fun rtlToolbarMirrorsIconsAndTheirCursorActions() {
        prefs.edit().putBoolean(Settings.PREF_VARIABLE_TOOLBAR_DIRECTION, true)
            .putString(Settings.PREF_TOOLBAR_KEYS, "LEFT:true|UNDO:true").commit()
        reload()
        val strip = SuggestionStripView(ime, null)
        val left = strip.findViewWithTag<ImageButton>(ToolbarKey.LEFT)
        val undo = strip.findViewWithTag<ImageButton>(ToolbarKey.UNDO)
        strip.setRtl(true)
        assertEquals(-1f, left.scaleX)
        assertEquals(-1f, undo.scaleX)
        onClickToolbarKey(left) { assertEquals(KeyCode.ARROW_RIGHT, it) }
        strip.setRtl(false)
        assertEquals(1f, left.scaleX)
        onClickToolbarKey(left) { assertEquals(KeyCode.ARROW_LEFT, it) }
    }

    @Config(shadows = [ShadowInputMethodService::class])
    @Test fun clipboardReopenDoesNotScrollToTheEnd() {
        val switcher = KeyboardSwitcher.getInstance()
        switcher.onCreateInputView(ime, false)
        switcher.reloadMainKeyboard()
        val scroll = Mockito.spy(ReflectionHelpers.getField<HorizontalScrollView>(switcher, "mClipboardStripScrollView"))
        Mockito.doAnswer { invocation ->
            invocation.getArgument<Runnable>(0).run()
            true
        }.`when`(scroll).post(Mockito.any(Runnable::class.java))
        ReflectionHelpers.setField(switcher, "mClipboardStripScrollView", scroll)

        switcher.setClipboardKeyboard()
        Mockito.verify(scroll, Mockito.never()).fullScroll(View.FOCUS_RIGHT)
    }

    @Test fun changingDrawingSurfacesCancelsThePreviousPointer() {
        val first = MainKeyboardView(ime, null)
        val second = MainKeyboardView(ime, null)
        PointerTracker.switchTo(first)
        val previous = PointerTracker.getPointerTracker(0)
        val queue = ReflectionHelpers.getStaticField<PointerTrackerQueue>(PointerTracker::class.java, "sPointerTrackerQueue")
        queue.add(previous)
        try {
            PointerTracker.switchTo(second)
            assertFalse(previous.isInOperation)
        } finally {
            queue.remove(previous)
        }
    }

    @Test fun toolbarUsesNewIconStyleDuringInputViewInflation() {
        val icons = KeyboardIconsSet.instance
        prefs.edit().putString(Settings.PREF_ICON_STYLE, KeyboardTheme.STYLE_HOLO).commit()
        prefs.edit().putString(Settings.PREF_TOOLBAR_KEYS, "LEFT:true").commit()
        icons.loadIcons(ime)
        val previous = icons.iconIds["left"]
        prefs.edit().putString(Settings.PREF_ICON_STYLE, KeyboardTheme.STYLE_ROUNDED).commit()
        val root = KeyboardSwitcher.getInstance().onCreateInputView(ime, false)
        val current = icons.iconIds["left"]
        assertTrue(previous != null && current != null && previous != current)
        assertEquals(current, shadowOf(root.findViewWithTag<ImageButton>(ToolbarKey.LEFT).drawable).createdFromResId)
    }

    @Test fun splitToolbarButtonUpdatesWhenPreferenceChanges() {
        prefs.edit().putString(Settings.PREF_TOOLBAR_KEYS, "SPLIT:true").commit()
        reload()
        val strip = SuggestionStripView(ime, null)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        activity.setContentView(strip)
        val split = strip.findViewWithTag<ImageButton>(ToolbarKey.SPLIT)
        assertFalse(split.isActivated)
        prefs.edit().putBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD, true).commit()
        reload()
        strip.onSharedPreferenceChanged(prefs, Settings.PREF_ENABLE_SPLIT_KEYBOARD)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(split.isActivated)
    }

    @Test fun numericSpacebarDoesNotDrawCustomTextOverItsIcon() {
        prefs.edit().putString(Settings.PREF_SPACE_BAR_TEXT, "Custom spacebar").commit()
        reload()
        val switcher = KeyboardSwitcher.getInstance()
        switcher.onCreateInputView(ime, false)
        switcher.reloadMainKeyboard()
        switcher.setNumpadKeyboard()
        val view = switcher.mainKeyboardView
        ReflectionHelpers.setField(view, "mLanguageOnSpacebarFormatType", 1)
        val key = checkNotNull(view.keyboard?.getKey(' '.code))
        assertEquals(KeyboardIconsSet.NAME_SPACE_KEY_FOR_NUMBER_LAYOUT, key.iconName)
        val canvas = Mockito.mock(Canvas::class.java)
        ReflectionHelpers.callInstanceMethod<Unit>(view, "onDrawKeyTopVisuals",
            ReflectionHelpers.ClassParameter.from(helium314.keyboard.keyboard.Key::class.java, key),
            ReflectionHelpers.ClassParameter.from(Canvas::class.java, canvas),
            ReflectionHelpers.ClassParameter.from(Paint::class.java, Paint()),
            ReflectionHelpers.ClassParameter.from(KeyDrawParams::class.java, KeyDrawParams()))
        Mockito.verify(canvas, Mockito.never()).drawText(Mockito.eq("Custom spacebar"),
            Mockito.anyFloat(), Mockito.anyFloat(), Mockito.any(Paint::class.java))
    }
}
