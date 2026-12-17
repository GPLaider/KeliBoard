// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.graphics.Color
import androidx.core.content.edit
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.ColorThemeSelection
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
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

    @Test fun swatchesShowExactValuesIncludingLeadingZerosAndTransparency() {
        assertEquals("#000000", Color.BLACK.hexColorLabel())
        assertEquals("#171717", Color.rgb(23, 23, 23).hexColorLabel())
        assertEquals("#FF0000", Color.RED.hexColorLabel())
        assertEquals("#00FF0000", Color.argb(0, 255, 0, 0).hexColorLabel())
    }

    @Test fun pureBlackKeepsAllRestingSurfacesBlackWithoutReplacingTheBlackPreset() {
        prefs.edit { putBoolean(Settings.PREF_THEME_DAY_NIGHT, false) }
        for (night in listOf(false, true)) {
            val choices = KeyboardTheme.getAvailableDefaultColors(prefs, night)
            assertTrue(KeyboardTheme.THEME_BLACK in choices && KeyboardTheme.THEME_PURE_BLACK in choices)
        }
        for (style in KeyboardTheme.STYLES) for (borders in listOf(false, true)) {
            prefs.edit {
                putString(Settings.PREF_THEME_COLORS, KeyboardTheme.THEME_PURE_BLACK)
                putString(Settings.PREF_THEME_STYLE, style)
                putBoolean(Settings.PREF_THEME_KEY_BORDERS, borders)
                putBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, true)
            }
            val colors = KeyboardTheme.getColorsForCurrentTheme(context)
            for (type in listOf(
                ColorType.MAIN_BACKGROUND, ColorType.KEY_BACKGROUND, ColorType.FUNCTIONAL_KEY_BACKGROUND,
                ColorType.SPACE_BAR_BACKGROUND, ColorType.ACTION_KEY_BACKGROUND, ColorType.STRIP_BACKGROUND,
                ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND, ColorType.NAVIGATION_BAR
            )) {
                assertEquals(Color.BLACK, colors.get(type), "$style, borders=$borders, $type")
            }
            assertEquals(Color.WHITE, colors.get(ColorType.ACTION_KEY_ICON))
            assertEquals(Color.WHITE, colors.get(ColorType.KEY_TEXT))
            assertTrue(colors.get(ColorType.SHIFT_KEY_ICON) != Color.BLACK)
        }
        prefs.edit { putString(Settings.PREF_THEME_COLORS, KeyboardTheme.THEME_BLACK) }
        assertTrue(KeyboardTheme.getColorsForCurrentTheme(context).get(ColorType.SPACE_BAR_BACKGROUND) != Color.BLACK)
    }

    @Test fun mainColorControlsMatchTheKeyboardAndSurviveExportAndImport() {
        val theme = "Ink"
        val custom = listOf(
            ColorSetting(KeyboardTheme.COLOR_BACKGROUND, false, Color.BLACK),
            ColorSetting(ColorType.STRIP_BACKGROUND.name, false, Color.BLACK),
            ColorSetting(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND.name, false, Color.CYAN),
            ColorSetting(ColorType.ACTION_KEY_ICON.name, false, Color.RED)
        )
        custom.forEach { color -> assertEquals(1, mainColorLabels.count { it.first == color.name }) }
        KeyboardTheme.writeUserColors(prefs, theme, custom)
        assertTrue(loadColorString(getColorString(prefs, theme), prefs))
        for (name in listOf(theme, "Ink1")) {
            KeyboardTheme.applyUserTheme(prefs, name, bothModes = true)
            for (mode in 0..2) {
                KeyboardTheme.writeUserMoreColors(prefs, name, mode)
                val colors = KeyboardTheme.getColorsForCurrentTheme(context)
                assertEquals(Color.BLACK, colors.get(ColorType.STRIP_BACKGROUND))
                assertEquals(Color.CYAN, colors.get(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND))
                assertEquals(Color.RED, colors.get(ColorType.ACTION_KEY_ICON))
            }
        }
        val overrides = EnumMap<ColorType, Int>(ColorType::class.java)
        overrides[ColorType.ACTION_KEY_ICON] = Color.GREEN
        KeyboardTheme.writeUserAllColors(prefs, "Ink1", overrides)
        assertEquals(Color.GREEN, KeyboardTheme.getColorsForCurrentTheme(context).get(ColorType.ACTION_KEY_ICON))
        KeyboardTheme.writeUserMoreColors(prefs, "Ink1", 0)
        assertEquals(Color.RED, KeyboardTheme.getColorsForCurrentTheme(context).get(ColorType.ACTION_KEY_ICON))
    }

    @Test fun allColorsExportIncludesInheritedMainControlsAndKeepsAdvancedOverrides() {
        val theme = "Share"
        KeyboardTheme.writeUserColors(prefs, theme, listOf(
            ColorSetting(ColorType.STRIP_BACKGROUND.name, false, Color.BLACK),
            ColorSetting(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND.name, true, Color.YELLOW),
            ColorSetting(ColorType.ACTION_KEY_ICON.name, false, Color.RED),
        ))
        KeyboardTheme.writeUserMoreColors(prefs, theme, 2)
        val advanced = EnumMap<ColorType, Int>(ColorType::class.java)
        advanced[ColorType.ACTION_KEY_ICON] = Color.GREEN
        KeyboardTheme.writeUserAllColors(prefs, theme, advanced)
        assertTrue(loadColorString(getColorString(prefs, theme), prefs))
        val imported = KeyboardTheme.readUserAllColors(prefs, "Share1", null)
        assertEquals(Color.BLACK, imported[ColorType.STRIP_BACKGROUND])
        assertEquals(Color.BLACK, imported[ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND])
        assertEquals(Color.GREEN, imported[ColorType.ACTION_KEY_ICON])
        assertEquals(advanced, KeyboardTheme.readUserAllColors(prefs, theme, null))
    }

    @Test fun automaticExpandButtonFollowsManualStripAndAutomaticEnterKeepsContrast() {
        val preset = listOf(
            ColorSetting(KeyboardTheme.COLOR_ACCENT, false, Color.WHITE),
            ColorSetting(ColorType.ACTION_KEY_ICON.name, true, Color.RED),
            ColorSetting(ColorType.STRIP_BACKGROUND.name, false, Color.BLACK),
            ColorSetting(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND.name, true, Color.YELLOW),
        )
        val colors = KeyboardTheme.readUserColorTheme(KeyboardTheme.STYLE_ROUNDED, false, preset, context, false, null)
        assertEquals(Color.BLACK, colors.get(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND))
        assertEquals(Color.DKGRAY, colors.get(ColorType.ACTION_KEY_ICON))
        val translucent = listOf(ColorSetting(KeyboardTheme.COLOR_ACCENT, false, 0x33ffffff))
        val alpha = KeyboardTheme.readUserColorTheme(KeyboardTheme.STYLE_MATERIAL, false, translucent, context, false, null)
        assertEquals(Color.DKGRAY, alpha.get(ColorType.ACTION_KEY_ICON))
    }

    @Test fun activeThemeIgnoresThePreviewAndBothModeLinksSurviveRenameAndDelete() {
        prefs.edit {
            putBoolean(Settings.PREF_THEME_DAY_NIGHT, true)
            putString(Settings.PREF_THEME_COLORS, "Ink")
            putString(Settings.PREF_THEME_COLORS_NIGHT, KeyboardTheme.THEME_DARKER)
        }
        KeyboardTheme.writeUserMoreColors(prefs, "Ink", 0)
        SettingsActivity.forceTheme = "Ink"
        SettingsActivity.forceNight = false
        try {
            assertEquals("Ink", ColorThemeSelection(prefs, false).active)
            assertEquals(KeyboardTheme.THEME_DARKER, ColorThemeSelection(prefs, true).active)
            KeyboardTheme.applyUserTheme(prefs, "Ink", bothModes = true)
            assertTrue(KeyboardTheme.renameUserColors("Ink", "Carbon", prefs))
            for (dark in listOf(false, true)) {
                val selection = ColorThemeSelection(prefs, dark)
                assertTrue(selection.automatic && selection.usesBoth("Carbon"))
                assertEquals("Carbon", selection.active)
            }
            KeyboardTheme.deleteUserTheme(prefs, "Carbon")
            assertEquals(null, SettingsActivity.forceTheme)
            assertEquals(Defaults.PREF_THEME_COLORS, ColorThemeSelection(prefs, false).active)
            assertEquals(Defaults.PREF_THEME_COLORS_NIGHT, ColorThemeSelection(prefs, true).active)
        } finally {
            SettingsActivity.forceTheme = null
            SettingsActivity.forceNight = null
        }
    }

    @Test fun manualModeDoesNotOverwriteTheSavedNightChoice() {
        prefs.edit {
            putBoolean(Settings.PREF_THEME_DAY_NIGHT, false)
            putString(Settings.PREF_THEME_COLORS_NIGHT, "Night")
        }
        KeyboardTheme.applyUserTheme(prefs, "Day", bothModes = false)
        assertEquals("Day", ColorThemeSelection(prefs, true).active)
        assertEquals("Night", ColorThemeSelection(prefs, true).nameFor(true))
        KeyboardTheme.deleteUserTheme(prefs, "Day")
        assertEquals("Night", ColorThemeSelection(prefs, true).nameFor(true))
    }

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
