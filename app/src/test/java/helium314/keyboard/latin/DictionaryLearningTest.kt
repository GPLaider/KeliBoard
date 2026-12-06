// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.provider.UserDictionary.Words
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.android.inputmethod.latin.BinaryDictionary
import helium314.keyboard.ShadowBinaryDictionaryUtils
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary
import helium314.keyboard.latin.makedict.ProbabilityInfo
import helium314.keyboard.latin.makedict.WordProperty
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.PersonalDictionaryBackupTest.WordProvider
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowLocaleManagerCompat::class, ShadowInputMethodManager2::class, ShadowBinaryDictionaryUtils::class])
class DictionaryLearningTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val groupType = Class.forName("helium314.keyboard.latin.DictionaryGroup")

    @Test fun legacySubtypeMigrationSkipsUnknownLocales() {
        SubtypeSettings.init(context)
        val prefs = context.prefs()
        prefs.edit(commit = true) {
            putInt(Settings.PREF_VERSION_CODE, 2306)
            putString(Settings.PREF_ENABLED_SUBTYPES, "qaa${Separators.SETS}en")
            putString(Settings.PREF_SELECTED_SUBTYPE, "qaa${Separators.SET}qwerty")
        }
        checkVersionUpgrade(context)
        assertEquals(BuildConfig.VERSION_CODE, prefs.getInt(Settings.PREF_VERSION_CODE, 0))
        assertTrue(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, "")!!.startsWith("en"))
        assertEquals("", prefs.getString(Settings.PREF_SELECTED_SUBTYPE, null))
    }

    @Test fun readingFrequencyBeforeDictionaryLoadsReturnsNoProbability() {
        assertEquals(Dictionary.NOT_A_PROBABILITY, expandable(Dictionary.TYPE_USER_HISTORY).getFrequency("example"))
    }

    @Test fun repeatedUnknownWordIsPromotedEvenWithLowNormalizedFrequency() {
        val service = Robolectric.setupService(LatinIME::class.java)
        service.prefs().edit {
            putBoolean(Settings.PREF_ADD_TO_PERSONAL_DICTIONARY, true)
            putBoolean(Settings.PREF_AUTO_CORRECTION, false)
        }
        val provider = WordProvider()
        val previous = context.contentResolver.acquireContentProviderClient(Words.CONTENT_URI)?.use { it.localContentProvider }
        ShadowContentResolver.registerProviderInternal(Words.CONTENT_URI.authority, provider)
        try {
            val native = Mockito.mock(BinaryDictionary::class.java)
            Mockito.`when`(native.getFrequency("Newword")).thenReturn(1)
            Mockito.`when`(native.getWordProperty("newword", false)).thenReturn(
                WordProperty("newword", ProbabilityInfo(1, 1, 0, 3), null, null, false, false)
            )
            val history = expandable(Dictionary.TYPE_USER_HISTORY)
            ReflectionHelpers.setField(history, "mBinaryDictionary", native)
            val dictionaries = mapOf(Dictionary.TYPE_USER_HISTORY to history, Dictionary.TYPE_USER to expandable(Dictionary.TYPE_USER))
            val facilitator = DictionaryFacilitatorImpl()
            ReflectionHelpers.setField(facilitator, "dictionaryGroups", listOf(group(dictionaries = dictionaries)))

            facilitator.addToUserHistory("Newword", false, NgramContext.BEGINNING_OF_SENTENCE, 1, false)
            assertTrue(await { provider.insertCalls > 0 }, "History count should promote the manually capitalized word")
            assertEquals("Newword", provider.rows.values.single().getAsString(Words.WORD))
        } finally {
            ShadowContentResolver.registerProviderInternal(Words.CONTENT_URI.authority, previous)
        }
    }

    @Config(sdk = [27])
    @Test fun blacklistRemovalFollowedByAppendKeepsEntriesSeparate() {
        val file = File(context.filesDir, "blacklists/en.txt")
        file.parentFile!!.mkdirs()
        file.writeText("keep\nremove\n")
        val group = group()
        assertTrue(await { blacklisted(group, "remove") })

        callGroup(group, "removeFromBlacklist", "remove")
        assertTrue(await { runCatching { file.readLines() == listOf("keep") }.getOrDefault(false) })
        callGroup(group, "addToBlacklist", "new")
        assertTrue(await {
            runCatching { file.readLines().filter(String::isNotBlank).toSet() == setOf("keep", "new") }.getOrDefault(false)
        }, "The persisted words must be separate lines")
    }

    @Test fun removingCapitalizedSuggestionKeepsLowercaseDictionaryWord() {
        val main = Mockito.mock(Dictionary::class.java)
        Mockito.`when`(main.isValidWord("more")).thenReturn(true)
        val group = group(main)
        callGroup(group, "removeWord", "More")
        assertTrue(blacklisted(group, "More"))
        assertFalse(blacklisted(group, "more"))
    }

    private fun expandable(type: String) =
        object : ExpandableBinaryDictionary(context, "test-$type", Locale.ENGLISH, type, null) {
            override fun loadInitialContentsLocked() = Unit
            override fun updateEntriesForWord(context: NgramContext, word: String, valid: Boolean, count: Int, timestamp: Int) = Unit
        }

    private fun group(main: Dictionary? = null, dictionaries: Map<String, ExpandableBinaryDictionary> = emptyMap()): Any =
        groupType.getDeclaredConstructor(Locale::class.java, Dictionary::class.java, Map::class.java, Context::class.java)
            .apply { isAccessible = true }.newInstance(Locale.ENGLISH, main, dictionaries, context)

    private fun blacklisted(group: Any, word: String) = callGroup(group, "isBlacklisted", word) as Boolean

    private fun callGroup(group: Any, method: String, word: String): Any? =
        groupType.getDeclaredMethod(method, String::class.java).apply { isAccessible = true }.invoke(group, word)

    private fun await(condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (!condition()) {
            if (System.nanoTime() >= deadline) return false
            Thread.sleep(5)
        }
        return true
    }
}
