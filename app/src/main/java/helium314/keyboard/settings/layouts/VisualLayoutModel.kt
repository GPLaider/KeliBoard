// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.layouts

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import kotlinx.serialization.json.JsonElement
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/** Key style as understood by the JSON layout format. */
enum class VisualKeyStyle(val jsonType: String?) {
    AUTO(null),
    NORMAL("normal"),
    FUNCTION("function"),
    SPACE("space"),
    ACTION("action"),
    PLACEHOLDER("placeholder"),
}

/** Visibility of a key on the keyboard board / state. */
enum class VisualVisibilityRule {
    ALWAYS,
    ALPHABET,
    SYMBOLS,
    ALPHABET_AND_SYMBOLS,
    DPAD,
    LANGUAGE_KEY_ENABLED,
    EMOJI_KEY_ENABLED,
    NUMPAD_KEY_ENABLED,
    DPAD_KEY_ENABLED,
}

enum class VisualBoardState { ALPHABET, SYMBOLS, DPAD }

enum class SpecialKeyCategory { MODIFIERS, NAVIGATION, ACTIONS, SYMBOLS_AND_TOOLS }

data class SpecialKeyPreset(
    val id: String,
    val displayLabel: String,
    val category: SpecialKeyCategory,
    val label: String,
    val code: Int = 0,
    val style: VisualKeyStyle = VisualKeyStyle.AUTO,
    val width: Float = 0f,
)

data class VisualKey(
    val id: String,
    val label: String = "",
    val code: Int = 0,
    val shiftedLabel: String = "",
    val popups: List<String> = emptyList(),
    val width: Float = 0f,
    val style: VisualKeyStyle = VisualKeyStyle.AUTO,
    val visibility: VisualVisibilityRule = VisualVisibilityRule.ALWAYS,
    val groupId: Int = 0,
    val labelFlags: Int = 0,
    val rawNode: JsonElement? = null,
    val hasComplexRawNode: Boolean = false,
) {
    /** Returns a copy with the given properties changed and no preserved raw JSON node. */
    fun edited(
        label: String = this.label,
        code: Int = this.code,
        shiftedLabel: String = this.shiftedLabel,
        popups: List<String> = this.popups,
        width: Float = this.width,
        style: VisualKeyStyle = this.style,
        visibility: VisualVisibilityRule = this.visibility,
        groupId: Int = this.groupId,
        labelFlags: Int = this.labelFlags,
    ): VisualKey = copy(
        label = label,
        code = code,
        shiftedLabel = shiftedLabel,
        popups = popups,
        width = width,
        style = style,
        visibility = visibility,
        groupId = groupId,
        labelFlags = labelFlags,
        rawNode = null,
        hasComplexRawNode = false,
    )

    fun isVisibleIn(boardState: VisualBoardState): Boolean = when (visibility) {
        VisualVisibilityRule.ALWAYS -> true
        VisualVisibilityRule.ALPHABET -> boardState == VisualBoardState.ALPHABET
        VisualVisibilityRule.SYMBOLS -> boardState == VisualBoardState.SYMBOLS
        VisualVisibilityRule.ALPHABET_AND_SYMBOLS -> boardState == VisualBoardState.ALPHABET ||
            boardState == VisualBoardState.SYMBOLS
        VisualVisibilityRule.DPAD -> boardState == VisualBoardState.DPAD
        VisualVisibilityRule.LANGUAGE_KEY_ENABLED -> boardState == VisualBoardState.ALPHABET
        VisualVisibilityRule.EMOJI_KEY_ENABLED -> boardState == VisualBoardState.ALPHABET
        VisualVisibilityRule.NUMPAD_KEY_ENABLED -> boardState == VisualBoardState.SYMBOLS
        VisualVisibilityRule.DPAD_KEY_ENABLED -> boardState == VisualBoardState.SYMBOLS
    }

    /** Friendly canvas text for this key (special labels are replaced by glyphs/words). */
    fun displayBadge(shifted: Boolean): String {
        if (style == VisualKeyStyle.PLACEHOLDER || label == "PLACEHOLDER") return "···"
        if (shifted) {
            if (shiftedLabel.isNotBlank()) return shiftedLabel
            if (label.length == 1 && label[0].isLowerCase()) return label.uppercase(Locale.US)
        }
        return when (label) {
            "shift" -> "⇧"
            "delete" -> "⌫"
            "space" -> "␣"
            "action" -> "↵"
            "symbol_alpha" -> "?123"
            "symbol" -> "?123"
            "alpha" -> "ABC"
            "language_switch" -> "🌐"
            "emoji" -> "☺"
            "voice" -> "🎤"
            "clipboard" -> "📋"
            "settings" -> "⚙"
            "numpad" -> "123"
            "dpad" -> "✥"
            "tab" -> "⇥"
            "esc" -> "ESC"
            "ctrl" -> "CTRL"
            "alt" -> "ALT"
            "fn" -> "FN"
            "meta" -> "META"
            "comma" -> ","
            "period" -> "."
            "com" -> ".com"
            "\$\$\$" -> "$"
            "left" -> "←"
            "right" -> "→"
            "up" -> "↑"
            "down" -> "↓"
            "full_left" -> "Home"
            "full_right" -> "End"
            "page_up" -> "PgUp"
            "page_down" -> "PgDn"
            "undo" -> "↶"
            "redo" -> "↷"
            "copy" -> "Copy"
            "cut" -> "Cut"
            "paste" -> "Paste"
            "select_all" -> "All"
            "hide_keyboard" -> "⌄"
            else -> label
        }
    }

    /** Proportional weight used by the layout preview row. */
    fun previewWeight(): Float = when {
        style == VisualKeyStyle.PLACEHOLDER && width == 0f -> 3.0f
        label == "space" && width <= 0f -> 3.6f
        width > 0f -> (width * 10f).coerceIn(0.65f, 4.5f)
        else -> 1.0f
    }
}

data class VisualLayout(
    val rows: List<List<VisualKey>>,
    val sourceWasSimpleText: Boolean = false,
)

val VISUAL_SPECIAL_KEYS: List<SpecialKeyPreset> = listOf(
    // MODIFIERS
    SpecialKeyPreset("ctrl", "Ctrl", SpecialKeyCategory.MODIFIERS, "ctrl"),
    SpecialKeyPreset(
        "ctrl_lock", "Ctrl Lock", SpecialKeyCategory.MODIFIERS, "CTRL🔒",
        code = KeyCode.CTRL_LOCK, style = VisualKeyStyle.FUNCTION,
    ),
    SpecialKeyPreset("alt", "Alt", SpecialKeyCategory.MODIFIERS, "alt"),
    SpecialKeyPreset(
        "alt_lock", "Alt Lock", SpecialKeyCategory.MODIFIERS, "ALT🔒",
        code = KeyCode.ALT_LOCK, style = VisualKeyStyle.FUNCTION,
    ),
    SpecialKeyPreset("esc", "Esc", SpecialKeyCategory.MODIFIERS, "esc", style = VisualKeyStyle.FUNCTION),
    SpecialKeyPreset("tab", "Tab", SpecialKeyCategory.MODIFIERS, "tab", style = VisualKeyStyle.FUNCTION),
    SpecialKeyPreset("fn", "Fn", SpecialKeyCategory.MODIFIERS, "fn"),
    SpecialKeyPreset("meta", "Meta", SpecialKeyCategory.MODIFIERS, "meta"),
    SpecialKeyPreset("shift", "Shift", SpecialKeyCategory.MODIFIERS, "shift", width = 0.15f),

    // NAVIGATION
    SpecialKeyPreset("dpad", "D-pad", SpecialKeyCategory.NAVIGATION, "dpad"),
    SpecialKeyPreset("left", "←", SpecialKeyCategory.NAVIGATION, "left"),
    SpecialKeyPreset("right", "→", SpecialKeyCategory.NAVIGATION, "right"),
    SpecialKeyPreset("up", "↑", SpecialKeyCategory.NAVIGATION, "up"),
    SpecialKeyPreset("down", "↓", SpecialKeyCategory.NAVIGATION, "down"),
    SpecialKeyPreset("full_left", "Home", SpecialKeyCategory.NAVIGATION, "full_left"),
    SpecialKeyPreset("full_right", "End", SpecialKeyCategory.NAVIGATION, "full_right"),
    SpecialKeyPreset("page_up", "PgUp", SpecialKeyCategory.NAVIGATION, "page_up"),
    SpecialKeyPreset("page_down", "PgDn", SpecialKeyCategory.NAVIGATION, "page_down"),

    // ACTIONS
    SpecialKeyPreset("delete", "Delete", SpecialKeyCategory.ACTIONS, "delete", width = 0.15f),
    SpecialKeyPreset("space", "Space", SpecialKeyCategory.ACTIONS, "space"),
    SpecialKeyPreset("action", "Action", SpecialKeyCategory.ACTIONS, "action", width = 0.15f),
    SpecialKeyPreset(
        "symbol_alpha", "?123/ABC", SpecialKeyCategory.ACTIONS, "symbol_alpha",
        width = 0.15f,
    ),
    SpecialKeyPreset("alpha", "ABC", SpecialKeyCategory.ACTIONS, "alpha"),
    SpecialKeyPreset("symbol", "?123", SpecialKeyCategory.ACTIONS, "symbol"),
    SpecialKeyPreset("numpad", "Numpad", SpecialKeyCategory.ACTIONS, "numpad"),
    SpecialKeyPreset(
        "spacer", "Spacer", SpecialKeyCategory.ACTIONS, "",
        style = VisualKeyStyle.PLACEHOLDER,
    ),

    // SYMBOLS_AND_TOOLS
    SpecialKeyPreset("language_switch", "Language", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "language_switch"),
    SpecialKeyPreset("emoji", "Emoji", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "emoji"),
    SpecialKeyPreset("voice", "Voice", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "voice"),
    SpecialKeyPreset("clipboard", "Clipboard", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "clipboard"),
    SpecialKeyPreset("settings", "Settings", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "settings"),
    SpecialKeyPreset("undo", "Undo", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "undo"),
    SpecialKeyPreset("redo", "Redo", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "redo"),
    SpecialKeyPreset("copy", "Copy", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "copy"),
    SpecialKeyPreset("paste", "Paste", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "paste"),
    SpecialKeyPreset("select_all", "Select All", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "select_all"),
    SpecialKeyPreset("comma", "Comma", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "comma"),
    SpecialKeyPreset("period", "Period", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "period"),
    SpecialKeyPreset("com", ".com", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "com"),
    SpecialKeyPreset("hide_keyboard", "Hide", SpecialKeyCategory.SYMBOLS_AND_TOOLS, "hide_keyboard"),
)

private val visualKeyIdCounter = AtomicLong(0)

/** Creates a new unique, stable key ID. */
fun newVisualKeyId(): String = "key_${visualKeyIdCounter.incrementAndGet()}"
