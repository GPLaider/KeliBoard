// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.settings.layouts.VISUAL_SPECIAL_KEYS
import helium314.keyboard.settings.layouts.VisualKey
import helium314.keyboard.settings.layouts.VisualKeyStyle
import helium314.keyboard.settings.layouts.VisualLayout
import helium314.keyboard.settings.layouts.VisualLayoutCodec
import helium314.keyboard.settings.layouts.VisualLayoutParseResult
import helium314.keyboard.settings.layouts.VisualVisibilityRule
import helium314.keyboard.settings.layouts.newVisualKeyId
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowInputMethodManager2::class,
    ShadowProximityInfo::class,
])
class VisualLayoutCodecTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)

    @Test fun allBuiltInSecondaryAndSampleMainLayoutsRoundTripValid() {
        val layoutTypes = listOf(
            LayoutType.FUNCTIONAL,
            LayoutType.NUMBER_ROW,
            LayoutType.SYMBOLS,
            LayoutType.MORE_SYMBOLS,
            LayoutType.DPAD,
            LayoutType.NUMPAD,
        )
        for (type in layoutTypes) {
            val names = LayoutUtils.getAvailableLayouts(type, latinIME)
            assertTrue(names.isNotEmpty(), "No layouts found for $type")
            for (name in names) {
                val raw = LayoutUtils.getContent(type, name, latinIME)
                val parsed = VisualLayoutCodec.parse(raw, type)
                assertTrue(
                    parsed is VisualLayoutParseResult.Success,
                    "Could not parse $type/$name: $parsed",
                )
                val serialized = VisualLayoutCodec.serialize(parsed.layout)
                assertTrue(
                    LayoutUtilsCustom.checkLayout(serialized, latinIME),
                    "Serialized $type/$name is invalid:\n$serialized",
                )
            }
        }
        for (name in listOf("qwerty", "dvorak", "korean", "korean_cheonjiin")) {
            val raw = LayoutUtils.getContent(LayoutType.MAIN, name, latinIME)
            val parsed = VisualLayoutCodec.parse(raw, LayoutType.MAIN)
            assertTrue(
                parsed is VisualLayoutParseResult.Success,
                "Could not parse MAIN/$name: $parsed",
            )
            val serialized = VisualLayoutCodec.serialize(parsed.layout)
            assertTrue(
                LayoutUtilsCustom.checkLayout(serialized, latinIME),
                "Serialized MAIN/$name is invalid:\n$serialized",
            )
        }
    }

    @Test fun terminalPresetsAreDiscoverableAndValid() {
        assertTrue("functional_keys_terminal" in LayoutUtils.getAvailableLayouts(LayoutType.FUNCTIONAL, latinIME))
        assertTrue("number_row_terminal" in LayoutUtils.getAvailableLayouts(LayoutType.NUMBER_ROW, latinIME))

        val functionalContent = LayoutUtils.getContent(LayoutType.FUNCTIONAL, "functional_keys_terminal", latinIME)
        assertTrue(
            LayoutUtilsCustom.checkLayout(functionalContent, latinIME),
            "functional_keys_terminal is invalid",
        )

        val numberRowContent = LayoutUtils.getContent(LayoutType.NUMBER_ROW, "number_row_terminal", latinIME)
        assertTrue(
            LayoutUtilsCustom.checkLayout(numberRowContent, latinIME),
            "number_row_terminal is invalid",
        )
        val parsed = VisualLayoutCodec.parse(numberRowContent, LayoutType.NUMBER_ROW)
        assertTrue(parsed is VisualLayoutParseResult.Success, "Could not parse number_row_terminal: $parsed")
        val rows = parsed.layout.rows
        assertEquals(1, rows.size)
        val keys = rows.single()
        assertEquals(10, keys.size)
        assertEquals(
            listOf("`", "~", "#", "$", "|", "/", "-", "_", "[", "]"),
            keys.map { it.shiftedLabel },
        )
    }

    @Test fun untouchedComplexSelectorsArePreservedLosslesslyWhenEditingOneKey() {
        val raw = LayoutUtils.getContent(LayoutType.FUNCTIONAL, "functional_keys", latinIME)
        val parsed = VisualLayoutCodec.parse(raw, LayoutType.FUNCTIONAL)
        assertTrue(parsed is VisualLayoutParseResult.Success, "Could not parse functional_keys: $parsed")
        val layout = parsed.layout
        val rows = layout.rows.mapIndexed { rowIndex, row ->
            if (rowIndex != layout.rows.lastIndex) {
                row
            } else {
                row.mapIndexed { keyIndex, key ->
                    if (keyIndex == row.lastIndex) {
                        key.edited(width = 0.16f, labelFlags = 1073741824)
                    } else {
                        key
                    }
                }
            }
        }
        val serialized = VisualLayoutCodec.serialize(VisualLayout(rows))
        for (expected in listOf("\"variation_selector\"", "\"email\"", "\"uri\"", "\"languageKeyEnabled\"")) {
            assertTrue(expected in serialized, "Serialized layout is missing $expected:\n$serialized")
        }
        assertTrue(
            LayoutUtilsCustom.checkLayout(serialized, latinIME),
            "Serialized edited functional_keys is invalid:\n$serialized",
        )
    }

    @Test fun editingPropertiesAndSpecialKeyPresetsProduceValidLayouts() {
        val editedKeys = listOf(
            VisualKey(id = newVisualKeyId(), label = "a").edited(label = "b"),
            VisualKey(id = newVisualKeyId(), label = "ctrl", style = VisualKeyStyle.FUNCTION)
                .edited(code = KeyCode.CTRL_LOCK),
            VisualKey(id = newVisualKeyId(), label = "a").edited(shiftedLabel = "A"),
            VisualKey(id = newVisualKeyId(), label = "a").edited(popups = listOf("!", "@", "?")),
            VisualKey(id = newVisualKeyId(), label = "a").edited(width = 0.25f),
            VisualKey(id = newVisualKeyId(), label = "a").edited(style = VisualKeyStyle.NORMAL),
            VisualKey(id = newVisualKeyId(), label = "a").edited(style = VisualKeyStyle.FUNCTION),
            VisualKey(id = newVisualKeyId(), label = "a").edited(style = VisualKeyStyle.SPACE),
            VisualKey(id = newVisualKeyId(), label = "a").edited(style = VisualKeyStyle.ACTION),
            VisualKey(id = newVisualKeyId(), label = "a")
                .edited(style = VisualKeyStyle.PLACEHOLDER, width = 0.2f),
        )
        val visibilityKeys = VisualVisibilityRule.entries.map { rule ->
            VisualKey(id = newVisualKeyId(), label = "a", visibility = rule)
        }
        val serializedEdited = VisualLayoutCodec.serialize(
            VisualLayout((editedKeys + visibilityKeys).chunked(10))
        )
        assertTrue(
            LayoutUtilsCustom.checkLayout(serializedEdited, latinIME),
            "Serialized edited layout is invalid:\n$serializedEdited",
        )

        val presetKeys = VISUAL_SPECIAL_KEYS.map { preset ->
            VisualKey(
                id = newVisualKeyId(),
                label = preset.label,
                code = preset.code,
                width = preset.width,
                style = preset.style,
            )
        }
        val serializedPresets = VisualLayoutCodec.serialize(VisualLayout(presetKeys.chunked(10)))
        assertTrue(
            LayoutUtilsCustom.checkLayout(serializedPresets, latinIME),
            "Serialized preset layout is invalid:\n$serializedPresets",
        )
    }

    @Test fun invalidJsonReturnsFailureAndBlankReturnsStarterLayout() {
        val failure = VisualLayoutCodec.parse("[{\"label\":", LayoutType.MAIN)
        assertTrue(
            failure is VisualLayoutParseResult.Failure,
            "Expected failure for malformed JSON, got $failure",
        )

        for (type in listOf(LayoutType.FUNCTIONAL, LayoutType.MAIN)) {
            val parsed = VisualLayoutCodec.parse("", type)
            assertTrue(
                parsed is VisualLayoutParseResult.Success,
                "Expected starter layout for blank $type input, got $parsed",
            )
            val serialized = VisualLayoutCodec.serialize(parsed.layout)
            assertTrue(
                LayoutUtilsCustom.checkLayout(serialized, latinIME),
                "Starter layout for $type is invalid:\n$serialized",
            )
        }
    }
}
