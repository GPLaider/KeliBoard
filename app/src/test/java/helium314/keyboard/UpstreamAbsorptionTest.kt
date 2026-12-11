// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryView
import helium314.keyboard.keyboard.emoji.EmojiPalettesView
import helium314.keyboard.keyboard.internal.ShiftMode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.checkAndConvertCode
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.DictionaryFacilitatorImpl
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.SingleDictionaryFacilitator
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.common.decapitalize
import helium314.keyboard.latin.common.getLastWordLength
import helium314.keyboard.latin.common.wordStepsToCharCount
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryCollection
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary
import helium314.keyboard.latin.dictionary.ExpandableDictionaryUtils
import helium314.keyboard.latin.dictionary.UserBinaryDictionary
import helium314.keyboard.latin.makedict.ProbabilityInfo
import helium314.keyboard.latin.makedict.WordProperty
import helium314.keyboard.latin.migrateDeleteSwipePref
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SpacingAndPunctuations
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.latin.utils.SuggestionResults
import helium314.keyboard.latin.utils.SubtypeLocaleUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.createPersonalDictionaryRequest
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
class UpstreamAbsorptionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun decapitalizeHandlesEmptyBmpTurkishEmojiAndSupplementaryCodePoints() {
        assertEquals("", "".decapitalize(Locale.US))
        assertEquals("hello", "Hello".decapitalize(Locale.US))
        assertEquals("hello", "hello".decapitalize(Locale.US))
        assertEquals("ı", "I".decapitalize(Locale.forLanguageTag("tr")))
        assertEquals("😀abc", "😀abc".decapitalize(Locale.US))
        // Deseret capital letter Long I (U+10400) -> lowercase (U+10428)
        assertEquals("\uD801\uDC28bc", "\uD801\uDC00bc".decapitalize(Locale.US))
    }

    @Test fun resolvableTypeIntentPreservesSupportedMimeAndFallsBackToWildcard() {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val activityInfo = ActivityInfo().apply {
            packageName = "com.example.docs"
            name = "com.example.docs.Picker"
        }
        shadowPm.addOrUpdateActivity(activityInfo)
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_OPENABLE)
            addDataType("image/*")
        }
        shadowPm.addIntentFilterForActivity(
            android.content.ComponentName(activityInfo.packageName, activityInfo.name),
            filter
        )

        val imageIntent = IntentUtils.getResolvableTypeIntent(context, Intent.ACTION_OPEN_DOCUMENT, "image/*")
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, imageIntent.action)
        assertTrue(imageIntent.hasCategory(Intent.CATEGORY_OPENABLE))
        assertEquals("image/*", imageIntent.type)

        val fallbackIntent = IntentUtils.getResolvableTypeIntent(context, Intent.ACTION_OPEN_DOCUMENT, "application/x-unhandled-custom")
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, fallbackIntent.action)
        assertTrue(fallbackIntent.hasCategory(Intent.CATEGORY_OPENABLE))
        assertEquals("*/*", fallbackIntent.type)
    }

    private fun fakeDictionary(dictType: String, locale: Locale): Dictionary =
        object : Dictionary(dictType, locale) {
            override fun getSuggestions(
                composedData: helium314.keyboard.latin.common.ComposedData?,
                ngramContext: NgramContext?,
                proximityInfoHandle: Long,
                settingsValuesForSuggestion: helium314.keyboard.latin.settings.SettingsValuesForSuggestion?,
                sessionId: Int,
                weightForLocale: Float,
                inOutWeightOfLangModelVsSpatialModel: FloatArray?
            ): ArrayList<SuggestedWordInfo> = ArrayList()

            override fun getFrequency(word: String?): Int = Dictionary.NOT_A_PROBABILITY

            override fun isInDictionary(word: String?): Boolean = false
        }

    @Test fun batchInputDeduplicatesCapitalizedDuplicatesBeforeEmojiPlacement() {
        val facilitator = Mockito.mock(DictionaryFacilitator::class.java)
        Mockito.`when`(facilitator.currentLocale).thenReturn(Locale.US)
        Mockito.`when`(facilitator.mainLocale).thenReturn(Locale.US)
        Mockito.`when`(facilitator.isBlacklistedSuggestion(Mockito.anyString())).thenReturn(false)
        val dict = fakeDictionary(Dictionary.TYPE_MAIN, Locale.US)
        val emojiDict = fakeDictionary(Dictionary.TYPE_EMOJI, Locale.US)

        val raw = SuggestionResults(10, true, false).apply {
            add(SuggestedWordInfo("😀", "", 300, SuggestedWordInfo.KIND_PREDICTION, emojiDict, -1, -1))
            add(SuggestedWordInfo("frank", "", 250, SuggestedWordInfo.KIND_PREDICTION, dict, -1, -1))
            add(SuggestedWordInfo("Frank", "", 240, SuggestedWordInfo.KIND_PREDICTION, dict, -1, -1))
            add(SuggestedWordInfo("frame", "", 200, SuggestedWordInfo.KIND_PREDICTION, dict, -1, -1))
        }
        Mockito.`when`(
            facilitator.getSuggestionResults(
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyInt(), Mockito.anyInt()
            )
        ).thenReturn(raw)

        val ime = Robolectric.setupService(LatinIME::class.java)
        val switcher = KeyboardSwitcher.getInstance()
        switcher.onCreateInputView(ime, false)
        switcher.loadKeyboard(EditorInfo(), Settings.getValues(), Constants.TextUtils.CAP_MODE_OFF, null, null)
        switcher.setAlphabetKeyboard(ShiftMode.MANUAL)
        val suggest = Suggest(facilitator)
        val composer = WordComposer().apply { setBatchInputWord("frank") }

        val suggested = suggest.getSuggestedWords(
            composer, NgramContext.BEGINNING_OF_SENTENCE, switcher.keyboard!!,
            Settings.getValues().mSettingsValuesForSuggestion, true,
            SuggestedWords.INPUT_STYLE_TAIL_BATCH, 0
        )
        val words = (0 until suggested.size()).map { suggested.getWord(it) }
        assertEquals(1, words.count { it == "Frank" }, "Capitalized duplicates must collapse to a single entry: $words")
        assertTrue(words.size >= 2)
        assertFalse(words[0] == "😀", "First suggestion should be non-emoji: $words")
        assertFalse(words[1] == "😀", "Second suggestion should be non-emoji: $words")
    }

    @Test fun viewStubsRemainUninflatedUntilOpenedAndToolbarOnlyShowsSpecialViews() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.onStartInput(EditorInfo(), false)
        val switcher = KeyboardSwitcher.getInstance()
        switcher.onCreateInputView(ime, false)
        switcher.loadKeyboard(EditorInfo(), Settings.getValues(), Constants.TextUtils.CAP_MODE_OFF, null, null)

        assertNull(ReflectionHelpers.getField<EmojiPalettesView?>(switcher, "mEmojiPalettesView"))
        assertNull(ReflectionHelpers.getField<ClipboardHistoryView?>(switcher, "mClipboardHistoryView"))
        assertFalse(switcher.isShowingEmojiPalettes)
        assertFalse(switcher.isShowingClipboardHistory)

        // Safe lifecycle operations must not trigger eager inflation
        switcher.reloadKeyboard()
        switcher.trimMemory()
        switcher.deallocateMemory()
        assertNull(ReflectionHelpers.getField<EmojiPalettesView?>(switcher, "mEmojiPalettesView"))
        assertNull(ReflectionHelpers.getField<ClipboardHistoryView?>(switcher, "mClipboardHistoryView"))

        // Simulate 3-button nav bar inset applied to MainKeyboardView before lazy ViewStub inflation
        switcher.mainKeyboardView.setPadding(0, 0, 0, 126)

        // Opening emoji inflates only emoji view and preserves bottom system inset & gravity
        switcher.setEmojiKeyboard()
        val emojiView = ReflectionHelpers.getField<EmojiPalettesView?>(switcher, "mEmojiPalettesView")
        assertNotNull(emojiView)
        assertEquals(126, emojiView.paddingBottom)
        assertEquals(android.view.Gravity.BOTTOM, (emojiView.layoutParams as android.widget.FrameLayout.LayoutParams).gravity)
        assertNull(ReflectionHelpers.getField<ClipboardHistoryView?>(switcher, "mClipboardHistoryView"))

        // Opening clipboard inflates clipboard view and preserves bottom system inset & gravity
        switcher.setClipboardKeyboard()
        val clipboardView = ReflectionHelpers.getField<ClipboardHistoryView?>(switcher, "mClipboardHistoryView")
        assertNotNull(clipboardView)
        assertEquals(126, clipboardView.paddingBottom)
        assertEquals(android.view.Gravity.BOTTOM, (clipboardView.layoutParams as android.widget.FrameLayout.LayoutParams).gravity)

        // Toolbar-only hardware keyboard mode: main alphabet hides wrapper, emoji/clipboard shows wrapper
        val prefs = ime.prefs()
        val oldToolbarOnly = prefs.getBoolean(
            Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD,
            Defaults.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD
        )
        val oldKeyboard = ime.resources.configuration.keyboard
        val oldHardHidden = ime.resources.configuration.hardKeyboardHidden
        try {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, true) }
            ime.resources.configuration.keyboard = Configuration.KEYBOARD_QWERTY
            ime.resources.configuration.hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_NO
            Settings.getInstance().loadSettings(ime, Locale.US, InputAttributes(EditorInfo(), false, ime.packageName))
            assertTrue(Settings.getValues().mFloatingHeight > 0, "mFloatingHeight must remain positive for floating special views")

            switcher.reloadMainKeyboard()
            assertEquals(View.GONE, switcher.wrapperView.visibility)
            switcher.setEmojiKeyboard()
            assertEquals(View.VISIBLE, switcher.wrapperView.visibility)
            switcher.setClipboardKeyboard()
            assertEquals(View.VISIBLE, switcher.wrapperView.visibility)
        } finally {
            ime.resources.configuration.keyboard = oldKeyboard
            ime.resources.configuration.hardKeyboardHidden = oldHardHidden
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, oldToolbarOnly) }
            Settings.getInstance().loadSettings(ime, Locale.US, InputAttributes(EditorInfo(), false, ime.packageName))
        }
    }

    @Test fun wordStepsDeleteWordAndDeleteSwipePrefMigration() {
        val sp = SpacingAndPunctuations(context.resources, false)
        assertEquals(0, wordStepsToCharCount("", -1, sp))
        assertEquals(0, wordStepsToCharCount("hello", 0, sp))
        assertEquals(-5, wordStepsToCharCount("hello", -1, sp))
        assertEquals(5, wordStepsToCharCount("hello", 1, sp))
        assertEquals(-3, wordStepsToCharCount("hello yes", -1, sp))
        assertEquals(-4, wordStepsToCharCount("hello yes", -2, sp))
        assertEquals(-9, wordStepsToCharCount("hello yes", -3, sp))
        assertEquals(-9, wordStepsToCharCount("hello yes", -10, sp))
        assertEquals(5, wordStepsToCharCount("hello yes", 1, sp))
        assertEquals(6, wordStepsToCharCount("hello yes", 2, sp))
        assertEquals(9, wordStepsToCharCount("hello yes", 3, sp))
        assertEquals(2, wordStepsToCharCount("  ", 1, sp))
        assertEquals(-5, wordStepsToCharCount("don't", -1, sp))
        assertEquals(1, wordStepsToCharCount("'don'", 1, sp))
        assertEquals(4, wordStepsToCharCount("'don'", 2, sp))
        assertEquals(-3, wordStepsToCharCount("111", -1, sp))
        assertEquals(-3, wordStepsToCharCount("안녕 하세요", -1, sp))
        assertEquals(-4, wordStepsToCharCount("안녕 하세요", -2, sp))
        assertEquals(-6, wordStepsToCharCount("안녕 하세요", -3, sp))
        assertEquals(3, "hello yes".getLastWordLength(sp))
        assertEquals(5, "don't".getLastWordLength(sp))

        assertEquals(KeyCode.DELETE_WORD, KeyCode.DELETE_WORD.checkAndConvertCode())

        val prefs = context.prefs()
        prefs.edit(commit = true) {
            remove(Settings.PREF_DELETE_SWIPE)
            putBoolean("delete_swipe", false)
        }
        migrateDeleteSwipePref(prefs)
        assertFalse(prefs.contains("delete_swipe"))
        assertEquals(0, prefs.getInt(Settings.PREF_DELETE_SWIPE, -1))

        prefs.edit(commit = true) {
            remove(Settings.PREF_DELETE_SWIPE)
            putBoolean("delete_swipe", true)
        }
        migrateDeleteSwipePref(prefs)
        assertFalse(prefs.contains("delete_swipe"))
        assertEquals(1, prefs.getInt(Settings.PREF_DELETE_SWIPE, -1))
    }

    @Test fun multilingualEmojiSearchCollectionAndFacilitatorLocalesCheck() {
        val dict1 = Mockito.mock(Dictionary::class.java)
        val dict2 = Mockito.mock(Dictionary::class.java)
        val prop = WordProperty("😀", ProbabilityInfo(100), null, null, false, false)
        Mockito.`when`(dict1.getWordProperty("smile", false)).thenReturn(null)
        Mockito.`when`(dict2.getWordProperty("smile", false)).thenReturn(prop)

        val collection = DictionaryCollection(Dictionary.TYPE_EMOJI, Locale.US, listOf(dict1, dict2), floatArrayOf(1f, 1f))
        assertEquals(prop, collection.getWordProperty("smile", false))

        val fac = SingleDictionaryFacilitator(collection, listOf(Locale.US, Locale.KOREA))
        assertTrue(fac.isForLocales(listOf(Locale.US, Locale.KOREA)))
        assertFalse(fac.isForLocales(listOf(Locale.US)))

        assertNull(DictionaryFactory.createEmojiDictionaryCollection(context, Locale.forLanguageTag("zz"), emptyList()))
    }

    @Test fun userHistoryDelayedCancelWordCapsGuardAndContactsConfidenceSkip() {
        val groupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val groupCtor = groupClass.getDeclaredConstructor(
            Locale::class.java, Dictionary::class.java, Map::class.java, Context::class.java
        ).apply { isAccessible = true }

        val mockHistory = Mockito.mock(ExpandableBinaryDictionary::class.java)
        val mockContacts = Mockito.mock(ExpandableBinaryDictionary::class.java)
        Mockito.`when`(mockContacts.isValidWord("Alice")).thenReturn(true)
        val enMain = Mockito.mock(Dictionary::class.java)
        Mockito.`when`(enMain.isValidWord("hello")).thenReturn(true)
        Mockito.`when`(enMain.getFrequency("hello")).thenReturn(200)

        val enGroup = groupCtor.newInstance(
            Locale.ENGLISH, enMain,
            mapOf(Dictionary.TYPE_USER_HISTORY to mockHistory, Dictionary.TYPE_CONTACTS to mockContacts),
            null
        )
        val deGroup = groupCtor.newInstance(
            Locale.GERMAN, Mockito.mock(Dictionary::class.java),
            mapOf(Dictionary.TYPE_USER_HISTORY to Mockito.mock(ExpandableBinaryDictionary::class.java)),
            null
        )
        val impl = DictionaryFacilitatorImpl().apply { unlearnDuration = 10.seconds }
        ReflectionHelpers.setField(impl, "dictionaryGroups", listOf(enGroup))

        // 1) Word-caps mid-sentence auto-cap must be skipped
        impl.addToUserHistory("Hello", true, NgramContext.EMPTY_PREV_WORDS_INFO, 100L, false)
        val waiting: Map<String, Any> = ReflectionHelpers.getField(impl, "wordsWaitingForHistory")
        assertTrue(waiting.isEmpty(), "Word-caps auto-capitalized word must not schedule history write")

        // 2) Normal word schedules pending write, and unlearn cancels it before flush
        impl.addToUserHistory("hello", false, NgramContext.EMPTY_PREV_WORDS_INFO, 101L, false)
        assertTrue(waiting.containsKey("hello"))
        impl.unlearnFromUserHistory("hello", NgramContext.EMPTY_PREV_WORDS_INFO, 102L, DictionaryFacilitator.UnlearnEvent.BACKSPACE)
        assertFalse(waiting.containsKey("hello"))
        Mockito.verify(mockHistory, Mockito.never()).updateEntriesForWord(
            Mockito.any(), Mockito.anyString(), Mockito.anyBoolean(), Mockito.anyInt(), Mockito.anyInt()
        )

        // 3) clearUserHistoryDictionary cancels pending writes
        impl.addToUserHistory("hello", false, NgramContext.EMPTY_PREV_WORDS_INFO, 103L, false)
        assertTrue(waiting.containsKey("hello"))
        impl.clearUserHistoryDictionary(context)
        assertTrue(waiting.isEmpty())

        // 4) Contacts/Apps word must not alter multilingual confidences
        ReflectionHelpers.setField(impl, "dictionaryGroups", listOf(enGroup, deGroup))
        val beforeEn: Int = ReflectionHelpers.getField(enGroup, "confidence")
        val beforeDe: Int = ReflectionHelpers.getField(deGroup, "confidence")
        impl.adjustConfidences("Alice", false)
        assertEquals(beforeEn, ReflectionHelpers.getField<Int>(enGroup, "confidence"))
        assertEquals(beforeDe, ReflectionHelpers.getField<Int>(deGroup, "confidence"))
    }

    @Test fun personalDictionaryRequestHandlesScriptsNoLanguageAndSystemLocaleExtensions() {
        val (noLangSel, noLangArgs) = createPersonalDictionaryRequest(SubtypeLocaleUtils.NO_LANGUAGE.constructLocale(), true)
        assertFalse(noLangSel.contains("like"), "NO_LANGUAGE must not emit wildcard like '_%': $noLangSel")
        assertEquals(listOf(""), noLangArgs.toList())

        val (srLatnSel, srLatnArgs) = createPersonalDictionaryRequest("sr-Latn".constructLocale(), true)
        assertEquals("(locale is NULL) or (locale=?)", srLatnSel)
        assertEquals(listOf("sr__#Latn"), srLatnArgs.toList())

        val (enUsSel, enUsArgs) = createPersonalDictionaryRequest(Locale.US, true)
        assertTrue(enUsSel.contains("locale like ?"))
        assertTrue("en" in enUsArgs && "en_US" in enUsArgs && "en_US_%" in enUsArgs)

        // System locale en-IE with Unicode extension should match en_GB dict as clean en_IE
        val systemLocales = ReflectionHelpers.getField<MutableList<Locale>>(SubtypeSettings, "systemLocales")
        val prevSystem = systemLocales.toList()
        try {
            systemLocales.clear()
            systemLocales.add(Locale.forLanguageTag("en-IE-u-mu-celsius"))
            val (_, gbArgs) = createPersonalDictionaryRequest(Locale.UK, true)
            assertTrue("en_IE" in gbArgs, "Expected en_IE in ${gbArgs.toList()}")
            assertTrue("en_IE_%" in gbArgs, "Expected en_IE_% in ${gbArgs.toList()}")
        } finally {
            systemLocales.clear()
            systemLocales.addAll(prevSystem)
        }
    }

    @Test fun expandableDictionaryGenerationPreventsStaleCompletionMaskingConcurrentUpdate() {
        val dictFile = File(context.filesDir, "test_gen_user.dict")
        val dict = UserBinaryDictionary.getDictionary(context, Locale.US, dictFile, "test_gen_")
        try {
            val startedGen = ExpandableDictionaryUtils.currentGeneration(dict)
            // Concurrent update arrives while rebuild is in progress
            ExpandableDictionaryUtils.setNeedsUpdate(Dictionary.TYPE_USER, UserBinaryDictionary.NAME)
            // Completing the stale rebuild must NOT mark the dictionary up-to-date
            ExpandableDictionaryUtils.setHasUpdated(dict, startedGen)
            assertTrue(ExpandableDictionaryUtils.needsUpdate(dict))

            // Completing a rebuild started at the latest generation marks it up-to-date
            val latestGen = ExpandableDictionaryUtils.currentGeneration(dict)
            ExpandableDictionaryUtils.setHasUpdated(dict, latestGen)
            assertFalse(ExpandableDictionaryUtils.needsUpdate(dict))
        } finally {
            dict.close()
            dictFile.delete()
        }
    }
}
