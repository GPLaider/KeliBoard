// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.database.MatrixCursor
import android.provider.UserDictionary.Words
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class UserBinaryDictionaryTest {
    private fun targets(vararg rows: Pair<String?, String?>, locale: Locale = Locale.US) =
        MatrixCursor(arrayOf(Words.WORD, Words.SHORTCUT)).use { cursor ->
            rows.forEach { cursor.addRow(arrayOf(it.first, it.second)) }
            UserBinaryDictionary.readLongShortcutTargets(cursor, locale)
        }

    // https://github.com/HeliBorg/HeliBoard/issues/1673
    @Test fun phrasesBeyondTheNativeLimitKeepTheirExactContents() {
        val phrase = "A phrase with more than forty-eight code points.\nSecond line. 😀"
        assertEquals(mapOf("abc" to listOf(phrase)), targets(phrase to "abc"))
    }

    @Test fun nativeLimitCountsCodePointsInsteadOfUtf16Units() {
        assertTrue(targets("a".repeat(48) to "ascii", "😀".repeat(48) to "emoji").isEmpty())
        val phrase = "😀".repeat(49)
        assertEquals(listOf(phrase), targets(phrase to "emoji")["emoji"])
    }

    @Test fun invalidShortcutsAndNullWordsAreIgnored() {
        assertTrue(targets(null to "a", "a".repeat(49) to null,
            "a".repeat(49) to "", "a".repeat(49) to "b".repeat(49)).isEmpty())
    }

    @Test fun duplicateTargetsAreRemovedWithoutChangingTheirCaseOrOrder() {
        val first = "First ".repeat(10)
        val second = "Second ".repeat(10)
        assertEquals(listOf(first, second), targets(first to "ABC", first to "abc", second to "abc")["abc"])
    }

    @Test fun shortcutNormalizationUsesTheDictionaryLocale() {
        val phrase = "a".repeat(49)
        assertEquals(mapOf("ı" to listOf(phrase)), targets(phrase to "I", locale = Locale.forLanguageTag("tr")))
    }

    @Test fun providersWithoutShortcutSupportRemainUsable() {
        MatrixCursor(arrayOf(Words.WORD, Words.FREQUENCY)).use { cursor ->
            cursor.addRow(arrayOf<Any>("word", 250))
            assertTrue(UserBinaryDictionary.readLongShortcutTargets(cursor, Locale.US).isEmpty())
        }
        assertTrue(UserBinaryDictionary.readLongShortcutTargets(null, Locale.US).isEmpty())
    }
}
