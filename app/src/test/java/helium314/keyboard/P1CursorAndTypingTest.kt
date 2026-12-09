// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.res.Configuration
import android.graphics.Rect
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.UserBinaryDictionary
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.settings.SpacingAndPunctuations
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.util.Locale
import java.util.concurrent.Executors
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
])
class P1CursorAndTypingTest {
    private lateinit var latinIME: LatinIME
    private lateinit var inputLogic: InputLogic
    private val wordComposer: WordComposer
        get() = ReflectionHelpers.getField(inputLogic, "mWordComposer")

    @BeforeTest fun setUp() {
        ShadowInputMethodService.reset()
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

    private fun pressFunctionalKey(keyCode: Int) {
        latinIME.onEvent(Event.createSoftwareKeypressEvent(
            Event.NOT_A_CODE_POINT, keyCode, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false
        ))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
    }

    private fun moveCursor(pos: Int) {
        val oldStart = ShadowInputMethodService.selectionStart
        val oldEnd = ShadowInputMethodService.selectionEnd
        ShadowInputMethodService.selectionStart = pos
        ShadowInputMethodService.selectionEnd = pos
        latinIME.onUpdateSelection(
            oldStart, oldEnd, pos, pos,
            ShadowInputMethodService.composingStart, ShadowInputMethodService.composingEnd
        )
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2245
    @Test fun khiproCombinerCursorMoveInsertAndBackspaceUnderBengaliScript() {
        val bnSubtypes = SubtypeSettings.getResourceSubtypesForLocale("bn_BD".constructLocale())
        val khipro = bnSubtypes.firstOrNull { it.extraValue.contains("bn_khipro") }
            ?: SubtypeSettings.getAllAvailableSubtypes().first { it.extraValue.contains("bn_khipro") }
        val prevSubtype = SubtypeSettings.getSelectedSubtype(latinIME.prefs())
        SubtypeSettings.addEnabledSubtype(latinIME.prefs(), khipro)
        try {
            latinIME.switchToSubtype(khipro)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            val khiproEi = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
            latinIME.mHandler.onStartInput(khiproEi, false)
            latinIME.mHandler.onStartInputView(khiproEi, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertEquals(ScriptUtils.SCRIPT_BENGALI, KeyboardSwitcher.getInstance().currentKeyboardScript)

            typeText("ar")
            assertEquals("আর", ShadowInputMethodService.text)

            // Move cursor between আ and র, backspace must delete আ (before cursor), not র (after cursor).
            moveCursor(1)
            pressFunctionalKey(KeyCode.DELETE)
            assertEquals("র", ShadowInputMethodService.text)
            assertEquals(0, ShadowInputMethodService.cursor)

            // Backspace at index 0 must never delete the character after the cursor.
            pressFunctionalKey(KeyCode.DELETE)
            assertEquals("র", ShadowInputMethodService.text)

            // Reset and verify mid-word phonetic insertion under Bengali script.
            ShadowInputMethodService.reset()
            val ei = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
            latinIME.mHandler.onStartInput(ei, false)
            latinIME.mHandler.onStartInputView(ei, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            typeText("ar")
            assertEquals("আর", ShadowInputMethodService.text)
            moveCursor(1)
            typeText("ma")
            assertEquals("আমার", ShadowInputMethodService.text)
            assertEquals(3, ShadowInputMethodService.cursor)
        } finally {
            latinIME.switchToSubtype(prevSubtype)
            SubtypeSettings.removeEnabledSubtype(latinIME, khipro)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1806
    // https://github.com/HeliBorg/HeliBoard/issues/1282
    // https://github.com/HeliBorg/HeliBoard/issues/2010
    @Test fun backspaceAtStartOfEmptyNormalAndNumberFieldsSendsKeycodeDel() {
        for (type in listOf(InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE)) {
            ShadowInputMethodService.reset()
            ShadowInputMethodService.currentInputType = type
            val ei = EditorInfo().apply {
                inputType = type
                initialSelStart = 0
                initialSelEnd = 0
            }
            latinIME.mHandler.onStartInput(ei, false)
            latinIME.mHandler.onStartInputView(ei, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            pressFunctionalKey(KeyCode.DELETE)

            val delEvents = ShadowInputMethodService.sentKeyEvents.filter { it.keyCode == KeyEvent.KEYCODE_DEL }
            assertTrue(
                delEvents.any { it.action == KeyEvent.ACTION_DOWN } && delEvents.any { it.action == KeyEvent.ACTION_UP },
                "Expected KEYCODE_DEL down/up at start of empty inputType=$type"
            )
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/907
    @Test fun staleInitialSelectionAndSelectWordSyncSelectionForBackspaceAndShift() {
        // Case A: stale EditorInfo initialSel (0, 5) while real selection is "world" at (6, 11).
        ShadowInputMethodService.text = "hello world"
        ShadowInputMethodService.selectionStart = 6
        ShadowInputMethodService.selectionEnd = 11
        val ei = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 5
        }
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        pressFunctionalKey(KeyCode.DELETE)
        assertEquals("hello ", ShadowInputMethodService.text)
        assertEquals(6, ShadowInputMethodService.cursor)

        // Case B: stale collapsed initialSel (0, 0) while real selection is "world" at (6, 11) -> Shift recapitalizes.
        ShadowInputMethodService.text = "hello world"
        ShadowInputMethodService.selectionStart = 6
        ShadowInputMethodService.selectionEnd = 11
        val eiCollapsed = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        }
        latinIME.mHandler.onStartInput(eiCollapsed, false)
        latinIME.mHandler.onStartInputView(eiCollapsed, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        pressFunctionalKey(KeyCode.SHIFT)
        assertEquals("hello World", ShadowInputMethodService.text)

        // Case C: Select word immediately followed by Delete without waiting for async onUpdateSelection.
        ShadowInputMethodService.text = "alpha beta"
        ShadowInputMethodService.selectionStart = 8
        ShadowInputMethodService.selectionEnd = 8
        latinIME.onUpdateSelection(0, 0, 8, 8, -1, -1)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        latinIME.mKeyboardActionListener.onCodeInput(KeyCode.CLIPBOARD_SELECT_WORD, 0, 0, false)
        assertEquals("beta", ShadowInputMethodService.selectedText)
        latinIME.mKeyboardActionListener.onCodeInput(KeyCode.DELETE, 0, 0, false)
        assertEquals("alpha ", ShadowInputMethodService.text)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2297
    @Test fun selectAllFallsBackToCtrlAAndDoesNotFalselyCollapsePartialTrailingSelection() {
        // Case A: Partial selection at end ("world", 6..11) with stale expectedSelStart=0 must select all, not collapse.
        ShadowInputMethodService.text = "hello world"
        ShadowInputMethodService.selectionStart = 6
        ShadowInputMethodService.selectionEnd = 11
        ReflectionHelpers.setField(inputLogic.mConnection, "mExpectedSelStart", 0)
        ReflectionHelpers.setField(inputLogic.mConnection, "mExpectedSelEnd", 11)

        latinIME.mKeyboardActionListener.onCodeInput(KeyCode.CLIPBOARD_SELECT_ALL, 0, 0, false)
        assertEquals(android.R.id.selectAll, ShadowInputMethodService.lastContextMenuAction)
        assertEquals("hello world", ShadowInputMethodService.selectedText)

        // Case B: Backward full selection (11..0) toggles cleanly to collapsed cursor at 11.
        ShadowInputMethodService.selectionStart = 11
        ShadowInputMethodService.selectionEnd = 0
        latinIME.onUpdateSelection(0, 11, 11, 0, -1, -1)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowInputMethodService.lastContextMenuAction = null

        latinIME.mKeyboardActionListener.onCodeInput(KeyCode.CLIPBOARD_SELECT_ALL, 0, 0, false)
        assertNull(ShadowInputMethodService.lastContextMenuAction)
        assertEquals(11, ShadowInputMethodService.selectionStart)
        assertEquals(11, ShadowInputMethodService.selectionEnd)

        // Case C: When performContextMenuAction(selectAll) returns false, fall back to Ctrl+A.
        ShadowInputMethodService.contextMenuActionResult = false
        ShadowInputMethodService.sentKeyEvents.clear()
        latinIME.mKeyboardActionListener.onCodeInput(KeyCode.CLIPBOARD_SELECT_ALL, 0, 0, false)
        assertTrue(
            ShadowInputMethodService.sentKeyEvents.any {
                it.action == KeyEvent.ACTION_DOWN
                    && it.keyCode == KeyEvent.KEYCODE_A
                    && (it.metaState and KeyEvent.META_CTRL_ON) != 0
            },
            "Expected Ctrl+A fallback when performContextMenuAction(selectAll) returns false"
        )
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1971
    @Test fun deleteSwipeIgnoresVerticalAndSteepDiagonalDragsButAllowsHorizontalLeftSwipe() {
        val listener = Mockito.mock(KeyboardActionListener::class.java)
        val prevListener = ReflectionHelpers.getStaticField<KeyboardActionListener>(PointerTracker::class.java, "sListener")
        val density = latinIME.resources.displayMetrics.density
        val deleteKey = Mockito.mock(Key::class.java).apply {
            Mockito.`when`(code).thenReturn(KeyCode.DELETE)
            Mockito.`when`(hitBox).thenReturn(Rect(0, 0, 1000, 1000))
        }
        val tracker = PointerTracker.getPointerTracker(0)
        try {
            ReflectionHelpers.setStaticField(PointerTracker::class.java, "sListener", listener)
            ReflectionHelpers.setStaticField(PointerTracker::class.java, "sInKeySwipe", false)
            ReflectionHelpers.setField(tracker, "mCurrentKey", deleteKey)
            ReflectionHelpers.setField(tracker, "mKeySwipeAllowed", true)
            ReflectionHelpers.setField(tracker, "mInHorizontalSwipe", false)
            ReflectionHelpers.setField(tracker, "mStartX", (300 * density).toInt())
            ReflectionHelpers.setField(tracker, "mStartY", (300 * density).toInt())
            ReflectionHelpers.setField(tracker, "mStartTime", SystemClock.elapsedRealtime() - 500L)

            val onKeySwipe = PointerTracker::class.java.getDeclaredMethod(
                "onKeySwipe", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType
            ).apply { isAccessible = true }

            // Steep up-left diagonal drag (missed glide stroke clipping Delete): must NOT delete.
            onKeySwipe.invoke(tracker, KeyCode.DELETE, (285 * density).toInt(), (240 * density).toInt(), SystemClock.uptimeMillis())
            Mockito.verify(listener, Mockito.never()).onMoveDeletePointer(Mockito.anyInt())
            assertFalse(ReflectionHelpers.getField<Boolean>(tracker, "mInHorizontalSwipe"))
            assertFalse(ReflectionHelpers.getField<Boolean>(tracker, "mKeySwipeAllowed"))

            // Small horizontal jitter (< 20dp activation distance): must NOT activate delete swipe.
            ReflectionHelpers.setField(tracker, "mKeySwipeAllowed", true)
            ReflectionHelpers.setField(tracker, "mInHorizontalSwipe", false)
            ReflectionHelpers.setField(tracker, "mStartX", (300 * density).toInt())
            ReflectionHelpers.setField(tracker, "mStartY", (300 * density).toInt())
            onKeySwipe.invoke(tracker, KeyCode.DELETE, (288 * density).toInt(), (300 * density).toInt(), SystemClock.uptimeMillis())
            Mockito.verify(listener, Mockito.never()).onMoveDeletePointer(Mockito.anyInt())

            // Deliberate horizontal left swipe (> 20dp, shallow vertical drift): MUST activate delete swipe.
            onKeySwipe.invoke(tracker, KeyCode.DELETE, (260 * density).toInt(), (296 * density).toInt(), SystemClock.uptimeMillis())
            Mockito.verify(listener, Mockito.atLeastOnce()).onMoveDeletePointer(Mockito.intThat { it < 0 })
            assertTrue(ReflectionHelpers.getField<Boolean>(tracker, "mInHorizontalSwipe"))
        } finally {
            ReflectionHelpers.setStaticField(PointerTracker::class.java, "sListener", prevListener)
            ReflectionHelpers.setStaticField(PointerTracker::class.java, "sInKeySwipe", false)
            ReflectionHelpers.setField(tracker, "mKeySwipeAllowed", false)
            ReflectionHelpers.setField(tracker, "mInHorizontalSwipe", false)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2635
    @Test fun droppedComposingSpanWithoutCursorMoveDoesNotDuplicateWordOnSpace() {
        typeText("hello")
        assertEquals("hello", ShadowInputMethodService.text)
        assertTrue(wordComposer.isComposingWord)

        // Host editor drops composing span without moving cursor.
        ShadowInputMethodService.composingStart = -1
        ShadowInputMethodService.composingEnd = -1
        latinIME.onUpdateSelection(5, 5, 5, 5, -1, -1)

        // Immediately (before delayed resumeSuggestions), WordComposer must already be reset so Space
        // cannot duplicate "hello" into "hellohello ".
        assertFalse(wordComposer.isComposingWord, "WordComposer must reset when editor drops composing span")
        typeText(" ")
        assertEquals("hello ", ShadowInputMethodService.text)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2420
    @Test fun dpadShiftSupportsToggleChordingSpaceSwipeAndRecapitalization() {
        val switcher = KeyboardSwitcher.getInstance()
        val listener = latinIME.mKeyboardActionListener
        // Enter D-Pad through the real key-press path so KeyboardState transitions into Mode.DPAD.
        listener.onPressKey(KeyCode.DPAD, 0, 1, helium314.keyboard.event.HapticEvent.KEY_PRESS)
        listener.onCodeInput(KeyCode.DPAD, 0, 0, false)
        listener.onReleaseKey(KeyCode.DPAD, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(KeyboardElement.DPAD, switcher.keyboard?.mId?.element)

        // 1) One-handed toggle on D-Pad (no existing selection): Shift locks ON for multiple arrow taps.
        ShadowInputMethodService.text = "hello world"
        ShadowInputMethodService.selectionStart = 0
        ShadowInputMethodService.selectionEnd = 0
        latinIME.onUpdateSelection(0, 0, 0, 0, -1, -1)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowInputMethodService.sentKeyEvents.clear()

        listener.onPressKey(KeyCode.SHIFT, 0, 1, helium314.keyboard.event.HapticEvent.KEY_PRESS)
        listener.onCodeInput(KeyCode.SHIFT, 0, 0, false)
        listener.onReleaseKey(KeyCode.SHIFT, false)

        listener.onCodeInput(KeyCode.ARROW_RIGHT, 0, 0, false)
        listener.onCodeInput(KeyCode.ARROW_RIGHT, 0, 0, false)
        val rightDownEvents = ShadowInputMethodService.sentKeyEvents.filter {
            it.action == KeyEvent.ACTION_DOWN && it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        }
        assertEquals(2, rightDownEvents.size)
        assertTrue(rightDownEvents.all { (it.metaState and KeyEvent.META_SHIFT_ON) != 0 })

        // Spacebar swipe while D-Pad Shift is locked also sends SHIFT+DPAD_RIGHT.
        ShadowInputMethodService.sentKeyEvents.clear()
        listener.onHorizontalSpaceSwipe(1)
        assertTrue(
            ShadowInputMethodService.sentKeyEvents.any {
                it.action == KeyEvent.ACTION_DOWN
                    && it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    && (it.metaState and KeyEvent.META_SHIFT_ON) != 0
            }
        )

        // Tapping Shift again disables D-Pad Shift lock.
        listener.onPressKey(KeyCode.SHIFT, 0, 1, helium314.keyboard.event.HapticEvent.KEY_PRESS)
        listener.onCodeInput(KeyCode.SHIFT, 0, 0, false)
        listener.onReleaseKey(KeyCode.SHIFT, false)
        ShadowInputMethodService.sentKeyEvents.clear()
        listener.onCodeInput(KeyCode.ARROW_RIGHT, 0, 0, false)
        val unlockedRight = ShadowInputMethodService.sentKeyEvents.first {
            it.action == KeyEvent.ACTION_DOWN && it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        }
        assertEquals(0, unlockedRight.metaState and KeyEvent.META_SHIFT_ON)

        // 2) Chording: hold Shift + tap Arrow + release Shift clears Shift automatically.
        ShadowInputMethodService.sentKeyEvents.clear()
        listener.onPressKey(KeyCode.SHIFT, 0, 1, helium314.keyboard.event.HapticEvent.KEY_PRESS)
        listener.onCodeInput(KeyCode.ARROW_LEFT, 0, 0, false)
        listener.onReleaseKey(KeyCode.SHIFT, false)
        val chordLeft = ShadowInputMethodService.sentKeyEvents.first {
            it.action == KeyEvent.ACTION_DOWN && it.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
        }
        assertTrue((chordLeft.metaState and KeyEvent.META_SHIFT_ON) != 0)
        ShadowInputMethodService.sentKeyEvents.clear()
        listener.onCodeInput(KeyCode.ARROW_LEFT, 0, 0, false)
        val afterChordLeft = ShadowInputMethodService.sentKeyEvents.first {
            it.action == KeyEvent.ACTION_DOWN && it.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
        }
        assertEquals(0, afterChordLeft.metaState and KeyEvent.META_SHIFT_ON)

        // 3) Existing selection + tap Shift still recapitalizes and does not lock Shift ON.
        ShadowInputMethodService.text = "hello"
        ShadowInputMethodService.selectionStart = 0
        ShadowInputMethodService.selectionEnd = 5
        latinIME.onUpdateSelection(0, 0, 0, 5, -1, -1)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        listener.onPressKey(KeyCode.SHIFT, 0, 1, helium314.keyboard.event.HapticEvent.KEY_PRESS)
        listener.onCodeInput(KeyCode.SHIFT, 0, 0, false)
        listener.onReleaseKey(KeyCode.SHIFT, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals("Hello", ShadowInputMethodService.text)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1059
    @Test fun dottedAbbreviationRevertsAutocorrectOnNextLetterAndPreservesSecondDot() {
        latinIME.prefs().edit(commit = true) {
            putBoolean(Settings.PREF_AUTO_CORRECTION, true)
            putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, true)
            putBoolean(Settings.PREF_AUTO_CAP, false)
            putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, false)
        }
        val ei = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        // Simulate "i" autocorrecting to "I" when '.' is typed, then user immediately types 'e' and '.'.
        typeText("i")
        val capitalI = SuggestedWordInfo(
            "I", "", 1000000, SuggestedWordInfo.KIND_WHITELIST, Dictionary.DICTIONARY_USER_TYPED, 0, 0
        )
        wordComposer.setAutoCorrection(capitalI)
        typeText(".")
        assertEquals("I.", ShadowInputMethodService.text)

        // Typing 'e' immediately without space reverts "I." -> "i." before inserting 'e'.
        typeText("e")
        assertEquals("i.e", ShadowInputMethodService.text)

        // Second period after "a.i" / "i.e" skips autocorrecting the trailing segment.
        val fakeAuto = SuggestedWordInfo(
            "E", "", 1000000, SuggestedWordInfo.KIND_WHITELIST, Dictionary.DICTIONARY_USER_TYPED, 0, 0
        )
        wordComposer.setAutoCorrection(fakeAuto)
        typeText(".")
        assertEquals("i.e.", ShadowInputMethodService.text)

        // Control: "i." followed by Space keeps the sentence-ending autocorrection "I. ".
        ShadowInputMethodService.reset()
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        typeText("i")
        wordComposer.setAutoCorrection(capitalI)
        typeText(". ")
        assertEquals("I. ", ShadowInputMethodService.text)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1623
    @Test fun uriFieldAllowsAutocorrectWithMoreAutoCorrectionWhileProtectingEmails() {
        latinIME.prefs().edit(commit = true) {
            putBoolean(Settings.PREF_URL_DETECTION, false)
            putBoolean(Settings.PREF_AUTO_CORRECTION, true)
            putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, true)
        }
        val uriEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val uriSv = SettingsValues(
            latinIME, latinIME.prefs(), latinIME.resources,
            InputAttributes(uriEditor, false, latinIME.packageName)
        )
        assertTrue(uriSv.mAutoCorrectEnabled, "URI/omnibox field should allow autocorrect when More Auto-Correction is ON")

        val emailEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val emailSv = SettingsValues(
            latinIME, latinIME.prefs(), latinIME.resources,
            InputAttributes(emailEditor, false, latinIME.packageName)
        )
        assertFalse(emailSv.mAutoCorrectEnabled, "Email field without URL detection or FLAG_AUTO_CORRECT should stay off")
    }

    // https://github.com/HeliBorg/HeliBoard/issues/784
    @Test fun suggestionStripBoundsManyPinnedKeysAndAdaptsVisibleSlotCount() {
        val manyPinned = listOf(
            ToolbarKey.UNDO, ToolbarKey.REDO, ToolbarKey.COPY, ToolbarKey.PASTE,
            ToolbarKey.CUT, ToolbarKey.SELECT_ALL, ToolbarKey.SELECT_WORD, ToolbarKey.CLIPBOARD
        ).joinToString("|") { "${it.name}:true" }
        latinIME.prefs().edit(commit = true) {
            putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name)
            putString(Settings.PREF_PINNED_TOOLBAR_KEYS, manyPinned)
        }
        Settings.getInstance().loadSettings(
            latinIME, Locale.US, InputAttributes(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false, latinIME.packageName)
        )

        val strip = SuggestionStripView(latinIME, null)
        val density = latinIME.resources.displayMetrics.density
        val totalWidth = (360 * density).toInt()
        val height = (44 * density).toInt()
        strip.measure(
            MeasureSpec.makeMeasureSpec(totalWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        strip.layout(0, 0, totalWidth, height)

        val suggestionsStrip = strip.findViewById<ViewGroup>(R.id.suggestions_strip)
        val pinnedContainer = strip.findViewById<View>(R.id.pinned_keys_container)
        assertTrue(
            suggestionsStrip.width >= (totalWidth * 40 / 100),
            "suggestions_strip must keep >= 40% width even with 8 pinned keys (got ${suggestionsStrip.width} of $totalWidth)"
        )
        assertTrue(
            pinnedContainer.width <= totalWidth / 2,
            "pinned_keys_container must be capped <= 50% width (got ${pinnedContainer.width} of $totalWidth)"
        )

        val infos = arrayListOf(
            SuggestedWordInfo("hell", "", 100, SuggestedWordInfo.KIND_TYPED, Dictionary.DICTIONARY_USER_TYPED, 0, 0),
            SuggestedWordInfo("hello", "", 90, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0),
            SuggestedWordInfo("help", "", 80, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0),
            SuggestedWordInfo("held", "", 70, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0)
        )
        val words = SuggestedWords(infos, null, infos[0], false, false, false, SuggestedWords.INPUT_STYLE_TYPING, 0)
        strip.setSuggestions(words, false)
        val shownWordsAtMediumWidth = (0 until suggestionsStrip.childCount)
            .map { suggestionsStrip.getChildAt(it) }
            .filterIsInstance<TextView>()
        assertTrue(shownWordsAtMediumWidth.size in 1..2, "Narrow strip should step down from 3 slots, got ${shownWordsAtMediumWidth.size}")

        // Very narrow strip (70dp): must consolidate cleanly to 1 slot instead of 3 zero-width slots.
        suggestionsStrip.layout(0, 0, (70 * density).toInt(), height)
        strip.setSuggestions(words, false)
        val shownWordsAtTinyWidth = (0 until suggestionsStrip.childCount)
            .map { suggestionsStrip.getChildAt(it) }
            .filterIsInstance<TextView>()
        assertEquals(1, shownWordsAtTinyWidth.size, "Very narrow strip must consolidate to 1 suggestion slot")
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2510
    @Test fun userBinaryDictionaryFiltersFuzzyShortcutsWhileKeepingExactShortcutsAndWords() {
        val exactShortcut = SuggestedWordInfo(
            "hello", "", 100, SuggestedWordInfo.KIND_SHORTCUT or SuggestedWordInfo.KIND_FLAG_EXACT_MATCH,
            Dictionary.DICTIONARY_USER_TYPED, 0, 0
        )
        val fuzzyShortcut = SuggestedWordInfo(
            "unrelated", "", 100, SuggestedWordInfo.KIND_SHORTCUT,
            Dictionary.DICTIONARY_USER_TYPED, 0, 0
        )
        val normalWord = SuggestedWordInfo(
            "house", "", 100, SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.DICTIONARY_USER_TYPED, 0, 0
        )
        val filtered = UserBinaryDictionary.filterNonExactShortcuts(arrayListOf(exactShortcut, fuzzyShortcut, normalWord))
        assertEquals(listOf("hello", "house"), filtered.map { it.mWord })
    }

    // https://github.com/HeliBorg/HeliBoard/issues/55
    @Test fun scriptUtilsAndPunctuationConfigHandleDandaAndArabicSeparators() {
        assertFalse(ScriptUtils.isLetterPartOfScript(0x0964, ScriptUtils.SCRIPT_DEVANAGARI))
        assertFalse(ScriptUtils.isLetterPartOfScript(0x0965, ScriptUtils.SCRIPT_DEVANAGARI))
        assertFalse(ScriptUtils.isLetterPartOfScript(0x060C, ScriptUtils.SCRIPT_ARABIC))
        assertFalse(ScriptUtils.isLetterPartOfScript(0x061B, ScriptUtils.SCRIPT_ARABIC))
        assertFalse(ScriptUtils.isLetterPartOfScript(0x061F, ScriptUtils.SCRIPT_ARABIC))

        val config = Configuration(latinIME.resources.configuration).apply { setLocale(Locale.forLanguageTag("hi")) }
        val sp = SpacingAndPunctuations(latinIME.createConfigurationContext(config).resources, true)
        for (cp in listOf(0x0964, 0x0965)) {
            assertTrue(sp.isWordSeparator(cp))
            assertTrue(sp.isUsuallyFollowedBySpace(cp))
            assertTrue(sp.isSentenceTerminator(cp))
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2963
    @Test fun removeSuggestionClearsCachedAutoCorrectionAndBinHitTestCoversVerticalCenter() {
        latinIME.prefs().edit(commit = true) {
            putBoolean(Settings.PREF_AUTO_CORRECTION, true)
            putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, true)
        }
        val ei = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        typeText("mw")
        val mwAuto = SuggestedWordInfo(
            "MW", "", 1000000, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0
        )
        wordComposer.setAutoCorrection(mwAuto)
        assertNotNull(wordComposer.autoCorrectionOrNull)

        // User taps the trash-can icon to remove "MW".
        latinIME.removeSuggestion("MW")
        assertNull(wordComposer.autoCorrectionOrNull, "Removing autocorrect suggestion must clear cached mAutoCorrection")

        // Immediately pressing Space must commit "mw ", NOT stale "MW ".
        typeText(" ")
        assertEquals("mw ", ShadowInputMethodService.text)

        // Verify bin icon touch hit-test responds at the vertical center of wordView (not only y < iconHeight).
        val strip = SuggestionStripView(latinIME, null)
        val removed = mutableListOf<String?>()
        val mockListener = object : SuggestionStripView.Listener {
            override fun pickSuggestionManually(word: SuggestedWordInfo?) {}
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {}
            override fun removeSuggestion(word: String?) { removed.add(word) }
            override fun removeExternalSuggestions() {}
            override fun onSwipeDownOnToolbar() {}
        }
        val root = KeyboardSwitcher.getInstance().mainKeyboardView.rootView
        strip.setListener(mockListener, root)
        val infos = arrayListOf(
            SuggestedWordInfo("mw", "", 100, SuggestedWordInfo.KIND_TYPED, Dictionary.DICTIONARY_USER_TYPED, 0, 0),
            SuggestedWordInfo("MW", "", 90, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_RESUMED, 0, 0)
        )
        val words = SuggestedWords(infos, null, infos[0], false, true, false, SuggestedWords.INPUT_STYLE_TYPING, 0)
        strip.setSuggestions(words, false)
        val wordViews = ReflectionHelpers.getField<ArrayList<TextView>>(strip, "wordViews")
        val mwView = wordViews.first { it.text?.toString() == "MW" }
        mwView.layout(0, 0, 240, 120) // tall view so icon is vertically centered around y=60
        ReflectionHelpers.callInstanceMethod<Boolean>(
            strip, "onLongClickSuggestion",
            ReflectionHelpers.ClassParameter.from(TextView::class.java, mwView)
        )
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 12f, 60f, 0)
        val up = MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, 12f, 60f, 0)
        try {
            mwView.dispatchTouchEvent(down)
            mwView.dispatchTouchEvent(up)
        } finally {
            down.recycle()
            up.recycle()
        }
        assertEquals(listOf<String?>("MW"), removed, "Tapping vertical center of the bin drawable must remove the suggestion")
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2838
    @Test fun keyboardBuilderUsesIdSubtypeLocalesInsteadOfGlobalSettingsAndIsThreadSafe() {
        val esSubtype = SubtypeSettings.getResourceSubtypesForLocale("es".constructLocale()).first()
        val enSubtype = SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first()
        // Activate a subtype with secondary locale "es" in global Settings.getValues().
        val enWithSecondaryEs = android.view.inputmethod.InputMethodSubtype.InputMethodSubtypeBuilder()
            .setSubtypeLocale("en_US")
            .setSubtypeExtraValue(
                "${Constants.Subtype.ExtraValue.KEYBOARD_LAYOUT_SET}=main:qwerty," +
                    "${Constants.Subtype.ExtraValue.SECONDARY_LOCALES}=es"
            )
            .setIsAsciiCapable(true)
            .build()
        val prevSubtype = SubtypeSettings.getSelectedSubtype(latinIME.prefs())
        SubtypeSettings.addEnabledSubtype(latinIME.prefs(), enWithSecondaryEs)
        try {
            latinIME.switchToSubtype(enWithSecondaryEs)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            Settings.getInstance().loadSettings(
                latinIME, Locale.US, InputAttributes(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false, latinIME.packageName)
            )
            assertEquals(listOf("es".constructLocale()), Settings.getValues().mSecondaryLocales)

            // Build a keyboard explicitly for plain en_US (no secondary locales): must NOT leak "es".
            latinIME.prefs().edit(commit = true) {
                putString(Settings.PREF_MORE_POPUP_KEYS, helium314.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos.POPUP_KEYS_NORMAL)
            }
            val builder = KeyboardLayoutSet.Builder(latinIME, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
                .setKeyboardGeometry(1080, 600)
                .setSubtype(RichInputMethodSubtype.get(enSubtype))
            val layoutSet = builder.build()
            val enKeyboard = layoutSet.getKeyboard(KeyboardElement.ALPHABET)
            val nKey = enKeyboard.getKey('n'.code)
            assertNotNull(nKey)
            val nPopups = nKey.popupKeys?.mapNotNull { it.mLabel }.orEmpty()
            assertFalse(
                "ñ" in nPopups,
                "Keyboard built for plain en_US must not inherit secondary 'es' popups from global Settings (got $nPopups)"
            )

            // Concurrent UI + Binder-style spellchecker keyboard builds must not throw or race.
            val pool = Executors.newFixedThreadPool(2)
            try {
                val futures = listOf(enSubtype, esSubtype).map { sub ->
                    pool.submit {
                        repeat(5) {
                            val ls = KeyboardLayoutSet.Builder(latinIME, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
                                .setKeyboardGeometry(1080, 600)
                                .setSubtype(RichInputMethodSubtype.get(sub))
                                .setIsSpellChecker(true)
                                .build()
                            assertNotNull(ls.getKeyboard(KeyboardElement.ALPHABET))
                        }
                    }
                }
                futures.forEach { it.get() }
            } finally {
                pool.shutdownNow()
            }
        } finally {
            latinIME.switchToSubtype(prevSubtype)
            SubtypeSettings.removeEnabledSubtype(latinIME, enWithSecondaryEs)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
    }
}
