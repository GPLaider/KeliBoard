// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardMode
import helium314.keyboard.keyboard.internal.KeyboardBuilder
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.UniqueKeysCache
import helium314.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.POPUP_KEYS_LANGUAGE
import helium314.keyboard.latin.utils.POPUP_KEYS_LANGUAGE_PRIORITY
import helium314.keyboard.latin.utils.POPUP_KEYS_LAYOUT
import helium314.keyboard.latin.utils.POPUP_KEYS_NUMBER
import helium314.keyboard.latin.utils.POPUP_KEYS_SYMBOLS
import helium314.keyboard.latin.utils.ScriptUtils.script
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.isLetterKeyLabel
import helium314.keyboard.latin.utils.prefs
import java.util.Locale

/** A pair of serialized popup order and hint order strings. */
data class PopupOrderPair(val popupOrder: String, val hintOrder: String)

private fun serializeEnabledPopupOrder(keys: List<String>): String =
    keys.joinToString(Separators.ENTRY) { it + Separators.KV + true }

/** Number row, Symbols, Language priority, Layout, Language. */
internal val POPUP_ORDER_NUMBERS_SYMBOLS_FIRST: String = serializeEnabledPopupOrder(
    listOf(
        POPUP_KEYS_NUMBER,
        POPUP_KEYS_SYMBOLS,
        POPUP_KEYS_LANGUAGE_PRIORITY,
        POPUP_KEYS_LAYOUT,
        POPUP_KEYS_LANGUAGE,
    )
)

/**
 * Language priority, Number row, Layout, Symbols, Language.
 * Localized characters stay first. Keeping number before layout preserves number hints when
 * the first row has layout popups, for example Greek. Layout before symbols prioritizes
 * layout-supplied alternatives. Deliberately distinct from the legacy default order: the
 * parser's #2985 German "qwertz+" workaround only applies when the order equals that legacy
 * default, so an explicit language-first choice must not reuse it.
 */
internal val POPUP_ORDER_LANGUAGE_FIRST: String = serializeEnabledPopupOrder(
    listOf(
        POPUP_KEYS_LANGUAGE_PRIORITY,
        POPUP_KEYS_NUMBER,
        POPUP_KEYS_LAYOUT,
        POPUP_KEYS_SYMBOLS,
        POPUP_KEYS_LANGUAGE,
    )
)

val NUMBERS_SYMBOLS_FIRST_ORDERS = PopupOrderPair(
    POPUP_ORDER_NUMBERS_SYMBOLS_FIRST,
    POPUP_ORDER_NUMBERS_SYMBOLS_FIRST,
)

val LANGUAGE_FIRST_ORDERS = PopupOrderPair(
    POPUP_ORDER_LANGUAGE_FIRST,
    POPUP_ORDER_LANGUAGE_FIRST,
)

enum class PopupOrderChoice {
    DEFAULT,
    NUMBERS_AND_SYMBOLS_FIRST,
    LANGUAGE_CHARACTERS_FIRST,
    CUSTOM,
}

/**
 * Resolved popup/hint orders for either global preferences or a specific layout subtype.
 * [popupOverride]/[hintOverride] are the values actually stored at this scope (null = inherit/use default).
 */
data class PopupOrderState(
    val popupOrder: String,
    val hintOrder: String,
    val popupOverride: String?,
    val hintOverride: String?,
    val choice: PopupOrderChoice,
) {
    val hasOverride: Boolean get() = popupOverride != null || hintOverride != null
    val usesGlobal: Boolean get() = !hasOverride
    val isPartialOverride: Boolean get() = popupOverride != null != (hintOverride != null)
}

data class PopupOrderEntry(val key: String, val enabled: Boolean)

fun parsePopupOrder(value: String): List<PopupOrderEntry> =
    value.split(Separators.ENTRY).mapNotNull { entry ->
        if (entry.isBlank()) return@mapNotNull null
        val split = entry.split(Separators.KV)
        if (split.size < 2) return@mapNotNull null
        val enabled = split.last().toBooleanStrictOrNull() ?: return@mapNotNull null
        PopupOrderEntry(split.first(), enabled)
    }

fun serializePopupOrder(entries: List<PopupOrderEntry>): String =
    entries.joinToString(Separators.ENTRY) { it.key + Separators.KV + it.enabled }

internal fun classifyPopupOrderChoice(popupOrder: String, hintOrder: String): PopupOrderChoice = when {
    popupOrder == NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder &&
        hintOrder == NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder -> PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST
    popupOrder == LANGUAGE_FIRST_ORDERS.popupOrder &&
        hintOrder == LANGUAGE_FIRST_ORDERS.hintOrder -> PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST
    popupOrder == Defaults.PREF_POPUP_KEYS_ORDER &&
        hintOrder == Defaults.PREF_POPUP_KEYS_HINT_ORDER -> PopupOrderChoice.DEFAULT
    else -> PopupOrderChoice.CUSTOM
}

internal fun resolvePopupOrderState(
    popupOverride: String?,
    hintOverride: String?,
    fallbackPopupOrder: String,
    fallbackHintOrder: String,
): PopupOrderState {
    val popupOrder = popupOverride ?: fallbackPopupOrder
    val hintOrder = hintOverride ?: fallbackHintOrder
    return PopupOrderState(
        popupOrder = popupOrder,
        hintOrder = hintOrder,
        popupOverride = popupOverride,
        hintOverride = hintOverride,
        choice = classifyPopupOrderChoice(popupOrder, hintOrder),
    )
}

fun resolveGlobalPopupOrderState(prefs: SharedPreferences): PopupOrderState {
    val popupOverride = prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null)
    val hintOverride = prefs.getString(Settings.PREF_POPUP_KEYS_HINT_ORDER, null)
    return resolvePopupOrderState(
        popupOverride = popupOverride,
        hintOverride = hintOverride,
        fallbackPopupOrder = Defaults.PREF_POPUP_KEYS_ORDER,
        fallbackHintOrder = Defaults.PREF_POPUP_KEYS_HINT_ORDER,
    )
}

internal fun resolveLayoutPopupOrderState(subtype: SettingsSubtype, prefs: SharedPreferences): PopupOrderState {
    val global = resolveGlobalPopupOrderState(prefs)
    return resolveLayoutPopupOrderState(subtype, global)
}

fun resolveLayoutPopupOrderState(subtype: SettingsSubtype, global: PopupOrderState): PopupOrderState =
    resolvePopupOrderState(
        popupOverride = subtype.getExtraValueOf(ExtraValue.POPUP_ORDER),
        hintOverride = subtype.getExtraValueOf(ExtraValue.HINT_ORDER),
        fallbackPopupOrder = global.popupOrder,
        fallbackHintOrder = global.hintOrder,
    )

/** Applies both global values in a single preferences transaction. Returns false when nothing changed. */
fun applyGlobalPopupOrders(
    prefs: SharedPreferences,
    popupOrder: String?,
    hintOrder: String?,
): Boolean {
    val currentPopup = prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null)
    val currentHint = prefs.getString(Settings.PREF_POPUP_KEYS_HINT_ORDER, null)
    if (currentPopup == popupOrder && currentHint == hintOrder) return false
    prefs.edit {
        if (popupOrder == null) remove(Settings.PREF_POPUP_KEYS_ORDER)
        else putString(Settings.PREF_POPUP_KEYS_ORDER, popupOrder)
        if (hintOrder == null) remove(Settings.PREF_POPUP_KEYS_HINT_ORDER)
        else putString(Settings.PREF_POPUP_KEYS_HINT_ORDER, hintOrder)
    }
    return true
}

/** Replaces or removes both popup order overrides in a single subtype object. Other extras are preserved. */
fun SettingsSubtype.withPopupOrders(popupOrder: String?, hintOrder: String?): SettingsSubtype {
    var subtype = without(ExtraValue.POPUP_ORDER).without(ExtraValue.HINT_ORDER)
    if (popupOrder != null) subtype = subtype.with(ExtraValue.POPUP_ORDER, popupOrder)
    if (hintOrder != null) subtype = subtype.with(ExtraValue.HINT_ORDER, hintOrder)
    return subtype
}

/** Whether the saved current keyboard subtype has a layout-specific popup order or hint order override. */
fun currentKeyboardHasPopupOverride(prefs: SharedPreferences): Boolean {
    val selected = prefs.getString(Settings.PREF_SELECTED_SUBTYPE, Defaults.PREF_SELECTED_SUBTYPE)
    if (selected.isNullOrBlank()) return false
    val subtype = try { selected.toSettingsSubtype() } catch (_: Exception) { return false }
    return subtype.getExtraValueOf(ExtraValue.POPUP_ORDER) != null ||
        subtype.getExtraValueOf(ExtraValue.HINT_ORDER) != null
}

/** Base subtype used for the global preview: the current keyboard layout, falling back gracefully. */
fun currentPreviewSubtype(prefs: SharedPreferences): SettingsSubtype {
    val selected = prefs.getString(Settings.PREF_SELECTED_SUBTYPE, Defaults.PREF_SELECTED_SUBTYPE)
    if (!selected.isNullOrBlank()) {
        try {
            selected.toSettingsSubtype().takeIf { it.locale.language.isNotEmpty() }?.let { return it }
        } catch (_: Exception) { }
    }
    val enabled = SubtypeSettings.getEnabledSubtypes(true).firstOrNull()
    if (enabled != null) return enabled.toSettingsSubtype()
    return SubtypeSettings.getResourceSubtypesForLocale(Locale.US).firstOrNull()?.toSettingsSubtype()
        ?: SettingsSubtype.fallbackSubtype
}

data class LongPressPreviewKey(
    /** Main key label. */
    val label: String,
    /** Corner hint currently shown on the key, if any. */
    val cornerHint: String?,
    /** Text inserted when holding the key and lifting without sliding. */
    val holdResult: String?,
    /** Display label for [holdResult] when different (e.g. marks shown with a dotted circle). */
    val holdDisplay: String? = null,
)

sealed class LongPressPreviewResult {
    data class Success(val keys: List<LongPressPreviewKey>) : LongPressPreviewResult()
    data object Unavailable : LongPressPreviewResult()
}

private const val MAX_PREVIEW_KEYS = 5

/**
 * Builds a compact preview using the real layout parser and the given candidate orders.
 * Does not write preferences, change the active keyboard or use the live keyboard cache.
 */
fun buildLongPressPreview(
    context: Context,
    baseSubtype: SettingsSubtype,
    popupOrder: String,
    hintOrder: String,
): LongPressPreviewResult = try {
    if (Settings.getValues() == null) Settings.getInstance().loadSettings(context)
    val keys = KeyboardLayoutSet.withKeyboardBuildLock {
        val transientSubtype = baseSubtype.withPopupOrders(popupOrder, hintOrder)
        val rawSubtype = transientSubtype.toAdditionalSubtype()
        val prefs = context.prefs()
        val layoutParams = KeyboardLayoutSet.Params()
        layoutParams.editorInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        layoutParams.subtype = RichInputMethodSubtype.get(rawSubtype)
        layoutParams.mode = KeyboardMode.TEXT
        val metrics = context.resources.displayMetrics
        layoutParams.keyboardWidth = metrics.widthPixels.takeIf { it > 0 } ?: 500
        val defaultHeight = context.resources.getDimensionPixelSize(
            helium314.keyboard.latin.R.dimen.config_default_keyboard_height
        )
        layoutParams.keyboardHeight = defaultHeight.takeIf { it > 0 } ?: 300
        layoutParams.numberRowEnabled = prefs.getBoolean(
            Settings.PREF_SHOW_NUMBER_ROW, Defaults.PREF_SHOW_NUMBER_ROW
        )
        layoutParams.numberRowInSymbols = prefs.getBoolean(
            Settings.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS, Defaults.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS
        )
        layoutParams.dpadKeyEnabled = prefs.getBoolean(
            Settings.PREF_SHOW_DPAD_KEY, Defaults.PREF_SHOW_DPAD_KEY
        )
        layoutParams.numpadKeyEnabled = prefs.getBoolean(
            Settings.PREF_SHOW_NUMPAD_KEY, Defaults.PREF_SHOW_NUMPAD_KEY
        )
        layoutParams.isSplitLayoutEnabled = false
        layoutParams.script = transientSubtype.locale.script()
        val id = KeyboardId(KeyboardElement.ALPHABET, layoutParams)
        val keyboardParams = KeyboardParams(UniqueKeysCache.NO_CACHE)
        val keyboard = KeyboardBuilder(context, keyboardParams)
            .load(id)
            .build()
        extractPreviewKeys(keyboard, keyboardParams.mLocaleKeyboardInfos, keyboardParams.mPopupKeyOrder)
    }
    LongPressPreviewResult.Success(keys)
} catch (_: Exception) {
    LongPressPreviewResult.Unavailable
}

private data class PreviewCandidate(
    val score: Int,
    val key: LongPressPreviewKey,
    val order: Int,
)

private fun extractPreviewKeys(
    keyboard: Keyboard,
    localeInfos: LocaleKeyboardInfos,
    popupOrder: List<String>,
): List<LongPressPreviewKey> {
    val priorityEnabled = POPUP_KEYS_LANGUAGE_PRIORITY in popupOrder
    val candidates = keyboard.sortedKeys.mapIndexedNotNull { index, key ->
        extractPreviewCandidate(key, index, localeInfos, priorityEnabled)
    }
    return candidates
        .sortedWith(compareByDescending<PreviewCandidate> { it.score }.thenBy { it.order })
        .distinctBy { it.key.label }
        .take(MAX_PREVIEW_KEYS)
        .map { it.key }
}

private fun extractPreviewCandidate(
    key: Key,
    order: Int,
    localeInfos: LocaleKeyboardInfos,
    priorityEnabled: Boolean,
): PreviewCandidate? {
    if (key.iconName != null) return null
    val label = key.label?.takeIf(::isMeaningfulText) ?: return null
    if (!isLetterKeyLabel(label)) return null
    if (key.code < 0 && key.code != KeyCode.MULTIPLE_CODE_POINTS) return null
    val popups = meaningfulPopups(key.popupKeys)
    if (popups.isEmpty()) return null
    val hint = if (key.isHintLabelDisabled) null else key.hintLabel?.takeIf(::isMeaningfulText)
    val hold = popups.first()
    val distinctOutputs = popups.map { it.first }.distinct()
    val hasLetterAlternative = distinctOutputs.any { it != label && isLetterKeyLabel(it) }
    val hasNonLetterAlternative = distinctOutputs.any { it != label && !isLetterKeyLabel(it) }
    val hasLocalPriority = priorityEnabled && hasLocalePriorityVariant(localeInfos, label, popups)
    val score = when {
        hasLocalPriority && hasNonLetterAlternative -> 5
        hasLocalPriority -> 4
        hasLetterAlternative && hasNonLetterAlternative -> 3
        distinctOutputs.size >= 2 -> 2
        else -> 1
    }
    val previewKey = LongPressPreviewKey(
        label = label,
        cornerHint = hint,
        holdResult = hold.first,
        holdDisplay = hold.second?.takeIf { it != hold.first },
    )
    return PreviewCandidate(score, previewKey, order)
}

private fun hasLocalePriorityVariant(
    localeInfos: LocaleKeyboardInfos,
    label: String,
    popups: List<Pair<String, String?>>,
): Boolean = localeInfos.getPriorityPopupKeys(label)?.any { raw ->
    val display = raw.substringBefore('|')
    isMeaningfulText(display) && display != label &&
        popups.any { it.first == display || it.second == display }
} == true

private fun meaningfulPopups(popupKeys: Array<PopupKeySpec>?): List<Pair<String, String?>> {
    if (popupKeys == null || popupKeys.isEmpty()) return emptyList()
    val first = meaningfulPopup(popupKeys[0]) ?: return emptyList()
    return buildList {
        add(first)
        for (i in 1 until popupKeys.size) meaningfulPopup(popupKeys[i])?.let(::add)
    }.distinctBy { it.first }
}

private fun meaningfulPopup(spec: PopupKeySpec): Pair<String, String?>? {
    if (spec.mIconName != null) return null
    if (spec.mCode <= 0 && spec.mCode != KeyCode.MULTIPLE_CODE_POINTS) return null
    val output = when {
        !spec.mOutputText.isNullOrBlank() -> spec.mOutputText
        spec.mCode == KeyCode.MULTIPLE_CODE_POINTS -> spec.mLabel
        spec.mCode > 0 -> String(Character.toChars(spec.mCode))
        else -> null
    }?.takeIf(::isMeaningfulText) ?: return null
    val label = spec.mLabel?.takeIf(::isMeaningfulText)
    return output to label
}

private fun isMeaningfulText(text: String): Boolean {
    if (text.isBlank()) return false
    if (text.startsWith("$$$")) return false
    if (text.startsWith("!icon/") || text.startsWith("!code/")) return false
    if (text.startsWith("!fixedColumnOrder!") || text.startsWith("!autoColumnOrder!")) return false
    if (text.startsWith("!") && text.length > 1) return false
    if (text.contains(Key.POPUP_KEYS_FIXED_COLUMN_ORDER) || text.contains(Key.POPUP_KEYS_AUTO_COLUMN_ORDER)) return false
    return true
}
