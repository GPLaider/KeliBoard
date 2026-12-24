// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodSubtype
import com.android.inputmethod.keyboard.ProximityInfo
import helium314.keyboard.event.HangulCombiner
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Key.KeyParams
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.KeySpecParser.KeySpecParserError
import helium314.keyboard.keyboard.internal.KeyboardBuilder
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.TouchPositionCorrection
import helium314.keyboard.keyboard.internal.UniqueKeysCache
import helium314.keyboard.keyboard.internal.keyboard_parser.LayoutParser
import helium314.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.POPUP_KEYS_LAYOUT
import helium314.keyboard.latin.utils.POPUP_KEYS_ORDER_DEFAULT
import helium314.keyboard.latin.utils.getEnabledPopupKeys
import helium314.keyboard.latin.utils.SubtypeLocaleUtils
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getResourceSubtypes
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowInputMethodManager2::class,
    ShadowProximityInfo::class,
])
class ParserTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)
    private val params = KeyboardParams()

    init {
        ShadowLog.setupLogging()
        ShadowLog.stream = System.out
        params.mId = KeyboardLayoutSet.getFakeKeyboardId(KeyboardElement.ALPHABET)
        params.mPopupKeyOrder.add(POPUP_KEYS_LAYOUT)
        params.mPopupKeyHintOrder.add(POPUP_KEYS_LAYOUT)
        LocaleKeyboardInfos.addLocaleKeyTextsToParams(latinIME, params, LocaleKeyboardInfos.POPUP_KEYS_NORMAL)
    }

    @Test fun explicitOutputKeysUseTheirOutputForLanguageHints() {
        params.mPopupKeyOrder.addAll(getEnabledPopupKeys(POPUP_KEYS_ORDER_DEFAULT))
        params.mPopupKeyHintOrder.addAll(getEnabledPopupKeys(POPUP_KEYS_ORDER_DEFAULT))
        val key = LayoutParser.parseJsonString("""[[{ "label": "label|a" }]]""")
            .single().single().compute(params)!!.toKeyParams(params)
        assertTrue(key.mPopupKeys.orEmpty().isNotEmpty())
        assertEquals("à", key.mHintLabel)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2957
    @Test fun azerbaijaniDefaultLayoutIncludesItsAlphabetAndCasePairs() {
        val subtype = SubtypeSettings.getResourceSubtypesForLocale(Locale.forLanguageTag("az-AZ")).first()
        val (lower, _) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
        val lowerCodes = lower.sortedKeys.map { it.code }.toSet()
        for (letter in "\u00fc\u00f6\u011f\u0131\u0259\u00e7\u015f")
            assertTrue(letter.code in lowerCodes, "Missing Azerbaijani primary key: $letter")
        val (upper, _) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET_MANUAL_SHIFTED)
        val upperCodes = upper.sortedKeys.map { it.code }.toSet()
        for (letter in "\u00dc\u00d6\u011eI\u0130\u018f\u00c7\u015e")
            assertTrue(letter.code in upperCodes, "Missing Azerbaijani uppercase key: $letter")
        assertTrue(lower.sortedKeys.all { it.width > 0 && it.x >= 0 && it.x + it.width <= lower.mOccupiedWidth + 1 })
    }

    @Test fun azerbaijaniCurrencyKeyUsesManat() {
        assertEquals("\u20bc", LocaleKeyboardInfos(null, Locale.forLanguageTag("az-AZ")).currencyKey.first)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2867
    @Test fun allPopupVariantsIncludePinyinTonesInBothCases() {
        val selected = SettingsSubtype(Locale.US, "").withLayout(LayoutType.MAIN, "qwerty")
            .with(Constants.Subtype.ExtraValue.MORE_POPUPS, LocaleKeyboardInfos.POPUP_KEYS_ALL)
        val subtype = selected.toAdditionalSubtype()
        val preferences = latinIME.prefs()
        val original = preferences.getString(Settings.PREF_SELECTED_SUBTYPE, "")
        val originalAdditional = preferences.getString(Settings.PREF_ADDITIONAL_SUBTYPES, "")
        preferences.edit().putString(Settings.PREF_SELECTED_SUBTYPE, selected.toPref())
            .putString(Settings.PREF_ADDITIONAL_SUBTYPES, selected.toPref()).commit()
        Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        try {
            val expected = mapOf('a' to listOf("ǎ"), 'e' to listOf("ê̄", "ế", "ê̌", "ề"),
                'i' to listOf("ǐ"), 'o' to listOf("ǒ"), 'u' to listOf("ǘ", "ǚ", "ǖ", "ǜ", "ǔ"))
            for (upper in listOf(false, true)) {
                val (keyboard, _) = buildKeyboard(EditorInfo(), subtype,
                    if (upper) KeyboardElement.ALPHABET_MANUAL_SHIFTED else KeyboardElement.ALPHABET)
                for ((letter, variants) in expected) {
                    val key = keyboard.sortedKeys.first { it.code == (if (upper) letter.uppercaseChar() else letter).code }
                    val outputs = key.popupKeys.orEmpty().map { it.mOutputText ?: String(Character.toChars(it.mCode)) }
                    for (variant in variants)
                        assertTrue((if (upper) variant.uppercase(Locale.US) else variant) in outputs, "Missing Pinyin popup $variant, uppercase=$upper")
                }
            }
        } finally {
            preferences.edit().putString(Settings.PREF_SELECTED_SUBTYPE, original)
                .putString(Settings.PREF_ADDITIONAL_SUBTYPES, originalAdditional).commit()
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        }
    }

    @Test fun localePopupCacheKeepsDifferentRequestedModesSeparate() {
        LocaleKeyboardInfos.addLocaleKeyTextsToParams(latinIME, params, LocaleKeyboardInfos.POPUP_KEYS_NORMAL)
        val normal = params.mLocaleKeyboardInfos
        LocaleKeyboardInfos.addLocaleKeyTextsToParams(latinIME, params, LocaleKeyboardInfos.POPUP_KEYS_ALL)
        assertTrue("ǎ" in params.mLocaleKeyboardInfos.getPopupKeys("a").orEmpty())
        assertTrue("ǎ" !in normal.getPopupKeys("a").orEmpty())
    }

    @Test fun enterClipboardPopupCanBeDisabledWithoutRemovingOtherActions() {
        val preferences = latinIME.prefs()
        val key = "long_press_enter_for_clipboard"
        val original = preferences.all[key] as Boolean?
        fun popups(enabled: Boolean, options: Int): List<Int> {
            preferences.edit().putBoolean(key, enabled).commit()
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
            val editor = EditorInfo().apply { imeOptions = options }
            val (keyboard, _) = buildKeyboard(editor, SettingsSubtype.fallbackSubtype.toAdditionalSubtype(), KeyboardElement.ALPHABET)
            return keyboard.sortedKeys.first { it.code == Constants.CODE_ENTER }.popupKeys.orEmpty().map { it.mCode }
        }
        try {
            for (options in listOf(0, EditorInfo.IME_FLAG_NAVIGATE_NEXT,
                    EditorInfo.IME_FLAG_NAVIGATE_NEXT or EditorInfo.IME_FLAG_NAVIGATE_PREVIOUS)) {
                val originalPopups = popups(true, options)
                assertTrue(KeyCode.CLIPBOARD in originalPopups)
                assertEquals(originalPopups.filterNot { it == KeyCode.CLIPBOARD }, popups(false, options))
            }
        } finally {
            preferences.edit().apply { if (original == null) remove(key) else putBoolean(key, original) }.commit()
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        }
    }

    @Test fun enterNavigationPopupsKeepOrderAndParseWhenReducedToOneKey() {
        val preferences = latinIME.prefs()
        val key = "long_press_enter_for_clipboard"
        val original = preferences.all[key] as Boolean?
        fun enterPopupCodes(editor: EditorInfo, clipboard: Boolean): List<Int> {
            preferences.edit().putBoolean(key, clipboard).commit()
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
            val (keyboard, _) = buildKeyboard(editor, SettingsSubtype.fallbackSubtype.toAdditionalSubtype(), KeyboardElement.ALPHABET)
            return keyboard.sortedKeys.first { it.code == Constants.CODE_ENTER }.popupKeys.orEmpty().map { it.mCode }
        }
        val passwordEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        try {
            assertEquals(
                listOf(KeyCode.ACTION_PREVIOUS, KeyCode.CLIPBOARD),
                enterPopupCodes(passwordEditor.apply { imeOptions = EditorInfo.IME_FLAG_NAVIGATE_PREVIOUS }, true)
            )
            assertEquals(
                listOf(KeyCode.CLIPBOARD, KeyCode.ACTION_NEXT),
                enterPopupCodes(passwordEditor.apply { imeOptions = EditorInfo.IME_FLAG_NAVIGATE_NEXT }, true)
            )
            val nextEditor = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
                imeOptions = EditorInfo.IME_ACTION_NEXT
            }
            assertEquals(
                listOf(KeyCode.CLIPBOARD, KeyCode.EMOJI),
                enterPopupCodes(nextEditor, true)
            )
            // Reducing a two-key popup to one key keeps valid flags and does not crash.
            assertEquals(listOf(KeyCode.EMOJI), enterPopupCodes(nextEditor, false))
        } finally {
            preferences.edit().apply { if (original == null) remove(key) else putBoolean(key, original) }.commit()
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        }
    }

    @Test fun simpleParser() {
        val layoutStrings = listOf(
"""
a
b
c

d
e
f
""", // normal
"""
a
b
c

d
e
f
""", // spaces in the empty line
"""
a
b
c

d
e
f
""".replace("\n", "\r\n"), // windows file endings
"""
a
b
c


d
e
f

""", // too many newlines
"""
a
b x
c v

d
e
f
""", // spaces in the end
"""
a
b
c

d
e
f""", // no newline at the end
        )
        val wantedKeyLabels = listOf(listOf("a", "b", "c"), listOf("d", "e", "f"))
        layoutStrings.forEach { layout ->
            val keyLabels = LayoutParser.parseSimpleString(layout)
                .map { row -> row.map { it.toKeyParams(params).mLabel } }
            assertEquals(wantedKeyLabels, keyLabels)
        }
    }

    @Test fun `secure force-ascii fallback is regular English qwerty with shift and caps lock`() {
        val fallback = RichInputMethodSubtype.get(SettingsSubtype.fallbackSubtype.toAdditionalSubtype())
        assertEquals(Locale.US, fallback.locale)
        assertEquals("qwerty", fallback.mainLayoutName)
        assertTrue(fallback.rawSubtype.isAsciiCapable)

        val forceAscii = EditorInfo().apply { imeOptions = EditorInfo.IME_FLAG_FORCE_ASCII }
        val builder = KeyboardLayoutSet.Builder(latinIME, forceAscii)
        val builderParams = KeyboardLayoutSet.Builder::class.java.getDeclaredField("params").let {
            it.isAccessible = true
            it.get(builder) as KeyboardLayoutSet.Params
        }
        builderParams.deviceLocked = true
        val korean = RichInputMethodSubtype.get(SettingsSubtype(Locale.KOREAN, "").toAdditionalSubtype())
        builder.setSubtype(korean)
        assertEquals(Locale.US, builderParams.subtype.locale)
        builderParams.deviceLocked = false
        builder.setSubtype(korean)
        assertEquals("zz", builderParams.subtype.locale.language)
        forceAscii.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        builder.setSubtype(korean)
        assertEquals(Locale.US, builderParams.subtype.locale)

        val layoutParams = KeyboardLayoutSet.Params().apply {
            editorInfo = EditorInfo()
            subtype = fallback
        }
        val key = LayoutParser.parseSimpleString("a").single().single()
        fun codeFor(element: KeyboardElement): Int {
            params.mId = KeyboardId(element, layoutParams)
            return key.compute(params)!!.toKeyParams(params).mCode
        }

        assertEquals('a'.code, codeFor(KeyboardElement.ALPHABET))
        assertEquals('A'.code, codeFor(KeyboardElement.ALPHABET_MANUAL_SHIFTED))
        assertEquals('A'.code, codeFor(KeyboardElement.ALPHABET_SHIFT_LOCKED))
    }

    @Test fun `no-language layouts keep explicit shift keys despite stale no-shift metadata`() {
        val subtype = RichInputMethodSubtype.get(SettingsSubtype(
            SubtypeLocaleUtils.NO_LANGUAGE.constructLocale(), Constants.Subtype.ExtraValue.NO_SHIFT_KEY
        ).toAdditionalSubtype())
        val layoutParams = KeyboardLayoutSet.Params().apply {
            editorInfo = EditorInfo()
            this.subtype = subtype
        }
        params.mId = KeyboardId(KeyboardElement.ALPHABET, layoutParams)
        val shift = LayoutParser.parseSimpleString("shift").single().single().compute(params)!!.toKeyParams(params)

        assertEquals(KeyCode.SHIFT, shift.mCode)

        val textKey = LayoutParser.parseSimpleString("a").single().single()
        fun codeFor(element: KeyboardElement): Int {
            params.mId = KeyboardId(element, layoutParams)
            return textKey.compute(params)!!.toKeyParams(params).mCode
        }
        assertEquals('A'.code, codeFor(KeyboardElement.ALPHABET_MANUAL_SHIFTED))
        assertEquals('A'.code, codeFor(KeyboardElement.ALPHABET_SHIFT_LOCKED))
    }

    @Test fun `dpad key can be hidden from symbols layout`() {
        val subtype = SettingsSubtype.fallbackSubtype.toAdditionalSubtype()
        val shown = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS, dpadKeyEnabled = true).second
        val hidden = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS, dpadKeyEnabled = false).second

        assertTrue(shown.flatten().any { it.mCode == KeyCode.DPAD })
        assertTrue(hidden.flatten().none { it.mCode == KeyCode.DPAD })
    }

    @Test fun `default Azerbaijani layout exposes the full alphabet with uniform key widths and manat`() {
        val locale = Locale.forLanguageTag("az-AZ")
        val subtypes = getResourceSubtypes(latinIME.resources).filter { it.locale() == locale }
        val subtype = subtypes.first()
        assertEquals("azerbaijani", RichInputMethodSubtype.get(subtype).mainLayoutName)
        assertEquals("qwerty", RichInputMethodSubtype.get(subtypes.single { it.hashCode() == 0x70b0f974 }).mainLayoutName)

        val letters = listOf("qüertyuiopöğ", "asdfghjklıə", "zxcvbnmçş")
        for ((element, expected) in listOf(
            KeyboardElement.ALPHABET to letters,
            KeyboardElement.ALPHABET_MANUAL_SHIFTED to letters.map { it.uppercase(locale) },
        )) {
            val (_, keys) = buildKeyboard(EditorInfo(), subtype, element)
            val alphabetRows = keys.take(3).map { row -> row.filter { Character.isLetter(it.mCode) } }
            assertEquals(expected, alphabetRows.map { row -> row.joinToString("") { it.mCode.toChar().toString() } })
            val widths = alphabetRows.flatten().map { it.mWidth }
            assertTrue(widths.max() - widths.min() < 0.001f, "Letter widths must match across rows")
        }

        val (_, symbols) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS)
        assertTrue(symbols.flatten().any { it.mCode == '₼'.code })
    }

    @Test fun `Arabic punctuation popups display a dotted circle and insert the mark alone`() {
        val locale = Locale.forLanguageTag("ar")
        val subtype = getResourceSubtypes(latinIME.resources).first { it.locale() == locale }
        val (_, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
        val popups = rows.last().single { it.mCode == '.'.code }.mPopupKeys.orEmpty()
        val marks = "ًٌٍَُِّْٰٕٖٓٔ"
        assertEquals(marks, popups.filter { it.mLabel?.contains('◌') == true }.map { it.mCode.toChar() }.joinToString(""))
        assertTrue(popups.any { it.mLabel == "ـــ" && it.mCode == 'ـ'.code })
    }

    @Test fun `comma toolbar shortcuts can be disabled without removing custom popups`() {
        val editor = EditorInfo()
        val settings = Settings.getInstance()
        val prefs = latinIME.prefs()
        val key = LayoutParser.parseJsonString("""[[{"label":"comma","popup":{"main":{"label":"!"}}}]]""")
            .single().single()
        params.mId = KeyboardLayoutSet.getFakeKeyboardId(KeyboardElement.ALPHABET)
        fun popupCodes() = key.compute(params)!!.toKeyParams(params).mPopupKeys.orEmpty().map { it.mCode }

        try {
            assertTrue(KeyCode.SETTINGS in popupCodes())
            prefs.edit().putBoolean(Settings.PREF_COMMA_TOOLBAR_POPUPS, false).commit()
            settings.loadSettings(latinIME, Locale.US, InputAttributes(editor, false, latinIME.packageName))
            assertEquals(listOf('!'.code), popupCodes())
        } finally {
            prefs.edit().remove(Settings.PREF_COMMA_TOOLBAR_POPUPS).commit()
            settings.loadSettings(latinIME, Locale.US, InputAttributes(editor, false, latinIME.packageName))
        }
    }

    @Test fun `UK PC layout follows the physical UK keyboard in every shift state`() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.UK, "pcqwerty", false)
        val lower = listOf("`1234567890-=", "qwertyuiop[]", "asdfghjkl;'#", "\\zxcvbnm,./")
        val shifted = listOf("¬!\"£$%^&*()_+", "QWERTYUIOP{}", "ASDFGHJKL:@~", "|ZXCVBNM<>?")
        for ((element, expected) in listOf(
            KeyboardElement.ALPHABET to lower,
            KeyboardElement.ALPHABET_AUTOMATIC_SHIFTED to lower.map { it.uppercase(Locale.UK) },
            KeyboardElement.ALPHABET_MANUAL_SHIFTED to shifted,
            KeyboardElement.ALPHABET_SHIFT_LOCKED to shifted,
        )) {
            val (_, keys) = buildKeyboard(EditorInfo(), subtype, element)
            assertEquals(expected, pcCharacterRows(keys), element.name)
            keys.take(4).flatten().filter { it.mCode >= ' '.code }.forEach {
                assertEquals(it.mCode.toChar().toString(), it.mLabel, element.name)
            }
        }
    }

    @Test fun `UK PC layout hints and popups use UK shifted symbols`() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.UK, "pcqwerty", false)
        val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
        for ((code, shifted) in mapOf('`' to '¬', '2' to '"', '3' to '£', '\'' to '@', '#' to '~', '\\' to '|')) {
            val key = keys.take(4).flatten().single { it.mCode == code.code }
            assertEquals(shifted.toString(), key.mHintLabel, "Hint for $code")
            assertTrue(key.mPopupKeys.orEmpty().any { it.mCode == shifted.code }, "Popup for $code")
        }
    }

    @Test fun `switching PC layouts between UK and US does not reuse the wrong cached keys`() {
        val uk = listOf("¬!\"£$%^&*()_+", "QWERTYUIOP{}", "ASDFGHJKL:@~", "|ZXCVBNM<>?")
        val us = listOf("~!@#$%^&*()_+", "QWERTYUIOP{}|", "ASDFGHJKL:\"", "ZXCVBNM<>?")
        for (locale in listOf(Locale.US, Locale.UK, Locale.CANADA, Locale.UK, Locale.US)) {
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(locale, "pcqwerty", false)
            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET_MANUAL_SHIFTED)
            assertEquals(if (locale == Locale.UK) uk else us, pcCharacterRows(keys), locale.toLanguageTag())
        }
    }

    @Test fun `editing the built-in UK PC layout starts with the displayed UK keys`() {
        val content = LayoutUtils.getContentWithPlus("pcqwerty", Locale.UK, latinIME)
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.UK, "pcqwerty", false)
        val layoutParams = KeyboardLayoutSet.Params().apply {
            editorInfo = EditorInfo()
            this.subtype = RichInputMethodSubtype.get(subtype)
        }
        params.mId = KeyboardId(KeyboardElement.ALPHABET_MANUAL_SHIFTED, layoutParams)
        val rows = LayoutParser.parseJsonString(content).map { row ->
            row.mapNotNull { it.compute(params)?.toKeyParams(params)?.mCode?.toChar() }.joinToString("")
        }
        assertEquals(listOf("¬!\"£$%^&*()_+", "QWERTYUIOP{}", "ASDFGHJKL:@~", "|ZXCVBNM<>?"), rows)
    }

    @Test fun `a custom PC layout keeps its own symbols for UK English`() {
        val layoutName = "custom.uk-pc-regression"
        val layoutFile = LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.MAIN, latinIME)
        val subtype = SettingsSubtype(Locale.UK, "").withLayout(LayoutType.MAIN, layoutName).toAdditionalSubtype()
        try {
            layoutFile.writeText(LayoutUtils.getContent(LayoutType.MAIN, "pcqwerty", latinIME))
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
            assertEquals(layoutName, RichInputMethodSubtype.get(subtype).mainLayoutName)
            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET_MANUAL_SHIFTED)
            assertEquals(
                listOf("~!@#$%^&*()_+", "QWERTYUIOP{}|", "ASDFGHJKL:\"", "ZXCVBNM<>?"),
                pcCharacterRows(keys),
            )
        } finally {
            layoutFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    private fun pcCharacterRows(keys: List<List<KeyParams>>) = keys.take(4).map { row ->
        row.filter { it.mCode >= ' '.code }.joinToString("") { it.mCode.toChar().toString() }
    }

    @Test fun `cheonjiin number row preserves Samsung four-column alignment`() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.KOREAN, "korean_cheonjiin", false
        )
        val (baseKeyboard, baseKeys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
        val (keyboard, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET, numberRowEnabled = true)
        assertEquals(listOf(4, 4, 4, 5), baseKeys.map { it.size })
        assertEquals(listOf(10, 4, 4, 4, 5), keys.map { it.size })
        assertEquals(('1'..'9').map { it.code } + '0'.code, keys[0].map { it.mCode })
        assertEquals(
            baseKeys.map { row -> row.map { it.mCode to it.mWidth } },
            keys.drop(1).map { row -> row.map { it.mCode to it.mWidth } },
        )
        assertEquals(
            listOf(
                HangulCombiner.CHEONJIIN_VOWEL_I,
                HangulCombiner.CHEONJIIN_VOWEL_DOT,
                HangulCombiner.CHEONJIIN_VOWEL_EU,
                KeyCode.DELETE,
            ),
            keys[1].map { it.mCode }
        )
        assertTrue(keys[1].take(3).all {
            it.mLabelFlags and 0x1c0 == Key.LABEL_FLAGS_FOLLOW_KEY_MEDIUM_LABEL_RATIO
        })
        val drawParams = KeyDrawParams().apply { mLabelSize = 100 }
        val vowelKeys = baseKeyboard.sortedKeys.filter { it.label in setOf("ㅣ", "ㆍ", "ㅡ") }
        assertEquals(3, vowelKeys.size)
        assertTrue(vowelKeys.all { it.selectTextSize(drawParams) == 120 })
        val consonantKeys = keys.slice(2..3).flatMap { it.take(3) } + keys[4][2]
        assertTrue(consonantKeys.all {
            it.mLabelFlags and 0x1c0 == Key.LABEL_FLAGS_FOLLOW_KEY_LETTER_RATIO
        })
        assertEquals(
            listOf(
                KeyCode.SYMBOL_ALPHA,
                KeyCode.LANGUAGE_SWITCH,
                HangulCombiner.CHEONJIIN_CONSONANT_IEUNG,
                ' '.code,
                ','.code,
            ),
            keys[4].map { it.mCode }
        )
        assertTrue(keyboard.sortedKeys.filter { it.code in 0xe000..0xe016 }.all { it.popupKeys == null })
        val digitPopupKeys = baseKeys.take(3).flatMap { it.take(3) } + baseKeys[3][2]
        assertEquals(('1'..'9').map { it.code } + '0'.code, digitPopupKeys.map { it.mPopupKeys?.first()?.mCode })

        val (_, symbolKeys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS)
        assertTrue(symbolKeys.flatten().none { it.mCode in 0xe000..0xe020 })
    }

    @Test fun `custom number row preserves label flags`() {
        val layoutName = "custom.number-row-flags"
        val layoutFile = LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.NUMBER_ROW, latinIME)
        val subtype = SettingsSubtype.fallbackSubtype.withLayout(LayoutType.NUMBER_ROW, layoutName).toAdditionalSubtype()
        try {
            layoutFile.writeText("""[[{ "label": "1", "labelFlags": 192 }]]""")
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()

            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET, numberRowEnabled = true)
            val numberKey = keys.flatten().first { it.mLabel == "1" }
            assertEquals(Key.LABEL_FLAGS_FOLLOW_KEY_LABEL_RATIO, numberKey.mLabelFlags and 0x1c0)
        } finally {
            layoutFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    @Test fun `custom number row is not augmented with localized digits when localization is off`() {
        val layoutName = "custom.number-row-popups"
        val layoutFile = LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.NUMBER_ROW, latinIME)
        val subtype = SettingsSubtype(Locale.forLanguageTag("ar"), "")
            .withLayout(LayoutType.MAIN, "arabic")
            .withLayout(LayoutType.NUMBER_ROW, layoutName)
            .toAdditionalSubtype()
        val prefs = latinIME.prefs()
        val localizedNumbers = prefs.getBoolean(Settings.PREF_LOCALIZED_NUMBER_ROW, true)
        try {
            prefs.edit().putBoolean(Settings.PREF_LOCALIZED_NUMBER_ROW, false).commit()
            layoutFile.writeText("""[[{"label":"1","popup":{"relevant":[{"label":"x"}]}}]]""")
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()

            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET, numberRowEnabled = true)
            val numberKey = keys.flatten().first { it.mLabel == "1" }
            assertEquals(listOf("x"), numberKey.mPopupKeys?.mapNotNull { it.mLabel })
        } finally {
            prefs.edit().putBoolean(Settings.PREF_LOCALIZED_NUMBER_ROW, localizedNumbers).commit()
            layoutFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    @Test fun `symbol popups stay on bottom three rows`() {
        val layoutName = "custom.Latn.four-rows"
        val layoutFile = LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.MAIN, latinIME)
        val subtype = SettingsSubtype.fallbackSubtype.withLayout(LayoutType.MAIN, layoutName).toAdditionalSubtype()
        try {
            layoutFile.writeText("""[[{"label":"1"}],[{"label":"q"}],[{"label":"a"}],[{"label":"z"}]]""")
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()

            val (keyboard, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
            val (reference, _) = buildKeyboard(
                EditorInfo(), SettingsSubtype.fallbackSubtype.toAdditionalSubtype(), KeyboardElement.ALPHABET
            )
            val popupsByLabel = keys.flatten().associate { it.mLabel to it.mPopupKeys?.mapNotNull { popup -> popup.mLabel } }
            assertTrue(popupsByLabel.getValue("a")!!.contains("@"))
            assertTrue(popupsByLabel.getValue("z")!!.contains("*"))
            assertTrue(keyboard.mOccupiedHeight > reference.mOccupiedHeight)
            assertEquals(
                reference.sortedKeys.first { it.label == "q" }.height,
                keyboard.sortedKeys.first { it.label == "q" }.height,
            )
        } finally {
            layoutFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    @Test fun `secondary layout includes each key popup`() {
        val layoutName = "custom.symbol-popups"
        val layoutFile = LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.SYMBOLS, latinIME)
        val subtype = SettingsSubtype.fallbackSubtype.withLayout(LayoutType.SYMBOLS, layoutName).toAdditionalSubtype()
        try {
            layoutFile.writeText("""[[{"label":"%","popup":{"relevant":[{"label":"‰"}]}},{"label":"!"},{"label":"€"}],[{"label":"@"}],[{"label":"#"}]]""")
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()

            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
            val popups = keys.flatten().associate { it.mLabel to it.mPopupKeys?.mapNotNull { popup -> popup.mLabel }.orEmpty() }
            assertTrue(popups.getValue("q").containsAll(listOf("%", "‰")))
            assertTrue(popups.getValue("e").containsAll(listOf("€", "é")))
        } finally {
            layoutFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    @Test fun `turkish secondary locale keeps dotted capital i`() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.ENGLISH, "qwerty", true
        )
        val secondaryLocales = listOf(Locale.forLanguageTag("tr"))
        val (_, keys) = buildKeyboard(
            EditorInfo(), subtype, KeyboardElement.ALPHABET_MANUAL_SHIFTED,
            secondaryLocales = secondaryLocales,
        )
        val iKey = keys.flatten().first { it.mLabel == "I" }

        assertTrue(iKey.mPopupKeys.orEmpty().any { it.mLabel == "İ" })

        val (_, lowerKeys) = buildKeyboard(
            EditorInfo(), subtype, KeyboardElement.ALPHABET, secondaryLocales = secondaryLocales,
        )
        assertTrue(lowerKeys.flatten().first { it.mLabel == "i" }
            .mPopupKeys.orEmpty().none { it.mLabel == "İ" })
    }

    @Test fun `korean dubeolsik long press prioritizes double consonants`() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.KOREAN, "korean", false
        )
        val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
        assertEquals(
            listOf('ㅃ', 'ㅉ', 'ㄸ', 'ㄲ', 'ㅆ').map { it.code },
            keys[0].take(5).map { it.mPopupKeys?.first()?.mCode }
        )
    }

    @Test fun simpleKey() {
        assertIsExpected("""[[{ "$": "auto_text_key" "label": "a" }]]""", Expected('a'.code, "a"))
        assertIsExpected("""[[{ "$": "text_key" "label": "a" }]]""", Expected('a'.code, "a"))
        assertIsExpected("""[[{ "label": "a" }]]""", Expected('a'.code, "a"))
    }

    @Test fun labelAndExplicitCode() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a", "code": 98 }]]""", Expected('b'.code, "a"))
    }

    @Test fun labelAndImplicitCode() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a|b" }]]""", Expected('b'.code, "a"))
    }

    @Test fun labelAndImplicitText() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a|bb" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "a", text = "bb"))
        assertIsExpected("""[[{ "$": "text_key" "label": "a|" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "a", text = ""))
    }

    @Test fun labelAndImplicitAndExplicitCode() { // explicit code overrides implicit code
        assertIsExpected("""[[{ "code": 32, "label": "a|b" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": 32, "label": "a|!code/key_delete" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": 32, "label": "a|!code/-1" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": -1, "label": "a|!code/key_delete" }]]""", Expected(KeyCode.CTRL, "a"))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": 32, "label": "!icon/undo|!code/key_delete" } } }]]""", Expected(' '.code, "a", popups = listOf(null to ' '.code)))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": -1, "label": "!icon/undo|!code/key_delete" } } }]]""", Expected(' '.code, "a", popups = listOf(null to KeyCode.CTRL)))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": 32, "label": "a|!code/key_delete" } } }]]""", Expected(' '.code, "a", popups = listOf("a" to ' '.code)))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": -1, "label": "a|!code/key_delete" } } }]]""", Expected(' '.code, "a", popups = listOf("a" to KeyCode.CTRL)))
    }

    @Test fun keyWithIconAndExplicitCode() {
        assertIsExpected("""[[{ "label": "!icon/clipboard", "code": 55 }]]""", Expected(55, icon = "clipboard"))
        assertIsExpected("""[[{ "label": "!icon/clipboard", "code": -1 }]]""", Expected(KeyCode.CTRL, icon = "clipboard"))
    }

    @Test fun keyWithIconAndImplicitCode() {
        assertIsExpected("""[[{ "label": "!icon/clipboard_action_key|!code/key_clipboard" }]]""", Expected(KeyCode.CLIPBOARD, icon = "clipboard_action_key"))
        assertIsExpected("""[[{ "label": "!icon/clipboard_action_key|!code/key_clipboard", "popup": { "main": { "label": "!icon/undo|!code/key_delete" } } }]]""", Expected(KeyCode.CLIPBOARD, icon = "clipboard_action_key", popups = listOf(null to KeyCode.DELETE)))
    }

    @Test fun popupKeyWithIconAndExplicitCode() {
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key", "code": 32 }
      ]
    } }]]""", Expected('a'.code, "a", popups = listOf(null to ' '.code)))
    }

    @Test fun `individual popup label flags preserve case`() {
        val layoutName = "custom.popup-label-flags"
        val layoutFile = LayoutUtilsCustom.getLayoutFile(layoutName, LayoutType.MAIN, latinIME)
        val subtype = SettingsSubtype.fallbackSubtype.withLayout(LayoutType.MAIN, layoutName).toAdditionalSubtype()
        try {
            layoutFile.writeText("""[[{"label":"a","popup":{"relevant":[{"label":"test","labelFlags":65536}]}}]]""")
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()

            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET_MANUAL_SHIFTED)
            val popup = keys.flatten().flatMap { it.mPopupKeys?.asList().orEmpty() }
                .first { it.mLabel.equals("test", ignoreCase = true) }
            assertEquals("test", popup.mLabel)
        } finally {
            layoutFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    @Test fun popupKeyWithIconAndExplicitAndImplicitCode() {
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|", "code": 32 }
      ]
    } }]]""", Expected('a'.code, "a", popups = listOf(null to ' '.code)))
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|abc", "code": 32 }
      ]
    } }]]""", Expected('a'.code, "a", popups = listOf(null to ' '.code)))
    }

    @Test fun labelAndImplicitCodeForPopup() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a|b", "popup": { "main": { "label": "b|a" } } }]]""", Expected('b'.code, "a", popups = listOf("b" to 'a'.code)))
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|" }
      ]
    } }]]""", Expected('a'.code, "a",
            popups = listOf(null to KeyCode.MULTIPLE_CODE_POINTS))
        )
    }

    @Test fun `| works`() {
        assertIsExpected("""[[{ "label": "|", "popup": { "main": { "label": "|" } } }]]""", Expected('|'.code, "|", popups = listOf("|" to '|'.code)))
    }

    @Test fun currencyKey() {
        assertIsExpected("""[[{ "label": "$$$" }]]""", Expected('$'.code, "$", popups = listOf("£", "¢", "€", "¥", "₱", "₹").map { it to it.first().code }))
    }

    @Test fun currencyKeyWithOtherCurrencyCode() {
        assertIsExpected("""[[{ "label": "$$$", code: -805 }]]""", Expected('¥'.code, "$", popups = listOf("£", "¢", "€", "¥", "₱", "₹").map { it to it.first().code }))
    }

    @Test fun rupeeIsAvailableInAllCurrencyPopups() {
        for ((locale, expectedMain) in listOf(
            Locale.US to "$",
            Locale.GERMANY to "€",
            Locale.UK to "£",
            Locale.forLanguageTag("ak") to "¢",
        )) {
            val info = LocaleKeyboardInfos(null, locale)
            assertEquals(expectedMain, info.currencyKey.first, "currency key for $locale")
            assertTrue("\u20B9" in info.currencyKey.second, "rupee popup for $locale: ${info.currencyKey.second}")
        }
    }

    @Test fun currencyPopup() {
        assertIsExpected("""[[{ "label": "p", "popup": { "main": { "label": "$$$" } } }]]""", Expected('p'.code, "p", null, null, listOf("$" to '$'.code)))
        assertIsExpected("""[[{ "label": "p", "popup": { "main": { "label": "a", "code": -804 } } }]]""", Expected('p'.code, "p", null, null, listOf("a" to '€'.code)))
        assertIsExpected("""[[{ "label": "p", "popup": { "main": { "label": "!icon/clipboard_action_key", "code": -804 } } }]]""", Expected('p'.code, "p", null, null, listOf(null to '€'.code)))
    }

    @Test fun weirdCurrencyKey() {
        assertIsExpected("""[[{ "code": -801, "label": "currency_slot_1", "popup": {
      "main": { "code": -802, "label": "currency_slot_2" },
      "relevant": [
        { "code": -806, "label": "currency_slot_6" },
        { "code": -803, "label": "currency_slot_3" },
        { "code": -804, "label": "currency_slot_4" },
        { "code": -805, "label": "currency_slot_5" },
        { "code": -804, "label": "$$$4" }
      ]
    } }]]""", Expected('$'.code, "$", popups = listOf("£" to '£'.code, "₱" to '₱'.code, "¢" to '¢'.code, "€" to '€'.code, "¥" to '¥'.code, "¥" to '€'.code)))
    }

    @Test fun caseSelector() {
        assertIsExpected("""[[{ "$": "case_selector",
      "lower": { "code":  105, "label": "i" },
      "upper": { "code":  304, "label": "İ" }
    }]]""", Expected(105, "i"))
    }

    @Test fun caseSelectorWithPopup() {
        assertIsExpected("""[[{ "$": "case_selector",
      "lower": { "code":   59, "label": ";", "popup": {
        "relevant": [
          { "code":   58, "label": ":" }
        ]
      } },
      "upper": { "code":   58, "label": ":", "popup": {
        "relevant": [
          { "code":   59, "label": ";" }
        ]
      } }
    }]]""", Expected(';'.code, ";", popups = listOf(":").map { it to it.first().code }))
    }

    @Test fun shiftSelector() {
        assertIsExpected("""[[{ "$": "shift_state_selector",
      "shiftedManual": { "code":   62, "label": ">", "popup": {
        "relevant": [
          { "code":   46, "label": "." }
        ]
      } },
      "default": { "code":   46, "label": ".", "popup": {
        "relevant": [
          { "code":   62, "label": ">" }
        ]
      } }
    }]]""", Expected('.'.code, ".", popups = listOf(">").map { it to it.first().code }))
    }

    @Test fun nestedSelectors() {
        assertIsExpected("""[[{ "$": "shift_state_selector",
      "shiftedManual": { "code":   34, "label": "\"", "popup": {
        "relevant": [
          { "code":   33, "label": "!" },
          { "code":   39, "label": "'"}
        ]
      } },
      "default": { "$": "variation_selector",
        "email":   { "code":   64, "label": "@" },
        "uri":     { "code":   47, "label": "/" },
        "default": { "code":   39, "label": "'", "popup": {
          "relevant": [
            { "code":   33, "label": "!" },
            { "code":   34, "label": "\"" }
          ]
        } }
      }
    }]]""", Expected('\''.code, "'", popups = listOf("!", "\"").map { it to it.first().code }))
    }

    @Test fun layoutDirectionSelector() {
        assertIsExpected("""[[{ "$": "layout_direction_selector",
      "ltr": { "code":   40, "label": "(", "popup": {
        "main": { "code":   60, "label": "<" },
        "relevant": [
          { "code":   91, "label": "[" },
          { "code":  123, "label": "{" }
        ]
      } },
      "rtl": { "code":   41, "label": "(", "popup": {
        "main": { "code":   62, "label": "<" },
        "relevant": [
          { "code":   93, "label": "[" },
          { "code":  125, "label": "{" }
        ]
      } }
    }]]""", Expected('('.code, "(", popups = listOf("<", "[", "{").map { it to it.first().code }))
    }

    @Test fun autoMultiTextKey() {
        assertIsExpected("""[[{ "label": "্র" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "্র", text = "্র"))
    }

    @Test fun multiTextKey() { // pointless without codepoints!
        assertIsExpected("""[[{ "$": "multi_text_key", "codePoints": [2509, 2480], "label": "্র" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "্র", text = "্র"))
        assertIsExpected("""[[{ "$": "multi_text_key", "codePoints": [2509, 2480], "label": "x" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "x", text = "্র"))
    }

    @Test fun negativeCode() {
        assertIsExpected("""[[{ "code":   -7, "label": "delete" }]]""", Expected(-7, icon = "delete_key", background = Key.BACKGROUND_TYPE_FUNCTIONAL))
    }

    @Test fun keyWithType() {
        assertIsExpected("""[[{ "code":   57, "label": "9", "type": "numeric" }]]""", Expected(57, "9"))
        assertIsExpected("""[[{ "code":   -7, "label": "delete", "type": "enter_editing" }]]""", Expected(-7, icon = "delete_key", background = Key.BACKGROUND_TYPE_ACTION))
        // -207 gets translated to -202 in Int.toKeyEventCode and view_phone2 to symbol
        assertIsExpected("""[[{ "code": -207, "label": "view_phone2", "type": "system_gui" }]]""", Expected(-202, "!?#", background = Key.BACKGROUND_TYPE_FUNCTIONAL))
    }

    @Test fun spaceKey() {
        assertIsExpected("""[[{ "code":   32, "label": "space" }]]""", Expected(32, icon = "space_key", background = Key.BACKGROUND_TYPE_SPACEBAR))
    }

    @Test fun emojiKey() {
        assertIsExpected("""[[{ "label": "emoji" }]]""", Expected(KeyCode.EMOJI, icon = "emoji", background = Key.BACKGROUND_TYPE_FUNCTIONAL))
    }

    @Test fun invalidKeys() {
        assertFailsWith<KeySpecParserError> {
            LayoutParser.parseJsonString("""[[{ "label": "!icon/clipboard_action_key" }]]""")
                .map { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }
        }
    }

    @Test fun removeRedundantPopupKeys() {
        val keyParams = LayoutParser.parseJsonString("""[[{"label": "k"}, { "label": "w", "popup": {
          "relevant": [{ "label": "!hasLabels!" }, { "label": "k" }, { "label": "m" }]
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }
        keyParams[1].mAbsoluteWidth = 1f
        keyParams[1].mAbsoluteHeight = 1f
        val key = keyParams[1].createKey()
        assertEquals(null, key.hintLabel)
        assertEquals(2, key.popupKeys?.size)
        val lettersOnBaseLayout = PopupKeySpec.LettersOnBaseLayout()
        lettersOnBaseLayout.addLetter(keyParams[0])
        val keyWithoutRedundantPopups = Key.removeRedundantPopupKeys(key, lettersOnBaseLayout)
        assertEquals(1, keyWithoutRedundantPopups.popupKeys?.size)
        assertEquals(null, keyWithoutRedundantPopups.hintLabel)
    }

    @Test fun placeholderAsOnlyPopup() { // https://github.com/HeliBorg/HeliBoard/issues/1324
        val keyParams = LayoutParser.parseJsonString("""[[{ "label": "ক", "popup": { "relevant": [
          { "type": "placeholder" }
        ] } }]]""").flatMap { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }.single()
        assertEquals(null, keyParams.mPopupKeys)
        keyParams.mAbsoluteWidth = 1f
        keyParams.mAbsoluteHeight = 1f
        assertEquals(false, keyParams.createKey().isLongPressEnabled)
    }

    @Test fun placeholderNextToOtherPopup() {
        val keyParams = LayoutParser.parseJsonString("""[[{ "label": "ক", "popup": { "relevant": [
          { "type": "placeholder" }, { "label": "k" }
        ] } }]]""").flatMap { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }.single()
        assertEquals(1, keyParams.mPopupKeys?.size)
        assertEquals("k", keyParams.mPopupKeys?.first()?.mLabel)
    }

    @Test fun labelTextKeyUsesInputTextForLocalePopups() {
        val locale = Locale.forLanguageTag("bn-BD")
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            locale, "bengali_unijoy", false
        )
        val layoutParams = KeyboardLayoutSet.Params().apply {
            editorInfo = EditorInfo()
            this.subtype = RichInputMethodSubtype.get(subtype)
        }
        params.mId = KeyboardId(KeyboardElement.ALPHABET, layoutParams)
        params.mPopupKeyOrder.add("language_priority")
        LocaleKeyboardInfos.clearCache()
        LocaleKeyboardInfos.addLocaleKeyTextsToParams(
            latinIME, params, LocaleKeyboardInfos.POPUP_KEYS_NORMAL
        )

        val key = LayoutParser.parseJsonString("""[[{ "label": "ra|র" }]]""")
            .single().single().compute(params)!!.toKeyParams(params)

        assertEquals("ra", key.mLabel)
        assertEquals('র'.code, key.mCode)
        assertEquals(listOf("ল", "র‍্য"), key.mPopupKeys?.mapNotNull { it.mLabel })
    }

    @Test fun explicitAutoColumnOrderWinsForParentheses() {
        val keyParams = LayoutParser.parseJsonString("""[[{ "label": "(", "popup": {
          "main": { "label": "[" }, "relevant": [
          { "label": "!autoColumnOrder!2" }, { "label": "{" },
          { "label": "‹" }, { "label": "«" }
        ] } }]]""").single().single().compute(params)!!.toKeyParams(params)
        keyParams.mAbsoluteWidth = 1f
        keyParams.mAbsoluteHeight = 1f
        val key = keyParams.createKey()

        assertEquals(2, key.popupKeysColumnNumber)
        assertTrue(key.isPopupKeysFixedColumn)
        assertEquals(false, key.isPopupKeysFixedOrder)
    }

    @Test fun popupWithCodeAndLabel() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "w", "popup": {
          "main": { "code":   55, "label": "!" }
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals("!", key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals('7'.code, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals("!", key.toKeyParams(params).mHintLabel)
    }

    @Test fun popupWithCodeAndIcon() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "w", "popup": {
          "main": { "code":   55, "label": "!icon/clipboard_action_key" }
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("clipboard_action_key", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals('7'.code, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
    }

    @Test fun popupToolbarKey() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "x", "popup": {
          "main": { "label": "undo" }
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("undo", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.UNDO, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals("undo", key.toKeyParams(params).mHintIconName)
    }

    @Test fun popupKeyWithIconAndImplicitText() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|aa" }
      ]
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals("aa", key.toKeyParams(params).mPopupKeys?.first()?.mOutputText)
        assertEquals("go_key", key.toKeyParams(params).mHintIconName)

        val key2 = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|" }
      ]
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key2.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key2.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, key2.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals("", key2.toKeyParams(params).mPopupKeys?.first()?.mOutputText)
    }

    // output text is null here, maybe should be changed?
    @Test fun popupKeyWithIconAndCodeAndImplicitText() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|", "code": 55 }
      ]
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(55, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mOutputText)

        val key2 = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|a", "code": 55 }
      ]
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key2.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key2.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(55, key2.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals(null, key2.toKeyParams(params).mPopupKeys?.first()?.mOutputText)

        val key3 = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|aa", "code": 55 }
      ]
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key3.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key3.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(55, key3.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals(null, key3.toKeyParams(params).mPopupKeys?.first()?.mOutputText)
    }

    @Test fun invalidPopupKeys() {
        assertFailsWith<KeySpecParserError> {
            LayoutParser.parseJsonString("""[[{ "label": "a", "popup": {
          "main": { "label": "!icon/clipboard_action_key" }
    } }]]""").map { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }
        }
    }

    @Test fun popupSymbolAlpha() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "c", "popup": {
          "main": { "code":   -10001, "label": "x" }
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals("x", key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals(-10001, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
    }

    @Test fun canLoadKeyboard() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kb, keys) = buildKeyboard(editorInfo, subtype, KeyboardElement.ALPHABET)
        assertEquals(kb.sortedKeys.size, keys.sumOf { it.size })
    }

    @Test fun `dvorak has 4 rows`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "dvorak", true)
        val (_, keys) = buildKeyboard(editorInfo, subtype, KeyboardElement.ALPHABET)
        assertEquals(keys.size, 4)
    }

    @Test fun `de_DE has extra keys`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.GERMANY, "qwertz+", true)
        val (_, keys) = buildKeyboard(editorInfo, subtype, KeyboardElement.ALPHABET)
        assertEquals(11, keys[0].size)
        assertEquals(11, keys[1].size)
        assertEquals(10, keys[2].size)
        val (_, keys2) = buildKeyboard(editorInfo, subtype, KeyboardElement.ALPHABET_AUTOMATIC_SHIFTED)
        assertEquals(11, keys2[0].size)
        assertEquals(11, keys2[1].size)
        assertEquals(10, keys2[2].size)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2985
    @Test fun germanExtraKeysDoNotDisplaceNumbersOrSymbolsOnLongPress() {
        for (layout in listOf("qwertz", "qwertz+", "qwertz")) {
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.GERMANY, layout, true)
            val (_, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
            val keys = rows.flatten()
            for ((letter, variant) in mapOf("u" to "ü", "o" to "ö", "a" to "ä", "s" to "ß")) {
                val key = keys.single { it.mLabel == letter }
                val dedicated = keys.any { it.mLabel == variant }
                assertEquals(layout.endsWith("+"), dedicated, letter)
                val popups = key.mPopupKeys.orEmpty().map { it.mLabel }
                assertTrue(variant in popups, "$layout/$letter")
                val expected = if (dedicated) key.mHintLabel else variant
                assertEquals(expected, popups.first(), "$layout/$letter")
            }
        }
    }

    // https://github.com/GPLaider/KeliBoard/issues/20
    @Test fun languagePopupsCanPrecedeSymbolHints() {
        for ((language, expected) in mapOf("pl" to "ś", "cs" to "š", "de" to "ß", "en" to "#")) {
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
                Locale.forLanguageTag(language), "qwerty", true
            )
            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
            val key = keys.flatten().single { it.mLabel == "s" }
            assertEquals("#", key.mHintLabel, language)
            assertEquals(expected, key.mPopupKeys?.first()?.mLabel, language)
            assertTrue(key.mPopupKeys.orEmpty().any { it.mLabel == "#" }, language)
        }
    }

    @Test fun symbolFirstOrderKeepsLanguagePopupsAvailable() {
        val prefs = latinIME.prefs()
        val previous = prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null)
        val symbolsFirst = POPUP_KEYS_ORDER_DEFAULT.split(Separators.ENTRY)
            .sortedByDescending { it.substringBefore(Separators.KV) == "symbols" }
            .joinToString(Separators.ENTRY)
        try {
            prefs.edit().putString(Settings.PREF_POPUP_KEYS_ORDER, symbolsFirst).commit()
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.GERMANY, "qwertz+", true)
            val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET)
            val key = keys.flatten().single { it.mLabel == "s" }
            assertEquals("#", key.mHintLabel)
            assertEquals("#", key.mPopupKeys?.first()?.mLabel)
            assertTrue(key.mPopupKeys.orEmpty().any { it.mLabel == "ß" })
            val numberKey = keys.flatten().single { it.mLabel == "q" }
            assertEquals("1", numberKey.mHintLabel)
            assertEquals("%", numberKey.mPopupKeys?.first()?.mLabel)
        } finally {
            prefs.edit().putString(Settings.PREF_POPUP_KEYS_ORDER, previous).commit()
        }
    }

    @Test fun `popup key count does not depend on shift for (for simple layout)`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kb, keys) = buildKeyboard(editorInfo, subtype, KeyboardElement.ALPHABET)
        val (kb2, keys2) = buildKeyboard(editorInfo, subtype, KeyboardElement.ALPHABET_AUTOMATIC_SHIFTED)
        assertEquals(kb.sortedKeys.size, kb2.sortedKeys.size)
        keys.forEachIndexed { i, kpList -> kpList.forEachIndexed { j, kp ->
            assertEquals(kp.mPopupKeys?.size, keys2[i][j].mPopupKeys?.size)
        } }
        kb.sortedKeys.forEachIndexed { index, key ->
            assertEquals(key.popupKeys?.size, kb2.sortedKeys[index].popupKeys?.size)
        }
    }

    @Test fun parseExistingLayouts() {
        val dir = File("src/main/assets/layouts")
        dir.walk().forEach {
            if (it.isDirectory) return@forEach
            val content = it.readText()
            val data = if (it.name.endsWith(".json"))
                LayoutParser.parseJsonString(content)
            else LayoutParser.parseSimpleString(content)
            data.flatten().forEach { key -> key.compute(params)?.toKeyParams(params) }
        }
    }

    @Test fun simpleWithLabelPopupHasCode() {
        val keys = LayoutParser.parseSimpleString("""
            a symbol_alpha
            b esc
            c undo

            d $$$
            e $$$1
            f blah
            tab timestamp
    """).flatMap { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }
        assertEquals("?123", keys[0].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.SYMBOL_ALPHA, keys[0].mPopupKeys?.first()?.mCode)
        assertEquals("ESC", keys[1].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.ESCAPE, keys[1].mPopupKeys?.first()?.mCode)
        assertEquals(null, keys[2].mPopupKeys?.first()?.mLabel)
        assertEquals("undo", keys[2].mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.UNDO, keys[2].mPopupKeys?.first()?.mCode)
        assertEquals("$", keys[3].mPopupKeys?.first()?.mLabel)
        assertEquals('$'.code, keys[3].mPopupKeys?.first()?.mCode)
        assertEquals("£", keys[4].mPopupKeys?.first()?.mLabel)
        assertEquals('£'.code, keys[4].mPopupKeys?.first()?.mCode)
        assertEquals("blah", keys[5].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, keys[5].mPopupKeys?.first()?.mCode)
        assertEquals("tab_key", keys[6].mIconName)
        assertEquals(KeyCode.TAB, keys[6].mCode)
        assertEquals("⌚", keys[6].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.TIMESTAMP, keys[6].mPopupKeys?.first()?.mCode)
    }

    @Test fun keyRepeatPopup() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "c", "popup": {
          "main": { "code":   -11000, "label": "x" }
    } }]]""").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys)
        assertEquals(1, key.toKeyParams(params).mActionFlags and 0x01 )
        val key2 = LayoutParser.parseSimpleString("a b|!code/-11000").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        assertEquals(null, key2.toKeyParams(params).mPopupKeys)
        assertEquals(1, key2.toKeyParams(params).mActionFlags and 0x01 )
    }

    @Test fun keyRepeatKeyDoesNotWork() {
        assertFails {
            LayoutParser.parseJsonString("""[[{ "label": "c", "code":   -11000 }} }]]""")
                .flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
        }
        // but unfortunately the following does work:
        LayoutParser.parseSimpleString("a|!code/-11000").flatMap { row -> row.mapNotNull { it.compute(params) } }.single()
    }

    private data class Expected(
        val code: Int,
        val label: String? = null,
        val icon: String? = null,
        val text: String? = null,
        val popups: List<Pair<String?, Int>>? = null,
        val background: Int = Key.BACKGROUND_TYPE_NORMAL
    )

    private fun assertIsExpected(json: String, expected: Expected) {
        assertAreExpected(json, listOf(expected))
    }

    private fun assertAreExpected(json: String, expected: List<Expected>) {
        val keys = LayoutParser.parseJsonString(json)
            .map { row -> row.mapNotNull { it.compute(params) } }.flatten()
        keys.forEachIndexed { index, keyData ->
            println("data: key ${keyData.label}: code ${keyData.code}, popups: ${keyData.popup.getPopupKeyLabels(params)}")
            val keyParams = keyData.toKeyParams(params)
            println("params: key ${keyParams.mLabel}: code ${keyParams.mCode}, popups: ${keyParams.mPopupKeys?.toList()}")
            assertEquals(expected[index].label, keyParams.mLabel)
            assertEquals(expected[index].icon, keyParams.mIconName)
            assertEquals(expected[index].code, keyParams.mCode)
            assertEquals(expected[index].popups, keyParams.mPopupKeys?.mapNotNull { it.mLabel to it.mCode })
            assertEquals(expected[index].text, keyParams.outputText)
            assertEquals(expected[index].background, keyParams.mBackgroundType)
            assertTrue(LayoutUtilsCustom.checkKeys(listOf(listOf(keyParams))))
        }
    }

    // #2741/#2958: compare complete parsed keyboards, including real key geometry.
    @Test fun horizontalAndVerticalGapsCanChangeIndependently() {
        withAppearancePreferences {
            val baseline = appearanceKeyboard()
            setAppearanceFloat("horizontal_key_gap_scale", 2f)
            val horizontal = appearanceKeyboard()
            assertTrue(horizontal.getKey('q'.code)!!.width < baseline.getKey('q'.code)!!.width)
            assertEquals(baseline.getKey('q'.code)!!.height, horizontal.getKey('q'.code)!!.height)
            assertEquals(baseline.mVerticalGap, horizontal.mVerticalGap)
            setAppearanceFloat("horizontal_key_gap_scale", 1f)
            setAppearanceFloat("vertical_key_gap_scale", 2f)
            val vertical = appearanceKeyboard()
            assertEquals(baseline.getKey('q'.code)!!.width, vertical.getKey('q'.code)!!.width)
            assertTrue(vertical.mVerticalGap > baseline.mVerticalGap)
            assertTrue(vertical.getKey('q'.code)!!.height < baseline.getKey('q'.code)!!.height)
        }
    }

    @Test fun extraTopPaddingAddsSpaceWithoutShrinkingKeys() {
        withAppearancePreferences {
            val baseline = appearanceKeyboard()
            setAppearanceFloat("top_padding_scale", 1f)
            val padded = appearanceKeyboard()
            val delta = padded.mTopPadding - baseline.mTopPadding
            assertTrue(delta >= baseline.getKey('q'.code)!!.height)
            assertEquals(delta, padded.mOccupiedHeight - baseline.mOccupiedHeight)
            for (key in baseline.sortedKeys.filter { it.code > 0 }) {
                val shifted = padded.getKey(key.code)!!
                assertEquals(key.width, shifted.width)
                assertEquals(key.height, shifted.height)
                assertEquals(key.y + delta, shifted.y)
            }
        }
    }

    @Test fun maximumBottomPaddingKeepsAllKeySizesPositive() {
        withAppearancePreferences {
            setAppearanceFloat("bottom_padding_scale", 10f)
            for (element in listOf(KeyboardElement.ALPHABET, KeyboardElement.SYMBOLS)) {
                val keyboard = buildKeyboard(EditorInfo(), SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first(), element).first
                assertTrue(keyboard.sortedKeys.all { it.width > 0 && it.height > 0 })
                assertTrue(keyboard.sortedKeys.all { it.y >= 0 && it.y + it.height <= keyboard.mOccupiedHeight })
            }
        }
    }

    @Test fun axisGapPreferencesInheritEachLegacyVariant() {
        withAppearancePreferences {
            val prefs = latinIME.prefs()
            for (landscape in listOf(false, true)) for (folded in listOf(false, true)) {
                val index = helium314.keyboard.latin.settings.findIndexOfDefaultSetting(landscape, folded)
                val legacy = 1.1f + index * 0.1f
                val key = helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(Settings.PREF_KEY_GAP_SCALE_PREFIX, index, 2)
                prefs.edit().putFloat(key, legacy).commit()
                assertEquals(legacy, Settings.readHorizontalKeyGapScale(prefs, landscape, folded))
                assertEquals(legacy, Settings.readVerticalKeyGapScale(prefs, landscape, folded))
                val horizontal = helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(Settings.PREF_HORIZONTAL_KEY_GAP_SCALE_PREFIX, index, 2)
                prefs.edit().putFloat(horizontal, 2.2f).commit()
                assertEquals(2.2f, Settings.readHorizontalKeyGapScale(prefs, landscape, folded))
                assertEquals(legacy, Settings.readVerticalKeyGapScale(prefs, landscape, folded))
                prefs.edit().remove(horizontal).commit()
                assertEquals(legacy, Settings.readHorizontalKeyGapScale(prefs, landscape, folded))
            }
        }
    }

    @Test fun simpleSymbolsLabelPreservesAlphabetLabelAndSwitchCode() {
        withAppearancePreferences {
            latinIME.prefs().edit().putBoolean(Settings.PREF_SIMPLE_SYMBOLS_KEY, true).commit()
            Settings.getInstance().onSharedPreferenceChanged(latinIME.prefs(), null)
            val alpha = appearanceKeyboard()
            assertEquals("123", alpha.getKey(KeyCode.SYMBOL_ALPHA)!!.label)
            val symbols = buildKeyboard(EditorInfo(), SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first(), KeyboardElement.SYMBOLS).first
            assertEquals("ABC", symbols.getKey(KeyCode.SYMBOL_ALPHA)!!.label)
        }
    }

    @Test fun splitSpacerAtSixHundredPercentKeepsPositiveKeyBounds() {
        withAppearancePreferences {
            latinIME.prefs().edit().putBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD, true).commit()
            setAppearanceFloat(Settings.PREF_SPLIT_SPACER_SCALE_PREFIX, 6f)
            val keyboard = buildKeyboard(EditorInfo(), SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first(),
                KeyboardElement.ALPHABET, splitLayoutEnabled = true).first
            assertTrue(keyboard.sortedKeys.all { it.width > 0 && it.height > 0 })
            assertTrue(keyboard.sortedKeys.all { it.x >= 0 && it.x + it.width <= keyboard.mOccupiedWidth + 1 })
            val left = keyboard.getKey('t'.code)!!
            val right = keyboard.getKey('y'.code)!!
            assertTrue(right.x - left.x - left.width > keyboard.mOccupiedWidth / 3)
        }
    }

    @Test fun disablingSymbolUtilityKeysKeepsTheSpacebarGeometry() {
        withAppearancePreferences {
            latinIME.prefs().edit().putBoolean(Settings.PREF_SHOW_NUMPAD_KEY, false).commit()
            Settings.getInstance().onSharedPreferenceChanged(latinIME.prefs(), null)
            val subtype = SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first()
            val alphabet = buildKeyboard(EditorInfo(), subtype, KeyboardElement.ALPHABET, dpadKeyEnabled = false).first
            val symbols = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS, dpadKeyEnabled = false).first
            assertTrue(symbols.sortedKeys.none { it.code == KeyCode.NUMPAD || it.code == KeyCode.DPAD })
            assertEquals(alphabet.getKey(Constants.CODE_SPACE)!!.x, symbols.getKey(Constants.CODE_SPACE)!!.x)
            assertEquals(alphabet.getKey(Constants.CODE_SPACE)!!.width, symbols.getKey(Constants.CODE_SPACE)!!.width)
        }
    }

    @Test fun numpadVisibilityIsIndependentOfDpadAndPartOfKeyboardIdentity() {
        withAppearancePreferences {
            val subtype = SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first()
            val shown = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS, dpadKeyEnabled = false).first
            assertTrue(shown.sortedKeys.any { it.code == KeyCode.NUMPAD })
            assertTrue(shown.sortedKeys.none { it.code == KeyCode.DPAD })
            latinIME.prefs().edit().putBoolean(Settings.PREF_SHOW_NUMPAD_KEY, false).commit()
            Settings.getInstance().onSharedPreferenceChanged(latinIME.prefs(), null)
            val hidden = buildKeyboard(EditorInfo(), subtype, KeyboardElement.SYMBOLS).first
            assertTrue(hidden.sortedKeys.none { it.code == KeyCode.NUMPAD })
            assertTrue(hidden.sortedKeys.any { it.code == KeyCode.DPAD })
            assertTrue(shown.mId != hidden.mId.copy(dpadKeyEnabled = false))
        }
    }

    private fun appearanceKeyboard() = buildKeyboard(EditorInfo(),
        SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first(), KeyboardElement.ALPHABET).first

    private fun setAppearanceFloat(prefix: String, value: Float) {
        latinIME.prefs().edit().putFloat(helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(prefix, 0, 2), value).commit()
        Settings.getInstance().onSharedPreferenceChanged(latinIME.prefs(), null)
    }

    private fun withAppearancePreferences(block: () -> Unit) {
        val preferences = latinIME.prefs()
        val old = preferences.all.toMap()
        try {
            preferences.edit().clear().putBoolean(Settings.PREF_THEME_KEY_BORDERS, true).commit()
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
            block()
        } finally {
            helium314.keyboard.settings.preferences.restorePreferenceSnapshot(preferences, old)
            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
        }
    }

    private fun buildKeyboard(
        editorInfo: EditorInfo,
        subtype: InputMethodSubtype,
        element: KeyboardElement,
        numberRowEnabled: Boolean = false,
        dpadKeyEnabled: Boolean = true,
        secondaryLocales: List<Locale>? = null,
        splitLayoutEnabled: Boolean = false,
    ): Pair<Keyboard, List<List<KeyParams>>> {
        val layoutParams = KeyboardLayoutSet.Params()
        val editorInfoField = KeyboardLayoutSet.Params::class.java.getDeclaredField("editorInfo").apply { isAccessible = true }
        editorInfoField.set(layoutParams, editorInfo)
        val subtypeField = KeyboardLayoutSet.Params::class.java.getDeclaredField("subtype").apply { isAccessible = true }
        subtypeField.set(layoutParams, RichInputMethodSubtype.get(subtype))
        val widthField = KeyboardLayoutSet.Params::class.java.getDeclaredField("keyboardWidth").apply { isAccessible = true }
        widthField.setInt(layoutParams, 500)
        val heightField = KeyboardLayoutSet.Params::class.java.getDeclaredField("keyboardHeight").apply { isAccessible = true }
        heightField.setInt(layoutParams, 300)
        layoutParams.numberRowEnabled = numberRowEnabled
        layoutParams.dpadKeyEnabled = dpadKeyEnabled
        layoutParams.numpadKeyEnabled = Settings.getValues().mShowsNumpadKey
        layoutParams.isSplitLayoutEnabled = splitLayoutEnabled

        val keysInRowsField = KeyboardBuilder::class.java.getDeclaredField("keysInRows").apply { isAccessible = true }

        val id = KeyboardId(element, layoutParams)
        val keyboardParams = KeyboardParams(UniqueKeysCache.NO_CACHE)
        secondaryLocales?.let {
            KeyboardParams::class.java.getDeclaredField("mSecondaryLocales").apply { isAccessible = true }
                .set(keyboardParams, it)
        }
        val builder = KeyboardBuilder(latinIME, keyboardParams)
        builder.load(id)
        @Suppress("UNCHECKED_CAST")
        return builder.build() to keysInRowsField.get(builder) as ArrayList<ArrayList<KeyParams>>
    }
}

@Implements(ProximityInfo::class)
class ShadowProximityInfo {
    @Implementation
    fun createNativeProximityInfo(tpc: TouchPositionCorrection): Long = 0
}
