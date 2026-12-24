// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.LayoutParser
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.writeCustomKeyCodes
import java.util.EnumMap
import helium314.keyboard.latin.utils.prefs
import java.util.Locale

/** Fixed test fixtures, compiled only into the disposable .smoke application. */
class RegressionSetupActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        check(packageName.endsWith(".smoke"))
        val scenario = intent.getStringExtra("scenario")
        val settingsSubtype = when (scenario) {
            "hold-pl", "hold-cs", "hold-de", "hold-en", "hold-it", "hold-vi" ->
                SettingsSubtype(Locale.forLanguageTag(scenario.substringAfter("-")), "")
                    .withLayout(LayoutType.MAIN, "qwerty")
            "hold-de-DE" -> SettingsSubtype(Locale.GERMANY, "").withLayout(LayoutType.MAIN, "qwertz+")
            "hold-ar" -> SettingsSubtype(Locale.forLanguageTag("ar"), "")
                .withLayout(LayoutType.MAIN, "arabic")
                .withLayout(LayoutType.SYMBOLS, "symbols_arabic")
            "hold-ko" -> SettingsSubtype(Locale.KOREAN, "").withLayout(LayoutType.MAIN, "korean")
            "pinyin-popups" -> SettingsSubtype(Locale.US, "").withLayout(LayoutType.MAIN, "qwerty")
                .with(ExtraValue.MORE_POPUPS, LocaleKeyboardInfos.POPUP_KEYS_ALL)
            "utility-keys-default", "utility-keys-hidden", "physical-emoji", "theme-black", "theme-custom",
            "autocap-multiline", "emoji-search-bg", "emoji-search-incognito",
            "recapitalize-backward", "recapitalize-backward-unicode", "recapitalize-forward",
            "option-scaled", "option-toolbar-padding", "option-symbols", "option-tab", "option-repeat", "appearance-split",
            "appearance-default", "appearance-horizontal", "appearance-vertical", "appearance-top", "appearance-bottom", "appearance-corner-outline", "clipboard-clear",
            "long-shortcuts", "toolbar-actions", "clipboard-list", "clipboard-grid", "longpress-options", "enter-clipboard-default",
            "waves-autocorrect", "waves-panels", "waves-inline-emoji", "inline-emoji-only", "waves-nav-tint", "waves-nav-untinted",
            "p1-typing-and-strip", "p1-final-wave", "p2-usability-wave" ->
                SettingsSubtype(Locale.US, "").withLayout(LayoutType.MAIN, "qwerty")
            "azerbaijani" -> SettingsSubtype(Locale.forLanguageTag("az-AZ"), "")
                .withLayout(LayoutType.MAIN, "azerbaijani")
            "arabic-swipe", "waves-rtl-toolbar" -> SettingsSubtype(Locale.forLanguageTag("ar"), "")
                .withLayout(LayoutType.MAIN, "arabic")
            "floating-handles" -> SettingsSubtype(Locale.US, "").withLayout(LayoutType.MAIN, "qwerty")
            "unicode-popup", "modifier-popups" -> {
                val layoutName = "custom.regression-$scenario"
                val layout = if (scenario == "unicode-popup") """
                    [[{"label":"し","popup":{"main":{"label":"しゃ"}}},{"label":"ゃ"},{"label":"い"}],
                     [{"label":"x"},{"label":"y"},{"label":"z"}],
                     [{"label":"a"},{"label":"b"},{"label":"c"}]]
                """ else """
                    [[{"label":"a","popup":{"main":{"label":"caps_lock","code":${KeyCode.CAPS_LOCK},"labelFlags":65536}}},
                      {"label":"c","popup":{"main":{"label":"ctrl_lock","code":${KeyCode.CTRL_LOCK},"labelFlags":65536}}},
                      {"label":"l","popup":{"main":{"label":"alt_lock","code":${KeyCode.ALT_LOCK},"labelFlags":65536}}},
                      {"label":"m","popup":{"main":{"label":"meta_lock","code":${KeyCode.META_LOCK},"labelFlags":65536}}}],
                     [{"label":"x"},{"label":"y"},{"label":"z"}],
                     [{"label":"q"},{"label":"w"},{"label":"e"}]]
                """
                LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.MAIN, this).writeText(layout)
                LayoutUtilsCustom.onLayoutFileChanged()
                LayoutParser.clearCache()
                SettingsSubtype(Locale.US, "").withLayout(LayoutType.MAIN, layoutName)
            }
            else -> error("Unknown regression fixture: $scenario")
        }
        val enabled = if (scenario == "toolbar-actions" || scenario == "p2-usability-wave") listOf(settingsSubtype,
            SettingsSubtype(Locale.forLanguageTag("ru"), "").withLayout(LayoutType.MAIN, "russian"))
        else listOf(settingsSubtype)
        val enabledString = enabled.joinToString(Separators.SETS) { it.toPref() }
        val preferences = prefs()
        preferences.edit(commit = true) {
            putString(Settings.PREF_ADDITIONAL_SUBTYPES, enabledString)
            putString(Settings.PREF_ENABLED_SUBTYPES, enabledString)
            putString(Settings.PREF_SELECTED_SUBTYPE, settingsSubtype.toPref())
            putBoolean(Settings.PREF_AUTO_CAP, scenario == "autocap-multiline")
            putBoolean(Settings.PREF_AUTO_CORRECTION, false)
            if (scenario.startsWith("hold-")) {
                remove(Settings.PREF_POPUP_KEYS_ORDER)
                remove(Settings.PREF_POPUP_KEYS_HINT_ORDER)
                putBoolean(Settings.PREF_SHOW_HINTS, true)
                putBoolean(Settings.PREF_SHOW_NUMBER_ROW, false)
            }
            putBoolean(Settings.PREF_SHOW_NUMPAD_KEY, scenario != "utility-keys-hidden")
            putBoolean(Settings.PREF_SHOW_DPAD_KEY, scenario != "utility-keys-hidden")
            putBoolean(Settings.PREF_SHOW_EMOJI_KEY, scenario in listOf("emoji-search-bg", "emoji-search-incognito", "waves-panels"))
            putBoolean(Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, true)
            putBoolean(Settings.PREF_SHOW_SUGGESTIONS, true)
            val widthPixels = resources.displayMetrics.widthPixels
            val heightPixels = resources.displayMetrics.heightPixels
            putBoolean(Settings.PREF_FLOATING_ENABLED_PREFIX + widthPixels, scenario == "floating-handles")
            if (scenario == "floating-handles") {
                val minWidth = resources.getDimensionPixelSize(R.dimen.config_floating_min_width)
                val minHeight = resources.getDimensionPixelSize(R.dimen.config_floating_min_height)
                putInt(Settings.PREF_FLOATING_WIDTH_PREFIX + widthPixels, minWidth + 120)
                putInt(Settings.PREF_FLOATING_HEIGHT_PREFIX + widthPixels, minHeight + 120)
                putInt(Settings.PREF_FLOATING_POS_X_PREFIX + widthPixels, widthPixels)
                putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + widthPixels, heightPixels)
            }
            remove(Settings.PREF_SPACE_HORIZONTAL_SWIPE)
            if (scenario == "arabic-swipe") {
                putString(Settings.PREF_SPACE_HORIZONTAL_SWIPE, "MOVE_CURSOR")
            }
            putString(Settings.PREF_LANGUAGE_SWITCH_KEY, "internal")
            putBoolean(Settings.PREF_CLIPBOARD_SINGLE_COLUMN, scenario == "clipboard-list")
            for (prefix in listOf(Settings.PREF_HORIZONTAL_KEY_GAP_SCALE_PREFIX,
                    Settings.PREF_VERTICAL_KEY_GAP_SCALE_PREFIX, Settings.PREF_KEY_GAP_SCALE_PREFIX,
                    Settings.PREF_TOP_PADDING_SCALE_PREFIX, Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX))
                for (index in 0..3) remove(helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(prefix, index, 2))
            putBoolean(Settings.PREF_THEME_KEY_BORDERS, scenario.startsWith("appearance-"))
            if (scenario.startsWith("appearance-")) {
                val prefix = when (scenario) {
                    "appearance-horizontal" -> Settings.PREF_HORIZONTAL_KEY_GAP_SCALE_PREFIX
                    "appearance-vertical" -> Settings.PREF_VERTICAL_KEY_GAP_SCALE_PREFIX
                    "appearance-top" -> Settings.PREF_TOP_PADDING_SCALE_PREFIX
                    "appearance-bottom" -> Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX
                    else -> null
                }
                if (prefix != null) putFloat(helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(prefix, 0, 2),
                    when (scenario) { "appearance-top" -> 1f; "appearance-bottom" -> 10f; else -> 2f })
            }
            remove(Settings.PREF_SUGGESTION_FONT_SCALE)
            remove(Settings.PREF_SUGGESTION_HEIGHT_SCALE)
            remove(Settings.PREF_TOOLBAR_SIDE_PADDING)
            remove(Settings.PREF_SIMPLE_SYMBOLS_KEY)
            remove(Settings.PREF_SPACE_VERTICAL_SWIPE)
            remove(Settings.PREF_VIBRATE_ON_REPEAT)
            remove(Settings.PREF_VIBRATE_ON)
            remove(Settings.PREF_VIBRATION_DURATION_SETTINGS)
            putBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD, scenario == "appearance-split" || scenario == "p2-usability-wave")
            if (scenario == "appearance-split" || scenario == "p2-usability-wave") putFloat(
                helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(Settings.PREF_SPLIT_SPACER_SCALE_PREFIX, 0, 2), 6f)
            if (scenario == "option-symbols") putBoolean(Settings.PREF_SIMPLE_SYMBOLS_KEY, true)
            if (scenario == "option-tab") putString(Settings.PREF_SPACE_VERTICAL_SWIPE, "TAB")
            if (scenario == "option-repeat") {
                putBoolean(Settings.PREF_VIBRATE_ON, true)
                putBoolean(Settings.PREF_VIBRATE_ON_REPEAT, false)
            }
            if (scenario == "option-scaled") {
                putFloat(Settings.PREF_SUGGESTION_FONT_SCALE, 1.5f)
                putFloat(Settings.PREF_SUGGESTION_HEIGHT_SCALE, 2f)
            }
            if (scenario == "option-toolbar-padding") putFloat(Settings.PREF_TOOLBAR_SIDE_PADDING, 0.1f)
            remove(Settings.PREF_TOOLBAR_MODE)
            remove(Settings.PREF_TOOLBAR_KEYS)
            remove(Settings.PREF_PINNED_TOOLBAR_KEYS)
            remove(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES)
            remove(Settings.PREF_KEY_LONGPRESS_TIMEOUT)
            remove(Settings.PREF_PERIOD_LONGPRESS_TIMEOUT)
            remove(Settings.PREF_TOOLBAR_LONGPRESS_TIMEOUT)
            putBoolean(Settings.PREF_LONG_PRESS_ENTER_FOR_CLIPBOARD, true)
            if (scenario == "toolbar-actions" || scenario.startsWith("clipboard-")) {
                putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                putString(Settings.PREF_TOOLBAR_KEYS, if (scenario == "toolbar-actions")
                    "AUTOCORRECT:true|LANGUAGE_SWITCH:true|HIDE_KEYBOARD:true" else "CLIPBOARD:true")
            }
            if (scenario == "longpress-options") {
                putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                putString(Settings.PREF_TOOLBAR_KEYS, "AUTOCORRECT:true")
                putInt(Settings.PREF_KEY_LONGPRESS_TIMEOUT, 700)
                putInt(Settings.PREF_PERIOD_LONGPRESS_TIMEOUT, 50)
                putInt(Settings.PREF_TOOLBAR_LONGPRESS_TIMEOUT, 50)
                putBoolean(Settings.PREF_LONG_PRESS_ENTER_FOR_CLIPBOARD, false)
            }
        }
        preferences.edit(commit = true) {
            remove(Settings.PREF_MORE_AUTO_CORRECTION)
            remove(Settings.PREF_AUTO_CORRECT_CONFIDENCE)
            remove(Settings.PREF_SHOW_NUMBER_ROW)
            remove(Settings.PREF_INLINE_EMOJI_SEARCH)
            remove(Settings.PREF_SUGGEST_EMOJIS)
            remove(Settings.PREF_VARIABLE_TOOLBAR_DIRECTION)
            remove(Settings.PREF_NAVBAR_COLOR)
            remove(Settings.PREF_KEY_CORNER_RADIUS)
            remove(Settings.PREF_CUSTOM_ICON_NAMES)
            remove(Settings.PREF_ACCENT_SHIFTED_ICON)
            remove(Settings.PREF_THEME_STYLE)
            remove(Settings.PREF_ICON_STYLE)
            if (preferences.getString(Settings.PREF_THEME_COLORS, null) in listOf("waves-nav", KeyboardTheme.THEME_DARKER))
                remove(Settings.PREF_THEME_COLORS)
            when (scenario) {
                "theme-black", "theme-custom" -> {
                    putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_ROUNDED)
                    putString(Settings.PREF_THEME_COLORS, KeyboardTheme.THEME_LIGHT)
                    putString(Settings.PREF_THEME_COLORS_NIGHT, KeyboardTheme.THEME_DARKER)
                    putBoolean(Settings.PREF_THEME_DAY_NIGHT, scenario == "theme-custom")
                }
                "appearance-corner-outline" -> {
                    putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL)
                    putBoolean(Settings.PREF_THEME_DAY_NIGHT, false)
                    putString(Settings.PREF_THEME_COLORS, KeyboardTheme.THEME_DARKER)
                    putInt(Settings.PREF_KEY_CORNER_RADIUS, 8)
                    putBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, true)
                    KeyboardIconsSet.needsReload = true
                }
                "waves-autocorrect" -> {
                    putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, true)
                    putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 1f)
                    putBoolean(Settings.PREF_SHOW_NUMBER_ROW, true)
                    putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                    putString(Settings.PREF_TOOLBAR_KEYS, "AUTOCORRECT:true")
                }
                "waves-panels" -> {
                    putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                    putString(Settings.PREF_TOOLBAR_KEYS, "CLIPBOARD:true")
                }
                "waves-inline-emoji" -> putBoolean(Settings.PREF_INLINE_EMOJI_SEARCH, true)
                "inline-emoji-only" -> {
                    putBoolean(Settings.PREF_INLINE_EMOJI_SEARCH, true)
                    putBoolean(Settings.PREF_SUGGEST_EMOJIS, false)
                }
                "waves-rtl-toolbar" -> {
                    putBoolean(Settings.PREF_VARIABLE_TOOLBAR_DIRECTION, true)
                    putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                    putString(Settings.PREF_TOOLBAR_KEYS, "UNDO:true|LEFT:true|RIGHT:true|WORD_LEFT:true|FULL_LEFT:true")
                }
                "waves-nav-tint", "waves-nav-untinted" -> {
                    putBoolean(Settings.PREF_NAVBAR_COLOR, scenario == "waves-nav-tint")
                    putBoolean(Settings.PREF_THEME_DAY_NIGHT, false)
                    putString(Settings.PREF_THEME_COLORS, "waves-nav")
                    putInt(Settings.PREF_USER_MORE_COLORS_PREFIX + "waves-nav", 2)
                    putString(Settings.PREF_USER_ALL_COLORS_PREFIX + "waves-nav", "NAVIGATION_BAR,${Color.MAGENTA}")
                    putBoolean(Settings.PREF_VIBRATE_ON, true)
                    putInt(Settings.PREF_VIBRATION_DURATION_SETTINGS, 25)
                }
                "p1-typing-and-strip" -> {
                    putBoolean(Settings.PREF_AUTO_CORRECTION, true)
                    putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, true)
                    putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, true)
                    putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, false)
                    putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
                    putString(
                        Settings.PREF_PINNED_TOOLBAR_KEYS,
                        "SELECT_WORD:true|UNDO:true|REDO:true|COPY:true|PASTE:true|CUT:true|SELECT_ALL:true|CLIPBOARD:true"
                    )
                }
                "p1-final-wave" -> {
                    putBoolean(Settings.PREF_AUTO_CORRECTION, false)
                    putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, true)
                    putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
                    putString(Settings.PREF_PINNED_TOOLBAR_KEYS, "PASTE:true")
                }
                "p2-usability-wave" -> {
                    putBoolean(Settings.PREF_AUTO_CORRECTION, false)
                    putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                    putString(Settings.PREF_TOOLBAR_KEYS, "LANGUAGE_SWITCH:true|EMOJI:true")
                }
            }
        }
        if (scenario == "longpress-options") writeCustomKeyCodes(preferences,
            EnumMap<ToolbarKey, Pair<Int?, Int?>>(ToolbarKey::class.java).apply {
                put(ToolbarKey.AUTOCORRECT, null to KeyCode.TOGGLE_AUTOCORRECT)
            })
        if (scenario != "emoji-search-bg") {
            for (night in listOf(false, true)) {
                for (landscape in listOf(false, true)) {
                    Settings.getCustomBackgroundFile(this, night, landscape).delete()
                }
            }
            Settings.clearCachedBackgroundImages()
        }
        if (scenario == "emoji-search-bg") {
            preferences.edit(commit = true) {
                putInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_ID,
                    helium314.keyboard.keyboard.emoji.EmojiCategory.Category.RECENTS.ordinal)
            }
        }
        SubtypeSettings.reloadEnabledSubtypes(this)
        RichInputMethodManager.getInstance().refreshSubtypeCaches()
        KeyboardIconsSet.needsReload = true
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
        KeyboardSwitcher.getInstance().switchToSubtype(settingsSubtype.toAdditionalSubtype())
        startActivity(Intent().setComponent(ComponentName("io.github.gplaider.keliboard.imesmoke",
            "io.github.gplaider.keliboard.imesmoke.EditorActivity"))
            .putExtra("plainText", true)
            .putExtra("multilineCaps", scenario == "autocap-multiline")
            .putExtra("allowLearning", scenario == "emoji-search-bg" || scenario == "theme-custom")
            .putExtra("selectionFixture", scenario)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        setResult(RESULT_OK)
        finish()
    }
}
