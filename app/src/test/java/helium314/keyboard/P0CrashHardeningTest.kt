// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ServiceInfo
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import com.android.inputmethod.latin.utils.BinaryDictionaryUtils
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.ShiftMode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.FoldableUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.cleanUnusedMainDicts
import helium314.keyboard.latin.utils.prefs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowInputMethodService::class])
class P0CrashHardeningTest {
    private lateinit var ime: LatinIME

    @Before fun setup() {
        ime = Robolectric.setupService(LatinIME::class.java)
    }

    @Test fun wordComposerCursorMoveGuardsOutOfBoundsAndCombiners() {
        val composer = WordComposer()
        composer.restartCombining("hangul")
        // Type Hangul jamo that combine into fewer code points than keystrokes (ㅎ + ㅏ + ㄴ = 한).
        for (cp in intArrayOf('ㅎ'.code, 'ㅏ'.code, 'ㄴ'.code)) {
            val event = Event.createEventForCodePointFromUnknownSource(cp)
            val processed = composer.processEvent(event)
            composer.applyProcessedEvent(processed)
        }
        assertEquals("한", composer.typedWord)
        assertEquals(1, composer.size())

        // setCursorPositionWithinWord clamps to [0, mCodePointSize].
        composer.setCursorPositionWithinWord(99)
        assertFalse(composer.isCursorFrontOrMiddleOfComposingWord())
        composer.setCursorPositionWithinWord(-5)
        assertTrue(composer.isCursorInFrontOfComposingWord())

        // Even if mCursorPositionWithinWord is forced out of bounds, moving backward or forward never throws.
        ReflectionHelpers.setField(composer, "mCursorPositionWithinWord", 5)
        assertFalse(composer.moveCursorByAndReturnIfInsideComposingWord(-1))
        ReflectionHelpers.setField(composer, "mCursorPositionWithinWord", -2)
        assertFalse(composer.moveCursorByAndReturnIfInsideComposingWord(1))

        // InputLogic forces composition finish on cursor move for both Hangul and bn_khipro combiners.
        val inputLogic = ReflectionHelpers.getField<InputLogic>(ime, "mInputLogic")
        val logicComposer = ReflectionHelpers.getField<WordComposer>(inputLogic, "mWordComposer")
        for (spec in listOf("hangul", "bn_khipro")) {
            logicComposer.reset()
            logicComposer.restartCombining(spec)
            assertFalse(inputLogic.moveCursorByAndReturnIfInsideComposingWord(-1))
            assertFalse(inputLogic.moveCursorByAndReturnIfInsideComposingWord(1))
        }
    }

    @Test fun richInputMethodManagerHandlesMissingSystemImiAndUninitializedSubtypeChanges() {
        val richImm = RichInputMethodManager.getInstance()
        val cache = ReflectionHelpers.getField<Any>(richImm, "inputMethodInfoCache")
        val originalCacheImm = ReflectionHelpers.getField<InputMethodManager>(cache, "imm")
        val mockImm = Mockito.mock(InputMethodManager::class.java).also {
            Mockito.`when`(it.inputMethodList).thenReturn(emptyList())
            Mockito.`when`(it.getEnabledInputMethodSubtypeList(Mockito.any(), Mockito.anyBoolean())).thenReturn(emptyList())
        }
        try {
            // Simulate fresh-install / Private Space race where our IME isn't in imm.inputMethodList yet.
            ReflectionHelpers.setField(cache, "imm", mockImm)
            richImm.refreshSubtypeCaches()
            assertNull(richImm.inputMethodInfoOfThisImeOrNull)

            val ownImi = InputMethodInfo(ime.packageName, "helium314.keyboard.latin.LatinIME", "KeliBoard", null)
            val subtypes = richImm.getEnabledInputMethodSubtypes(ownImi, true)
            assertTrue(subtypes.isNotEmpty())

            val otherImi = Mockito.mock(InputMethodInfo::class.java).also {
                Mockito.`when`(it.packageName).thenReturn("com.example.otherime")
                Mockito.`when`(it.serviceInfo).thenReturn(ServiceInfo())
            }
            // Must not throw RuntimeException("Input method id ... not found") when querying another IME.
            richImm.getEnabledInputMethodSubtypes(otherImi, true)
        } finally {
            ReflectionHelpers.setField(cache, "imm", originalCacheImm)
            richImm.refreshSubtypeCaches()
        }

        // SubtypeSettings must not crash if RichInputMethodManager is not yet initialized (#1499).
        val savedImm = ReflectionHelpers.getField<Any?>(richImm, "imm")
        val targetSubtype = SubtypeSettings.getAllAvailableSubtypes().first { it !in SubtypeSettings.getEnabledSubtypes(false) }
        try {
            ReflectionHelpers.setField(richImm, "imm", null)
            assertFalse(RichInputMethodManager.isInitialized())
            SubtypeSettings.addEnabledSubtype(ime.prefs(), targetSubtype)
            assertTrue(SubtypeSettings.removeEnabledSubtype(ime, targetSubtype))
        } finally {
            ReflectionHelpers.setField(richImm, "imm", savedImm)
            richImm.refreshSubtypeCaches()
        }
    }

    @Test fun lockedNullFilesDirAndNullListFilesDoNotCrash() {
        val lockedContext = object : ContextWrapper(ime) {
            override fun getFilesDir(): File? = null
        }
        assertNull(DictionaryInfoUtils.getWordListCacheDirectory(lockedContext))
        assertTrue(DictionaryInfoUtils.getCacheDirectories(lockedContext).isEmpty())
        assertNull(DictionaryInfoUtils.getCacheDirectoryForLocale(Locale.US, lockedContext))
        cleanUnusedMainDicts(lockedContext)

        // BinaryDictionaryUtils.renameDict must handle a directory whose listFiles() returns null.
        val unreadableDir = object : File(ime.cacheDir, "unreadable_dict_dir") {
            override fun isFile(): Boolean = false
            override fun isDirectory(): Boolean = true
            override fun listFiles(): Array<File>? = null
        }
        val destDir = File(ime.cacheDir, "unreadable_dict_dir_renamed")
        destDir.delete()
        assertFalse(BinaryDictionaryUtils.renameDict(unreadableDir, destDir))
    }

    @Test fun hardwareKeyboardSwitcherCallsAreSafeBeforeInputViewCreated() {
        val switcher = KeyboardSwitcher.getInstance()
        val oldKeyboardView = ReflectionHelpers.getField<Any?>(switcher, "mKeyboardView")
        val oldMainFrame = ReflectionHelpers.getField<Any?>(switcher, "mMainKeyboardFrame")
        val oldEmojiView = ReflectionHelpers.getField<Any?>(switcher, "mEmojiPalettesView")
        val oldClipboardView = ReflectionHelpers.getField<Any?>(switcher, "mClipboardHistoryView")
        val oldStrip = ReflectionHelpers.getField<Any?>(switcher, "mStripContainer")
        val oldLayoutSet = ReflectionHelpers.getField<Any?>(switcher, "mKeyboardLayoutSet")
        try {
            ReflectionHelpers.setField(switcher, "mKeyboardView", null)
            ReflectionHelpers.setField(switcher, "mMainKeyboardFrame", null)
            ReflectionHelpers.setField(switcher, "mEmojiPalettesView", null)
            ReflectionHelpers.setField(switcher, "mClipboardHistoryView", null)
            ReflectionHelpers.setField(switcher, "mStripContainer", null)
            ReflectionHelpers.setField(switcher, "mKeyboardLayoutSet", null)

            switcher.setAlphabetKeyboard(ShiftMode.UNSHIFT)
            switcher.setEmojiKeyboard()
            switcher.setClipboardKeyboard()
            switcher.onToggleKeyboard(KeyboardSwitcher.KeyboardSwitchState.EMOJI)
            switcher.onToggleKeyboard(KeyboardSwitcher.KeyboardSwitchState.CLIPBOARD)
            switcher.onToggleKeyboard(KeyboardSwitcher.KeyboardSwitchState.SYMBOLS_SHIFTED)
            assertFalse(switcher.isShowingPopupKeysPanel())
            assertFalse(switcher.isShowingStripContainer())
        } finally {
            ReflectionHelpers.setField(switcher, "mKeyboardView", oldKeyboardView)
            ReflectionHelpers.setField(switcher, "mMainKeyboardFrame", oldMainFrame)
            ReflectionHelpers.setField(switcher, "mEmojiPalettesView", oldEmojiView)
            ReflectionHelpers.setField(switcher, "mClipboardHistoryView", oldClipboardView)
            ReflectionHelpers.setField(switcher, "mStripContainer", oldStrip)
            ReflectionHelpers.setField(switcher, "mKeyboardLayoutSet", oldLayoutSet)
        }
    }

    @Test fun foldableUtilsHandlesMissingSensorManager() {
        val noSensorContext = object : ContextWrapper(ime) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.SENSOR_SERVICE) null else super.getSystemService(name)
        }
        FoldableUtils.init(noSensorContext)
        val observer = FoldableUtils.FoldableObserver(noSensorContext)
        observer.unregister(noSensorContext)
    }
}
