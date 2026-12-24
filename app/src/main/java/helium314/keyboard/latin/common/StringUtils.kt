// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin.common

import android.os.Build
import helium314.keyboard.latin.common.StringUtils.mightBeEmoji
import helium314.keyboard.latin.common.StringUtils.newSingleCodePointString
import helium314.keyboard.latin.settings.SpacingAndPunctuations
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.SpacedTokens
import helium314.keyboard.latin.utils.SpannableStringUtils
import helium314.keyboard.latin.utils.TextRange
import java.math.BigInteger
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max
import kotlin.text.indexOfFirst

fun CharSequence.codePointAt(offset: Int) = Character.codePointAt(this, offset)
fun CharSequence.codePointBefore(offset: Int) = Character.codePointBefore(this, offset)

/** Loops over the codepoints in [text]. Exits when [loop] returns true */
inline fun loopOverCodePoints(text: CharSequence, loop: (cp: Int, charCount: Int) -> Boolean) {
    var offset = 0
    while (offset < text.length) {
        val cp = text.codePointAt(offset)
        val charCount = Character.charCount(cp)
        if (loop(cp, charCount)) return
        offset += charCount
    }
}

/** Loops backwards over the codepoints in [text]. Exits when [loop] returns true */
inline fun loopOverCodePointsBackwards(text: CharSequence, loop: (cp: Int, charCount: Int) -> Boolean) {
    var offset = text.length
    while (offset > 0) {
        val cp = text.codePointBefore(offset)
        val charCount = Character.charCount(cp)
        if (loop(cp, charCount)) return
        offset -= charCount
    }
}

fun nonWordCodePointAndNoSpaceBeforeCursor(text: CharSequence, spacingAndPunctuations: SpacingAndPunctuations): Boolean {
    var space = false
    var nonWordCodePoint = false
    loopOverCodePointsBackwards(text) { cp, _ ->
        if (!space && Character.isWhitespace(cp)) space = true
        // treat double quote like a word codepoint for this function (not great, maybe clarify name or extend list of chars?)
        if (!nonWordCodePoint && !spacingAndPunctuations.isWordCodePoint(cp) && cp != '"'.code) {
            nonWordCodePoint = true
        }
        space && nonWordCodePoint // stop if both are found
    }
    return nonWordCodePoint && !space // return true if a non-word codepoint and no space was found
}

fun hasLetterBeforeLastSpaceBeforeCursor(text: CharSequence): Boolean {
    loopOverCodePointsBackwards(text) { cp, _ ->
        if (Character.isWhitespace(cp)) return false
        else if (Character.isLetter(cp)) return true
        false // continue
    }
    return false
}

/** get the complete emoji at end of [text], considering that emojis can be joined with ZWJ resulting in different emojis */
// todo: this is now only used for tests, do we actually need it?
fun getFullEmojiAtEnd(text: CharSequence): String {
    val lastGrapheme = text.toString().lastGrapheme
    return if (isEmoji(lastGrapheme)) lastGrapheme else ""
}

/**
 *  Returns whether the [text] ends with word codepoint, ignoring all word connectors.
 *  If the [text] is empty (after ignoring word connectors), the method returns false.
 */
fun endsWithWordCodepoint(text: String, spacingAndPunctuations: SpacingAndPunctuations): Boolean {
    if (text.isEmpty()) return false
    var codePoint = Constants.NOT_A_CODE
    loopOverCodePointsBackwards(text) { cp, _ ->
        val isNotWordConnector = !spacingAndPunctuations.isWordConnector(cp)
        if (isNotWordConnector)
            codePoint = cp
        isNotWordConnector
    }
    return codePoint != Constants.NOT_A_CODE && spacingAndPunctuations.isWordCodePoint(codePoint)
}

// todo: simplify... maybe compare with original code?
// todo: this breaks at e.g. э́, but should not
fun getTouchedWordRange(before: CharSequence, after: CharSequence, script: String,
                        spacingAndPunctuations: SpacingAndPunctuations, includeDigits: Boolean = false,
                        slashIsWordBoundary: Boolean = false): TextRange {
    // A single slash is a word boundary, while the "//" in a protocol is kept together for URL
    // detection. In URL fields every slash is a boundary.
    fun isSlashBoundary(text: CharSequence, index: Int, isBefore: Boolean): Boolean {
        if (slashIsWordBoundary) return true
        val prev = when {
            index > 0 -> text[index - 1]
            !isBefore && before.isNotEmpty() -> before[before.length - 1]
            else -> '\u0000'
        }
        val next = when {
            index + 1 < text.length -> text[index + 1]
            isBefore && after.isNotEmpty() -> after[0]
            else -> '\u0000'
        }
        return prev != '/' && next != '/'
    }

    fun isBoundaryChar(text: CharSequence, index: Int, isBefore: Boolean): Boolean =
        Character.isWhitespace(text[index]) || (text[index] == '/' && isSlashBoundary(text, index, isBefore))

    fun indexOfLastBoundary(): Int {
        for (i in before.length - 1 downTo 0) {
            if (isBoundaryChar(before, i, true)) return i + 1
        }
        return 0
    }

    fun indexOfFirstBoundaryAfter(): Int {
        for (i in 0 until after.length) {
            if (isBoundaryChar(after, i, false)) return i + 1
        }
        return -1
    }

    // Going backward, find the first breaking point (separator)
    var startIndexInBefore = before.length
    var endIndexInAfter = -1 // todo: clarify why might we want to set it when checking before
    loopOverCodePointsBackwards(before) { codePoint, cpLength ->
        if (!isPartOfCompositionForScript(codePoint, spacingAndPunctuations, script)
            && !(includeDigits && Character.isDigit(codePoint))) {
            if (Character.isWhitespace(codePoint)
                || !spacingAndPunctuations.mCurrentLanguageHasSpaces
                || (codePoint == '/'.code && isSlashBoundary(before, startIndexInBefore - cpLength, true)))
                return@loopOverCodePointsBackwards true
            // continue to the next whitespace and see whether this contains a sometimesWordConnector
            for (i in startIndexInBefore - 1 downTo 0) {
                val c = before[i]
                if (c == '/' && isSlashBoundary(before, i, true)) {
                    return@loopOverCodePointsBackwards true
                } else if (spacingAndPunctuations.isSometimesWordConnector(c.code)) {
                    // if yes -> whitespace is the index
                    startIndexInBefore = indexOfLastBoundary()
                    val firstSpaceAfter = indexOfFirstBoundaryAfter()
                    endIndexInAfter = if (firstSpaceAfter == -1) after.length else firstSpaceAfter - 1
                    return@loopOverCodePointsBackwards true
                } else if (Character.isWhitespace(c)) {
                    // if no, just break normally
                    return@loopOverCodePointsBackwards true
                }
            }
            return@loopOverCodePointsBackwards true
        }
        startIndexInBefore -= cpLength
        false
    }

    // Find last word separator after the cursor
    if (endIndexInAfter == -1) {
        endIndexInAfter = 0
        loopOverCodePoints(after) { codePoint, cpLength ->
            if (!isPartOfCompositionForScript(codePoint, spacingAndPunctuations, script)
                && !(includeDigits && Character.isDigit(codePoint))) {
                if (Character.isWhitespace(codePoint)
                    || !spacingAndPunctuations.mCurrentLanguageHasSpaces
                    || (codePoint == '/'.code && isSlashBoundary(after, endIndexInAfter, false)))
                    return@loopOverCodePoints true
                // continue to the next whitespace and see whether this contains a sometimesWordConnector
                for (i in endIndexInAfter..<after.length) {
                    val c = after[i]
                    if (c == '/' && isSlashBoundary(after, i, false)) {
                        return@loopOverCodePoints true
                    } else if (spacingAndPunctuations.isSometimesWordConnector(c.code)) {
                        // if yes -> whitespace is next to the index
                        startIndexInBefore = indexOfLastBoundary()
                        val firstSpaceAfter = indexOfFirstBoundaryAfter()
                        endIndexInAfter = if (firstSpaceAfter == -1) after.length else firstSpaceAfter - 1
                        return@loopOverCodePoints true
                    } else if (Character.isWhitespace(c)) {
                        // if no, just break normally
                        return@loopOverCodePoints true
                    }
                }
                return@loopOverCodePoints true
            }
            endIndexInAfter += cpLength
            false
        }
    }

    // strip text before "//" (i.e. ignore http and other protocols)
    val beforeConsideringStart = before.substring(startIndexInBefore, before.length)
    val protocolEnd = beforeConsideringStart.lastIndexOf("//")
    if (protocolEnd != -1) startIndexInBefore += protocolEnd + 1

    // we don't want the end characters to be word separators
    while (endIndexInAfter > 0 && spacingAndPunctuations.isWordSeparator(after[endIndexInAfter - 1].code)) {
        --endIndexInAfter
    }
    while (startIndexInBefore < before.length && spacingAndPunctuations.isWordSeparator(before[startIndexInBefore].code)) {
        ++startIndexInBefore
    }

    val hasUrlSpans = SpannableStringUtils.hasUrlSpans(before, startIndexInBefore, before.length)
        || SpannableStringUtils.hasUrlSpans(after, 0, endIndexInAfter)

    // We don't use TextUtils#concat because it copies all spans without respect to their
    // nature. If the text includes a PARAGRAPH span and it has been split, then
    // TextUtils#concat will crash when it tries to concat both sides of it.
    return TextRange(
        SpannableStringUtils.concatWithNonParagraphSuggestionSpansOnly(before, after),
        startIndexInBefore, before.length + endIndexInAfter, before.length,
        hasUrlSpans
    )
}

// actually this should not be in STRING Utils, but only used for getTouchedWordRange
private fun isPartOfCompositionForScript(codePoint: Int, spacingAndPunctuations: SpacingAndPunctuations, script: String) =
    spacingAndPunctuations.isWordConnector(codePoint) // We always consider word connectors part of compositions.
        // Otherwise, it's part of composition if it's part of script and not a separator.
        || (!spacingAndPunctuations.isWordSeparator(codePoint) && ScriptUtils.isLetterPartOfScript(codePoint, script))

/** split the string on the first of consecutive space only, further consecutive spaces are added to the next split */
fun String.splitOnFirstSpacesOnly(): List<String> {
    val out = mutableListOf<String>()
    val sb = StringBuilder()
    var previousSpace = false
    for (c in this) {
        if (c != ' ') {
            sb.append(c)
            previousSpace = false
            continue
        }
        if (!previousSpace) {
            out.add(sb.toString())
            sb.clear()
            previousSpace = true
        } else {
            sb.append(c)
        }
    }
    if (sb.isNotBlank()) out.add(sb.toString())
    return out
}

fun CharSequence.isValidNumber(): Boolean {
    return this.toString().toDoubleOrNull() != null
}

fun String.decapitalize(locale: Locale): String {
    if (isEmpty()) return this
    val firstCp = codePointAt(0)
    if (!Character.isUpperCase(firstCp)) return this
    if (Character.charCount(firstCp) == 1)
        return replaceFirstChar { it.lowercase(locale) }
    // this doesn't consider locale, while String.lowercase would
    // but anyway we're unlikely to arrive here...
    return String(Character.toChars(Character.toLowerCase(firstCp))) +
        substring(Character.charCount(firstCp))
}

fun encodeBase36(string: String): String = BigInteger(string.toByteArray()).toString(36)

fun decodeBase36(string: String) = BigInteger(string, 36).toByteArray().decodeToString()

fun containsValueWhenSplit(string: String?, value: String, split: String): Boolean {
    if (string == null) return false
    return string.split(split).contains(value)
}

/** converts comma-separates character pairs into a list of codepoint-pair-arrays (sorted by first codepoint) */
fun toSortedCodepointArrays(string: String): List<IntArray> {
    val split = string.split(",")
    val list = split.mapTo(mutableListOf()) {
        intArrayOf(it[0].code, it[1].code)
    }
    list.sortBy { it[0] }
    return list
}

/** returns the paired codepoint in the sorted list of pairs, or Constants.NOT_A_CODE */
fun getSecondInSymbolPair(pairs: List<IntArray>, codePoint: Int): Int {
    val i = pairs.binarySearch { it[0].compareTo(codePoint) }
    if (i >= 0) return pairs[i][1]
    return Constants.NOT_A_CODE
}

/** returns whether the text contains a codepoint that might be an emoji */
fun mightBeEmoji(text: CharSequence): Boolean {
    loopOverCodePoints(text) { cp, _ ->
        if (mightBeEmoji(cp)) return true
        false
    }
    return false
}

fun isEmoji(c: Int): Boolean = mightBeEmoji(c) && isEmoji(newSingleCodePointString(c))

internal val regionalIndicatorCodePoints = 0x1F1E6..0x1F1FF

private fun CharSequence.isRegionalIndicatorSequence(): Boolean = when (length) {
    2 -> Character.codePointAt(this, 0) in regionalIndicatorCodePoints
    4 -> Character.codePointAt(this, 0) in regionalIndicatorCodePoints &&
            Character.codePointAt(this, 2) in regionalIndicatorCodePoints
    else -> false
}

/** Returns whether the text is a single emoji or a regional indicator sequence. */
fun isEmoji(text: CharSequence): Boolean = mightBeEmoji(text)
        && (text.isRegionalIndicatorSequence() || text.matches(singleEmojiRegex))

// from https://github.com/chattymin/Pebble/blob/main/pebble/src/main/java/com/chattymin/pebble/LocalBreakIterator.kt, Apache-2.0 license
// there is more potentially useful code like String.graphemeLength (should be graphemeCount though)
private val LocalBreakIterator = ThreadLocal<BreakIterator>().apply {
    // this is always Locale.ROOT, but (Android Studio) testing on all available key labels showed no difference by locale
    // maybe this works better with android.icu.text.BreakIterator, but that one requires API24
    set(BreakIterator.getCharacterInstance(Locale.ROOT))
}

private val localBreakIterator: BreakIterator get() = LocalBreakIterator.get() ?: initBreakIterator()

private fun initBreakIterator() = BreakIterator.getCharacterInstance(Locale.ROOT).also {
    LocalBreakIterator.set(it)
}

val String.isSingleGrapheme: Boolean get() {
    if (isEmpty()) return false
    if (length == 1) return true

    runCatching {
        val iterator = localBreakIterator
        iterator.setText(this)
        iterator.next()
        if (iterator.next() != BreakIterator.DONE) return false
        // we have a single grapheme, but " 🏼" is detected as single grapheme which we don't want
        return if ('\uD83C' !in this) true // does not contain skin tone
        else isEmoji(this) // single grapheme only if it's a single emoji
    }
    // got IllegalArgumentException: Invalid index on iterator.next()
    return false
}

private inline fun <T> withBreakIterator(text: CharSequence, fallback: () -> T, block: (BreakIterator) -> T): T {
    val str = text.toString()
    return runCatching {
        val iterator = localBreakIterator
        iterator.setText(str)
        block(iterator)
    }.recoverCatching {
        val fresh = initBreakIterator()
        fresh.setText(str)
        block(fresh)
    }.getOrElse { fallback() }
}

private fun moveStepsCodePointFallback(text: CharSequence, steps: Int): Int {
    if (steps == 0 || text.isEmpty()) return 0
    return if (steps > 0) {
        var pos = 0
        var moved = 0
        while (moved < steps && pos < text.length) {
            pos += Character.charCount(Character.codePointAt(text, pos))
            moved++
        }
        pos
    } else {
        var pos = text.length
        var moved = 0
        while (moved < -steps && pos > 0) {
            pos -= Character.charCount(Character.codePointBefore(text, pos))
            moved++
        }
        pos - text.length
    }
}

val String.lastGrapheme: String get() {
    if (length <= 1) return this

    val res = withBreakIterator(
        this,
        fallback = { substring(length - Character.charCount(Character.codePointBefore(this, length))) }
    ) { iterator ->
        val prev = iterator.preceding(length)
        if (prev == BreakIterator.DONE) this else substring(prev)
    }
    val tone = res.indexOfFirst { it == '\uD83C' }
    return if (tone == -1 || singleEmojiRegex.matches(res)) res
    else res.substring(tone) // " 🏼" is detected as single grapheme, but we don't want this
}

/** translates a move of [steps] graphemes in [text] to character count */
fun moveStepsToCharCount(text: CharSequence, steps: Int): Int {
    if (steps == 0 || text.isEmpty()) return 0
    return withBreakIterator(text, fallback = { moveStepsCodePointFallback(text, steps) }) { iterator ->
        if (steps > 0) {
            repeat(steps) { iterator.next() }
            if (iterator.current() == BreakIterator.DONE) text.length
            else iterator.current()
        } else {
            iterator.last()
            repeat(-steps) { iterator.previous() }
            if (iterator.current() == BreakIterator.DONE) -text.length
            else iterator.current() - text.length
        }
    }
}

/** translates a move of [steps] words in [text] to character count */
fun wordStepsToCharCount(text: CharSequence, steps: Int, sp: SpacingAndPunctuations): Int {
    if (steps == 0 || text.isEmpty()) return 0
    if (!sp.mCurrentLanguageHasSpaces) {
        return wordStepsBreakIterator(text, steps, sp.mLocale)
    }
    return withBreakIterator(text, fallback = { moveStepsCodePointFallback(text, steps) }) { iterator ->
        if (steps > 0) {
            var pos = 0
            var remaining = steps
            while (remaining > 0 && pos < text.length) {
                var next = iterator.following(pos)
                while (next != BreakIterator.DONE && !isSpacedWordBoundary(text, next, sp)) {
                    next = iterator.next()
                }
                pos = if (next == BreakIterator.DONE) text.length else next
                remaining--
            }
            pos
        } else {
            var pos = text.length
            var remaining = -steps
            while (remaining > 0 && pos > 0) {
                var prev = iterator.preceding(pos)
                while (prev != BreakIterator.DONE && !isSpacedWordBoundary(text, prev, sp)) {
                    prev = iterator.previous()
                }
                pos = if (prev == BreakIterator.DONE) 0 else prev
                remaining--
            }
            pos - text.length
        }
    }
}

fun CharSequence.getLastWordLength(sp: SpacingAndPunctuations): Int {
    if (length <= 1) return length
    return (-wordStepsToCharCount(this, -1, sp)).coerceAtLeast(1)
}

private fun wordStepsBreakIterator(text: CharSequence, steps: Int, locale: Locale): Int {
    val str = text.toString()
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val iterator = android.icu.text.BreakIterator.getWordInstance(locale)
            iterator.setText(str)
            if (steps > 0) {
                repeat(steps) { iterator.next() }
                if (iterator.current() == android.icu.text.BreakIterator.DONE) str.length else iterator.current()
            } else {
                iterator.last()
                repeat(-steps) { iterator.previous() }
                if (iterator.current() == android.icu.text.BreakIterator.DONE) -str.length else iterator.current() - str.length
            }
        } else {
            val iterator = BreakIterator.getWordInstance(locale)
            iterator.setText(str)
            if (steps > 0) {
                repeat(steps) { iterator.next() }
                if (iterator.current() == BreakIterator.DONE) str.length else iterator.current()
            } else {
                iterator.last()
                repeat(-steps) { iterator.previous() }
                if (iterator.current() == BreakIterator.DONE) -str.length else iterator.current() - str.length
            }
        }
    }.getOrElse { moveStepsCodePointFallback(text, steps) }
}

private fun isWordStepLetter(cp: Int, sp: SpacingAndPunctuations): Boolean =
    (!sp.isWordSeparator(cp) && ((Character.isLetter(cp) && !Character.isIdeographic(cp))
            || ScriptUtils.isLetterPartOfScript(cp, sp.mScript)))
            || cp in combiningRange

private fun isSpacedWordBoundary(text: CharSequence, offset: Int, sp: SpacingAndPunctuations): Boolean {
    if (offset <= 0 || offset >= text.length) return true
    val prevCp = text.codePointBefore(offset)
    val nextCp = text.codePointAt(offset)
    val prevLetter = isWordStepLetter(prevCp, sp)
    val nextLetter = isWordStepLetter(nextCp, sp)
    if (prevLetter && nextLetter) return false

    val prevWs = Character.isWhitespace(prevCp)
    val nextWs = Character.isWhitespace(nextCp)
    if (prevWs != nextWs) return true
    if (prevWs && nextWs) return false
    if (Character.isDigit(prevCp) && Character.isDigit(nextCp)) return false

    if (sp.isWordConnector(nextCp) && prevLetter) {
        val afterConnector = offset + Character.charCount(nextCp)
        if (afterConnector < text.length && isWordStepLetter(text.codePointAt(afterConnector), sp)) {
            return false
        }
    }
    if (sp.isWordConnector(prevCp) && nextLetter) {
        val beforeConnector = offset - Character.charCount(prevCp)
        if (beforeConnector > 0 && isWordStepLetter(text.codePointBefore(beforeConnector), sp)) {
            return false
        }
    }
    return true
}

/**
 * Conservative check whether a grapheme cluster may span the boundary between [charBeforeText]
 * and the start of [text]. If true, boundaries computed within [text] are unreliable, as the
 * text may have been cut in the middle of a cluster (e.g. a ZWJ emoji sequence).
 */
private fun clusterMayExtendBefore(text: CharSequence, charBeforeText: Int): Boolean {
    if (Character.isLowSurrogate(text[0])) return true // text starts inside a surrogate pair
    val codePoint = Character.codePointAt(text, 0)
    if (codePoint == 0x200D || charBeforeText == 0x200D) return true // zero width joiner joins across the boundary
    if (codePoint in 0x1F1E6..0x1F1FF && charBeforeText in 0x1F1E6..0x1F1FF) return true // regional indicator parity is unknown
    if (isHangulLeadingJamo(codePoint) && isHangulLeadingJamo(charBeforeText)) return true
    if (codePoint in 0x1160..0x11FF || codePoint in 0xD7B0..0xD7FB) return true // Hangul V/T jamo may join a preceding jamo or syllable
    if (codePoint in 0x1F3FB..0x1F3FF || codePoint in 0xE0020..0xE007F) return true // emoji modifiers and tag characters extend the previous cluster
    val type = Character.getType(codePoint)
    return type == Character.NON_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt()
}

private fun isHangulLeadingJamo(codePoint: Int) = codePoint in 0x1100..0x115F || codePoint in 0xA960..0xA97C

/**
 * Translates a move of [steps] grapheme clusters in [text] to a UTF-16 char count, or returns
 * null if the result may be wrong because [text] may have been cut in the middle of a grapheme
 * cluster at the edge the text was fetched from (e.g. inside a long ZWJ emoji sequence), or
 * because it does not contain enough clusters.
 * [charBeforeText] is the code point immediately preceding [text], or null if there is none.
 */
fun moveStepsToCharCountChecked(text: CharSequence, steps: Int, charBeforeText: Int?): Int? {
    if (steps == 0 || text.isEmpty()) return 0
    return withBreakIterator(text, fallback = { null }) { iterator ->
        var moved = 0
        if (steps > 0) {
            // the last cluster may continue beyond the text, so landing on or after its start is unsafe
            iterator.last()
            val lastClusterStart = iterator.previous() // never DONE for non-empty text
            iterator.first()
            var pos = 0
            while (moved < steps) {
                val next = iterator.next()
                if (next == BreakIterator.DONE) break
                pos = next
                moved++
            }
            if (moved < steps || (lastClusterStart != BreakIterator.DONE && pos >= lastClusterStart)) null
            else pos
        } else {
            // if the first cluster may have started before the text, all computed boundaries are unreliable
            if (charBeforeText != null && clusterMayExtendBefore(text, charBeforeText)) return@withBreakIterator null
            iterator.last()
            var pos = text.length
            while (moved < -steps) {
                val prev = iterator.previous()
                if (prev == BreakIterator.DONE) break
                pos = prev
                moved++
            }
            // running out of clusters is fine only if there is no earlier text
            if (moved < -steps && charBeforeText != null) null
            else pos - text.length
        }
    }
}

fun String.splitOnWhitespace() = SpacedTokens(this).toList()

fun stripTrailingSeparatorsAndConnectors(word: String, spacingAndPunctuations: SpacingAndPunctuations): String {
    var end = word.length
    loopOverCodePointsBackwards(word) { cp, l ->
        if (!spacingAndPunctuations.isWordSeparator(cp) && !spacingAndPunctuations.isWordConnector(cp))
            return@loopOverCodePointsBackwards true
        end -= l
        false
    }
    return if (end == word.length) word else word.substring(0, end)
}
