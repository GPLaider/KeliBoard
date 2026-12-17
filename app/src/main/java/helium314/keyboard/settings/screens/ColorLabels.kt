// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.annotation.StringRes
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType

// Theme files and shared instructions use the enum name. Only localize its display label.
@StringRes
internal fun ColorType.labelRes(): Int = when (this) {
    ColorType.ACTION_KEY_ICON -> R.string.color_label_action_key_icon
    ColorType.ACTION_KEY_BACKGROUND -> R.string.color_label_action_key_background
    ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND -> R.string.color_label_action_key_popup_keys_background
    ColorType.AUTOFILL_BACKGROUND_CHIP -> R.string.color_label_autofill_background_chip
    ColorType.CLIPBOARD_PIN -> R.string.color_label_clipboard_pin
    ColorType.EMOJI_CATEGORY -> R.string.color_label_emoji_category
    ColorType.EMOJI_CATEGORY_SELECTED -> R.string.color_label_emoji_category_selected
    ColorType.EMOJI_KEY_TEXT -> R.string.color_label_emoji_key_text
    ColorType.EMOJI_SEARCH_TEXT -> R.string.color_label_emoji_search_text
    ColorType.EMOJI_SEARCH_BACKGROUND -> R.string.color_label_emoji_search_background
    ColorType.FUNCTIONAL_KEY_TEXT -> R.string.color_label_functional_key_text
    ColorType.FUNCTIONAL_KEY_BACKGROUND -> R.string.select_color_functional_key_background
    ColorType.GESTURE_TRAIL -> R.string.select_color_gesture
    ColorType.GESTURE_PREVIEW -> R.string.color_label_gesture_preview
    ColorType.KEY_BACKGROUND -> R.string.select_color_key_background
    ColorType.KEY_ICON -> R.string.color_label_key_icon
    ColorType.KEY_TEXT -> R.string.select_color_key
    ColorType.KEY_HINT_TEXT -> R.string.select_color_key_hint
    ColorType.KEY_PREVIEW_BACKGROUND -> R.string.color_label_key_preview_background
    ColorType.KEY_PREVIEW_TEXT -> R.string.color_label_key_preview_text
    ColorType.MORE_SUGGESTIONS_HINT -> R.string.color_label_more_suggestions_hint
    ColorType.MORE_SUGGESTIONS_BACKGROUND -> R.string.color_label_more_suggestions_background
    ColorType.MORE_SUGGESTIONS_WORD_BACKGROUND -> R.string.color_label_more_suggestions_word_background
    ColorType.POPUP_KEYS_BACKGROUND -> R.string.color_label_popup_keys_background
    ColorType.POPUP_KEY_TEXT -> R.string.color_label_popup_key_text
    ColorType.POPUP_KEY_ICON -> R.string.color_label_popup_key_icon
    ColorType.NAVIGATION_BAR -> R.string.color_label_navigation_bar
    ColorType.SHIFT_KEY_ICON -> R.string.color_label_shift_key_icon
    ColorType.SPACE_BAR_BACKGROUND -> R.string.select_color_spacebar_background
    ColorType.SPACE_BAR_TEXT -> R.string.select_color_spacebar_text
    ColorType.ONE_HANDED_MODE_BUTTON -> R.string.color_label_one_handed_mode_button
    ColorType.REMOVE_SUGGESTION_ICON -> R.string.color_label_remove_suggestion_icon
    ColorType.STRIP_BACKGROUND -> R.string.color_label_strip_background
    ColorType.CLIPBOARD_SUGGESTION_BACKGROUND -> R.string.color_label_clipboard_suggestion_background
    ColorType.CLIPBOARD_SUGGESTION_ICON -> R.string.color_label_clipboard_suggestion_icon
    ColorType.SUGGESTED_WORD -> R.string.color_label_suggested_word
    ColorType.SUGGESTION_AUTO_CORRECT -> R.string.color_label_suggestion_auto_correct
    ColorType.SUGGESTION_TYPED_WORD -> R.string.color_label_suggestion_typed_word
    ColorType.SUGGESTION_VALID_WORD -> R.string.color_label_suggestion_valid_word
    ColorType.TOOL_BAR_EXPAND_KEY -> R.string.color_label_tool_bar_expand_key
    ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND -> R.string.color_label_tool_bar_expand_key_background
    ColorType.TOOL_BAR_KEY -> R.string.color_label_tool_bar_key
    ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND -> R.string.color_label_tool_bar_key_enabled_background
    ColorType.MAIN_BACKGROUND -> R.string.select_color_background
}
