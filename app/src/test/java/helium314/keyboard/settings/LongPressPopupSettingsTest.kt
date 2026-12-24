// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowProximityInfo
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.internal.KeyboardBuilder
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.UniqueKeysCache
import helium314.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.POPUP_KEYS_LANGUAGE
import helium314.keyboard.latin.utils.POPUP_KEYS_LANGUAGE_PRIORITY
import helium314.keyboard.latin.utils.POPUP_KEYS_LAYOUT
import helium314.keyboard.latin.utils.POPUP_KEYS_NUMBER
import helium314.keyboard.latin.utils.POPUP_KEYS_ORDER_DEFAULT
import helium314.keyboard.latin.utils.POPUP_KEYS_SYMBOLS
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.getEnabledPopupKeys
import helium314.keyboard.latin.utils.mainLayoutName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.preferences.restorePreferenceSnapshot
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class LongPressPopupSettingsTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)
    private val prefs get() = latinIME.prefs()

    @Test fun presetsReuseExistingFormatAndStayAligned() {
        assertEquals(
            listOf(
                POPUP_KEYS_NUMBER,
                POPUP_KEYS_SYMBOLS,
                POPUP_KEYS_LANGUAGE_PRIORITY,
                POPUP_KEYS_LAYOUT,
                POPUP_KEYS_LANGUAGE,
            ),
            getEnabledPopupKeys(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder),
        )
        assertEquals(
            listOf(POPUP_KEYS_LANGUAGE_PRIORITY, POPUP_KEYS_NUMBER, POPUP_KEYS_LAYOUT, POPUP_KEYS_SYMBOLS, POPUP_KEYS_LANGUAGE),
            getEnabledPopupKeys(LANGUAGE_FIRST_ORDERS.popupOrder),
        )
        assertTrue(
            LANGUAGE_FIRST_ORDERS.popupOrder != POPUP_KEYS_ORDER_DEFAULT,
            "language-first preset must stay distinct from the legacy default #2985 order",
        )
        assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)

        val languageEntries = parsePopupOrder(LANGUAGE_FIRST_ORDERS.popupOrder)
        assertEquals(5, languageEntries.size)
        assertTrue(languageEntries.all { it.enabled })
        assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, serializePopupOrder(languageEntries))

        val entries = parsePopupOrder(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder)
        assertEquals(5, entries.size)
        assertTrue(entries.all { it.enabled })
        assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, serializePopupOrder(entries))

        val custom = "symbols:true|number:false|language_priority:true|layout:false|language:true"
        assertEquals(custom, serializePopupOrder(parsePopupOrder(custom)))
        assertEquals(listOf(POPUP_KEYS_SYMBOLS, POPUP_KEYS_LANGUAGE_PRIORITY, POPUP_KEYS_LANGUAGE), getEnabledPopupKeys(custom))
    }

    @Test fun classificationDoesNotTreatMismatchedLegacyOrCustomAsAlignedPresets() {
        assertEquals(
            PopupOrderChoice.DEFAULT,
            classifyPopupOrderChoice(Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER),
        )
        assertEquals(
            PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST,
            classifyPopupOrderChoice(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder),
        )
        assertEquals(
            PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST,
            classifyPopupOrderChoice(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder),
        )
        assertEquals(
            PopupOrderChoice.CUSTOM,
            classifyPopupOrderChoice(LANGUAGE_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder),
        )
        assertEquals(
            PopupOrderChoice.CUSTOM,
            classifyPopupOrderChoice(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, Defaults.PREF_POPUP_KEYS_HINT_ORDER),
        )
        assertEquals(
            PopupOrderChoice.CUSTOM,
            classifyPopupOrderChoice("symbols:true|number:true|layout:true|language:true|language_priority:true", Defaults.PREF_POPUP_KEYS_HINT_ORDER),
        )
        assertEquals(
            PopupOrderChoice.CUSTOM,
            classifyPopupOrderChoice(POPUP_KEYS_ORDER_DEFAULT, POPUP_KEYS_ORDER_DEFAULT),
        )
    }

    @Test fun layoutStateInheritsGlobalAndKeepsPartialOverrides() {
        val globalDefault = resolvePopupOrderState(
            null, null, Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER
        )
        assertEquals(PopupOrderChoice.DEFAULT, globalDefault.choice)
        assertFalse(globalDefault.hasOverride)
        assertFalse(globalDefault.isPartialOverride)

        val plain = SettingsSubtype(Locale.ITALIAN, "")
        val inherits = resolveLayoutPopupOrderState(plain, globalDefault)
        assertTrue(inherits.usesGlobal)
        assertFalse(inherits.hasOverride)
        assertEquals(Defaults.PREF_POPUP_KEYS_ORDER, inherits.popupOrder)
        assertEquals(Defaults.PREF_POPUP_KEYS_HINT_ORDER, inherits.hintOrder)

        val globalNumbers = resolvePopupOrderState(
            NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder,
            NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
            Defaults.PREF_POPUP_KEYS_ORDER,
            Defaults.PREF_POPUP_KEYS_HINT_ORDER,
        )
        val popupOnly = plain.with(ExtraValue.POPUP_ORDER, LANGUAGE_FIRST_ORDERS.popupOrder)
        val partial = resolveLayoutPopupOrderState(popupOnly, globalNumbers)
        assertTrue(partial.hasOverride)
        assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, partial.popupOverride)
        assertEquals(null, partial.hintOverride)
        assertTrue(partial.isPartialOverride)
        assertFalse(partial.usesGlobal)
        assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, partial.popupOrder)
        assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder, partial.hintOrder)
        assertEquals(PopupOrderChoice.CUSTOM, partial.choice)

        val globalLanguage = resolvePopupOrderState(
            LANGUAGE_FIRST_ORDERS.popupOrder,
            LANGUAGE_FIRST_ORDERS.hintOrder,
            Defaults.PREF_POPUP_KEYS_ORDER,
            Defaults.PREF_POPUP_KEYS_HINT_ORDER,
        )
        val partialInheritedChanged = resolveLayoutPopupOrderState(popupOnly, globalLanguage)
        assertEquals(globalLanguage.hintOrder, partialInheritedChanged.hintOrder)
        assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, partialInheritedChanged.popupOrder)
        assertEquals(PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST, partialInheritedChanged.choice)

        val hintOnly = plain.with(ExtraValue.HINT_ORDER, LANGUAGE_FIRST_ORDERS.hintOrder)
        val partialHint = resolveLayoutPopupOrderState(hintOnly, globalNumbers)
        assertTrue(partialHint.isPartialOverride)
        assertEquals(null, partialHint.popupOverride)
        assertEquals(globalNumbers.popupOrder, partialHint.popupOrder)
        assertEquals(LANGUAGE_FIRST_ORDERS.hintOrder, partialHint.hintOrder)

        val full = plain.withPopupOrders(
            NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder,
            NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
        )
        val fullState = resolveLayoutPopupOrderState(full, globalLanguage)
        assertFalse(fullState.isPartialOverride)
        assertFalse(fullState.usesGlobal)
        assertEquals(PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST, fullState.choice)
    }

    @Test fun applyingGlobalOrdersIsAtomicAndDoesNotWriteWhenUnchanged() {
        withPreferenceSnapshot {
            prefs.edit().clear().commit()
            val initial = resolveGlobalPopupOrderState(prefs)
            assertEquals(PopupOrderChoice.DEFAULT, initial.choice)
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_ORDER))
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_HINT_ORDER))

            assertFalse(applyGlobalPopupOrders(prefs, null, null))
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_ORDER))
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_HINT_ORDER))

            assertTrue(applyGlobalPopupOrders(
                prefs,
                NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder,
                NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
            ))
            assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null))
            assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder, prefs.getString(Settings.PREF_POPUP_KEYS_HINT_ORDER, null))
            assertEquals(PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST, resolveGlobalPopupOrderState(prefs).choice)

            assertFalse(applyGlobalPopupOrders(
                prefs,
                NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder,
                NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
            ))

            assertTrue(applyGlobalPopupOrders(prefs, null, null))
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_ORDER))
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_HINT_ORDER))
            assertEquals(PopupOrderChoice.DEFAULT, resolveGlobalPopupOrderState(prefs).choice)

            assertTrue(applyGlobalPopupOrders(prefs, LANGUAGE_FIRST_ORDERS.popupOrder, null))
            assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null))
            assertFalse(prefs.contains(Settings.PREF_POPUP_KEYS_HINT_ORDER))
        }
    }

    @Test fun layoutOrdersUpdateBothOverridesTogetherAndResetBoth() {
        val original = SettingsSubtype(Locale.ITALIAN, "KeyboardLayoutSet=MAIN:qwerty,MorePopups=all")
        val updated = original.withPopupOrders(
            NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder,
            NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
        )
        assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, updated.getExtraValueOf(ExtraValue.POPUP_ORDER))
        assertEquals(NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder, updated.getExtraValueOf(ExtraValue.HINT_ORDER))
        assertEquals("all", updated.getExtraValueOf(ExtraValue.MORE_POPUPS))
        assertEquals("MAIN:qwerty", updated.getExtraValueOf(ExtraValue.KEYBOARD_LAYOUT_SET))

        val popupOnly = updated.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, null)
        assertEquals(LANGUAGE_FIRST_ORDERS.popupOrder, popupOnly.getExtraValueOf(ExtraValue.POPUP_ORDER))
        assertEquals(null, popupOnly.getExtraValueOf(ExtraValue.HINT_ORDER))
        assertEquals("all", popupOnly.getExtraValueOf(ExtraValue.MORE_POPUPS))

        val reset = popupOnly.withPopupOrders(null, null)
        assertEquals(original.extraValues, reset.extraValues)
        assertFalse(reset.hasExtraValueOf(ExtraValue.POPUP_ORDER))
        assertFalse(reset.hasExtraValueOf(ExtraValue.HINT_ORDER))
    }

    @Test fun currentKeyboardOverrideIsDetectedFromSelectedSubtype() {
        withPreferenceSnapshot {
            prefs.edit().clear().commit()
            assertFalse(currentKeyboardHasPopupOverride(prefs))

            val popupOnly = SettingsSubtype(Locale.ITALIAN, "")
                .with(ExtraValue.POPUP_ORDER, LANGUAGE_FIRST_ORDERS.popupOrder)
            prefs.edit().putString(Settings.PREF_SELECTED_SUBTYPE, popupOnly.toPref()).commit()
            assertTrue(currentKeyboardHasPopupOverride(prefs))

            val hintOnly = SettingsSubtype(Locale.ITALIAN, "")
                .with(ExtraValue.HINT_ORDER, LANGUAGE_FIRST_ORDERS.hintOrder)
            prefs.edit().putString(Settings.PREF_SELECTED_SUBTYPE, hintOnly.toPref()).commit()
            assertTrue(currentKeyboardHasPopupOverride(prefs))

            val plain = SettingsSubtype(Locale.ITALIAN, "")
            prefs.edit().putString(Settings.PREF_SELECTED_SUBTYPE, plain.toPref()).commit()
            assertFalse(currentKeyboardHasPopupOverride(prefs))
        }
    }

    @Test fun previewMatchesRealKeyboardWithoutWritingPreferences() {
        val base = resourceSubtype("it", "qwerty")
        for (pair in listOf(NUMBERS_SYMBOLS_FIRST_ORDERS, LANGUAGE_FIRST_ORDERS)) {
            val before = prefs.all.toMap()
            val preview = buildLongPressPreview(latinIME, base, pair.popupOrder, pair.hintOrder)
            assertEquals(before, prefs.all.toMap())
            assertPreviewMatchesKeyboard(base, pair, preview)
        }

        val numbers = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        )
        assertEquals(listOf("e", "u", "i", "o", "a"), numbers.keys.map { it.label })
        assertEquals(listOf("3", "7", "8", "9", "@"), numbers.keys.map { it.holdResult })
        assertEquals(listOf("3", "7", "8", "9", "@"), numbers.keys.map { it.cornerHint })

        val language = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        )
        assertEquals(numbers.keys.map { it.label }, language.keys.map { it.label })
        assertEquals(listOf("è", "ù", "ì", "ò", "à"), language.keys.map { it.holdResult })
        assertEquals(listOf("è", "ù", "ì", "ò", "à"), language.keys.map { it.cornerHint })
    }

    @Test fun italianPresetsMatchLowercaseAndCapsLockBehavior() {
        val base = resourceSubtype("it", "qwerty")
        val numbers = base.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        val language = base.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        val legacy = base.withPopupOrders(Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER)

        val legacyKeyboard = buildKeyboard(legacy, KeyboardElement.ALPHABET)
        assertEquals("è", firstOutput(legacyKeyboard.key("e")))
        assertEquals("3", legacyKeyboard.key("e").hintLabel)

        val lowerNumbers = buildKeyboard(numbers, KeyboardElement.ALPHABET)
        val expectedLowerNumbers = mapOf("e" to "3", "u" to "7", "i" to "8", "o" to "9", "a" to "@")
        for ((label, expected) in expectedLowerNumbers) {
            val key = lowerNumbers.key(label)
            assertEquals(expected, firstOutput(key), "lower numbers $label")
            assertEquals(expected, key.hintLabel, "lower hint $label")
            assertTrue(popupOutputs(key).size > 1, "all alternatives remain enabled for $label")
        }
        assertTrue("è" in popupOutputs(lowerNumbers.key("e")))

        val lowerLanguage = buildKeyboard(language, KeyboardElement.ALPHABET)
        val expectedLowerLanguage = mapOf("e" to "è", "u" to "ù", "i" to "ì", "o" to "ò", "a" to "à")
        for ((label, expected) in expectedLowerLanguage) {
            val key = lowerLanguage.key(label)
            assertEquals(expected, firstOutput(key), "lower language $label")
            assertEquals(expected, key.hintLabel, "language hint $label")
            assertTrue(popupOutputs(key).size > 1, "all alternatives remain enabled for $label")
        }
        assertTrue("3" in popupOutputs(lowerLanguage.key("e")))

        val capsNumbers = buildKeyboard(numbers, KeyboardElement.ALPHABET_SHIFT_LOCKED)
        val expectedCapsNumbers = mapOf("E" to "#", "U" to "&", "I" to "*", "O" to "(", "A" to "@")
        for ((label, expected) in expectedCapsNumbers) {
            val key = capsNumbers.key(label)
            assertEquals(expected, firstOutput(key), "caps numbers $label")
            assertEquals(expected, key.hintLabel, "caps hint $label")
        }
        assertTrue("È" in popupOutputs(capsNumbers.key("E")))

        val capsLanguage = buildKeyboard(language, KeyboardElement.ALPHABET_SHIFT_LOCKED)
        val expectedCapsLanguage = mapOf("E" to "È", "U" to "Ù", "I" to "Ì", "O" to "Ò", "A" to "À")
        for ((label, expected) in expectedCapsLanguage) {
            val key = capsLanguage.key(label)
            assertEquals(expected, firstOutput(key), "caps language $label")
            assertEquals(expected, key.hintLabel, "caps language hint $label")
        }
    }

    @Test fun polishSKeepsLanguageCharAndCustomMismatchedHintWorking() {
        val base = resourceSubtype("pl", "qwerty")
        val language = buildKeyboard(
            base.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder),
            KeyboardElement.ALPHABET,
        )
        val numbers = buildKeyboard(
            base.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder),
            KeyboardElement.ALPHABET,
        )
        assertEquals("ś", firstOutput(language.key("s")))
        assertEquals("ś", language.key("s").hintLabel)
        assertTrue("#" in popupOutputs(language.key("s")))

        assertEquals("#", firstOutput(numbers.key("s")))
        assertEquals("#", numbers.key("s").hintLabel)
        assertTrue("ś" in popupOutputs(numbers.key("s")))

        val legacyOrders = PopupOrderPair(
            Defaults.PREF_POPUP_KEYS_ORDER,
            Defaults.PREF_POPUP_KEYS_HINT_ORDER,
        )
        assertEquals(
            PopupOrderChoice.DEFAULT,
            classifyPopupOrderChoice(legacyOrders.popupOrder, legacyOrders.hintOrder),
        )
        val legacy = buildKeyboard(
            base.withPopupOrders(legacyOrders.popupOrder, legacyOrders.hintOrder),
            KeyboardElement.ALPHABET,
        )
        assertEquals("ś", firstOutput(legacy.key("s")))
        assertEquals("#", legacy.key("s").hintLabel)

        val customOrders = PopupOrderPair(
            LANGUAGE_FIRST_ORDERS.popupOrder,
            NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
        )
        assertEquals(
            PopupOrderChoice.CUSTOM,
            classifyPopupOrderChoice(customOrders.popupOrder, customOrders.hintOrder),
        )
        val custom = buildKeyboard(
            base.withPopupOrders(customOrders.popupOrder, customOrders.hintOrder),
            KeyboardElement.ALPHABET,
        )
        assertEquals("ś", firstOutput(custom.key("s")))
        assertEquals("#", custom.key("s").hintLabel)

        val numbersPreview = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        )
        val languagePreview = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        )
        assertEquals(numbersPreview.keys.map { it.label }, languagePreview.keys.map { it.label })
        assertTrue("s" in languagePreview.keys.map { it.label })
        val sNumbers = numbersPreview.keys.single { it.label == "s" }
        assertEquals("#", sNumbers.holdResult)
        assertEquals("#", sNumbers.cornerHint)
        val sLanguage = languagePreview.keys.single { it.label == "s" }
        assertEquals("ś", sLanguage.holdResult)
        assertEquals("ś", sLanguage.cornerHint)

        withPreferenceSnapshot {
            prefs.edit().clear().commit()
            val popupOnly = base.with(ExtraValue.POPUP_ORDER, LANGUAGE_FIRST_ORDERS.popupOrder)
            val state = resolveLayoutPopupOrderState(popupOnly, prefs)
            assertTrue(state.isPartialOverride)
            val inherited = buildKeyboard(popupOnly, KeyboardElement.ALPHABET)
            assertEquals("ś", firstOutput(inherited.key("s")))
            assertEquals("#", inherited.key("s").hintLabel)
        }
    }

    @Test fun greekLanguageFirstKeepsNumberHintAndAccents() {
        val base = resourceSubtype("el", "greek")
        val language = buildKeyboard(
            base.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder),
            KeyboardElement.ALPHABET,
        )
        val varsigma = language.key("ς")
        assertEquals("2", firstOutput(varsigma))
        assertEquals("2", varsigma.hintLabel)

        val epsilon = language.key("ε")
        assertEquals("έ", firstOutput(epsilon))
        assertEquals("έ", epsilon.hintLabel)
        assertTrue("3" in popupOutputs(epsilon))
        assertTrue(popupOutputs(epsilon).size > 1)
    }

    @Test fun arabicPresetsKeepDottedMarksAndBidiLabelsIntact() {
        val base = resourceSubtype("ar", "arabic")
        val numbers = base.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        val language = base.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        val numbersKeyboard = buildKeyboard(numbers, KeyboardElement.ALPHABET)
        val languageKeyboard = buildKeyboard(language, KeyboardElement.ALPHABET)

        for ((label, expectedNumbers, expectedLanguage) in listOf(
            Triple("ق", "٤", "ڨ"),
            Triple("ف", "٥", "ڤ"),
            Triple("ش", "٬", "ڜ"),
        )) {
            assertEquals(expectedNumbers, firstOutput(numbersKeyboard.key(label)), "numbers $label")
            assertEquals(expectedNumbers, numbersKeyboard.key(label).hintLabel, "numbers hint $label")
            assertEquals(expectedLanguage, firstOutput(languageKeyboard.key(label)), "language $label")
            assertEquals(expectedLanguage, languageKeyboard.key(label).hintLabel, "language hint $label")
            assertTrue(expectedLanguage in popupOutputs(numbersKeyboard.key(label)))
            assertTrue(expectedNumbers in popupOutputs(languageKeyboard.key(label)))
        }

        val dottedMarks = listOf("ّ◌", "ْ◌", "َ◌", "ِ◌", "ُ◌", "ٍ◌", "ً◌", "ٌ◌", "ٓ◌", "ٰ◌", "ٕ◌", "ٔ◌", "ٖ◌")
        for (keyboard in listOf(numbersKeyboard, languageKeyboard)) {
            val punctuation = keyboard.key(".")
            val labels = punctuation.popupKeys.orEmpty().mapNotNull { it.mLabel }
            assertTrue(labels.containsAll(dottedMarks), "dotted marks must stay intact: $labels")
            assertTrue(labels.contains("ـــ"))
        }

        val preview = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        )
        assertEquals(listOf("ق", "ف", "ه", "ش", "ي"), preview.keys.map { it.label })
        assertPreviewMatchesKeyboard(base, LANGUAGE_FIRST_ORDERS, preview)
        val he = preview.keys.single { it.label == "ه" }
        assertEquals("ه\u200D", he.holdResult)
        assertEquals("ﻫ", he.holdDisplay)
        assertFalse(preview.keys.any { it.label.startsWith("!") })
    }

    @Test fun arabicAndPersianAlefHintsFollowFirstPopup() {
        val affected = setOf(
            Triple("ar", "arabic", LANGUAGE_FIRST_ORDERS),
            Triple("ar", "arabic_pc", LANGUAGE_FIRST_ORDERS),
            Triple("ar", "arabic_hijai", NUMBERS_SYMBOLS_FIRST_ORDERS),
            Triple("ar", "arabic_hijai", LANGUAGE_FIRST_ORDERS),
            Triple("fa", "farsi", LANGUAGE_FIRST_ORDERS),
        )
        for ((tag, layout) in listOf("ar" to "arabic", "ar" to "arabic_pc", "ar" to "arabic_hijai", "fa" to "farsi")) {
            val base = resourceSubtype(tag, layout)
            for (orders in listOf(NUMBERS_SYMBOLS_FIRST_ORDERS, LANGUAGE_FIRST_ORDERS)) {
                val keyboard = buildKeyboard(
                    base.withPopupOrders(orders.popupOrder, orders.hintOrder),
                    KeyboardElement.ALPHABET,
                )
                val alef = keyboard.key("ا")
                assertEquals(firstOutput(alef), alef.hintLabel, "$tag/$layout/${orders == LANGUAGE_FIRST_ORDERS}")
                if (Triple(tag, layout, orders) in affected) {
                    assertEquals("آ", firstOutput(alef), "$tag/$layout/${orders == LANGUAGE_FIRST_ORDERS}")
                    assertEquals("آ", alef.hintLabel, "$tag/$layout/${orders == LANGUAGE_FIRST_ORDERS}")
                }
                assertTrue("آ" in popupOutputs(alef))
            }
        }
    }

    @Test fun vietnamesePresetsShowChangingVowelAndDFormatives() {
        val base = resourceSubtype("vi", "qwerty")
        val numbers = base.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        val language = base.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        val numbersKeyboard = buildKeyboard(numbers, KeyboardElement.ALPHABET)
        val languageKeyboard = buildKeyboard(language, KeyboardElement.ALPHABET)

        assertEquals("3", firstOutput(numbersKeyboard.key("e")))
        assertEquals("3", numbersKeyboard.key("e").hintLabel)
        assertEquals("@", firstOutput(numbersKeyboard.key("a")))
        assertEquals("@", numbersKeyboard.key("a").hintLabel)
        assertEquals("₫", firstOutput(numbersKeyboard.key("d")))
        assertEquals("₫", numbersKeyboard.key("d").hintLabel)

        assertEquals("è", firstOutput(languageKeyboard.key("e")))
        assertEquals("è", languageKeyboard.key("e").hintLabel)
        assertEquals("à", firstOutput(languageKeyboard.key("a")))
        assertEquals("à", languageKeyboard.key("a").hintLabel)
        assertEquals("đ", firstOutput(languageKeyboard.key("d")))
        assertEquals("đ", languageKeyboard.key("d").hintLabel)

        assertTrue("ệ" in popupOutputs(numbersKeyboard.key("e")))
        assertTrue("ệ" in popupOutputs(languageKeyboard.key("e")))
        assertTrue("ở" in popupOutputs(languageKeyboard.key("o")))
        assertTrue("đ" in popupOutputs(numbersKeyboard.key("d")))

        val numbersPreview = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        )
        val languagePreview = assertIs<LongPressPreviewResult.Success>(
            buildLongPressPreview(latinIME, base, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        )
        assertPreviewMatchesKeyboard(base, NUMBERS_SYMBOLS_FIRST_ORDERS, numbersPreview)
        assertPreviewMatchesKeyboard(base, LANGUAGE_FIRST_ORDERS, languagePreview)
        assertEquals(numbersPreview.keys.map { it.label }, languagePreview.keys.map { it.label })
        assertTrue(numbersPreview.keys.map { it.holdResult } != languagePreview.keys.map { it.holdResult })
        assertTrue("e" in languagePreview.keys.map { it.label })
    }

    @Test fun spanishLatinVariantAndGermanQwertzPlusPreserveBehavior() {
        val spanish = resourceSubtype("es", "qwerty+")
        val spanishNumbers = buildKeyboard(
            spanish.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder),
            KeyboardElement.ALPHABET,
        )
        val spanishLanguage = buildKeyboard(
            spanish.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder),
            KeyboardElement.ALPHABET,
        )
        assertEquals("3", firstOutput(spanishNumbers.key("e")))
        assertEquals("3", spanishNumbers.key("e").hintLabel)
        assertEquals("é", firstOutput(spanishLanguage.key("e")))
        assertEquals("é", spanishLanguage.key("e").hintLabel)
        assertEquals("!", firstOutput(spanishNumbers.key("n")))
        assertEquals("ñ", firstOutput(spanishLanguage.key("n")))
        assertEquals("ñ", spanishLanguage.key("n").hintLabel)

        val germanBase = resourceSubtype("de-DE", "qwertz+")
        val legacy = germanBase.withPopupOrders(Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER)
        val numbers = germanBase.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
        val language = germanBase.withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        assertEquals(
            PopupOrderChoice.DEFAULT,
            classifyPopupOrderChoice(Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER),
        )
        val legacyKeyboard = buildKeyboard(legacy, KeyboardElement.ALPHABET)
        assertEquals("7", firstOutput(legacyKeyboard.key("u")))
        assertEquals("7", legacyKeyboard.key("u").hintLabel)
        assertEquals("#", firstOutput(legacyKeyboard.key("s")))
        assertEquals("#", legacyKeyboard.key("s").hintLabel)
        assertTrue("ü" in popupOutputs(legacyKeyboard.key("u")))
        assertTrue("ß" in popupOutputs(legacyKeyboard.key("s")))

        val numbersKeyboard = buildKeyboard(numbers, KeyboardElement.ALPHABET)
        for (label in listOf("u", "o", "a", "s")) {
            val key = numbersKeyboard.key(label)
            assertEquals(firstOutput(key), key.hintLabel, "de-DE+ numbers aligned hint $label")
        }
        assertEquals("7", firstOutput(numbersKeyboard.key("u")))
        assertEquals("#", firstOutput(numbersKeyboard.key("s")))
        assertTrue("ü" in popupOutputs(numbersKeyboard.key("u")))
        assertTrue("ß" in popupOutputs(numbersKeyboard.key("s")))

        val languageKeyboard = buildKeyboard(language, KeyboardElement.ALPHABET)
        for ((label, expected) in mapOf("u" to "ü", "s" to "ß", "o" to "ö", "a" to "ä")) {
            val key = languageKeyboard.key(label)
            assertEquals(expected, firstOutput(key), "de-DE+ language $label")
            assertEquals(expected, key.hintLabel, "de-DE+ language hint $label")
            assertTrue(popupOutputs(key).size > 1, "de-DE+ language keeps alternatives for $label")
        }
        assertTrue("7" in popupOutputs(languageKeyboard.key("u")))
        assertTrue("#" in popupOutputs(languageKeyboard.key("s")))

        for (element in listOf(KeyboardElement.ALPHABET_MANUAL_SHIFTED, KeyboardElement.ALPHABET_SHIFT_LOCKED)) {
            val numbersU = buildKeyboard(numbers, element).key("U")
            assertEquals("&", firstOutput(numbersU), "de-DE+ numbers $element")
            assertEquals("&", numbersU.hintLabel, "de-DE+ numbers hint $element")
            assertTrue("Ü" in popupOutputs(numbersU))

            val languageU = buildKeyboard(language, element).key("U")
            assertEquals("Ü", firstOutput(languageU), "de-DE+ language $element")
            assertEquals("Ü", languageU.hintLabel, "de-DE+ language hint $element")
            assertTrue("&" in popupOutputs(languageU))
        }
        assertPreviewMatchesKeyboard(
            germanBase,
            LANGUAGE_FIRST_ORDERS,
            assertIs(buildLongPressPreview(latinIME, germanBase, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)),
        )

        withPreferenceSnapshot {
            prefs.edit().clear().commit()
            assertEquals(PopupOrderChoice.DEFAULT, resolveGlobalPopupOrderState(prefs).choice)
            val defaultKeyboard = buildKeyboard(germanBase, KeyboardElement.ALPHABET)
            assertEquals("7", firstOutput(defaultKeyboard.key("u")))
            assertEquals("7", defaultKeyboard.key("u").hintLabel)
            assertEquals("#", firstOutput(defaultKeyboard.key("s")))
            assertEquals("#", defaultKeyboard.key("s").hintLabel)
            assertTrue("ü" in popupOutputs(defaultKeyboard.key("u")))
            assertTrue("ß" in popupOutputs(defaultKeyboard.key("s")))

            assertTrue(applyGlobalPopupOrders(prefs, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder))
            assertEquals(PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST, resolveGlobalPopupOrderState(prefs).choice)
            val presetKeyboard = buildKeyboard(germanBase, KeyboardElement.ALPHABET)
            assertEquals("ü", firstOutput(presetKeyboard.key("u")))
            assertEquals("ü", presetKeyboard.key("u").hintLabel)
            assertEquals("ß", firstOutput(presetKeyboard.key("s")))
            assertEquals("ß", presetKeyboard.key("s").hintLabel)

            assertTrue(applyGlobalPopupOrders(prefs, null, null))
            assertEquals(PopupOrderChoice.DEFAULT, resolveGlobalPopupOrderState(prefs).choice)
            val resetKeyboard = buildKeyboard(germanBase, KeyboardElement.ALPHABET)
            assertEquals("7", firstOutput(resetKeyboard.key("u")))
            assertEquals("7", resetKeyboard.key("u").hintLabel)
            assertEquals("#", firstOutput(resetKeyboard.key("s")))
            assertEquals("#", resetKeyboard.key("s").hintLabel)
        }
    }

    @Test fun alignedLetterHintRespectsDisabledHintFlag() {
        val subtype = resourceSubtype("de-DE", "qwertz+")
            .withPopupOrders(LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)
        val layoutParams = KeyboardLayoutSet.Params()
        layoutParams.editorInfo = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        layoutParams.subtype = RichInputMethodSubtype.get(subtype.toAdditionalSubtype())
        val params = KeyboardParams()
        params.mId = KeyboardId(KeyboardElement.ALPHABET, layoutParams)
        LocaleKeyboardInfos.addLocaleKeyTextsToParams(latinIME, params, LocaleKeyboardInfos.POPUP_KEYS_NORMAL)
        params.mPopupKeyOrder.addAll(getEnabledPopupKeys(LANGUAGE_FIRST_ORDERS.popupOrder))
        params.mPopupKeyHintOrder.addAll(getEnabledPopupKeys(LANGUAGE_FIRST_ORDERS.hintOrder))

        val visible = Key.KeyParams("u", params, 1f, 0, Key.BACKGROUND_TYPE_NORMAL, null)
        assertEquals("ü", visible.mHintLabel)
        assertTrue("ü" in visible.mPopupKeys.orEmpty().mapNotNull { it.displayOutput() })

        val hidden = Key.KeyParams(
            "u", params, 1f, Key.LABEL_FLAGS_DISABLE_HINT_LABEL, Key.BACKGROUND_TYPE_NORMAL, null
        )
        assertEquals(null, hidden.mHintLabel)
        assertTrue("ü" in hidden.mPopupKeys.orEmpty().mapNotNull { it.displayOutput() })
    }

    @Test fun koreanDefaultAndPresetsKeepDoubleConsonantsAvailable() {
        val koreanRaw = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.KOREAN, "korean", false)
        val korean = koreanRaw.toSettingsSubtype()
        val legacyOrders = PopupOrderPair(Defaults.PREF_POPUP_KEYS_ORDER, Defaults.PREF_POPUP_KEYS_HINT_ORDER)
        for (orders in listOf(legacyOrders, LANGUAGE_FIRST_ORDERS)) {
            val keyboard = buildKeyboard(korean.withPopupOrders(orders.popupOrder, orders.hintOrder), KeyboardElement.ALPHABET)
            val firstRow = keyboard.sortedKeys.take(5)
            assertEquals(listOf("ㅃ", "ㅉ", "ㄸ", "ㄲ", "ㅆ"), firstRow.map { firstOutput(it) }, "korean ${orders == legacyOrders}")
            if (orders == LANGUAGE_FIRST_ORDERS) {
                assertEquals(listOf("ㅃ", "ㅉ", "ㄸ", "ㄲ", "ㅆ"), firstRow.map { it.hintLabel })
            }
        }
        val numbersKeyboard = buildKeyboard(
            korean.withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder),
            KeyboardElement.ALPHABET,
        )
        val firstRow = numbersKeyboard.sortedKeys.take(5)
        assertEquals(listOf("1", "2", "3", "4", "5"), firstRow.map { firstOutput(it) })
        assertEquals(listOf("1", "2", "3", "4", "5"), firstRow.map { it.hintLabel })
        assertTrue("ㅃ" in popupOutputs(numbersKeyboard.key("ㅂ")))
        assertPreviewMatchesKeyboard(
            korean,
            LANGUAGE_FIRST_ORDERS,
            assertIs(buildLongPressPreview(latinIME, korean, LANGUAGE_FIRST_ORDERS.popupOrder, LANGUAGE_FIRST_ORDERS.hintOrder)),
        )
    }

    @Test fun missingLayoutPreviewFallsBackWithoutCrashingOrWriting() {
        val broken = SettingsSubtype(Locale.ITALIAN, "").withLayout(LayoutType.MAIN, "definitely_missing_layout")
        val before = prefs.all.toMap()
        val result = buildLongPressPreview(
            latinIME,
            broken,
            NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder,
            NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder,
        )
        assertEquals(before, prefs.all.toMap())
        assertIs<LongPressPreviewResult.Success>(result)
        assertTrue(result.keys.isNotEmpty())
    }

    @Test fun globalPreviewUsesCurrentLayoutButGlobalOrders() {
        withPreferenceSnapshot {
            prefs.edit().clear().commit()
            val localOverride = SettingsSubtype(Locale.ITALIAN, "")
                .withLayout(LayoutType.MAIN, "qwerty")
                .withPopupOrders(NUMBERS_SYMBOLS_FIRST_ORDERS.popupOrder, NUMBERS_SYMBOLS_FIRST_ORDERS.hintOrder)
            prefs.edit().putString(Settings.PREF_SELECTED_SUBTYPE, localOverride.toPref())
                .putString(Settings.PREF_POPUP_KEYS_ORDER, LANGUAGE_FIRST_ORDERS.popupOrder)
                .putString(Settings.PREF_POPUP_KEYS_HINT_ORDER, LANGUAGE_FIRST_ORDERS.hintOrder)
                .commit()

            assertTrue(currentKeyboardHasPopupOverride(prefs))
            val global = resolveGlobalPopupOrderState(prefs)
            assertEquals(PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST, global.choice)
            val layout = resolveLayoutPopupOrderState(localOverride, prefs)
            assertEquals(PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST, layout.choice)
            assertFalse(layout.usesGlobal)

            val base = currentPreviewSubtype(prefs)
            val preview = assertIs<LongPressPreviewResult.Success>(
                buildLongPressPreview(latinIME, base, global.popupOrder, global.hintOrder)
            )
            assertEquals(listOf("è", "ù", "ì", "ò", "à"), preview.keys.take(5).map { it.holdResult })
            assertEquals(listOf("è", "ù", "ì", "ò", "à"), preview.keys.take(5).map { it.cornerHint })
        }
    }

    private fun assertPreviewMatchesKeyboard(
        baseSubtype: SettingsSubtype,
        orders: PopupOrderPair,
        preview: LongPressPreviewResult,
    ) {
        val success = assertIs<LongPressPreviewResult.Success>(preview)
        assertTrue(success.keys.isNotEmpty())
        val keyboard = buildKeyboard(
            baseSubtype.withPopupOrders(orders.popupOrder, orders.hintOrder),
            KeyboardElement.ALPHABET,
        )
        for (previewKey in success.keys) {
            val actual = keyboard.sortedKeys.single { it.label == previewKey.label }
            assertEquals(actual.hintLabel, previewKey.cornerHint, "preview hint ${previewKey.label}")
            assertEquals(firstOutput(actual), previewKey.holdResult, "preview hold ${previewKey.label}")
            if (previewKey.holdDisplay != null) {
                assertEquals(actual.popupKeys!!.first().mLabel, previewKey.holdDisplay, "preview display ${previewKey.label}")
            }
            assertFalse(previewKey.label.startsWith("!"))
        }
    }

    private fun resourceSubtype(tag: String, layout: String?): SettingsSubtype {
        val subtypes = SubtypeSettings.getResourceSubtypesForLocale(Locale.forLanguageTag(tag))
        val subtype = if (layout == null) subtypes.first()
        else subtypes.first { (it.mainLayoutName() ?: "qwerty") == layout }
        return subtype.toSettingsSubtype()
    }

    private fun buildKeyboard(subtype: SettingsSubtype, element: KeyboardElement): Keyboard {
        val layoutParams = KeyboardLayoutSet.Params()
        layoutParams.editorInfo = EditorInfo()
        layoutParams.subtype = RichInputMethodSubtype.get(subtype.toAdditionalSubtype())
        layoutParams.keyboardWidth = 500
        layoutParams.keyboardHeight = 300
        layoutParams.numpadKeyEnabled = Settings.getValues().mShowsNumpadKey
        val id = KeyboardId(element, layoutParams)
        return KeyboardBuilder(latinIME, KeyboardParams(UniqueKeysCache.NO_CACHE)).load(id).build()
    }

    private fun Keyboard.key(label: String): Key = sortedKeys.first { it.label == label }

    private fun popupOutputs(key: Key): List<String> =
        key.popupKeys.orEmpty().mapNotNull { it.displayOutput() }

    private fun firstOutput(key: Key): String? =
        key.popupKeys?.firstOrNull()?.displayOutput()

    private fun PopupKeySpec.displayOutput(): String? = when {
        !mOutputText.isNullOrBlank() -> mOutputText
        mCode == KeyCode.MULTIPLE_CODE_POINTS -> mLabel
        mCode > 0 -> String(Character.toChars(mCode))
        else -> null
    }

    private fun withPreferenceSnapshot(block: () -> Unit) {
        val snapshot = prefs.all.toMap()
        try {
            block()
        } finally {
            restorePreferenceSnapshot(prefs, snapshot)
        }
    }
}
