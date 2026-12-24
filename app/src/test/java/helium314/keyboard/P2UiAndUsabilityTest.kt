// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodInfo
import android.widget.LinearLayout
import androidx.core.content.edit
import helium314.keyboard.event.Event
import helium314.keyboard.latin.VoiceMode
import helium314.keyboard.settings.SettingsActivity2
import org.robolectric.Shadows.shadowOf
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyDetector
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.PopupKeysKeyboard
import helium314.keyboard.keyboard.internal.keyboard_parser.LayoutParser
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.DictionaryFacilitatorImpl
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.AllColors
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.DefaultColors
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.InlineAutofillUtils
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.SuggestionResults
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.createInputMethodPickerDialog
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.util.EnumMap
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowLocaleManagerCompat::class,
    ShadowBinaryDictionaryUtils::class,
])
class P2UiAndUsabilityTest {
    private lateinit var latinIME: LatinIME
    private lateinit var inputLogic: InputLogic

    @BeforeTest fun setUp() {
        ShadowInputMethodService.reset()
        ShadowInputMethodManager2.shortcutInputMethods = emptyMap()
        latinIME = Robolectric.setupService(LatinIME::class.java)
        val editorInfo = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        latinIME.onCreateInputView()
        latinIME.mHandler.onStartInput(editorInfo, false)
        latinIME.mHandler.onStartInputView(editorInfo, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        inputLogic = ReflectionHelpers.getField(latinIME, "mInputLogic")
    }

    @AfterTest fun tearDown() {
        ShadowInputMethodManager2.shortcutInputMethods = emptyMap()
        RichInputMethodManager.getInstance().updateShortcutIme()
        ShadowInputMethodService.reset()
    }

    private fun fakeDict(type: String, locale: Locale, freqs: Map<String, Int> = emptyMap()): Dictionary =
        object : Dictionary(type, locale) {
            override fun getSuggestions(
                composedData: ComposedData?,
                ngramContext: NgramContext?,
                proximityInfoHandle: Long,
                settingsValuesForSuggestion: SettingsValuesForSuggestion?,
                sessionId: Int,
                weightForLocale: Float,
                inOutWeightOfLangModelVsSpatialModel: FloatArray?
            ): ArrayList<SuggestedWordInfo>? = null

            override fun isInDictionary(word: String?): Boolean = word != null && (freqs[word] ?: Dictionary.NOT_A_PROBABILITY) > 0
            override fun getFrequency(word: String?): Int = word?.let { freqs[it] } ?: Dictionary.NOT_A_PROBABILITY
        }

    // https://github.com/HeliBorg/HeliBoard/issues/2535
    @Test fun secondarySymbolAndNumberRowLayoutsHonorExplicitHintLabelFlags() {
        val symName = "custom.p2-symbols-hint"
        val moreSymName = "custom.p2-more-symbols-hint"
        val numName = "custom.p2-numrow-hint"
        val symFile = LayoutUtilsCustom.getLayoutFile(symName, LayoutType.SYMBOLS, latinIME)
        val moreSymFile = LayoutUtilsCustom.getLayoutFile(moreSymName, LayoutType.MORE_SYMBOLS, latinIME)
        val numFile = LayoutUtilsCustom.getLayoutFile(numName, LayoutType.NUMBER_ROW, latinIME)
        val subtype = SettingsSubtype.fallbackSubtype
            .withLayout(LayoutType.SYMBOLS, symName)
            .withLayout(LayoutType.MORE_SYMBOLS, moreSymName)
            .withLayout(LayoutType.NUMBER_ROW, numName)
            .toAdditionalSubtype()
        val prefs = latinIME.prefs()
        val oldShowNumRowHints = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW_HINTS, false)
        try {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_NUMBER_ROW_HINTS, false) }
            symFile.writeText(
                """[[{"label":"@","labelFlags":${Key.LABEL_FLAGS_HAS_HINT_LABEL},"popup":{"main":{"label":"?"}}},{"label":"#","popup":{"main":{"label":"!"}}}],[{"label":"a"}],[{"label":"b"}]]"""
            )
            moreSymFile.writeText(
                """[[{"label":"^","labelFlags":${Key.LABEL_FLAGS_HAS_SHIFTED_LETTER_HINT},"popup":{"main":{"label":"~"}}},{"label":"&","popup":{"main":{"label":"%"}}}],[{"label":"c"}],[{"label":"d"}]]"""
            )
            numFile.writeText(
                """[[{"label":"1","labelFlags":${Key.LABEL_FLAGS_HAS_HINT_LABEL},"popup":{"main":{"label":"¹"}}},{"label":"2","popup":{"main":{"label":"²"}}}]]"""
            )
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()

            val builder = KeyboardLayoutSet.Builder(latinIME, EditorInfo())
                .setKeyboardGeometry(1080, 600)
                .setSubtype(RichInputMethodSubtype.get(subtype))
                .setNumberRowEnabled(true)
                .setNumberRowInSymbolsEnabled(true)
                .build()

            val symKeys = builder.getKeyboard(KeyboardElement.SYMBOLS).sortedKeys
            val explicitSymKey = symKeys.first { it.label == "@" }
            val defaultSymKey = symKeys.first { it.label == "#" }
            val explicitNumInSym = symKeys.first { it.label == "1" }
            val defaultNumInSym = symKeys.first { it.label == "2" }
            assertEquals("?", explicitSymKey.hintLabel, "Explicit LABEL_FLAGS_HAS_HINT_LABEL in SYMBOLS must keep hint")
            assertNull(defaultSymKey.hintLabel, "Default SYMBOLS key without explicit flag must remain hintless")
            assertEquals("¹", explicitNumInSym.hintLabel, "Explicit hint flag in NUMBER_ROW inside SYMBOLS must keep hint")
            assertNull(defaultNumInSym.hintLabel, "Default NUMBER_ROW key inside SYMBOLS with mShowNumberRowHints=false must remain hintless")

            val moreSymKeys = builder.getKeyboard(KeyboardElement.SYMBOLS_SHIFTED).sortedKeys
            val explicitMoreSymKey = moreSymKeys.first { it.label == "^" }
            val defaultMoreSymKey = moreSymKeys.first { it.label == "&" }
            assertEquals("~", explicitMoreSymKey.hintLabel, "Explicit LABEL_FLAGS_HAS_SHIFTED_LETTER_HINT in MORE_SYMBOLS must keep hint")
            assertNull(defaultMoreSymKey.hintLabel, "Default MORE_SYMBOLS key without explicit flag must remain hintless")
        } finally {
            prefs.edit(commit = true) { putBoolean(Settings.PREF_SHOW_NUMBER_ROW_HINTS, oldShowNumRowHints) }
            symFile.delete()
            moreSymFile.delete()
            numFile.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            LayoutParser.clearCache()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1077
    @Test fun singlePopupKeyWithPreviewDoesNotShrinkBelowRegularPopupKeySize() {
        val layoutSet = KeyboardLayoutSet.Builder(latinIME, EditorInfo())
            .setKeyboardGeometry(1600, 720)
            .setSubtype(RichInputMethodManager.getInstance().currentSubtype)
            .build()
        val keyboard = layoutSet.getKeyboard(KeyboardElement.ALPHABET)
        val singlePopupKey = keyboard.sortedKeys.firstOrNull { (it.popupKeys?.size ?: 0) == 1 }
            ?: keyboard.sortedKeys.first { !it.popupKeys.isNullOrEmpty() }.also {
                val firstSpec = it.popupKeys!!.first()
                ReflectionHelpers.setField(it, "mPopupKeys", arrayOf(firstSpec))
            }
        val paint = Paint().apply { textSize = 40f }

        // Simulate tablet where fixed preview width (~25dp) is much narrower than regular popup keys.
        val tinyPreviewWidth = 40
        val tinyPreviewHeight = 40
        val singleWithPreview = PopupKeysKeyboard.Builder(
            latinIME, singlePopupKey, keyboard, true, tinyPreviewWidth, tinyPreviewHeight, paint
        ).build()
        val singleWithoutPreview = PopupKeysKeyboard.Builder(
            latinIME, singlePopupKey, keyboard, false, tinyPreviewWidth, tinyPreviewHeight, paint
        ).build()

        val keyWithPreview = singleWithPreview.sortedKeys.single()
        val keyWithoutPreview = singleWithoutPreview.sortedKeys.single()
        assertTrue(
            keyWithPreview.width >= keyWithoutPreview.width,
            "1-letter popup width (${keyWithPreview.width}) must not shrink below normal popup width (${keyWithoutPreview.width})"
        )
        assertTrue(
            keyWithPreview.height >= keyWithoutPreview.height,
            "1-letter popup height (${keyWithPreview.height}) must not shrink below normal popup height (${keyWithoutPreview.height})"
        )

        // When preview bubble is larger (e.g. Holo 9-patch on phones), preserve it while clamping to keyboard width.
        val largePreviewWidth = keyWithoutPreview.width + 60
        val holoStylePopup = PopupKeysKeyboard.Builder(
            latinIME, singlePopupKey, keyboard, true, largePreviewWidth, keyboard.mMostCommonKeyHeight + 20, paint
        ).build()
        assertTrue(
            holoStylePopup.sortedKeys.single().width > keyWithoutPreview.width,
            "Larger Holo preview width must be preserved above normal popup width"
        )
        assertEquals(largePreviewWidth, holoStylePopup.mOccupiedWidth)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/594
    @Test fun themeReloadDetectsStaleViewColorsAfterLoadSettingsAndUserAutoColorChanges() {
        var changed = false
        val fakeCurrentColors = DefaultColors(
            KeyboardTheme.STYLE_MATERIAL, true,
            Color.BLUE, Color.BLACK, Color.DKGRAY, Color.GRAY, Color.LTGRAY, Color.WHITE, Color.WHITE,
            dynamicColorsChanged = { changed }
        )
        assertFalse(fakeCurrentColors.haveColorsChanged(latinIME))
        changed = true
        assertTrue(fakeCurrentColors.haveColorsChanged(latinIME))

        val fakeAllColors = AllColors(
            EnumMap(ColorType::class.java), KeyboardTheme.STYLE_MATERIAL, true, null,
            dynamicColorsChanged = { changed }
        )
        assertTrue(fakeAllColors.haveColorsChanged(latinIME))
        changed = false
        assertFalse(fakeAllColors.haveColorsChanged(latinIME))

        // Simulate LatinIME.onStartInputViewInternal calling loadSettings() BEFORE updateKeyboardTheme():
        // Settings.getValues().mColors already has fresh colors (haveColorsChanged == false), while
        // KeyboardSwitcher.mCurrentColors still holds the stale palette baked into InputView.
        val switcher = KeyboardSwitcher.getInstance()
        changed = true
        ReflectionHelpers.setField(switcher, "mCurrentColors", fakeCurrentColors)
        ReflectionHelpers.setField(switcher, "mThemeNeedsReload", false)
        val updated: Boolean = ReflectionHelpers.callInstanceMethod(
            switcher,
            "updateKeyboardThemeAndContextThemeWrapper",
            ReflectionHelpers.ClassParameter.from(Context::class.java, latinIME),
            ReflectionHelpers.ClassParameter.from(KeyboardTheme::class.java, KeyboardTheme.getKeyboardTheme(latinIME))
        )
        assertTrue(updated, "KeyboardSwitcher must detect stale mCurrentColors even after loadSettings() refreshed SettingsValues")

        // User-defined theme with all-manual accent & background needs no dynamic detector; auto theme does not crash.
        val manualSettings = listOf(
            ColorSetting(KeyboardTheme.COLOR_ACCENT, false, Color.GREEN),
            ColorSetting(KeyboardTheme.COLOR_BACKGROUND, false, Color.BLACK),
        )
        val manualColors = KeyboardTheme.readUserColorTheme(
            KeyboardTheme.STYLE_MATERIAL, true, manualSettings, latinIME, false, null
        )
        assertFalse(manualColors.haveColorsChanged(latinIME))

        val autoColors = KeyboardTheme.readUserColorTheme(
            KeyboardTheme.STYLE_MATERIAL, true, emptyList(), latinIME, false, null
        )
        assertFalse(autoColors.haveColorsChanged(latinIME))
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2869
    @Test fun inputMethodPickerDialogIsNonFocusableAndDismissesOnBackKey() {
        val dialog = createInputMethodPickerDialog(latinIME, RichInputMethodManager.getInstance(), Binder())
        val window = assertNotNull(dialog.window)
        val flags = window.attributes.flags
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG, window.attributes.type)
        assertTrue(
            (flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0,
            "Picker dialog must have FLAG_NOT_FOCUSABLE so Chromium/WebView apps do not drop focus and hide IME"
        )
        assertTrue(
            (flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH) != 0,
            "Picker dialog must watch outside touches so tapping outside still dismisses it"
        )
        assertEquals(
            0,
            flags and WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            "FLAG_ALT_FOCUSABLE_IM must be cleared when FLAG_NOT_FOCUSABLE is set so dialog stays above IME"
        )

        // Back key must dismiss an open option dialog instead of closing the keyboard underneath.
        val mockDialog = Mockito.mock(AlertDialog::class.java)
        Mockito.`when`(mockDialog.isShowing).thenReturn(true)
        ReflectionHelpers.setField(latinIME, "mOptionsDialog", mockDialog)
        assertTrue(latinIME.onKeyDown(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        Mockito.verify(mockDialog).dismiss()
        assertNull(ReflectionHelpers.getField<AlertDialog?>(latinIME, "mOptionsDialog"))
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2678
    @Test fun splitLandscapeEmojiGridNormalizesSpacerAndNeverDividesByZero() {
        val prefs = latinIME.prefs()
        val landConfig = Configuration(latinIME.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        val landContext = latinIME.createConfigurationContext(landConfig)
        val spacerKey = createPrefKeyForBooleanSettings(Settings.PREF_SPLIT_SPACER_SCALE_PREFIX, 1, 2)
        val splitKey = createPrefKeyForBooleanSettings(Settings.PREF_ENABLE_SPLIT_KEYBOARD, 1, 2)
        val layoutSet = KeyboardLayoutSet.Builder(landContext, EditorInfo())
            .setKeyboardGeometry(2400, 540)
            .setSubtype(RichInputMethodManager.getInstance().currentSubtype)
            .build()
        val template = layoutSet.getKeyboard(KeyboardElement.EMOJI_RECENTS)
        val dynamicGridClass = Class.forName("helium314.keyboard.keyboard.emoji.DynamicGridKeyboard")
        val ofRowCount = dynamicGridClass.getMethod(
            "ofRowCount",
            android.content.SharedPreferences::class.java,
            helium314.keyboard.keyboard.Keyboard::class.java,
            Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        ).apply { isAccessible = true }
        try {
            prefs.edit(commit = true) { putBoolean(splitKey, true) }
            for (scale in listOf(0.5f, 1.0f, 2.0f, 3.0f, 6.0f)) {
                prefs.edit(commit = true) { putFloat(spacerKey, scale) }
                Settings.getInstance().loadSettings(landContext, Locale.ENGLISH, Settings.getValues().mInputAttributes)
                val grid = ofRowCount.invoke(null, prefs, template, 4, false, 2400)!!
                val occupied: Int = ReflectionHelpers.callInstanceMethod(grid, "getOccupiedColumnCount")
                val cols: Int = ReflectionHelpers.getField(grid, "mColumnsNum")
                assertTrue(occupied >= 2, "scale=$scale must keep at least 1 emoji column per side (cols=$cols, occupied=$occupied)")
                if (scale == 2.0f && cols >= 6) {
                    // s = 0.70 -> normalized s/(1+s) = 0.412, so at least half of columns remain occupied.
                    assertTrue(occupied >= cols / 2, "scale=2.0f should leave ergonomic emoji columns (cols=$cols, occupied=$occupied)")
                }
            }
            // Tiny width (narrow floating keyboard) must also never crash.
            prefs.edit(commit = true) { putFloat(spacerKey, 6.0f) }
            Settings.getInstance().loadSettings(landContext, Locale.ENGLISH, Settings.getValues().mInputAttributes)
            val narrowGrid = ofRowCount.invoke(null, prefs, template, 3, false, 220)!!
            val narrowOccupied: Int = ReflectionHelpers.callInstanceMethod(narrowGrid, "getOccupiedColumnCount")
            assertTrue(narrowOccupied >= 1)
        } finally {
            prefs.edit(commit = true) {
                remove(splitKey)
                remove(spacerKey)
            }
            Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH, Settings.getValues().mInputAttributes)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2246
    @Test fun crossProfileInlineAutofillUsesBackgroundColorInsteadOfResourceIcon() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val expectedBgColor = Settings.getValues().mColors.get(ColorType.AUTOFILL_BACKGROUND_CHIP)

        val sameProfileReq = InlineAutofillUtils.createInlineSuggestionRequest(latinIME, false)
        val sameChipStyle = extractChipStyleBundle(sameProfileReq.inlinePresentationSpecs.first().style)
        assertNotNull(sameChipStyle.getParcelable<Icon>("background"), "Same-profile chip should keep rounded Icon drawable")
        assertFalse(sameChipStyle.containsKey("background_color"), "Same-profile chip must not override Icon with flat background_color")

        val crossProfileReq = InlineAutofillUtils.createInlineSuggestionRequest(latinIME, true)
        val crossChipStyle = extractChipStyleBundle(crossProfileReq.inlinePresentationSpecs.first().style)
        assertNull(crossChipStyle.getParcelable<Icon>("background"), "Cross-profile chip must omit package-scoped TYPE_RESOURCE Icon")
        assertEquals(expectedBgColor, crossChipStyle.getInt("background_color"), "Cross-profile chip must pass direct theme background color")

        // Verify UID user-handle cross-profile detection helper.
        assertFalse(ClipboardHistoryManager.isCrossProfileClient(10123, 10456))
        assertTrue(ClipboardHistoryManager.isCrossProfileClient(1010123, 10456))
    }

    private fun extractChipStyleBundle(stylesBundle: Bundle): Bundle {
        val v1Style = assertNotNull(stylesBundle.getBundle("androidx.autofill.inline.ui.version:v1"))
        return assertNotNull(v1Style.getBundle("chip_style"))
    }

    @Test fun restrictedEditorsNeverOpenVoiceSetup() {
        val app = shadowOf(latinIME.application)
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) {
            ShadowInputMethodService.currentInputType = type
            latinIME.onCodeInput(KeyCode.VOICE_INPUT, 0, 0, false)
            assertNull(app.nextStartedActivity)
        }
        ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT
        for (option in listOf("noMicrophoneKey", "com.google.android.inputmethod.latin.noMicrophoneKey",
            latinIME.packageName + ".noMicrophoneKey")) {
            ShadowInputMethodService.currentPrivateImeOptions = option
            latinIME.onCodeInput(KeyCode.VOICE_INPUT, 0, 0, false)
            assertNull(app.nextStartedActivity)
        }
        ShadowInputMethodService.currentPrivateImeOptions = null
    }

    @Test fun firstVoicePressRequiresExplicitChoiceEvenWithAnExternalIme() {
        val prefs = latinIME.prefs()
        val original = prefs.getString(VoiceMode.KEY, null)
        try {
            val voice = InputMethodInfo("org.example.voice", "VoiceImeService", "Voice IME", null)
            ShadowInputMethodManager2.shortcutInputMethods = mapOf(voice to emptyList())
            RichInputMethodManager.getInstance().updateShortcutIme()
            prefs.edit(commit = true) { remove(VoiceMode.KEY) }
            val app = shadowOf(latinIME.application)
            repeat(2) {
                latinIME.onCodeInput(KeyCode.VOICE_INPUT, 0, 0, false)
                val intent = assertNotNull(app.nextStartedActivity)
                assertEquals(SettingsActivity2::class.java.name, intent.component?.className)
                assertTrue(intent.getBooleanExtra("open_voice", false))
                assertNull(VoiceMode.read(prefs))
            }
            for (mode in VoiceMode.entries) {
                prefs.edit(commit = true) { putString(VoiceMode.KEY, mode.name) }
                assertEquals(mode, VoiceMode.read(prefs))
            }
            prefs.edit(commit = true) { putString(VoiceMode.KEY, "obsolete") }
            assertNull(VoiceMode.read(prefs))
        } finally {
            prefs.edit(commit = true) { putString(VoiceMode.KEY, original) }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2206
    @Test fun emptySubtypeVoiceImeIsRecognizedAndRefreshesToolbarVoiceKey() {
        val voiceImi = InputMethodInfo("org.example.voice", "VoiceImeService", "Voice IME", null)
        val richImm = RichInputMethodManager.getInstance()
        ShadowInputMethodManager2.shortcutInputMethods = emptyMap()
        richImm.updateShortcutIme()
        assertFalse(richImm.isShortcutImeReady)

        // Enable VOICE key in toolbar and start on a normal text field before voice IME cache resolves.
        val prefs = latinIME.prefs()
        val oldToolbarMode = prefs.getString(Settings.PREF_TOOLBAR_MODE, null)
        val oldToolbarKeys = prefs.getString(Settings.PREF_TOOLBAR_KEYS, null)
        try {
            prefs.edit(commit = true) {
                putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name)
                putString(Settings.PREF_TOOLBAR_KEYS, "VOICE:true|SETTINGS:true")
            }
            val editorInfo = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
            latinIME.onCreateInputView()
            latinIME.mHandler.onStartInput(editorInfo, false)
            latinIME.mHandler.onStartInputView(editorInfo, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            assertTrue(Settings.getValues().mShowsVoiceInputKey, "First-use setup must work without an external IME")

            // Now shortcut IME reports an entry with an empty subtype list (the #2206 regression).
            ShadowInputMethodManager2.shortcutInputMethods = mapOf(voiceImi to emptyList())
            richImm.updateShortcutIme()
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            assertTrue(richImm.isShortcutImeReady, "Voice IME with empty subtype list must still be recognized as ready")
            assertTrue(Settings.getValues().mShowsVoiceInputKey, "External availability must not hide setup")

            // Password fields must still suppress the voice key even when shortcut IME is ready.
            ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            val pwEditorInfo = EditorInfo().apply { inputType = ShadowInputMethodService.currentInputType }
            latinIME.mHandler.onStartInput(pwEditorInfo, false)
            latinIME.mHandler.onStartInputView(pwEditorInfo, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertFalse(Settings.getValues().mShowsVoiceInputKey, "Password fields must keep voice key hidden")
        } finally {
            prefs.edit(commit = true) {
                if (oldToolbarMode == null) remove(Settings.PREF_TOOLBAR_MODE) else putString(Settings.PREF_TOOLBAR_MODE, oldToolbarMode)
                if (oldToolbarKeys == null) remove(Settings.PREF_TOOLBAR_KEYS) else putString(Settings.PREF_TOOLBAR_KEYS, oldToolbarKeys)
            }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1471
    @Test fun inlineAutofillHidesToolbarOnPasswordFieldsAndSurvivesPreStartInputViewDelivery() {
        val prefs = latinIME.prefs()
        val oldToolbarMode = prefs.getString(Settings.PREF_TOOLBAR_MODE, null)
        val oldAutoShow = prefs.getBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR, false)
        try {
            prefs.edit(commit = true) {
                putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
                putBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR, true)
            }
            ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            val pwInfo = EditorInfo().apply { inputType = ShadowInputMethodService.currentInputType }
            latinIME.onCreateInputView()
            latinIME.mHandler.onStartInput(pwInfo, false)
            latinIME.mHandler.onStartInputView(pwInfo, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            // Verify password field disables mAutoHideToolbar while mAutoShowToolbar opened the toolbar.
            assertFalse(Settings.getValues().mAutoHideToolbar)
            val stripView: SuggestionStripView = ReflectionHelpers.getField(latinIME, "mSuggestionStripView")
            val toolbarContainer: View = stripView.findViewById(R.id.toolbar_container)
            val suggestionsStrip: LinearLayout = stripView.findViewById(R.id.suggestions_strip)
            assertEquals(View.VISIBLE, toolbarContainer.visibility)

            // Delivering inline autofill (addCloseButton = true) must immediately hide toolbar and show weighted wrapper.
            stripView.setExternalSuggestionView(View(latinIME), true)
            assertEquals(View.GONE, toolbarContainer.visibility, "Inline autofill must hide toolbar even on password fields")
            assertEquals(View.VISIBLE, suggestionsStrip.visibility)
            val wrapperLp = suggestionsStrip.getChildAt(0).layoutParams as LinearLayout.LayoutParams
            assertEquals(0, wrapperLp.width)
            assertEquals(1f, wrapperLp.weight)

            // Also verify pre-onStartInputView inline response is queued and rendered after setNeutralSuggestionStrip().
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val mockSuggestion = Mockito.mock(InlineSuggestion::class.java)
                val response = Mockito.mock(InlineSuggestionsResponse::class.java)
                Mockito.`when`(response.inlineSuggestions).thenReturn(listOf(mockSuggestion))
                latinIME.mHandler.onStartInput(pwInfo, false)
                ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

                assertTrue(latinIME.onInlineSuggestionsResponse(response))
                assertNotNull(ReflectionHelpers.getField<Any?>(latinIME, "mPendingInlineSuggestionsResponse"))

                latinIME.mHandler.onStartInputView(pwInfo, false)
                ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
                assertNull(ReflectionHelpers.getField<Any?>(latinIME, "mPendingInlineSuggestionsResponse"))
                val externalVisible: Boolean = ReflectionHelpers.getField(stripView, "isExternalSuggestionVisible")
                assertTrue(externalVisible, "Queued inline autofill must survive onStartInputViewInternal")
                assertEquals(View.GONE, toolbarContainer.visibility)

                // Switching fields (onFinishInput) must drop pending response so it never leaks across fields.
                latinIME.mHandler.onStartInput(pwInfo, false)
                ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
                assertTrue(latinIME.onInlineSuggestionsResponse(response))
                latinIME.mHandler.onFinishInput()
                ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
                assertNull(ReflectionHelpers.getField<Any?>(latinIME, "mPendingInlineSuggestionsResponse"))
            }
        } finally {
            prefs.edit(commit = true) {
                if (oldToolbarMode == null) remove(Settings.PREF_TOOLBAR_MODE) else putString(Settings.PREF_TOOLBAR_MODE, oldToolbarMode)
                putBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR, oldAutoShow)
            }
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2475
    @Test fun multilingualExactMatchInCurrentLocaleIsNotAutocorrectedToOtherWord() {
        val prefs = latinIME.prefs()
        val oldAutoCorrect = prefs.getBoolean(Settings.PREF_AUTO_CORRECTION, false)
        val oldConfidence = prefs.getFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.24f)
        try {
            prefs.edit(commit = true) {
                putBoolean(Settings.PREF_AUTO_CORRECTION, true)
                putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.65f)
            }
            val autoCorrectAttrs = helium314.keyboard.latin.InputAttributes(
                EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT },
                false,
                latinIME.packageName
            )
            Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH, autoCorrectAttrs)
            assertTrue(Settings.getValues().mAutoCorrectEnabled)

            val en1 = Locale("en")
            val en2 = Locale("en") // distinct equal instance to catch !== bug
            val pl = Locale("pl")
            val plDict = fakeDict(Dictionary.TYPE_MAIN, pl)
            val enDict1 = fakeDict(Dictionary.TYPE_MAIN, en1)
            val enDict2 = fakeDict(Dictionary.TYPE_MAIN, en2)

            val facilitator = Mockito.mock(DictionaryFacilitator::class.java)
            Mockito.`when`(facilitator.currentLocale).thenReturn(en1)
            Mockito.`when`(facilitator.mainLocale).thenReturn(en1)
            Mockito.`when`(facilitator.hasAtLeastOneInitializedMainDictionary()).thenReturn(true)
            Mockito.`when`(facilitator.isPersonalDictionaryWord(Mockito.anyString())).thenReturn(false)
            Mockito.`when`(facilitator.isBlacklistedSuggestion(Mockito.anyString())).thenReturn(false)

            // Polish "to" appears first with slightly higher score, English "to" also exists above scoreLimit,
            // and English "two" is the top non-typed candidate.
            val autoCorrectKind = SuggestedWordInfo.KIND_CORRECTION or SuggestedWordInfo.KIND_FLAG_APPROPRIATE_FOR_AUTO_CORRECTION
            val results = SuggestionResults(10, false, false).apply {
                add(SuggestedWordInfo("to", "", 1_850_000, SuggestedWordInfo.KIND_TYPED, plDict, -1, -1))
                add(SuggestedWordInfo("to", "", 1_800_000, SuggestedWordInfo.KIND_TYPED, enDict1, -1, -1))
                add(SuggestedWordInfo("two", "", 1_750_000, autoCorrectKind, enDict2, -1, -1))
            }
            Mockito.`when`(
                facilitator.getSuggestionResults(
                    Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyInt(), Mockito.anyInt()
                )
            ).thenReturn(results)

            val suggest = Suggest(facilitator)
            val composer = WordComposer()
            val cps = StringUtils.toCodePointArray("to")
            composer.setComposingWord(cps, IntArray(cps.size * 2) { Constants.NOT_A_COORDINATE }, false)
            val keyboard = KeyboardSwitcher.getInstance().keyboard!!
            val suggested = suggest.getSuggestedWords(
                composer, NgramContext.EMPTY_PREV_WORDS_INFO, keyboard,
                Settings.getValues().mSettingsValuesForSuggestion, false, SuggestedWords.INPUT_STYLE_TYPING, 0
            )
            assertFalse(suggested.mWillAutoCorrect, "Valid English 'to' must not autocorrect to 'two' when Polish 'to' is also present")

            // Also test distinct equal Locale instances directly in shouldBeAutoCorrected (!= vs !==).
            val typedInfo = SuggestedWordInfo("to", "", 1_800_000, SuggestedWordInfo.KIND_TYPED, enDict1, -1, -1)
            val firstSuggestion = SuggestedWordInfo("two", "", 1_750_000, autoCorrectKind, enDict2, -1, -1)
            val (_, hasAutoCorrect) = suggest.shouldBeAutoCorrected(
                0, "to", firstSuggestion, { null to null }, true, composer, results, 0, typedInfo
            )
            assertFalse(hasAutoCorrect, "Equal distinct Locale instances must not trigger cross-locale autocorrection")
        } finally {
            prefs.edit(commit = true) {
                putBoolean(Settings.PREF_AUTO_CORRECTION, oldAutoCorrect)
                putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, oldConfidence)
            }
            Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH, Settings.getValues().mInputAttributes)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2417
    @Test fun customActionLabelWithZeroActionIdFallsBackToMaskedImeAction() {
        // Empty actionLabel must fall through to standard masked action, not IME_ACTION_CUSTOM_LABEL.
        val emptyLabelInfo = EditorInfo().apply {
            actionLabel = ""
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        assertEquals(EditorInfo.IME_ACTION_DONE, InputTypeUtils.getImeOptionsActionIdFromEditorInfo(emptyLabelInfo))

        // actionLabel="Search" + actionId=0 + imeOptions=IME_ACTION_SEARCH must dispatch IME_ACTION_SEARCH.
        ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT
        ShadowInputMethodService.currentImeOptions = EditorInfo.IME_ACTION_SEARCH
        ShadowInputMethodService.currentActionLabel = "Search"
        ShadowInputMethodService.currentActionId = EditorInfo.IME_ACTION_UNSPECIFIED
        val searchInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            actionLabel = "Search"
            actionId = EditorInfo.IME_ACTION_UNSPECIFIED
        }
        latinIME.mHandler.onStartInput(searchInfo, false)
        latinIME.mHandler.onStartInputView(searchInfo, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        latinIME.onEvent(Event.createSoftwareKeypressEvent(
            Constants.CODE_ENTER, KeyCode.UNSPECIFIED, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false
        ))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(EditorInfo.IME_ACTION_SEARCH, ShadowInputMethodService.lastEditorAction)

        // Explicit non-zero actionId must still be preserved verbatim.
        ShadowInputMethodService.lastEditorAction = null
        ShadowInputMethodService.currentActionLabel = "CustomGo"
        ShadowInputMethodService.currentActionId = 42
        latinIME.onEvent(Event.createSoftwareKeypressEvent(
            Constants.CODE_ENTER, KeyCode.UNSPECIFIED, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false
        ))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(42, ShadowInputMethodService.lastEditorAction)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1739
    @Test fun randomMidSentenceCapitalizationFromHistoryOrContactsIsBlocked() {
        val prefs = latinIME.prefs()
        val oldAutoCorrect = prefs.getBoolean(Settings.PREF_AUTO_CORRECTION, false)
        val oldConfidence = prefs.getFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.24f)
        try {
            prefs.edit(commit = true) {
                putBoolean(Settings.PREF_AUTO_CORRECTION, true)
                putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.65f)
            }
            val autoCorrectAttrs = helium314.keyboard.latin.InputAttributes(
                EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT },
                false,
                latinIME.packageName
            )
            Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH, autoCorrectAttrs)
            assertTrue(Settings.getValues().mAutoCorrectEnabled)

            val enMain = fakeDict(Dictionary.TYPE_MAIN, Locale.ENGLISH, mapOf("the" to 240, "will" to 200))
            val enHistory = fakeDict(Dictionary.TYPE_USER_HISTORY, Locale.ENGLISH)
            val enContacts = fakeDict(Dictionary.TYPE_CONTACTS, Locale.ENGLISH)
            val deMain = fakeDict(Dictionary.TYPE_MAIN, Locale.GERMAN, mapOf("essen" to 150, "Essen" to 160))

            val facilitator = Mockito.mock(DictionaryFacilitator::class.java)
            Mockito.`when`(facilitator.currentLocale).thenReturn(Locale.ENGLISH)
            Mockito.`when`(facilitator.hasAtLeastOneInitializedMainDictionary()).thenReturn(true)
            Mockito.`when`(facilitator.isPersonalDictionaryWord(Mockito.anyString())).thenReturn(false)
            val suggest = Suggest(facilitator)

            val composer = WordComposer()
            val cps = StringUtils.toCodePointArray("the")
            composer.setComposingWord(cps, IntArray(cps.size * 2) { Constants.NOT_A_COORDINATE }, false)

            val autoCorrectKind = SuggestedWordInfo.KIND_CORRECTION or SuggestedWordInfo.KIND_FLAG_APPROPRIATE_FOR_AUTO_CORRECTION
            val typedInfo = SuggestedWordInfo("the", "", 1_800_000, SuggestedWordInfo.KIND_TYPED, enMain, -1, -1)
            val histCaps = SuggestedWordInfo("THE", "", 1_900_000, autoCorrectKind, enHistory, -1, -1)
            val results = SuggestionResults(10, false, false).apply {
                add(histCaps)
                add(typedInfo)
            }
            val (_, hasHistCapsAutoCorrect) = suggest.shouldBeAutoCorrected(
                0, "the", histCaps,
                { SuggestedWordInfo("THE", "", 220, SuggestedWordInfo.KIND_PREDICTION, enHistory, -1, -1) to null },
                true, composer, results, 1, typedInfo
            )
            assertFalse(hasHistCapsAutoCorrect, "User history ALL-CAPS 'THE' must not autocorrect valid lowercase 'the'")

            val contactCaps = SuggestedWordInfo("The", "", 1_900_000, autoCorrectKind, enContacts, -1, -1)
            val (_, hasContactCapsAutoCorrect) = suggest.shouldBeAutoCorrected(
                0, "the", contactCaps,
                { SuggestedWordInfo("The", "", 220, SuggestedWordInfo.KIND_PREDICTION, enContacts, -1, -1) to null },
                true, composer, results, 1, typedInfo
            )
            assertFalse(hasContactCapsAutoCorrect, "Contacts 'The' must not capitalize valid lowercase main-dict 'the'")

            // German TYPE_MAIN noun capitalization ("essen" -> "Essen") remains eligible when bigram favors it.
            Mockito.`when`(facilitator.currentLocale).thenReturn(Locale.GERMAN)
            val essenTyped = SuggestedWordInfo("essen", "", 1_800_000, SuggestedWordInfo.KIND_TYPED, deMain, -1, -1)
            val essenMain = SuggestedWordInfo("Essen", "", 1_900_000, autoCorrectKind, deMain, -1, -1)
            val deComposer = WordComposer().apply {
                val deCps = StringUtils.toCodePointArray("essen")
                setComposingWord(deCps, IntArray(deCps.size * 2) { Constants.NOT_A_COORDINATE }, false)
            }
            val deResults = SuggestionResults(10, false, false).apply {
                add(essenMain)
                add(essenTyped)
            }
            val (_, hasDeNounAutoCorrect) = suggest.shouldBeAutoCorrected(
                0, "essen", essenMain,
                { SuggestedWordInfo("Essen", "", 220, SuggestedWordInfo.KIND_PREDICTION, deMain, -1, -1) to null },
                true, deComposer, deResults, 1, essenTyped
            )
            assertTrue(hasDeNounAutoCorrect, "German main-dictionary noun capitalization must still work")

            // Verify BOS ALL_CAPS lowercasing (avoiding "THE" -> "tHE") and multilingual mid-sentence
            // check directly through DictionaryFacilitatorImpl.addWordToUserHistory (#1739).
            val impl = DictionaryFacilitatorImpl().apply { unlearnDuration = kotlin.time.Duration.ZERO }
            val groupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
            val groupCtor = groupClass.getDeclaredConstructor(
                Locale::class.java,
                Dictionary::class.java,
                Map::class.java,
                Context::class.java
            )
            groupCtor.isAccessible = true
            val mockHistoryEn = Mockito.mock(helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary::class.java)
            val mockHistoryNl = Mockito.mock(helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary::class.java)
            val enGroup = groupCtor.newInstance(
                Locale.ENGLISH, enMain, mapOf(Dictionary.TYPE_USER_HISTORY to mockHistoryEn), null
            )
            val nlGroup = groupCtor.newInstance(
                Locale("nl"), fakeDict(Dictionary.TYPE_MAIN, Locale("nl")), mapOf(Dictionary.TYPE_USER_HISTORY to mockHistoryNl), null
            )
            ReflectionHelpers.setField(impl, "dictionaryGroups", listOf(nlGroup, enGroup))

            val addWordToUserHistory = DictionaryFacilitatorImpl::class.java.getDeclaredMethod(
                "addWordToUserHistory",
                groupClass, NgramContext::class.java, String::class.java,
                Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType
            )
            addWordToUserHistory.isAccessible = true

            // 1) BOS ALL-CAPS "THE" must be stored as "the" (not "tHE").
            addWordToUserHistory.invoke(impl, enGroup, NgramContext.BEGINNING_OF_SENTENCE, "THE", false, 1000, false)
            Mockito.verify(mockHistoryEn).updateEntriesForWord(
                Mockito.eq(NgramContext.BEGINNING_OF_SENTENCE), Mockito.eq("the"), Mockito.anyBoolean(), Mockito.eq(1), Mockito.eq(1000)
            )

            // 2) Mid-sentence "THE" while Dutch is preferred must check English main dict too and store "the" (not "THE").
            val midSentence = NgramContext(NgramContext.WordInfo("saw"))
            addWordToUserHistory.invoke(impl, nlGroup, midSentence, "THE", false, 1001, false)
            Mockito.verify(mockHistoryNl).updateEntriesForWord(
                Mockito.eq(midSentence), Mockito.eq("the"), Mockito.anyBoolean(), Mockito.eq(1), Mockito.eq(1001)
            )
        } finally {
            prefs.edit(commit = true) {
                putBoolean(Settings.PREF_AUTO_CORRECTION, oldAutoCorrect)
                putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, oldConfidence)
            }
            Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH, Settings.getValues().mInputAttributes)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/994
    @Test fun pointerReleaseUpgradesToTitleCaseAfterAsyncAutoShiftWithoutBreakingManualShiftRollover() {
        val layoutSet = KeyboardLayoutSet.Builder(latinIME, EditorInfo())
            .setKeyboardGeometry(1080, 600)
            .setSubtype(RichInputMethodManager.getInstance().currentSubtype)
            .build()
        val lowerKeyboard = layoutSet.getKeyboard(KeyboardElement.ALPHABET)
        val autoShiftedKeyboard = layoutSet.getKeyboard(KeyboardElement.ALPHABET_AUTOMATIC_SHIFTED)
        val manualShiftedKeyboard = layoutSet.getKeyboard(KeyboardElement.ALPHABET_MANUAL_SHIFTED)

        val lowerA = lowerKeyboard.sortedKeys.first { it.code == 'a'.code }
        val upperA = manualShiftedKeyboard.sortedKeys.first { it.code == 'A'.code }

        val listener = Mockito.mock(KeyboardActionListener::class.java)
        val oldListener: KeyboardActionListener = ReflectionHelpers.getStaticField(PointerTracker::class.java, "sListener")
        val tracker = PointerTracker.getPointerTracker(0)
        try {
            PointerTracker.setKeyboardActionListener(listener)

            // Case 1: Finger goes down on lowercase 'a', then async auto-shift switches to ALPHABET_AUTOMATIC_SHIFTED.
            val lowerDetector = KeyDetector().apply { setKeyboard(lowerKeyboard, 0f, 0f) }
            val autoShiftDetector = KeyDetector().apply { setKeyboard(autoShiftedKeyboard, 0f, 0f) }
            ReflectionHelpers.callInstanceMethod<Unit>(
                tracker, "setKeyDetectorInner",
                ReflectionHelpers.ClassParameter.from(KeyDetector::class.java, lowerDetector)
            )
            val x = lowerA.x + lowerA.width / 2
            val y = lowerA.y + lowerA.height / 2
            ReflectionHelpers.setField(tracker, "mCurrentKey", lowerA)
            ReflectionHelpers.setField(tracker, "mKeyX", x)
            ReflectionHelpers.setField(tracker, "mKeyY", y)
            ReflectionHelpers.setField(tracker, "mIsTrackingForActionDisabled", false)
            ReflectionHelpers.callInstanceMethod<Unit>(
                tracker, "setKeyDetectorInner",
                ReflectionHelpers.ClassParameter.from(KeyDetector::class.java, autoShiftDetector)
            )
            ReflectionHelpers.callInstanceMethod<Unit>(
                tracker, "onUpEventInternal",
                ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, x),
                ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, y),
                ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, 100L)
            )
            Mockito.verify(listener).onCodeInput(Mockito.eq('A'.code), Mockito.anyInt(), Mockito.anyInt(), Mockito.eq(false))

            // Case 2 (#1281 guard): Finger down on uppercase 'A' in MANUAL_SHIFTED, Shift released to ALPHABET before 'A' up -> stays 'A'.
            Mockito.reset(listener)
            val manualDetector = KeyDetector().apply { setKeyboard(manualShiftedKeyboard, 0f, 0f) }
            ReflectionHelpers.callInstanceMethod<Unit>(
                tracker, "setKeyDetectorInner",
                ReflectionHelpers.ClassParameter.from(KeyDetector::class.java, manualDetector)
            )
            val ux = upperA.x + upperA.width / 2
            val uy = upperA.y + upperA.height / 2
            ReflectionHelpers.setField(tracker, "mCurrentKey", upperA)
            ReflectionHelpers.setField(tracker, "mKeyX", ux)
            ReflectionHelpers.setField(tracker, "mKeyY", uy)
            ReflectionHelpers.setField(tracker, "mIsTrackingForActionDisabled", false)
            ReflectionHelpers.callInstanceMethod<Unit>(
                tracker, "setKeyDetectorInner",
                ReflectionHelpers.ClassParameter.from(KeyDetector::class.java, lowerDetector)
            )
            ReflectionHelpers.callInstanceMethod<Unit>(
                tracker, "onUpEventInternal",
                ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, ux),
                ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, uy),
                ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, 200L)
            )
            Mockito.verify(listener).onCodeInput(Mockito.eq('A'.code), Mockito.anyInt(), Mockito.anyInt(), Mockito.eq(false))
        } finally {
            PointerTracker.setKeyboardActionListener(oldListener)
        }
    }
}
