// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.internal.KeySpecParser
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel.rtlLabel
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.PopupSet
import helium314.keyboard.latin.common.Constants.Separators
import java.util.Locale

const val POPUP_KEYS_NUMBER = "number"
const val POPUP_KEYS_LANGUAGE_PRIORITY = "language_priority"
const val POPUP_KEYS_LAYOUT = "layout"
const val POPUP_KEYS_SYMBOLS = "symbols"
const val POPUP_KEYS_LANGUAGE = "language"
const val POPUP_KEYS_LABEL_DEFAULT = POPUP_KEYS_NUMBER + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LANGUAGE_PRIORITY +
        Separators.KV + false + Separators.ENTRY + POPUP_KEYS_LAYOUT + Separators.KV + true + Separators.ENTRY +
        POPUP_KEYS_SYMBOLS + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LANGUAGE + Separators.KV + false
const val POPUP_KEYS_ORDER_DEFAULT = POPUP_KEYS_LANGUAGE_PRIORITY + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_NUMBER +
        Separators.KV + true + Separators.ENTRY + POPUP_KEYS_SYMBOLS + Separators.KV + true + Separators.ENTRY +
        POPUP_KEYS_LAYOUT + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LANGUAGE + Separators.KV + true

private val allPopupKeyTypes = listOf(POPUP_KEYS_NUMBER, POPUP_KEYS_LAYOUT, POPUP_KEYS_SYMBOLS, POPUP_KEYS_LANGUAGE, POPUP_KEYS_LANGUAGE_PRIORITY)
private val defaultPopupKeyOrder = getEnabledPopupKeys(POPUP_KEYS_ORDER_DEFAULT)

fun createPopupKeysArray(popupSet: PopupSet<*>?, params: KeyboardParams, label: String): Array<String>? {
    // often PopupKeys are empty, so we want to avoid unnecessarily creating sets
    val popupKeysDelegate = lazy { mutableSetOf<String>() }
    val popupKeys by popupKeysDelegate
    val types = if (params.mId.element.isAlphabet) params.mPopupKeyOrder else allPopupKeyTypes
    types.forEach { type ->
        when (type) {
            POPUP_KEYS_NUMBER -> popupSet?.numberLabel?.let { popupKeys.add(it) }
            POPUP_KEYS_LAYOUT -> popupSet?.getPopupKeyLabels(params)?.let { popupKeys.addAll(it) }
            POPUP_KEYS_SYMBOLS -> popupSet?.symbol?.let { popupKeys.addAll(it) }
            POPUP_KEYS_LANGUAGE -> params.mLocaleKeyboardInfos.getPopupKeys(label)?.let { langPopups ->
                popupKeys.addAll(langPopups)
                // In More/All popup modes on non-Turkish keyboards, 'ı' uppercases to redundant 'I'
                // and is stripped, hiding dotted capital 'İ' (#1330).
                if (params.mId.element.isAlphabetShifted && label == "i"
                    && "ı" in langPopups && label.uppercase(params.mId.locale) != "İ") {
                    popupKeys.add("İ")
                }
            }
            POPUP_KEYS_LANGUAGE_PRIORITY -> {
                popupKeys.addAll(getSecondaryLocaleUppercaseLabels(params, label))
                params.mLocaleKeyboardInfos.getPriorityPopupKeys(label)?.let { popupKeys.addAll(it) }
            }
        }
    }
    if (!popupKeysDelegate.isInitialized() || popupKeys.isEmpty())
        return null
    // de-DE "+" layouts add dedicated ä, ö, ü and ß keys. Keep their shortcuts, but
    // give numbers and symbols precedence by default, e.g. long-press u for 7 (#2985).
    if (popupKeys.size > 1 && params.mId.locale == Locale.GERMANY && types == defaultPopupKeyOrder
        && params.mId.subtype.mainLayoutName.endsWith("+")) {
        val first = popupKeys.first()
        if (params.mLocaleKeyboardInfos.hasExtraKey(first)) {
            popupKeys.remove(first)
            popupKeys.add(first)
        }
    }
    val fco = popupKeys.firstOrNull { it.startsWith(Key.POPUP_KEYS_FIXED_COLUMN_ORDER) }
    if (fco != null && fco.substringAfter(Key.POPUP_KEYS_FIXED_COLUMN_ORDER).toIntOrNull() != popupKeys.size - 1) {
        val fcoExpected = popupKeys.size - popupKeys.count { it.startsWith("!") && it.endsWith("!") } - 1
        if (fco.substringAfter(Key.POPUP_KEYS_FIXED_COLUMN_ORDER).toIntOrNull() != fcoExpected)
            popupKeys.remove(fco) // maybe rather adjust the number instead of remove?
    }
    if (popupKeys.size > 1 && (label == "(" || label == ")")
        && popupKeys.none { it.startsWith(Key.POPUP_KEYS_AUTO_COLUMN_ORDER) }) { // add fixed column order for that case (typically other variants of brackets / parentheses
        // not really fast, but no other way to add first in a LinkedHashSet
        val tmp = popupKeys.toList()
        popupKeys.clear()
        popupKeys.add("${Key.POPUP_KEYS_FIXED_COLUMN_ORDER}${tmp.size}")
        popupKeys.addAll(tmp)
    }
    // autoColumnOrder should be fine

    val array = popupKeys.toTypedArray()
    for (i in array.indices) {
        array[i] = transformLabel(array[i], params)
    }
    return array
}

fun getPopupKeyLabelFlags(popupSet: PopupSet<*>?, params: KeyboardParams): Map<String, Int> =
    popupSet?.getPopupKeyLabelFlags(params)?.mapKeys { transformLabel(it.key, params) }.orEmpty()

fun getHintLabel(popupSet: PopupSet<*>?, params: KeyboardParams, label: String): String? {
    val hintLabel = getHintText(popupSet, params, label) ?: return null
    if (hintLabel in toolbarKeyStrings.values || hintLabel.isEmpty())
        return null // better show nothing instead of the toolbar key label

    return KeySpecParser.getLabel(transformLabel(hintLabel, params))
        // avoid e.g. !autoColumnOrder! as label
        //  this will avoid having labels on comma and period keys
        ?.takeIf { label -> !label.startsWith("!") || label.count { it == '!' } != 2 } // excluding the special labels
}

fun getHintIcon(popupSet: PopupSet<*>?, params: KeyboardParams, label: String): String? =
    KeySpecParser.getIconName(getHintText(popupSet, params, label))

private fun getHintText(popupSet: PopupSet<*>?, params: KeyboardParams, label: String): String? {
    var hintLabel: String? = null
    for (type in params.mPopupKeyHintOrder) {
        when (type) {
            POPUP_KEYS_NUMBER -> popupSet?.numberLabel?.let { hintLabel = it }
            POPUP_KEYS_LAYOUT -> popupSet?.getPopupKeyLabels(params)?.let { hintLabel = it.firstOrNull() }
            POPUP_KEYS_SYMBOLS -> popupSet?.symbol?.let { hintLabel = it.firstOrNull() }
            POPUP_KEYS_LANGUAGE -> params.mLocaleKeyboardInfos.getPopupKeys(label)?.let { hintLabel = it.firstOrNull() }
            POPUP_KEYS_LANGUAGE_PRIORITY -> {
                hintLabel = getSecondaryLocaleUppercaseLabels(params, label).firstOrNull()
                    ?: params.mLocaleKeyboardInfos.getPriorityPopupKeys(label)?.firstOrNull()
            }
        }
        if (hintLabel != null) return hintLabel
    }
    return null
}

/** True when popup and hint orders are the same full set of enabled popup key types. */
fun isAlignedPopupOrder(params: KeyboardParams): Boolean =
    params.mPopupKeyOrder == params.mPopupKeyHintOrder &&
        params.mPopupKeyOrder.size == allPopupKeyTypes.size &&
        params.mPopupKeyOrder.containsAll(allPopupKeyTypes)

fun isLetterKeyLabel(text: String?): Boolean {
    if (text.isNullOrBlank()) return false
    var hasLetter = false
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        i += Character.charCount(cp)
        when {
            Character.isLetter(cp) -> hasLetter = true
            Character.getType(cp) == Character.NON_SPACING_MARK.toInt() ||
                Character.getType(cp) == Character.COMBINING_SPACING_MARK.toInt() ||
                Character.getType(cp) == Character.ENCLOSING_MARK.toInt() -> Unit
            cp == 0x200C || cp == 0x200D || cp == 0x200E || cp == 0x200F -> Unit
            else -> return false
        }
    }
    return hasLetter
}

private fun getSecondaryLocaleUppercaseLabels(params: KeyboardParams, label: String): List<String> {
    if (!params.mId.element.isAlphabetShifted || label.codePointCount(0, label.length) != 1) return emptyList()
    val primaryUppercase = label.uppercase(params.mId.locale)
    return params.mSecondaryLocales.map { label.uppercase(it) }.distinct().filter { it != primaryUppercase }
}

private fun transformLabel(label: String, params: KeyboardParams): String =
    if (label.startsWith("$$$")) { // currency keys, todo: handling is similar to textKeyData, could it be merged?
        if (label == "$$$") {
            if (params.mId.isPasswordInput) "$"
            else params.mLocaleKeyboardInfos.currencyKey.first
        } else {
            val index = label.substringAfter("$$$").toIntOrNull()
            if (index != null && index in 1..5)
                params.mLocaleKeyboardInfos.currencyKey.second[index - 1]
            else label
        }
    } else if (params.mId.subtype.isRtlSubtype) {
        label.rtlLabel(params)
    } else label

/** returns a list of enabled popup keys */
fun getEnabledPopupKeys(string: String): List<String> {
    return string.split(Separators.ENTRY).mapNotNull {
        val split = it.split(Separators.KV)
        if (split.last() == "true") split.first() else null
    }
}

// keep old label / icon, or switch to first found label or icon
// this is not really correct because it does not respect hint label order (fixing that is a little more effort)
fun findPopupHintLabelOrIcon(popupKeys: Array<PopupKeySpec>?, oldHintLabel: String?, oldHintIconName: String?): Pair<String?, String?> {
    if (popupKeys == null || (oldHintLabel == null && oldHintIconName == null)) return null to null
    if (oldHintLabel != null && popupKeys.any { it.mLabel == oldHintLabel }) return oldHintLabel to null
    if (oldHintIconName != null && popupKeys.any { it.mIconName == oldHintIconName }) return null to oldHintIconName
    val first = popupKeys.firstOrNull { it.mLabel != null || it.mIconName != null }
    return first?.mLabel to first?.mIconName
}
