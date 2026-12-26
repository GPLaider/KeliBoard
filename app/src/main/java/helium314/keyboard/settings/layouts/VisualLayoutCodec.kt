// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.layouts

import android.content.Context
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.util.Locale
import kotlin.math.round

sealed class VisualLayoutParseResult {
    data class Success(val layout: VisualLayout) : VisualLayoutParseResult()
    data class Failure(val errorMessage: String) : VisualLayoutParseResult()
}

object VisualLayoutCodec {
    private val lenientJson = Json {
        isLenient = true
        allowTrailingComma = true
    }

    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun parse(rawText: String, layoutType: LayoutType): VisualLayoutParseResult {
        if (rawText.isBlank()) return VisualLayoutParseResult.Success(createStarterLayout(layoutType))
        val stripped = rawText.lines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
            .trim()
        if (stripped.isEmpty()) return VisualLayoutParseResult.Success(createStarterLayout(layoutType))

        if (stripped.startsWith("[")) {
            return try {
                val element = lenientJson.parseToJsonElement(stripped)
                if (element !is JsonArray || element.isEmpty()) {
                    return VisualLayoutParseResult.Failure(
                        "Layout must be a non-empty JSON array of rows"
                    )
                }
                val rows = mutableListOf<List<VisualKey>>()
                element.forEachIndexed { rowIndex, rowElement ->
                    if (rowElement !is JsonArray || rowElement.isEmpty()) {
                        return VisualLayoutParseResult.Failure(
                            "Row ${rowIndex + 1} must be a non-empty JSON array of key objects"
                        )
                    }
                    val row = mutableListOf<VisualKey>()
                    rowElement.forEachIndexed { keyIndex, keyElement ->
                        if (keyElement !is JsonObject) {
                            return VisualLayoutParseResult.Failure(
                                "Key ${keyIndex + 1} in row ${rowIndex + 1} must be a JSON object"
                            )
                        }
                        row.add(parseVisualKey(keyElement))
                    }
                    rows.add(row)
                }
                VisualLayoutParseResult.Success(VisualLayout(rows, sourceWasSimpleText = false))
            } catch (e: Exception) {
                VisualLayoutParseResult.Failure(
                    "Invalid JSON layout: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }

        val rows = LayoutUtils.getSimpleRowStrings(rawText).mapNotNull { rowText ->
            val keys = rowText.split("\n").mapNotNull { line ->
                val tokens = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (tokens.isEmpty()) {
                    null
                } else {
                    VisualKey(
                        id = newVisualKeyId(),
                        label = tokens.first(),
                        popups = tokens.drop(1),
                    )
                }
            }
            keys.ifEmpty { null }
        }
        if (rows.isEmpty()) return VisualLayoutParseResult.Failure("Layout contains no keys")
        return VisualLayoutParseResult.Success(VisualLayout(rows, sourceWasSimpleText = true))
    }

    fun serialize(layout: VisualLayout): String {
        val rowsArray = JsonArray(layout.rows.map { row ->
            JsonArray(row.map { key -> serializeKey(key) })
        })
        return prettyJson.encodeToString(rowsArray)
    }

    fun validate(layoutContent: String, context: Context): Pair<Boolean, String?> {
        if (LayoutUtilsCustom.checkLayout(layoutContent, context)) return true to null
        val message = Log.getLog(10)
            .lastOrNull { it.tag == "LayoutUtilsCustom" }
            ?.message
            ?.lines()
            ?.take(2)
            ?.joinToString("\n")
        return false to message
    }

    private fun createStarterLayout(layoutType: LayoutType): VisualLayout {
        if (layoutType != LayoutType.FUNCTIONAL) {
            return VisualLayout(
                listOf(listOf(VisualKey(id = newVisualKeyId(), label = "a"))),
                sourceWasSimpleText = true,
            )
        }
        return VisualLayout(
            listOf(
                listOf(
                    VisualKey(id = newVisualKeyId(), label = "shift", width = 0.15f),
                    VisualKey(id = newVisualKeyId(), style = VisualKeyStyle.PLACEHOLDER),
                    VisualKey(id = newVisualKeyId(), label = "delete", width = 0.15f),
                ),
                listOf(
                    VisualKey(id = newVisualKeyId(), label = "symbol_alpha", width = 0.15f),
                    VisualKey(id = newVisualKeyId(), label = "comma"),
                    VisualKey(id = newVisualKeyId(), label = "space"),
                    VisualKey(id = newVisualKeyId(), label = "period"),
                    VisualKey(id = newVisualKeyId(), label = "action", width = 0.15f),
                ),
            ),
        )
    }

    // ---------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------

    private data class BaseFields(
        val label: String,
        val code: Int,
        val width: Float,
        val style: VisualKeyStyle,
        val groupId: Int,
        val labelFlags: Int,
        val popups: List<String>,
        val popupComplex: Boolean,
    )

    private fun parseVisualKey(element: JsonObject): VisualKey {
        val selector = selectorType(element)
        return when (selector) {
            null, "text_key", "auto_text_key" -> {
                val base = parseBaseFields(element)
                VisualKey(
                    id = newVisualKeyId(),
                    label = base.label,
                    code = base.code,
                    popups = base.popups,
                    width = base.width,
                    style = base.style,
                    groupId = base.groupId,
                    labelFlags = base.labelFlags,
                    rawNode = element,
                    hasComplexRawNode = base.popupComplex,
                )
            }
            "shift_state_selector" -> parseShiftStateSelector(element)
            "keyboard_state_selector" -> parseKeyboardStateSelector(element)
            else -> {
                // variation_selector, case_selector, layout_direction_selector, multi_text_key, ...
                val base = parseBaseFields(element)
                VisualKey(
                    id = newVisualKeyId(),
                    label = base.label,
                    code = base.code,
                    popups = base.popups,
                    width = base.width,
                    style = base.style,
                    groupId = base.groupId,
                    labelFlags = base.labelFlags,
                    rawNode = element,
                    hasComplexRawNode = true,
                )
            }
        }
    }

    private fun parseShiftStateSelector(element: JsonObject): VisualKey {
        val base = parseBaseFields(element)
        val shiftedElement = element["manualOrLocked"]
            ?: element["shiftedManual"]
            ?: element["shifted"]
            ?: element["capsLock"]
            ?: element["shiftedAutomatic"]
        val shiftedLabel = (shiftedElement as? JsonObject)?.let { representativeLabel(it) } ?: ""

        val shiftedKeys = listOf("manualOrLocked", "shiftedManual", "shifted", "capsLock", "shiftedAutomatic")
        val knownKeys = setOf("\$", "default", "unshifted") + shiftedKeys
        val otherBranches = element.keys.any { it !in knownKeys } ||
            (element.containsKey("default") && element.containsKey("unshifted")) ||
            shiftedKeys.count { element.containsKey(it) } > 1
        val nestedSelector = element.entries.any { (key, value) ->
            key != "\$" && value is JsonObject && selectorType(value) != null
        }
        return VisualKey(
            id = newVisualKeyId(),
            label = base.label,
            code = base.code,
            shiftedLabel = shiftedLabel,
            popups = base.popups,
            width = base.width,
            style = base.style,
            groupId = base.groupId,
            labelFlags = base.labelFlags,
            rawNode = element,
            hasComplexRawNode = otherBranches || nestedSelector || base.popupComplex,
        )
    }

    private fun parseKeyboardStateSelector(element: JsonObject): VisualKey {
        val branchKeys = element.keys.filterNot { it == "\$" }
        var rule: VisualVisibilityRule? = null
        var inner: JsonObject? = null
        var complex = false

        fun nestedKeys(obj: JsonObject?): List<String>? =
            obj?.takeIf { selectorType(it) == "keyboard_state_selector" }
                ?.keys?.filterNot { it == "\$" }

        when {
            branchKeys == listOf("alphabet") -> {
                rule = VisualVisibilityRule.ALPHABET
                inner = element["alphabet"] as? JsonObject
                complex = isSelector(inner)
            }
            branchKeys == listOf("symbols") -> {
                val symbolsObj = element["symbols"] as? JsonObject
                val nested = nestedKeys(symbolsObj)
                if (symbolsObj != null && nested == listOf("numpadKeyEnabled")) {
                    rule = VisualVisibilityRule.NUMPAD_KEY_ENABLED
                    inner = symbolsObj["numpadKeyEnabled"] as? JsonObject
                    complex = isSelector(inner)
                } else if (symbolsObj != null && nested == listOf("dpadKeyEnabled")) {
                    rule = VisualVisibilityRule.DPAD_KEY_ENABLED
                    inner = symbolsObj["dpadKeyEnabled"] as? JsonObject
                    complex = isSelector(inner)
                } else {
                    rule = VisualVisibilityRule.SYMBOLS
                    inner = symbolsObj
                    complex = isSelector(inner)
                }
            }
            branchKeys.size == 2 && branchKeys.toSet() == setOf("alphabet", "symbols") -> {
                rule = VisualVisibilityRule.ALPHABET_AND_SYMBOLS
                inner = element["alphabet"] as? JsonObject ?: element["symbols"] as? JsonObject
                complex = element["alphabet"] != element["symbols"] || isSelector(inner)
            }
            branchKeys == listOf("dpad") -> {
                rule = VisualVisibilityRule.DPAD
                inner = element["dpad"] as? JsonObject
                complex = isSelector(inner)
            }
            branchKeys == listOf("languageKeyEnabled") -> {
                val value = element["languageKeyEnabled"] as? JsonObject
                if (value != null && nestedKeys(value) == listOf("alphabet")) {
                    rule = VisualVisibilityRule.LANGUAGE_KEY_ENABLED
                    inner = value["alphabet"] as? JsonObject
                    complex = isSelector(inner)
                } else if (value != null && selectorType(value) == null) {
                    rule = VisualVisibilityRule.LANGUAGE_KEY_ENABLED
                    inner = value
                }
            }
            branchKeys == listOf("emojiKeyEnabled") -> {
                val value = element["emojiKeyEnabled"] as? JsonObject
                if (value != null && nestedKeys(value) == listOf("alphabet")) {
                    rule = VisualVisibilityRule.EMOJI_KEY_ENABLED
                    inner = value["alphabet"] as? JsonObject
                    complex = isSelector(inner)
                } else if (value != null && selectorType(value) == null) {
                    rule = VisualVisibilityRule.EMOJI_KEY_ENABLED
                    inner = value
                }
            }
        }

        val selectedInner: JsonObject = if (rule == null || inner == null) {
            complex = true
            element.entries.firstOrNull { it.key != "\$" && it.value is JsonObject }?.value as? JsonObject
                ?: element
        } else {
            inner
        }

        val base = parseBaseFields(selectedInner)
        val shiftedLabel = if (selectorType(selectedInner) == "shift_state_selector") {
            parseShiftStateSelector(selectedInner).shiftedLabel
        } else {
            ""
        }
        return VisualKey(
            id = newVisualKeyId(),
            label = base.label,
            code = base.code,
            shiftedLabel = shiftedLabel,
            popups = base.popups,
            width = base.width,
            style = base.style,
            visibility = rule ?: VisualVisibilityRule.ALWAYS,
            groupId = base.groupId,
            labelFlags = base.labelFlags,
            rawNode = element,
            hasComplexRawNode = complex || base.popupComplex,
        )
    }

    private fun parseBaseFields(element: JsonObject): BaseFields {
        val resolved = resolveRepresentativeObject(element)
        val (popups, popupComplex) = parsePopups(resolved)
        return BaseFields(
            label = resolved.stringField("label"),
            code = resolved.intField("code") ?: 0,
            width = resolved.floatField("width") ?: 0f,
            style = styleFromType(resolved.stringFieldOrNull("type")),
            groupId = resolved.intField("groupId") ?: 0,
            labelFlags = resolved.intField("labelFlags") ?: 0,
            popups = popups,
            popupComplex = popupComplex,
        )
    }

    private fun parsePopups(obj: JsonObject): Pair<List<String>, Boolean> {
        val popupEl = obj["popup"] as? JsonObject ?: return emptyList<String>() to false
        val labels = mutableListOf<String>()
        var complex = false
        fun addEntry(el: JsonElement?) {
            when (el) {
                is JsonObject -> {
                    val label = representativeLabel(el)
                    if (label.isNotEmpty()) labels.add(label)
                    if (!isPlainLabelOnly(el)) complex = true
                }
                is JsonArray -> el.forEach { addEntry(it) }
                null, is JsonNull -> {}
                else -> complex = true
            }
        }
        addEntry(popupEl["main"])
        addEntry(popupEl["relevant"])
        return labels to complex
    }

    private fun isPlainLabelOnly(obj: JsonObject): Boolean =
        obj.keys.all { it == "label" } && obj["label"] != null

    private fun representativeLabel(obj: JsonObject): String {
        when (selectorType(obj)) {
            "shift_state_selector" -> {
                val branch = obj["default"] ?: obj["unshifted"] ?: obj["manualOrLocked"]
                    ?: obj["shiftedManual"] ?: obj["shifted"] ?: obj["capsLock"]
                return (branch as? JsonObject)?.let { representativeLabel(it) } ?: ""
            }
            "keyboard_state_selector" -> {
                val branch = obj["alphabet"] ?: obj["symbols"] ?: obj["dpad"]
                    ?: obj["default"] ?: firstBranchObject(obj)
                return (branch as? JsonObject)?.let { representativeLabel(it) } ?: ""
            }
            "variation_selector" -> {
                val branch = obj["default"] ?: obj["normal"] ?: firstBranchObject(obj)
                return (branch as? JsonObject)?.let { representativeLabel(it) } ?: ""
            }
            "case_selector" -> {
                val branch = obj["lower"] ?: obj["upper"] ?: firstBranchObject(obj)
                return (branch as? JsonObject)?.let { representativeLabel(it) } ?: ""
            }
            "layout_direction_selector" -> {
                val branch = obj["ltr"] ?: obj["rtl"] ?: firstBranchObject(obj)
                return (branch as? JsonObject)?.let { representativeLabel(it) } ?: ""
            }
            "multi_text_key" -> return obj.stringField("label")
            else -> {}
        }
        return obj.stringField("label")
    }

    private fun resolveRepresentativeObject(obj: JsonObject): JsonObject {
        val type = selectorType(obj) ?: return obj
        if (type == "text_key" || type == "auto_text_key" || type == "multi_text_key") return obj
        val branch: JsonElement? = when (type) {
            "shift_state_selector" -> obj["default"] ?: obj["unshifted"] ?: obj["manualOrLocked"]
                ?: obj["shiftedManual"] ?: obj["shifted"] ?: obj["capsLock"]
            "keyboard_state_selector" -> obj["alphabet"] ?: obj["symbols"] ?: obj["dpad"]
                ?: obj["default"] ?: firstBranchObject(obj)
            "variation_selector" -> obj["default"] ?: obj["normal"] ?: firstBranchObject(obj)
            "case_selector" -> obj["lower"] ?: obj["upper"] ?: firstBranchObject(obj)
            "layout_direction_selector" -> obj["ltr"] ?: obj["rtl"] ?: firstBranchObject(obj)
            else -> firstBranchObject(obj)
        }
        return (branch as? JsonObject)?.let { resolveRepresentativeObject(it) } ?: obj
    }

    private fun firstBranchObject(obj: JsonObject): JsonObject? =
        obj.entries.firstOrNull { it.key != "\$" && it.value is JsonObject }?.value as? JsonObject

    private fun selectorType(obj: JsonObject): String? =
        (obj["\$"] as? JsonPrimitive)?.contentOrNull

    private fun isSelector(element: JsonElement?): Boolean =
        element is JsonObject && selectorType(element) != null

    private fun styleFromType(type: String?): VisualKeyStyle = when (type?.lowercase(Locale.US)) {
        "normal", "character" -> VisualKeyStyle.NORMAL
        "function", "modifier", "lock", "system_gui" -> VisualKeyStyle.FUNCTION
        "space", "navigation" -> VisualKeyStyle.SPACE
        "action", "enter_editing" -> VisualKeyStyle.ACTION
        "placeholder" -> VisualKeyStyle.PLACEHOLDER
        else -> VisualKeyStyle.AUTO
    }

    private fun JsonObject.stringFieldOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun JsonObject.stringField(key: String): String = stringFieldOrNull(key) ?: ""

    private fun JsonObject.intField(key: String): Int? = stringFieldOrNull(key)?.toIntOrNull()

    private fun JsonObject.floatField(key: String): Float? = stringFieldOrNull(key)?.toFloatOrNull()

    // ---------------------------------------------------------------------
    // Serialization
    // ---------------------------------------------------------------------

    private fun serializeKey(key: VisualKey): JsonElement {
        key.rawNode?.let { return it }

        val base = if (key.style == VisualKeyStyle.PLACEHOLDER) {
            buildJsonObject {
                put("type", JsonPrimitive("placeholder"))
                if (key.width != 0f) put("width", widthPrimitive(key.width))
            }
        } else {
            buildJsonObject {
                if (key.label.isNotEmpty()) put("label", JsonPrimitive(key.label))
                if (key.code != 0) put("code", JsonPrimitive(key.code))
                key.style.jsonType?.let { put("type", JsonPrimitive(it)) }
                if (key.width != 0f) put("width", widthPrimitive(key.width))
                if (key.groupId != 0) put("groupId", JsonPrimitive(key.groupId))
                if (key.labelFlags != 0) put("labelFlags", JsonPrimitive(key.labelFlags))
                if (key.popups.isNotEmpty()) {
                    put("popup", buildJsonObject {
                        put("relevant", buildJsonArray {
                            key.popups.forEach { popup ->
                                add(buildJsonObject { put("label", JsonPrimitive(popup)) })
                            }
                        })
                    })
                }
            }
        }

        var result: JsonObject = base
        if (key.style != VisualKeyStyle.PLACEHOLDER && key.shiftedLabel.isNotBlank()) {
            val shifted = buildJsonObject {
                put("label", JsonPrimitive(key.shiftedLabel))
                key.style.jsonType?.let { put("type", JsonPrimitive(it)) }
                if (key.width != 0f) put("width", widthPrimitive(key.width))
            }
            val original = base
            result = buildJsonObject {
                put("\$", JsonPrimitive("shift_state_selector"))
                put("manualOrLocked", shifted)
                put("default", original)
            }
        }

        return when (key.visibility) {
            VisualVisibilityRule.ALWAYS -> result
            else -> wrapVisibility(result, key.visibility)
        }
    }

    private fun wrapVisibility(inner: JsonObject, rule: VisualVisibilityRule): JsonObject = when (rule) {
        VisualVisibilityRule.ALWAYS -> inner
        VisualVisibilityRule.ALPHABET -> selectorObject("alphabet" to inner)
        VisualVisibilityRule.SYMBOLS -> selectorObject("symbols" to inner)
        VisualVisibilityRule.ALPHABET_AND_SYMBOLS -> selectorObject("alphabet" to inner, "symbols" to inner)
        VisualVisibilityRule.DPAD -> selectorObject("dpad" to inner)
        VisualVisibilityRule.LANGUAGE_KEY_ENABLED -> selectorObject(
            "languageKeyEnabled" to selectorObject("alphabet" to inner)
        )
        VisualVisibilityRule.EMOJI_KEY_ENABLED -> selectorObject(
            "emojiKeyEnabled" to selectorObject("alphabet" to inner)
        )
        VisualVisibilityRule.NUMPAD_KEY_ENABLED -> selectorObject(
            "symbols" to selectorObject("numpadKeyEnabled" to inner)
        )
        VisualVisibilityRule.DPAD_KEY_ENABLED -> selectorObject(
            "symbols" to selectorObject("dpadKeyEnabled" to inner)
        )
    }

    private fun selectorObject(vararg entries: Pair<String, JsonObject>): JsonObject = buildJsonObject {
        put("\$", JsonPrimitive("keyboard_state_selector"))
        entries.forEach { (name, value) -> put(name, value) }
    }

    private fun widthPrimitive(width: Float): JsonPrimitive {
        if (width < 0f) return JsonPrimitive(-1)
        val rounded = round(width.toDouble() * 100.0) / 100.0
        return JsonPrimitive(rounded)
    }
}
