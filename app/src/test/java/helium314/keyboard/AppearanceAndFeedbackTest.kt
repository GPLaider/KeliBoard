// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.Vibrator
import android.os.VibrationAttributes
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableContainer
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.util.TypedValueCompat
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.PointerTrackerQueue
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.settings.Defaults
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

    private fun collectGradientRadii(drawable: Drawable?, out: MutableList<Float>) {
        when (drawable) {
            is GradientDrawable -> out.add(drawable.cornerRadius)
            is LayerDrawable -> {
                for (i in 0 until drawable.numberOfLayers) {
                    collectGradientRadii(drawable.getDrawable(i), out)
                }
            }
            is DrawableContainer -> {
                val state = drawable.constantState as? DrawableContainer.DrawableContainerState ?: return
                for (i in 0 until state.childCount) {
                    collectGradientRadii(state.getChild(i), out)
                }
            }
        }
    }

    @Test fun keyCornerRadiusCustomizesBorderedMaterialKeysAndRestoresDefaultCleanly() {
        val switcher = KeyboardSwitcher.getInstance()
        val dm = ime.resources.displayMetrics
        val default5dp = TypedValueCompat.dpToPx(5f, dm)
        val custom8dp = TypedValueCompat.dpToPx(8f, dm)

        try {
            prefs.edit()
                .putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL)
                .putBoolean(Settings.PREF_THEME_KEY_BORDERS, true)
                .remove(Settings.PREF_KEY_CORNER_RADIUS)
                .commit()
            reload()
            assertEquals(-1, Settings.getValues().mKeyCornerRadiusDp)
            assertEquals(Defaults.KEY_CORNER_RADIUS_MATERIAL_DP, Defaults.PREF_KEY_CORNER_RADIUS(prefs))

            switcher.setThemeNeedsReload()
            switcher.onCreateInputView(ime, false)
            val defaultKeyBg = ReflectionHelpers.getField<Drawable>(switcher.mainKeyboardView, "mKeyBackground")
            val defaultRadii = mutableListOf<Float>()
            collectGradientRadii(defaultKeyBg, defaultRadii)
            assertTrue(defaultRadii.isNotEmpty() && defaultRadii.all { kotlin.math.abs(it - default5dp) < 0.01f })

            prefs.edit().putInt(Settings.PREF_KEY_CORNER_RADIUS, 8).commit()
            reload()
            assertEquals(8, Settings.getValues().mKeyCornerRadiusDp)
            switcher.setThemeNeedsReload()
            switcher.onCreateInputView(ime, false)
            for (fieldName in listOf("mKeyBackground", "mFunctionalKeyBackground", "mSpacebarBackground", "mActionKeyBackground")) {
                val bg = ReflectionHelpers.getField<Drawable>(switcher.mainKeyboardView, fieldName)
                val radii = mutableListOf<Float>()
                collectGradientRadii(bg, radii)
                assertTrue(radii.isNotEmpty() && radii.all { kotlin.math.abs(it - custom8dp) < 0.01f },
                    "$fieldName radii=$radii expected=$custom8dp")
            }

            // Resetting to default must not have mutated cached XML resource drawables.
            prefs.edit().remove(Settings.PREF_KEY_CORNER_RADIUS).commit()
            reload()
            switcher.setThemeNeedsReload()
            switcher.onCreateInputView(ime, false)
            val restoredBg = ReflectionHelpers.getField<Drawable>(switcher.mainKeyboardView, "mKeyBackground")
            val restoredRadii = mutableListOf<Float>()
            collectGradientRadii(restoredBg, restoredRadii)
            assertTrue(restoredRadii.isNotEmpty() && restoredRadii.all { kotlin.math.abs(it - default5dp) < 0.01f })
        } finally {
            prefs.edit().remove(Settings.PREF_KEY_CORNER_RADIUS).remove(Settings.PREF_THEME_KEY_BORDERS)
                .remove(Settings.PREF_THEME_STYLE).commit()
            reload()
        }
    }

    @Test fun keyCornerRadiusPreservesRoundedPillFunctionalKeysAndClampsRange() {
        val switcher = KeyboardSwitcher.getInstance()
        val dm = ime.resources.displayMetrics
        val custom6dp = TypedValueCompat.dpToPx(6f, dm)
        val pill500dp = TypedValueCompat.dpToPx(500f, dm)

        try {
            prefs.edit()
                .putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_ROUNDED)
                .putBoolean(Settings.PREF_THEME_KEY_BORDERS, true)
                .putInt(Settings.PREF_KEY_CORNER_RADIUS, 99)
                .commit()
            reload()
            assertEquals(Defaults.KEY_CORNER_RADIUS_ROUNDED_DP, Defaults.PREF_KEY_CORNER_RADIUS(prefs))
            assertEquals(Defaults.KEY_CORNER_RADIUS_MAX_DP, Settings.getValues().mKeyCornerRadiusDp)

            prefs.edit().putInt(Settings.PREF_KEY_CORNER_RADIUS, 6).commit()
            reload()
            switcher.setThemeNeedsReload()
            switcher.onCreateInputView(ime, false)

            val normalBg = ReflectionHelpers.getField<Drawable>(switcher.mainKeyboardView, "mKeyBackground")
            val normalRadii = mutableListOf<Float>()
            collectGradientRadii(normalBg, normalRadii)
            assertTrue(normalRadii.any { kotlin.math.abs(it - custom6dp) < 0.01f })
            assertTrue(normalRadii.any { kotlin.math.abs(it - pill500dp) < 0.01f })

            val functionalBg = ReflectionHelpers.getField<Drawable>(switcher.mainKeyboardView, "mFunctionalKeyBackground")
            val functionalRadii = mutableListOf<Float>()
            collectGradientRadii(functionalBg, functionalRadii)
            assertTrue(functionalRadii.isNotEmpty() && functionalRadii.all { kotlin.math.abs(it - pill500dp) < 0.01f })
        } finally {
            prefs.edit().remove(Settings.PREF_KEY_CORNER_RADIUS).remove(Settings.PREF_THEME_KEY_BORDERS)
                .remove(Settings.PREF_THEME_STYLE).commit()
            reload()
        }
    }

    @Test fun accentedShiftUsesThemeColorUnlessTheUserOverridesIt() {
        val custom = "test_shift"
        prefs.edit().putBoolean(Settings.PREF_THEME_DAY_NIGHT, false).commit()
        for (theme in listOf(KeyboardTheme.THEME_DARKER, KeyboardTheme.THEME_LIGHT, KeyboardTheme.THEME_DYNAMIC, custom)) {
            prefs.edit().putString(Settings.PREF_THEME_COLORS, theme).remove(Settings.PREF_ACCENT_SHIFTED_ICON).commit()
            val normal = KeyboardTheme.getColorsForCurrentTheme(ime)
            assertEquals(normal.get(ColorType.KEY_ICON), normal.get(ColorType.SHIFT_KEY_ICON), theme)
            prefs.edit().putBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, true).commit()
            val accented = KeyboardTheme.getColorsForCurrentTheme(ime)
            val accent = if (theme == KeyboardTheme.THEME_DYNAMIC) ColorType.GESTURE_TRAIL else ColorType.ACTION_KEY_BACKGROUND
            assertEquals(accented.get(accent), accented.get(ColorType.SHIFT_KEY_ICON), theme)
            assertEquals(normal.get(ColorType.KEY_ICON), accented.get(ColorType.KEY_ICON), theme)
        }
        KeyboardTheme.writeUserMoreColors(prefs, custom, 2)
        val all = KeyboardTheme.getColorsForCurrentTheme(ime)
        assertEquals(all.get(ColorType.ACTION_KEY_BACKGROUND), all.get(ColorType.SHIFT_KEY_ICON))
        prefs.edit().putString(Settings.PREF_USER_ALL_COLORS_PREFIX + custom, "SHIFT_KEY_ICON,${Color.MAGENTA}").commit()
        for (enabled in listOf(true, false)) {
            prefs.edit().putBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, enabled).commit()
            assertEquals(Color.MAGENTA, KeyboardTheme.getColorsForCurrentTheme(ime).get(ColorType.SHIFT_KEY_ICON))
        }
    }

    @Test fun materialShiftArrowsAreDefaultsAndExistingIconChoicesSurvive() {
        val icons = KeyboardIconsSet.instance
        val defaults = mapOf(
            KeyboardIconsSet.NAME_SHIFT_KEY to R.drawable.sym_keyboard_shift_outline,
            KeyboardIconsSet.NAME_SHIFT_KEY_SHIFTED to R.drawable.sym_keyboard_shifted_outline,
            KeyboardIconsSet.NAME_SHIFT_KEY_LOCKED to R.drawable.sym_keyboard_shift_lock_outline,
        )
        try {
            prefs.edit().remove(Settings.PREF_ICON_STYLE).remove(Settings.PREF_THEME_STYLE)
                .remove(Settings.PREF_CUSTOM_ICON_NAMES).commit()
            icons.loadIcons(ime)
            val choices = KeyboardIconsSet.getAllIcons(ime)
            defaults.forEach { (name, icon) ->
                assertEquals(icon, icons.iconIds[name])
                assertEquals(icon, choices.getValue(name).first())
                assertTrue(icons.getIconDrawable(name) != null)
            }
            assertTrue(R.drawable.sym_keyboard_shift_lxx in choices.getValue(KeyboardIconsSet.NAME_SHIFT_KEY))
            assertTrue(R.drawable.sym_keyboard_shift_lxx in choices.getValue(KeyboardIconsSet.NAME_SHIFT_KEY_SHIFTED))
            assertTrue(R.drawable.sym_keyboard_shift_lock_lxx in choices.getValue(KeyboardIconsSet.NAME_SHIFT_KEY_LOCKED))

            prefs.edit().putString(Settings.PREF_CUSTOM_ICON_NAMES,
                """{"shift_key":"sym_keyboard_shift_lxx","shift_key_locked":"sym_keyboard_shift_lock_lxx"}"""
            ).commit()
            icons.loadIcons(ime)
            assertEquals(R.drawable.sym_keyboard_shift_lxx, icons.iconIds[KeyboardIconsSet.NAME_SHIFT_KEY])
            assertEquals(R.drawable.sym_keyboard_shifted_outline, icons.iconIds[KeyboardIconsSet.NAME_SHIFT_KEY_SHIFTED])
            assertEquals(R.drawable.sym_keyboard_shift_lock_lxx, icons.iconIds[KeyboardIconsSet.NAME_SHIFT_KEY_LOCKED])

            for ((style, expected) in listOf(KeyboardTheme.STYLE_HOLO to R.drawable.sym_keyboard_shift_holo,
                    KeyboardTheme.STYLE_ROUNDED to R.drawable.sym_keyboard_shift_rounded)) {
                prefs.edit().remove(Settings.PREF_CUSTOM_ICON_NAMES).putString(Settings.PREF_ICON_STYLE, style).commit()
                icons.loadIcons(ime)
                assertEquals(expected, icons.iconIds[KeyboardIconsSet.NAME_SHIFT_KEY])
                assertTrue(R.drawable.sym_keyboard_shift_outline in KeyboardIconsSet.getAllIcons(ime).getValue(KeyboardIconsSet.NAME_SHIFT_KEY))
            }
        } finally {
            prefs.edit().remove(Settings.PREF_CUSTOM_ICON_NAMES).remove(Settings.PREF_ICON_STYLE).commit()
            KeyboardIconsSet.needsReload = true
            icons.loadIcons(ime)
        }
    }
}
