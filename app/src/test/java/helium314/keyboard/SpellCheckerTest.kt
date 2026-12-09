package helium314.keyboard

import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import helium314.keyboard.latin.spellcheck.AndroidSpellCheckerService
import helium314.keyboard.latin.spellcheck.AndroidSpellCheckerSession
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.locale
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager
import org.robolectric.util.ReflectionHelpers
import org.mockito.Mockito
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowSpellcheckerInputMethodManager::class,
    ShadowDictionaryFacilitatorImpl::class,
])
class SpellCheckerTest {
    private val checkService = Robolectric.setupService(AndroidSpellCheckerService::class.java)
    private val checker = AndroidSpellCheckerSession(checkService)

    @Test fun `number is not a typo`() {
        val result = checker.onGetSuggestions(TextInfo("123"), 2)
        assertNotEquals(SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO, result.suggestionsAttributes)
    }

    @Test fun `$ is not a typo`() {
        val result = checker.onGetSuggestions(TextInfo("$"), 2)
        assertNotEquals(SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO, result.suggestionsAttributes)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2851
    @Test fun singleLettersAreNotTypos() {
        for (text in listOf("x", "X", "q", "z")) {
            assertFalse(isTypo(checker.onGetSuggestions(TextInfo(text), 2)), text)
        }
    }

    @Test fun linksAreNotTypos() {
        for (text in listOf("https://example.org/zzqxx", "example.org", "www.example.org",
            "https://example.org/path?query=value#fragment")) {
            assertFalse(isTypo(checker.onGetSuggestions(TextInfo(text), 2)), text)
        }
    }

    @Test fun sentenceLinkIsNotSplitAndSurroundingTyposAreStillChecked() {
        // Avoid native suggestion generation; unknown ordinary words should still be flagged.
        checkService.prefs().edit().putBoolean(Settings.PREF_SPELLCHECK_SUGGEST, false).commit()
        val link = "https://example.org/zzqxx?query=value"
        val sentence = "zzqxx $link zzqxx"
        val result = checker.onGetSentenceSuggestionsMultiple(arrayOf(TextInfo(sentence, 17, 23)), 2)!!.single()!!

        assertEquals(3, result.suggestionsCount)
        assertTrue(isTypo(result.getSuggestionsInfoAt(0)))
        assertFalse(isTypo(result.getSuggestionsInfoAt(1)))
        assertTrue(isTypo(result.getSuggestionsInfoAt(2)))
        assertEquals(sentence.indexOf(link), result.getOffsetAt(1))
        assertEquals(link.length, result.getLengthAt(1))
        for (index in 0 until result.suggestionsCount) {
            assertEquals(17, result.getSuggestionsInfoAt(index).cookie)
            assertEquals(23, result.getSuggestionsInfoAt(index).sequence)
        }
    }

    @Test fun spellcheckerUsesSubtypeLanguageTagAndRebuildsSentenceIterator() {
        val sentence = arrayOf<TextInfo?>(TextInfo("Example sentence"))
        checkService.prefs().edit().putBoolean(Settings.PREF_SPELLCHECK_SUGGEST, false).commit()
        checker.onGetSentenceSuggestionsMultiple(sentence, 2)
        val original = ReflectionHelpers.getField<Any>(checker, "mSentenceLevelAdapter")

        ShadowSpellcheckerInputMethodManager.subtype = InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("hi_ZZ").setLanguageTag("hi-Latn").build()
        checker.onGetSentenceSuggestionsMultiple(sentence, 2)
        assertEquals("hi-Latn", checker.locale)
        assertNotSame(original, ReflectionHelpers.getField<Any>(checker, "mSentenceLevelAdapter"))
    }

    @Test fun spellcheckerAcceptsWordsFromOtherEnabledSameScriptLanguages() {
        val service = Mockito.spy(checkService)
        Mockito.doReturn(true).`when`(service).hasMainDictionaryForLocale(Locale.ENGLISH)
        Mockito.doReturn(true).`when`(service).isValidWord(Locale.FRENCH, "bonjour")
        SubtypeSettings.init(service)
        val french = SubtypeSettings.getAllAvailableSubtypes().first { it.locale() == Locale.FRENCH }
        SubtypeSettings.addEnabledSubtype(service.prefs(), french)
        service.prefs().edit().putBoolean(Settings.PREF_SPELLCHECK_SUGGEST, false).commit()
        val result = AndroidSpellCheckerSession(service).onGetSuggestions(TextInfo("Bonjour"), 2)
        assertEquals(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, result.suggestionsAttributes)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/55
    @Test fun nonPeriodSentenceTerminatorsAreNotFlaggedAsTypos() {
        val service = Mockito.spy(checkService)
        service.prefs().edit().putBoolean(Settings.PREF_SPELLCHECK_SUGGEST, false).commit()
        Mockito.doReturn(true).`when`(service).hasMainDictionaryForLocale(Locale.ENGLISH)
        Mockito.doReturn(true).`when`(service).isValidWord(Locale.ENGLISH, "hello")
        val bn = Locale.forLanguageTag("bn")
        Mockito.doReturn(true).`when`(service).hasMainDictionaryForLocale(bn)
        Mockito.doReturn(true).`when`(service).isValidWord(bn, "বাংলা")

        val oldSubtype = ShadowSpellcheckerInputMethodManager.subtype
        try {
            ShadowSpellcheckerInputMethodManager.subtype = InputMethodSubtype.InputMethodSubtypeBuilder()
                .setSubtypeLocale("en").build()
            val enSession = AndroidSpellCheckerSession(service)
            assertEquals(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, enSession.onGetSuggestions(TextInfo("hello?"), 2).suggestionsAttributes)
            assertEquals(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, enSession.onGetSuggestions(TextInfo("hello!"), 2).suggestionsAttributes)
            assertTrue(isTypo(enSession.onGetSuggestions(TextInfo("zzqxx?"), 2)), "Misspelled word with '?' must still be flagged")

            ShadowSpellcheckerInputMethodManager.subtype = InputMethodSubtype.InputMethodSubtypeBuilder()
                .setSubtypeLocale("bn").build()
            val bnSession = AndroidSpellCheckerSession(service)
            assertEquals(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, bnSession.onGetSuggestions(TextInfo("বাংলা।"), 2).suggestionsAttributes)
            assertEquals(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, bnSession.onGetSuggestions(TextInfo("বাংলা॥"), 2).suggestionsAttributes)
            assertFalse(isTypo(bnSession.onGetSuggestions(TextInfo("।"), 2)), "Standalone Danda must not be flagged")
        } finally {
            ShadowSpellcheckerInputMethodManager.subtype = oldSubtype
        }
    }

    private fun isTypo(result: SuggestionsInfo) =
        result.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0
}

@Implements(InputMethodManager::class)
class ShadowSpellcheckerInputMethodManager : ShadowInputMethodManager() {
    @Implementation
    override fun getCurrentInputMethodSubtype() = subtype

    companion object {
        var subtype: InputMethodSubtype = InputMethodSubtype.InputMethodSubtypeBuilder().setSubtypeLocale("en").build()
    }
}
