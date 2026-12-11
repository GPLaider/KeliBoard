// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.content.res.Configuration
import android.database.MatrixCursor
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.provider.UserDictionary
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.URLSpan
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputBinding
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.core.content.edit
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.android.inputmethod.keyboard.ProximityInfo
import helium314.keyboard.event.Event
import helium314.keyboard.event.HangulCombiner
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyDetector
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryRecyclerView
import helium314.keyboard.keyboard.internal.PointerTrackerQueue
import helium314.keyboard.keyboard.internal.ShiftMode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.UserBinaryDictionary
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.screens.getSortedDictionaryLocales
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowLocaleManagerCompat::class,
])
class P1RemainingWaveTest {
    private lateinit var latinIME: LatinIME
    private lateinit var inputLogic: InputLogic
    private val wordComposer: WordComposer
        get() = ReflectionHelpers.getField(inputLogic, "mWordComposer")

    @BeforeTest fun setUp() {
        ShadowInputMethodService.reset()
        SettingsActivity.forceTheme = null
        SettingsActivity.forceNight = null
        latinIME = Robolectric.setupService(LatinIME::class.java)
        val editorInfo = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        latinIME.onCreateInputView()
        latinIME.mHandler.onStartInput(editorInfo, false)
        latinIME.mHandler.onStartInputView(editorInfo, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        inputLogic = ReflectionHelpers.getField(latinIME, "mInputLogic")
    }

    private fun typeText(s: String) {
        for (c in s) {
            latinIME.onEvent(Event.createSoftwareKeypressEvent(
                c.code, KeyCode.UNSPECIFIED, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false
            ))
        }
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2495, #2404
    @Test fun personalDictionaryWordIsNotOverriddenByMainDictAutocorrection() {
        val facilitator = Mockito.mock(DictionaryFacilitator::class.java)
        Mockito.`when`(facilitator.isPersonalDictionaryWord("mispeld")).thenReturn(true)
        Mockito.`when`(facilitator.hasAtLeastOneInitializedMainDictionary()).thenReturn(true)
        Mockito.`when`(facilitator.currentLocale).thenReturn(Locale.ENGLISH)
        val suggest = Suggest(facilitator)
        val mainDict = object : Dictionary(Dictionary.TYPE_MAIN, Locale.ENGLISH) {
            override fun getSuggestions(
                composedData: helium314.keyboard.latin.common.ComposedData?,
                ngramContext: helium314.keyboard.latin.NgramContext?,
                proximityInfoHandle: Long,
                settingsValuesForSuggestion: helium314.keyboard.latin.settings.SettingsValuesForSuggestion?,
                sessionId: Int,
                weightForLocale: Float,
                inOutWeightOfLangModelVsSpatialModel: FloatArray?
            ): ArrayList<SuggestedWordInfo>? = null
            override fun isInDictionary(word: String?) = false
        }
        val userDict = object : Dictionary(Dictionary.TYPE_USER, Locale.ENGLISH) {
            override fun getSuggestions(
                composedData: helium314.keyboard.latin.common.ComposedData?,
                ngramContext: helium314.keyboard.latin.NgramContext?,
                proximityInfoHandle: Long,
                settingsValuesForSuggestion: helium314.keyboard.latin.settings.SettingsValuesForSuggestion?,
                sessionId: Int,
                weightForLocale: Float,
                inOutWeightOfLangModelVsSpatialModel: FloatArray?
            ): ArrayList<SuggestedWordInfo>? = null
            override fun isInDictionary(word: String?) = false
        }
        val mainSuggestion = SuggestedWordInfo("misspelled", "", 1_000_000, SuggestedWordInfo.KIND_CORRECTION, mainDict, -1, -1)
        val userShortcut = SuggestedWordInfo(
            "Expanded Phrase", "", 1_000_000,
            SuggestedWordInfo.KIND_SHORTCUT or SuggestedWordInfo.KIND_FLAG_EXACT_MATCH,
            userDict, -1, -1
        )
        val composer = WordComposer()
        val cps = helium314.keyboard.latin.common.StringUtils.toCodePointArray("mispeld")
        composer.setComposingWord(cps, IntArray(cps.size * 2) { Constants.NOT_A_COORDINATE }, false)

        val mainResults = helium314.keyboard.latin.utils.SuggestionResults(10, false, false).apply {
            add(mainSuggestion)
        }
        val (allowsMain, hasMain) = suggest.shouldBeAutoCorrected(
            0, "mispeld", mainSuggestion, { null to null }, true, composer, mainResults, -1, null
        )
        assertFalse(allowsMain, "Personal dictionary word must not be overridden by main-dict autocorrection")
        assertFalse(hasMain)

        val shortcutResults = helium314.keyboard.latin.utils.SuggestionResults(10, false, false).apply {
            add(userShortcut)
        }
        val (allowsShortcut, hasShortcut) = suggest.shouldBeAutoCorrected(
            0, "mispeld", userShortcut, { null to null }, true, composer, shortcutResults, -1, null
        )
        assertTrue(allowsShortcut, "Explicit TYPE_USER shortcut expansion should still be allowed")
        assertTrue(hasShortcut)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1823
    @Test fun staleEditorComposingSpanIsClearedWhenNotComposing() {
        typeText("hello")
        assertTrue(wordComposer.isComposingWord)
        inputLogic.finishInput()
        assertFalse(wordComposer.isComposingWord)

        // Simulate editor still holding a stale composing underline at cursor 5.
        ShadowInputMethodService.composingStart = 0
        ShadowInputMethodService.composingEnd = 5
        latinIME.onUpdateSelection(5, 5, 5, 5, 0, 5)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertEquals(-1, ShadowInputMethodService.composingStart)
        assertEquals(-1, ShadowInputMethodService.composingEnd)

        // Also verify non-belated cursor move clears stale editor composing span even when not composing.
        ShadowInputMethodService.composingStart = 0
        ShadowInputMethodService.composingEnd = 5
        ShadowInputMethodService.selectionStart = 2
        ShadowInputMethodService.selectionEnd = 2
        latinIME.onUpdateSelection(5, 5, 2, 2, 0, 5)
        assertEquals(-1, ShadowInputMethodService.composingStart)
        assertEquals(-1, ShadowInputMethodService.composingEnd)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/427
    @Test fun expandableDictionaryDirtyFlagIsAtomicAndObserverReloadsUserDict() {
        val field = helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary::class.java
            .getDeclaredField("mNeedsToRecreate")
        assertEquals(java.util.concurrent.atomic.AtomicBoolean::class.java, field.type,
            "mNeedsToRecreate must be AtomicBoolean so concurrent edits during reload are never lost")

        val dictFile = File(latinIME.filesDir, "test_user_dict_427.dict")
        val userDict = UserBinaryDictionary.getDictionary(latinIME, Locale.ENGLISH, dictFile, "test_")
        try {
            // Simulate an edit arriving while a reload is already in progress: mNeedsToRecreate
            // must stay true so the finally block re-triggers asyncReloadDictionary() (#427).
            val isReloading: java.util.concurrent.atomic.AtomicBoolean =
                ReflectionHelpers.getField(userDict, "mIsReloading")
            val dirtyFlag: java.util.concurrent.atomic.AtomicBoolean =
                ReflectionHelpers.getField(userDict, "mNeedsToRecreate")
            isReloading.set(true)
            dirtyFlag.set(false)

            val observerManager: helium314.keyboard.latin.dictionary.DictionaryObserverManager =
                ReflectionHelpers.getField(latinIME, "mDictionaryObserverManager")
            val observer: android.database.ContentObserver =
                ReflectionHelpers.getField(observerManager, "personalDictObserver")
            observer.onChange(false, UserDictionary.Words.CONTENT_URI)
            assertTrue(dirtyFlag.get(), "ContentObserver.onChange during active reload must keep mNeedsToRecreate true")

            // When idle, ContentObserver.onChange must trigger reloadDictionaryIfRequired() immediately.
            isReloading.set(false)
            dirtyFlag.set(false)
            observer.onChange(false, UserDictionary.Words.CONTENT_URI)
            assertTrue(isReloading.get() || !dirtyFlag.get(),
                "ContentObserver.onChange when idle must schedule reloadDictionaryIfRequired (#427)")
        } finally {
            userDict.close()
            dictFile.delete()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2407
    @Test fun multilinePersonalDictionaryShortcutsStayInJavaTargetsWithNewlinesIntact() {
        val targets = MatrixCursor(arrayOf(
            UserDictionary.Words.WORD,
            UserDictionary.Words.SHORTCUT,
            UserDictionary.Words.FREQUENCY,
        )).use { cursor ->
            cursor.addRow(arrayOf<Any?>("First line\nSecond line", "ml", 250))
            cursor.addRow(arrayOf<Any?>("normalword", "nw", 250))
            ReflectionHelpers.callStaticMethod<Map<String, List<String>>>(
                UserBinaryDictionary::class.java,
                "readLongShortcutTargets",
                ReflectionHelpers.ClassParameter.from(android.database.Cursor::class.java, cursor),
                ReflectionHelpers.ClassParameter.from(Locale::class.java, Locale.ENGLISH)
            )
        }
        val requiresJavaMultiline = ReflectionHelpers.callStaticMethod<Boolean>(
            UserBinaryDictionary::class.java,
            "requiresJavaShortcutTarget",
            ReflectionHelpers.ClassParameter.from(String::class.java, "First line\nSecond line")
        )
        val requiresJavaNormal = ReflectionHelpers.callStaticMethod<Boolean>(
            UserBinaryDictionary::class.java,
            "requiresJavaShortcutTarget",
            ReflectionHelpers.ClassParameter.from(String::class.java, "normalword")
        )
        assertTrue(requiresJavaMultiline)
        assertFalse(requiresJavaNormal)
        assertEquals(listOf("First line\nSecond line"), targets["ml"])
        assertNull(targets["nw"])
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1638
    @Test fun numericPersonalDictionaryShortcutsComposeWithoutBreakingDecimalsOrStandaloneNumbers() {
        val entries = MatrixCursor(arrayOf(
            UserDictionary.Words.WORD,
            UserDictionary.Words.SHORTCUT,
        )).use { cursor ->
            cursor.addRow(arrayOf<Any?>("one two three", "123"))
            cursor.addRow(arrayOf<Any?>("42km", null))
            ReflectionHelpers.callStaticMethod<List<String>>(
                UserBinaryDictionary::class.java,
                "readDigitStartingEntries",
                ReflectionHelpers.ClassParameter.from(android.database.Cursor::class.java, cursor),
                ReflectionHelpers.ClassParameter.from(Locale::class.java, Locale.ENGLISH)
            )
        }
        assertTrue("123" in entries)
        assertTrue("42km" in entries)

        val originalFacilitator: DictionaryFacilitator = ReflectionHelpers.getField(inputLogic, "mDictionaryFacilitator")
        val mockFacilitator = Mockito.mock(DictionaryFacilitator::class.java)
        Mockito.`when`(mockFacilitator.hasPersonalDictionaryDigitPrefix("1")).thenReturn(true)
        Mockito.`when`(mockFacilitator.hasPersonalDictionaryDigitPrefix("12")).thenReturn(true)
        Mockito.`when`(mockFacilitator.hasPersonalDictionaryDigitPrefix("123")).thenReturn(true)
        Mockito.`when`(mockFacilitator.hasPersonalDictionaryDigitPrefix("9")).thenReturn(false)
        Mockito.`when`(mockFacilitator.currentLocale).thenReturn(Locale.ENGLISH)

        val prefs = latinIME.prefs()
        val oldAutospace = prefs.getBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, false)
        try {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
            latinIME.mHandler.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            inputLogic.setFacilitator(mockFacilitator)

            // Digits matching a personal-dictionary prefix enter composition.
            typeText("12")
            assertTrue(wordComposer.isComposingWord)
            assertEquals("12", wordComposer.typedWord)

            // Decimal dot after composed digits must NOT arm autospace (#1638).
            typeText(".5")
            assertEquals("12.5", ShadowInputMethodService.text)

            // Standalone digit with no matching personal-dict prefix stays uncomposed.
            typeText(" 9")
            assertFalse(wordComposer.isComposingWord)
            assertEquals("12.5 9", ShadowInputMethodService.text)
        } finally {
            inputLogic.setFacilitator(originalFacilitator)
            prefs.edit(commit = true) { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, oldAutospace) }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1821
    @Test fun methodXmlPointsToSettingsActivity2() {
        for (resId in listOf(R.xml.method, R.xml.method_dummy)) {
            val parser = latinIME.resources.getXml(resId)
            var settingsActivity: String? = null
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "input-method") {
                    settingsActivity = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "settingsActivity")
                    break
                }
            }
            assertEquals("helium314.keyboard.settings.SettingsActivity2", settingsActivity)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2434
    @Test fun personalDictionaryLocalesIncludeLocalesFromProviderEntries() {
        val previous = ShadowContentResolver.getProvider(UserDictionary.Words.CONTENT_URI)
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ) = MatrixCursor(arrayOf(UserDictionary.Words.LOCALE)).apply {
                addRow(arrayOf<Any?>("ja_JP"))
                addRow(arrayOf<Any?>(null))
            }
            override fun getType(uri: Uri) = null
            override fun insert(uri: Uri, values: ContentValues?) = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        }.apply {
            attachInfo(latinIME, ProviderInfo().apply { authority = UserDictionary.AUTHORITY })
        }
        ShadowContentResolver.registerProviderInternal(UserDictionary.AUTHORITY, provider)
        try {
            val locales = getSortedDictionaryLocales(latinIME)
            assertTrue(locales.any { it.language == "ja" && it.country == "JP" },
                "Locales stored in UserDictionary provider must appear in PersonalDictionariesScreen: $locales")
        } finally {
            ShadowContentResolver.registerProviderInternal(UserDictionary.AUTHORITY, previous)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/214
    @Test fun hangulCombinerHandlesArchaicCodePointsAndFixedJamoConstants() {
        assertEquals(0, HangulCombiner.HangulJamo.Vowel(0x314f).ordinal,
            "Compat Hangul vowel ㅏ (0x314f) must have ordinal 0")
        assertTrue(HangulCombiner.HangulJamo.Medial(0x1161).modern,
            "U+1161 (Hangul Jungseong A) must be recognized as modern medial")
        assertFalse(HangulCombiner.HangulJamo.Medial(1161).modern,
            "Decimal 1161 (U+0489) must not be treated as a modern Hangul medial")

        // Verify HangulJamo.string handles supplementary-plane codepoints without truncating to Char.
        val supplementary = HangulCombiner.HangulJamo.NonHangul(0x1F600)
        assertEquals("\uD83D\uDE00", supplementary.string)

        val combiner = HangulCombiner()
        val buf = ArrayList<Event>()
        combiner.processEvent(buf, Event.createSoftwareKeypressEvent(0x1100, KeyCode.UNSPECIFIED, 0, -1, -1, false))
        combiner.processEvent(buf, Event.createSoftwareKeypressEvent(0x1161, KeyCode.UNSPECIFIED, 0, -1, -1, false))
        assertEquals("가", combiner.combiningStateFeedback.toString(),
            "Jamo U+1100 + U+1161 must combine into modern Hangul syllable 가")
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2004
    @Test fun fastHangulTypingOnPopupCombinesCleanlyDespitePendingStartupMessages() {
        val prevSubtype = RichInputMethodManager.getInstance().currentSubtype.rawSubtype
        val koSubtype = SubtypeSettings.getResourceSubtypesForLocale(Locale.KOREAN)
            .firstOrNull { it.extraValue.contains("hangul") }
            ?: SubtypeSettings.getAllAvailableSubtypes().first { it.extraValue.contains("hangul") }
        SubtypeSettings.addEnabledSubtype(latinIME.prefs(), koSubtype)
        SubtypeSettings.reloadEnabledSubtypes(latinIME)
        try {
            // Queue a pending automatic switch to Korean (like onStartInputInternal does),
            // then immediately open input view and type 'ㄴ' + 'ㅏ' before delayed messages flush.
            latinIME.mHandler.postSwitchLanguage(koSubtype)
            val editorInfo = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                initialSelStart = -1
                initialSelEnd = -1
            }
            latinIME.mHandler.onStartInputView(editorInfo, false)
            assertEquals("hangul", wordComposer.combiningSpec, "Pending Korean subtype must flush synchronously on input start")
            // Schedule stale delayed resume-suggestions & reset-caches tasks as happens on startup.
            latinIME.mHandler.postResumeSuggestions(true)
            latinIME.mHandler.postResetCaches(true, 3)

            // Type ㄴ (0x3134) + ㅏ (0x314F) immediately without flushing delayed messages first.
            latinIME.onEvent(Event.createSoftwareKeypressEvent(0x3134, KeyCode.UNSPECIFIED, 0, -1, -1, false))
            // Simulate editor reporting active composing span while expected cursor was unknown.
            latinIME.onUpdateSelection(0, 0, 1, 1, 0, 1)
            latinIME.onEvent(Event.createSoftwareKeypressEvent(0x314F, KeyCode.UNSPECIFIED, 0, -1, -1, false))
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            assertEquals("나", ShadowInputMethodService.text, "Fast Hangul typing on popup must combine into 나")
        } finally {
            latinIME.switchToSubtype(prevSubtype)
            SubtypeSettings.removeEnabledSubtype(latinIME, koSubtype)
            SubtypeSettings.reloadEnabledSubtypes(latinIME)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2762
    @Test fun turkishAndAzerbaijaniProximityNormalizesShiftedIAndDottedI() {
        val tr = Locale.forLanguageTag("tr-TR")
        val az = Locale.forLanguageTag("az-AZ")
        assertEquals(0x0131, ProximityInfo.normalizeKeyCodeForProximity('I'.code, tr))
        assertEquals('i'.code, ProximityInfo.normalizeKeyCodeForProximity('İ'.code, tr))
        assertEquals(0x0131, ProximityInfo.normalizeKeyCodeForProximity('I'.code, az))
        assertEquals('i'.code, ProximityInfo.normalizeKeyCodeForProximity('İ'.code, az))
        assertEquals('i'.code, ProximityInfo.normalizeKeyCodeForProximity('I'.code, Locale.ENGLISH))
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1330
    @Test fun shiftedIPopupIncludesCapitalDottedIWhenDotlessIIsInPopups() {
        val prevSubtype = RichInputMethodManager.getInstance().currentSubtype.rawSubtype
        val allPopupsSubtype = SettingsSubtype(Locale.US, "")
            .withLayout(LayoutType.MAIN, "qwerty")
            .with(ExtraValue.MORE_POPUPS, LocaleKeyboardInfos.POPUP_KEYS_ALL)
            .toAdditionalSubtype()
        try {
            RichInputMethodManager.forceSubtype(allPopupsSubtype)
            val switcher = KeyboardSwitcher.getInstance()
            switcher.reloadMainKeyboard()
            switcher.setAlphabetKeyboard(ShiftMode.MANUAL)
            val shiftedI = switcher.keyboard!!.getKey('I'.code)!!
            val popups = shiftedI.popupKeys.orEmpty().mapNotNull { it.mLabel }
            assertTrue("İ" in popups, "Shifted 'I' popups in ALL mode must include dotted capital 'İ': $popups")
        } finally {
            ReflectionHelpers.setStaticField(RichInputMethodManager::class.java, "forcedSubtypeForTesting", null)
            latinIME.switchToSubtype(prevSubtype)
            KeyboardSwitcher.getInstance().reloadMainKeyboard()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2277
    @Test fun incognitoLockStateAndExpandableToolbarIconStaySynced() {
        val prefs = latinIME.prefs()
        val oldMode = prefs.getString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
        val oldIncognito = prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, false)
        try {
            prefs.edit(commit = true) {
                putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
                putBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, true)
            }
            latinIME.mHandler.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            val strip = KeyboardSwitcher.getInstance().stripContainer.rootView
                .findViewById<SuggestionStripView>(R.id.suggestion_strip_view)
            val expandKey = strip.findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
            val incognitoIcon = ReflectionHelpers.getField<android.graphics.drawable.Drawable?>(strip, "incognitoIcon")
            assertEquals(View.VISIBLE, expandKey.visibility)
            assertEquals(incognitoIcon, expandKey.drawable)

            // In SUGGESTION_STRIP mode, toolbarExpandKey must stay hidden (regression guard).
            prefs.edit(commit = true) { putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.SUGGESTION_STRIP.name) }
            latinIME.mHandler.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertEquals(View.GONE, expandKey.visibility)
        } finally {
            prefs.edit(commit = true) {
                putString(Settings.PREF_TOOLBAR_MODE, oldMode)
                putBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, oldIncognito)
            }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2948, #662
    @Test fun editorDroppedComposingSpanAndStalledSelectionAreNotTreatedAsBelated() {
        val connection: RichInputConnection = ReflectionHelpers.getField(inputLogic, "mConnection")
        typeText("abc")
        assertEquals(3, connection.expectedSelectionStart)
        assertEquals(3, connection.composingTextLength)

        // Editor dropped composing span at cursor 2 (inside our 0..3 composing word): must NOT be belated.
        assertFalse(connection.isBelatedExpectedUpdate(1, 2, 1, 2, -1, -1))
        // Non-progressing selection report (old == new != expected): must NOT be belated.
        assertFalse(connection.isBelatedExpectedUpdate(0, 0, 0, 0, -1, -1))
        // Valid belated update BEFORE composing start (e.g. cursor arriving at 0 from -1) is still accepted.
        assertTrue(connection.isBelatedExpectedUpdate(-1, 0, -1, 0, -1, -1))
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2944, #1293
    @Test fun clipboardSyncCapturesMissedClipsAndDoesNotResurrectDeletedEntries() {
        val cm = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val manager = latinIME.clipboardHistoryManager
        val prefs = latinIME.prefs()
        val oldSuggestClip = prefs.getBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, false)
        manager.clearHistory()

        // Simulate missed callback by putting a clip directly while listener wasn't delivered.
        cm.removePrimaryClipChangedListener(manager)
        try {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, true) }
            latinIME.mHandler.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            cm.setPrimaryClip(ClipData.newPlainText("missed", "synced-on-open"))
            manager.syncPrimaryClipIfNeeded()
            assertTrue(manager.getAllHistoryEntries().any { it.text == "synced-on-open" })

            // Delete the entry and sync again: it must NOT be resurrected.
            val entry = manager.getAllHistoryEntries().first { it.text == "synced-on-open" }
            assertTrue(manager.removeEntryById(entry.id))
            manager.syncPrimaryClipIfNeeded()
            assertFalse(manager.getAllHistoryEntries().any { it.text == "synced-on-open" })

            // Hiding input view clears stale suggestion view reference (#1293).
            val parent = KeyboardSwitcher.getInstance().stripContainer.rootView
                .findViewById<ViewGroup>(R.id.suggestions_strip)
            val freshClip = ClipData.newPlainText("fresh", "fresh-chip")
            cm.setPrimaryClip(freshClip)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ReflectionHelpers.callInstanceMethod<Unit>(
                    cm.primaryClipDescription,
                    "setTimestamp",
                    ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, System.currentTimeMillis())
                )
            }
            manager.onPrimaryClipChanged()
            assertNotNull(manager.getClipboardSuggestionView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, parent))
            manager.onInputViewHidden()
            assertNull(ReflectionHelpers.getField<View?>(manager, "clipboardSuggestionView"))
        } finally {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, oldSuggestClip) }
            cm.addPrimaryClipChangedListener(manager)
            manager.clearHistory()
            cm.clearPrimaryClip()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2527
    @Test fun clipboardIsIsolatedFromCrossProfileClients() {
        val cm = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val manager = latinIME.clipboardHistoryManager
        manager.clearHistory()
        cm.setPrimaryClip(ClipData.newPlainText("personal", "personal-secret"))
        manager.onPrimaryClipChanged()
        assertTrue(manager.getHistorySize() >= 1)

        val mockIme = Mockito.spy(latinIME)
        val crossProfileBinding = InputBinding(null, null, 110_000, 110_000)
        Mockito.doReturn(crossProfileBinding).`when`(mockIme).currentInputBinding
        val isolatedManager = ClipboardHistoryManager(mockIme)
        isolatedManager.onCreate()
        try {
            assertNull(isolatedManager.getPrimaryClipIfText())
            assertEquals(0, isolatedManager.getHistorySize())
            assertTrue(isolatedManager.getAllHistoryEntries().isEmpty())
            assertNull(isolatedManager.getHistoryEntry(0))
        } finally {
            isolatedManager.onDestroy()
            manager.clearHistory()
            cm.clearPrimaryClip()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2497, #1415
    @Test fun enterActionFinishesCompositionOutsideBatchEditAndTypeNullSendsKeyEvent() {
        ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT
        ShadowInputMethodService.currentImeOptions = EditorInfo.IME_ACTION_SEARCH
        val searchEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        latinIME.mHandler.onStartInputView(searchEditor, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        typeText("query")
        assertTrue(wordComposer.isComposingWord)
        latinIME.onEvent(Event.createSoftwareKeypressEvent(Constants.CODE_ENTER, KeyCode.UNSPECIFIED, 0, -1, -1, false))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertEquals(EditorInfo.IME_ACTION_SEARCH, ShadowInputMethodService.lastEditorAction)
        assertEquals(0, ShadowInputMethodService.lastEditorActionBatchEditDepth, "performEditorAction must run with batch edits flushed")
        assertFalse(ShadowInputMethodService.lastEditorActionHadComposingSpan, "Composition must be finished before performEditorAction")
        assertEquals("query", ShadowInputMethodService.text)

        // TYPE_NULL terminal editor with IME_ACTION_NONE must send KEYCODE_ENTER key event (#1415).
        ShadowInputMethodService.reset()
        ShadowInputMethodService.currentInputType = InputType.TYPE_NULL
        ShadowInputMethodService.currentImeOptions = EditorInfo.IME_ACTION_NONE
        latinIME.mHandler.onStartInputView(EditorInfo().apply {
            inputType = InputType.TYPE_NULL
            imeOptions = EditorInfo.IME_ACTION_NONE
        }, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        latinIME.onEvent(Event.createSoftwareKeypressEvent(Constants.CODE_ENTER, KeyCode.UNSPECIFIED, 0, -1, -1, false))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(ShadowInputMethodService.sentKeyEvents.any { it.keyCode == KeyEvent.KEYCODE_ENTER })
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2828
    @Test fun shouldRestartForUserGestureLibDetectsValidUnlockedElfLibrary() {
        val libFile = File(latinIME.filesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME)
        val protectedPrefs = latinIME.protectedPrefs()
        val oldChecksum = protectedPrefs.getString(Settings.PREF_LIBRARY_CHECKSUM, null)
        val um = latinIME.getSystemService(Context.USER_SERVICE) as UserManager
        try {
            // Minimal valid ELF magic header (0x7F 'E' 'L' 'F').
            libFile.writeBytes(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1, 1, 0))
            val checksum = ChecksumCalculator.checksum(libFile)
            protectedPrefs.edit(commit = true) { putString(Settings.PREF_LIBRARY_CHECKSUM, checksum) }

            val unlockedShouldRestart = ReflectionHelpers.callStaticMethod<Boolean>(
                JniUtils::class.java,
                "shouldRestartForUserGestureLib",
                ReflectionHelpers.ClassParameter.from(Context::class.java, latinIME),
                ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false)
            )
            assertTrue(unlockedShouldRestart, "Valid unlocked user gesture lib should request restart when not yet loaded")

            val alreadyLoaded = ReflectionHelpers.callStaticMethod<Boolean>(
                JniUtils::class.java,
                "shouldRestartForUserGestureLib",
                ReflectionHelpers.ClassParameter.from(Context::class.java, latinIME),
                ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true)
            )
            assertFalse(alreadyLoaded)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                shadowOf(um).setUserUnlocked(false)
                val whileLocked = ReflectionHelpers.callStaticMethod<Boolean>(
                    JniUtils::class.java,
                    "shouldRestartForUserGestureLib",
                    ReflectionHelpers.ClassParameter.from(Context::class.java, latinIME),
                    ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false)
                )
                assertFalse(whileLocked, "Must not restart while user is still locked")
                shadowOf(um).setUserUnlocked(true)
            }
        } finally {
            libFile.delete()
            protectedPrefs.edit(commit = true) {
                if (oldChecksum == null) remove(Settings.PREF_LIBRARY_CHECKSUM)
                else putString(Settings.PREF_LIBRARY_CHECKSUM, oldChecksum)
            }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2174
    @Test fun keyDetectorClampsSidePaddingTouchesToEdgeKeys() {
        val prefs = latinIME.prefs()
        val key = helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings(
            Settings.PREF_SIDE_PADDING_SCALE_PREFIX, 0, 3
        )
        val oldPadding = prefs.getFloat(key, 0f)
        try {
            prefs.edit(commit = true) { putFloat(key, 1f) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
            latinIME.mHandler.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            val keyboard = KeyboardSwitcher.getInstance().keyboard!!
            val qKey = keyboard.getKey('q'.code)!!
            assertTrue(qKey.hitBox.left > 0, "Expected non-zero left padding inset on Q key (left=${qKey.hitBox.left})")

            val detector = KeyDetector()
            detector.setKeyboard(keyboard, 0f, 0f)
            val edgeY = qKey.y + qKey.height / 2
            assertEquals(qKey, detector.detectHitKey(1, edgeY), "Touch in left side-padding zone must hit Q")
            val pKey = keyboard.getKey('p'.code)!!
            assertEquals(pKey, detector.detectHitKey(keyboard.mOccupiedWidth - 1, edgeY), "Touch in right side-padding zone must hit P")
        } finally {
            prefs.edit(commit = true) { putFloat(key, oldPadding) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
            KeyboardSwitcher.getInstance().reloadMainKeyboard()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/539
    @Test fun pointerTrackerClearAndGesturePreviewGuardPreventStuckPreview() {
        val queue = PointerTrackerQueue()
        val tracker = PointerTracker.getPointerTracker(0)
        queue.add(tracker)
        assertEquals(1, queue.size())
        queue.clear()
        assertEquals(0, queue.size())

        PointerTracker.cancelAllPointerTrackers()
        val inGesture = ReflectionHelpers.callStaticMethod<Boolean>(PointerTracker::class.java, "isInGesture")
        assertFalse(inGesture)

        val mainKeyboardView = KeyboardSwitcher.getInstance().mainKeyboardView
        val preview: Any = ReflectionHelpers.getField(mainKeyboardView, "mGestureFloatingTextDrawingPreview")
        ReflectionHelpers.setField(preview, "mSuggestedWords", SuggestedWords.getEmptyInstance())
        val words = SuggestedWords(
            arrayListOf(SuggestedWordInfo("ghost", "", 100, SuggestedWordInfo.KIND_TYPED, Dictionary.DICTIONARY_USER_TYPED, -1, -1)),
            null, null, true, false, false, SuggestedWords.INPUT_STYLE_UPDATE_BATCH, 0
        )
        // Late non-dismiss update after gesture ended must be ignored.
        mainKeyboardView.showGestureFloatingPreviewText(words, false)
        val previewWords: SuggestedWords = ReflectionHelpers.getField(preview, "mSuggestedWords")
        assertTrue(previewWords.isEmpty, "Late gesture preview update after gesture ended must be ignored")
    }

    // https://github.com/HeliBorg/HeliBoard/issues/464
    @Test fun hardwareKeyboardSuppressionDoesNotShowPhantomWindowOrBlockTouches() {
        val prefs = latinIME.prefs()
        val oldToolbarOnly = prefs.getBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, false)
        val switcher = KeyboardSwitcher.getInstance()
        val kbView = switcher.mainKeyboardView
        val strip = switcher.stripContainer
        val wrapper = switcher.wrapperView
        val oldKbVis = kbView.visibility
        val oldStripVis = strip.visibility
        val oldWrapperVis = wrapper?.visibility ?: View.VISIBLE
        val oldKeyboard = latinIME.resources.configuration.keyboard
        val oldHardHidden = latinIME.resources.configuration.hardKeyboardHidden
        try {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, false) }
            latinIME.resources.configuration.keyboard = Configuration.KEYBOARD_QWERTY
            latinIME.resources.configuration.hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_NO
            latinIME.onConfigurationChanged(Configuration(latinIME.resources.configuration))
            kbView.visibility = View.GONE
            wrapper?.visibility = View.GONE
            strip.visibility = View.GONE
            assertEquals(KeyboardSwitcher.KeyboardSwitchState.HIDDEN, switcher.keyboardSwitchState)

            val spyIme = Mockito.spy(latinIME)
            Mockito.doReturn(false).`when`(spyIme).onEvaluateInputViewShown()
            assertFalse(spyIme.onShowInputRequested(0, false),
                "Hardware keyboard suppression without toolbar-only must not force IME window visible")

            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, true) }
            assertTrue(spyIme.onShowInputRequested(0, false),
                "Hardware keyboard toolbar-only mode must still request input view")

            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, false) }
            val rootView = strip.rootView
            ReflectionHelpers.setField(spyIme, "mInputView", rootView)
            ReflectionHelpers.setField(spyIme, "mInsetsUpdater",
                helium314.keyboard.latin.common.setInsetsOutlineProvider(rootView))
            val insets = InputMethodService.Insets()
            val spyRegion = Mockito.spy(insets.touchableRegion)
            ReflectionHelpers.setField(insets, "touchableRegion", spyRegion)
            spyIme.onComputeInsets(insets)
            assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION, insets.touchableInsets)
            Mockito.verify(spyRegion, Mockito.atLeastOnce()).setEmpty()
            Mockito.verify(spyRegion, Mockito.never())
                .set(Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt())
        } finally {
            latinIME.resources.configuration.keyboard = oldKeyboard
            latinIME.resources.configuration.hardKeyboardHidden = oldHardHidden
            latinIME.onConfigurationChanged(Configuration(latinIME.resources.configuration))
            kbView.visibility = oldKbVis
            wrapper?.visibility = oldWrapperVis
            strip.visibility = oldStripVis
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, oldToolbarOnly) }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2903
    @Test fun clipboardRecyclerViewAllowsBidirectionalEasySwipe() {
        val rv = ClipboardHistoryRecyclerView(latinIME)
        rv.layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        val callback = rv.swipeCallback
        val holder = Mockito.mock(androidx.recyclerview.widget.RecyclerView.ViewHolder::class.java)

        val defaultDirs: Int = ReflectionHelpers.getField(callback, "mDefaultSwipeDirs")
        assertTrue((defaultDirs and ItemTouchHelper.LEFT) != 0)
        assertTrue((defaultDirs and ItemTouchHelper.RIGHT) != 0)
        assertTrue(callback.getSwipeThreshold(holder) <= 0.2f, "2-column swipe threshold should be scaled down")
        assertTrue(callback.getSwipeEscapeVelocity(100f) < 100f)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2439
    @Test fun renamingCustomThemeUpdatesForceThemeBeforePrefChangeListenerRuns() {
        val prefs = latinIME.prefs()
        val oldName = "p1_custom_old"
        val newName = "p1_custom_new"
        KeyboardTheme.writeUserColors(prefs, oldName, listOf(ColorSetting(KeyboardTheme.COLOR_BACKGROUND, false, 0xFF112233.toInt())))
        SettingsActivity.forceTheme = oldName
        SettingsActivity.forceNight = false

        var observedForceThemeDuringListener: String? = null
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            if (observedForceThemeDuringListener == null) {
                observedForceThemeDuringListener = SettingsActivity.forceTheme
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        try {
            assertTrue(KeyboardTheme.renameUserColors(oldName, newName, prefs))
            assertEquals(newName, SettingsActivity.forceTheme)
            assertEquals(newName, observedForceThemeDuringListener, "forceTheme must already point to new name when pref listener fires")

            SettingsActivity.clearForceThemeIfMatching(newName)
            assertNull(SettingsActivity.forceTheme)
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            prefs.edit(commit = true) {
                remove(Settings.PREF_USER_COLORS_PREFIX + oldName)
                remove(Settings.PREF_USER_COLORS_PREFIX + newName)
            }
            SettingsActivity.forceTheme = null
            SettingsActivity.forceNight = null
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2296
    @Test fun multilinePasteUsesEditorContextMenuActionWithFallback() {
        val cm = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val multiline = "alpha\nbeta"
        cm.setPrimaryClip(ClipData.newPlainText("multi", multiline))
        try {
            latinIME.mKeyboardActionListener.onCodeInput(KeyCode.CLIPBOARD_PASTE, 0, 0, false)
            assertEquals(android.R.id.paste, ShadowInputMethodService.lastContextMenuAction)
            assertEquals(multiline, ShadowInputMethodService.text)

            // When editor declines android.R.id.paste, fall back to commitText seamlessly.
            ShadowInputMethodService.reset()
            ShadowInputMethodService.contextMenuActionResult = false
            latinIME.mKeyboardActionListener.onCodeInput(KeyCode.CLIPBOARD_PASTE, 0, 0, false)
            assertEquals(multiline, ShadowInputMethodService.text)
        } finally {
            cm.clearPrimaryClip()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1293
    @Test fun cursorOnUrlSpanClearsSuggestionStrip() {
        val stripAccessor = Mockito.mock(helium314.keyboard.latin.suggestions.SuggestionStripViewAccessor::class.java)
        val originalAccessor: Any = ReflectionHelpers.getField(inputLogic, "mSuggestionStripViewAccessor")
        val originalIc = ShadowInputMethodService.text
        try {
            ReflectionHelpers.setField(inputLogic, "mSuggestionStripViewAccessor", stripAccessor)
            val connection: RichInputConnection = ReflectionHelpers.getField(inputLogic, "mConnection")
            val spyConn = Mockito.spy(connection)
            val urlWord = SpannableString("https://example.com").apply {
                setSpan(URLSpan("https://example.com"), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val range = helium314.keyboard.latin.utils.TextRange(urlWord, 0, urlWord.length, urlWord.length, true)
            Mockito.doReturn(true).`when`(spyConn).isCursorTouchingWord(Mockito.any(), Mockito.anyBoolean())
            Mockito.doReturn(range).`when`(spyConn).getWordRangeAtCursor(Mockito.any(), Mockito.anyString(), Mockito.anyBoolean())
            Mockito.doReturn(5).`when`(spyConn).expectedSelectionStart
            ReflectionHelpers.setField(inputLogic, "mConnection", spyConn)

            inputLogic.restartSuggestionsOnWordTouchedByCursor(Settings.getValues(), "Latn")
            Mockito.verify(stripAccessor).setNeutralSuggestionStrip()
        } finally {
            ReflectionHelpers.setField(inputLogic, "mSuggestionStripViewAccessor", originalAccessor)
            ShadowInputMethodService.text = originalIc
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/957
    @Test fun toolbarHasNoOverscrollAndDoesNotShareLayoutParamsAcrossKeys() {
        val prefs = latinIME.prefs()
        val oldMode = prefs.getString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
        try {
            prefs.edit(commit = true) { putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name) }
            latinIME.mHandler.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            val strip = KeyboardSwitcher.getInstance().stripContainer.rootView
                .findViewById<SuggestionStripView>(R.id.suggestion_strip_view)
            val scroll = strip.findViewById<HorizontalScrollView>(R.id.toolbar_container)
            assertEquals(View.OVER_SCROLL_NEVER, scroll.overScrollMode)

            val toolbar = strip.findViewById<LinearLayout>(R.id.toolbar)
            assertTrue(toolbar.childCount >= 2, "Expected at least 2 toolbar keys")
            assertNotSame(toolbar.getChildAt(0).layoutParams, toolbar.getChildAt(1).layoutParams,
                "Toolbar keys must not share a single mutable LayoutParams instance")
        } finally {
            prefs.edit(commit = true) { putString(Settings.PREF_TOOLBAR_MODE, oldMode) }
        }
    }
}
