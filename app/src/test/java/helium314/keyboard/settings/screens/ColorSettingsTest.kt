// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.graphics.Color
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.dialogs.loadColorString
import java.util.EnumMap
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ColorSettingsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.prefs()

    @Test fun everyAdvancedColorCanBeFoundByLabelOrOriginalIdentifier() {
        ColorType.entries.forEach { type ->
            val setting = ColorSetting(type.name, null, Color.BLACK).apply {
                displayName = context.getString(type.labelRes())
            }
            assertTrue(setting.displayName.isNotBlank() && setting.displayName != type.name)
            assertTrue(setting.matchesColorSearch("  ${setting.displayName} "))
            assertTrue(setting.matchesColorSearch(type.name.lowercase()))
            assertTrue(setting.matchesColorSearch(type.name.replace('_', ' ')))
            assertFalse(setting.matchesColorSearch("unrelated search term"))
        }
    }

    @Test fun switchingViewsAndSharingPreservesAdvancedColorsAndTheirIds() {
        val theme = "Custom"
        val overrides = EnumMap<ColorType, Int>(ColorType::class.java).apply {
            put(ColorType.STRIP_BACKGROUND, Color.BLACK)
            put(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND, Color.BLACK)
            put(ColorType.ACTION_KEY_ICON, Color.RED)
        }
        KeyboardTheme.writeUserAllColors(prefs, theme, overrides)
        for (mode in listOf(2, 1, 0, 2)) {
            KeyboardTheme.writeUserMoreColors(prefs, theme, mode)
            assertEquals(mode, KeyboardTheme.readUserMoreColors(prefs, theme))
            assertEquals(overrides, KeyboardTheme.readUserAllColors(prefs, theme, null))
        }
        val json = getColorString(prefs, theme)
        overrides.keys.forEach { assertTrue(json.contains(it.name)) }
        assertTrue(loadColorString(json, prefs))
        assertEquals(2, KeyboardTheme.readUserMoreColors(prefs, "Custom1"))
        assertEquals(overrides, KeyboardTheme.readUserAllColors(prefs, "Custom1", null))
    }

    @Test fun importedUnknownModeFallsBackToAValidTab() {
        assertTrue(loadColorString("""{"name":"Future","moreColors":9,"colors":{}}""", prefs))
        assertEquals(Defaults.PREF_USER_MORE_COLORS, KeyboardTheme.readUserMoreColors(prefs, "Future"))
    }
}
