// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowProximityInfo
import helium314.keyboard.keyboard.*
import helium314.keyboard.keyboard.internal.*
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.settings.*
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.ScriptUtils.script
import helium314.keyboard.latin.utils.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

private val combiningMarkTypes = setOf(
    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(),
)
private val textJoiners = setOf(0x200C, 0x200D, 0x200E, 0x200F)

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class LongPressCatalogTest {
    private val context = Robolectric.setupService(LatinIME::class.java)
    private val prefs get() = context.prefs()
    private val defaultOrders = PopupOrderPair(Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER)
    private val presets = listOf("numbers-first" to NUMBERS_SYMBOLS_FIRST_ORDERS, "language-first" to LANGUAGE_FIRST_ORDERS)

    private data class Popup(val output: String, val label: String?) {
        val display: String get() = label ?: output
        fun describe() = if (label != null && label != output) "$output(label=$label)" else output
    }
    private data class LetterKey(
        val label: String, val code: Int, val hint: String?, val popups: List<Popup>, val first: Popup?, val hasPopupKeys: Boolean,
    )

    @Test fun allBuiltInSubtypesPreviewAndAlignedPresetBaseline() {
        val subtypes = getResourceSubtypes(context.resources)
        assertTrue(subtypes.isNotEmpty(), "No built-in subtypes found")
        for (resourceSubtype in subtypes) {
            val subtype = resourceSubtype.toSettingsSubtype()
            val tag = subtypeTag(subtype)
            val defaultKeys = plainLetterKeys(buildKeyboard(subtype, defaultOrders))
            for ((modeName, orders) in presets) {
                val ctx = "$tag [$modeName]"
                val keys = plainLetterKeys(buildKeyboard(subtype, orders))
                assertTrue(keys.size == defaultKeys.size, "$ctx letter key count changed: default=${defaultKeys.size} actual=${keys.size}")
                keys.zip(defaultKeys).forEach { (actual, base) ->
                    val keyCtx = "$ctx key=${actual.label}"
                    assertTrue(actual.label == base.label && actual.code == base.code, "$keyCtx drifted from default ${base.label}/${base.code}")
                    val lost = base.popups.toSet() - actual.popups.toSet()
                    assertTrue(lost.isEmpty(), "$keyCtx lost printable popups: ${lost.joinToString { it.describe() }}")
                    if (actual.hint != null) assertTrue(isExternalText(actual.hint), "$keyCtx non-external hint=${actual.hint}")
                    val first = actual.first
                    if (first != null) {
                        assertTrue(actual.hint != null, "$keyCtx missing hint for first popup ${first.describe()}")
                        assertTrue(actual.hint == first.output || actual.hint == first.display, "$keyCtx hint=${actual.hint} != first ${first.describe()}")
                    } else if (actual.hint != null && !actual.hasPopupKeys) fail("$keyCtx has hint=${actual.hint} without popup")
                }
                val before = prefs.all.toMap()
                val result = buildLongPressPreview(context, subtype, orders.popupOrder, orders.hintOrder)
                assertTrue(before == prefs.all.toMap(), "$ctx preview mutated preferences")
                val preview = when (result) {
                    is LongPressPreviewResult.Success -> result.keys
                    LongPressPreviewResult.Unavailable -> fail("$ctx preview unavailable")
                }
                val candidates = keys.filter { it.first != null }
                assertTrue(
                    preview.isNotEmpty() == candidates.isNotEmpty(),
                    "$ctx preview presence mismatch: preview=${preview.map { it.label }} candidates=${candidates.map { it.label }}",
                )
                assertTrue(preview.size <= 5, "$ctx too many preview keys: ${preview.map { it.label }}")
                assertTrue(preview.map { it.label }.distinct().size == preview.size, "$ctx duplicate preview keys: ${preview.map { it.label }}")
                val byLabel = candidates.groupBy { it.label }
                for (previewKey in preview) {
                    val previewCtx = "$ctx preview=${previewKey.label}"
                    assertTrue(isExternalText(previewKey.label), "$previewCtx non-external label")
                    assertTrue(isExternalText(previewKey.holdResult), "$previewCtx non-external holdResult=${previewKey.holdResult}")
                    if (previewKey.cornerHint != null) assertTrue(isExternalText(previewKey.cornerHint), "$previewCtx bad hint=${previewKey.cornerHint}")
                    if (previewKey.holdDisplay != null) assertTrue(isExternalText(previewKey.holdDisplay), "$previewCtx bad display=${previewKey.holdDisplay}")
                    val matches = byLabel[previewKey.label].orEmpty()
                    assertTrue(matches.isNotEmpty(), "$previewCtx is not an eligible letter candidate")
                    val matched = matches.any { candidate ->
                        val first = candidate.first ?: return@any false
                        candidate.hint == previewKey.cornerHint && first.output == previewKey.holdResult &&
                            first.label?.takeIf { it != first.output } == previewKey.holdDisplay
                    }
                    assertTrue(
                        matched,
                        "$previewCtx mismatch: preview=(hint=${previewKey.cornerHint}, hold=${previewKey.holdResult}, display=${previewKey.holdDisplay}) " +
                            "actual=${matches.joinToString("; ") { "${it.hint}/${it.first?.describe()}/${it.first?.display}" }}",
                    )
                }
            }
        }
    }
    private fun subtypeTag(subtype: SettingsSubtype): String =
        "${subtype.locale.toLanguageTag()}/${subtype.mainLayoutName() ?: "?"}" +
            subtype.extraValues.takeIf { it.isNotBlank() }?.let { " [${it.take(48)}]" }.orEmpty()
    private fun buildKeyboard(subtype: SettingsSubtype, orders: PopupOrderPair): Keyboard {
        val transient = subtype.withPopupOrders(orders.popupOrder, orders.hintOrder)
        val layoutParams = KeyboardLayoutSet.Params().apply {
            editorInfo = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
            this.subtype = RichInputMethodSubtype.get(transient.toAdditionalSubtype())
            mode = KeyboardMode.TEXT
            val metrics = context.resources.displayMetrics
            keyboardWidth = metrics.widthPixels.takeIf { it > 0 } ?: 500
            val defaultHeight = context.resources.getDimensionPixelSize(helium314.keyboard.latin.R.dimen.config_default_keyboard_height)
            keyboardHeight = defaultHeight.takeIf { it > 0 } ?: 300
            numberRowEnabled = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW, Defaults.PREF_SHOW_NUMBER_ROW)
            numberRowInSymbols = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS, Defaults.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS)
            dpadKeyEnabled = prefs.getBoolean(Settings.PREF_SHOW_DPAD_KEY, Defaults.PREF_SHOW_DPAD_KEY)
            numpadKeyEnabled = prefs.getBoolean(Settings.PREF_SHOW_NUMPAD_KEY, Defaults.PREF_SHOW_NUMPAD_KEY)
            isSplitLayoutEnabled = false
            script = transient.locale.script()
        }
        return KeyboardBuilder(context, KeyboardParams(UniqueKeysCache.NO_CACHE))
            .load(KeyboardId(KeyboardElement.ALPHABET, layoutParams)).build()
    }
    private fun plainLetterKeys(keyboard: Keyboard): List<LetterKey> =
        keyboard.sortedKeys.mapNotNull { key ->
            if (key.iconName != null) return@mapNotNull null
            val label = key.label?.takeIf(::isLetterText) ?: return@mapNotNull null
            if (key.code < 0 && key.code != KeyCode.MULTIPLE_CODE_POINTS) return@mapNotNull null
            val parsed = key.popupKeys.orEmpty().map(::toPopup)
            LetterKey(label, key.code, key.hintLabel, parsed.filterNotNull(), parsed.firstOrNull(), key.popupKeys?.isNotEmpty() == true)
        }
    private fun toPopup(spec: PopupKeySpec): Popup? {
        if (spec.mIconName != null) return null
        if (spec.mCode < 0 && spec.mCode != KeyCode.MULTIPLE_CODE_POINTS) return null
        val output = (when {
            !spec.mOutputText.isNullOrBlank() -> spec.mOutputText
            spec.mCode == KeyCode.MULTIPLE_CODE_POINTS -> spec.mLabel
            spec.mCode > 0 -> String(Character.toChars(spec.mCode))
            else -> null
        }).takeIf(::isPrintableText) ?: return null
        return Popup(output, spec.mLabel?.takeIf(::isExternalText))
    }
    private fun isPrintableText(text: String?): Boolean =
        text != null && isExternalText(text) && text.codePoints().anyMatch { !Character.isISOControl(it) }

    private fun isExternalText(text: String?): Boolean {
        if (text.isNullOrBlank() || text in toolbarKeyStrings.values) return false
        if (text.startsWith("$$$") || text.startsWith("!icon/") || text.startsWith("!code/")) return false
        if (text.startsWith("!") && text.length > 1) return false
        return !text.contains(Key.POPUP_KEYS_FIXED_COLUMN_ORDER) && !text.contains(Key.POPUP_KEYS_AUTO_COLUMN_ORDER)
    }

    private fun isLetterText(text: String): Boolean {
        val codePoints = text.codePoints().toArray()
        return codePoints.isNotEmpty() && codePoints.any(Character::isLetter) && codePoints.all { cp ->
            Character.isLetter(cp) || Character.getType(cp) in combiningMarkTypes || cp in textJoiners
        }
    }
}
