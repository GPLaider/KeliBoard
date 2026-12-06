// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.lastGrapheme
import helium314.keyboard.latin.common.moveStepsToCharCount
import helium314.keyboard.latin.common.moveStepsToCharCountChecked
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.settings.readFloatingHeight
import helium314.keyboard.latin.settings.readFloatingWidth
import helium314.keyboard.latin.settings.setFloatingKeyboardEnabled
import helium314.keyboard.latin.settings.setFloatingSize
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.FloatingKeyboardUtils
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowClipboardManager
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.text.BreakIterator
import java.text.CharacterIterator
import java.util.Locale
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Implements(ClipboardManager::class)
class CountingShadowClipboardManager : ShadowClipboardManager() {
    companion object {
        var primaryClipReads = 0
    }

    @Implementation
    override fun getPrimaryClip(): ClipData? {
        primaryClipReads++
        return super.getPrimaryClip()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowLocaleManagerCompat::class,
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowBinaryDictionaryUtils::class,
    ShadowDictionaryFacilitatorImpl::class,
    CountingShadowClipboardManager::class,
])
class UpstreamIssueBatch20261206Test {
    private lateinit var latinIME: LatinIME
    private lateinit var keyboardSwitcher: KeyboardSwitcher

    @BeforeTest
    fun setUp() {
        ShadowInputMethodService.reset()
        latinIME = Robolectric.setupService(LatinIME::class.java)
        keyboardSwitcher = KeyboardSwitcher.getInstance()
        keyboardSwitcher.onCreateInputView(latinIME, true)
        keyboardSwitcher.reloadMainKeyboard()
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2847
    @Test fun arabicSpaceSwipeAtBoundaryDoesNotSendArrowFallback() {
        val fallback = SettingsSubtype.fallbackSubtype.toAdditionalSubtype()
        val arabic = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.forLanguageTag("ar"), "arabic", false
        )
        try {
            RichInputMethodManager.forceSubtype(arabic)
            // Cursor at end of Arabic word ("مرحبا"): swiping left advances toward end -> boundary.
            ShadowInputMethodService.text = "مرحبا"
            ShadowInputMethodService.selectionStart = 5
            ShadowInputMethodService.selectionEnd = 5
            val editorInfo = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
                initialSelStart = 5
                initialSelEnd = 5
            }
            latinIME.onStartInputView(editorInfo, false)
            latinIME.onUpdateSelection(5, 5, 5, 5, -1, -1)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            ShadowInputMethodService.lastKeyEvent = null

            latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(-1)
            assertNull(ShadowInputMethodService.lastKeyEvent, "Swiping past end of RTL text must not send arrow key fallback")
            assertEquals(5, ShadowInputMethodService.selectionStart)

            // Cursor at start of Arabic word: swiping right advances toward start -> boundary.
            ShadowInputMethodService.selectionStart = 0
            ShadowInputMethodService.selectionEnd = 0
            latinIME.onUpdateSelection(5, 5, 0, 0, -1, -1)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            ShadowInputMethodService.lastKeyEvent = null

            latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(1)
            assertNull(ShadowInputMethodService.lastKeyEvent, "Swiping past start of RTL text must not send arrow key fallback")
            assertEquals(0, ShadowInputMethodService.selectionStart)

            // When both sides are empty (e.g. terminal that exposes no text), arrow fallback still runs.
            ShadowInputMethodService.text = ""
            ShadowInputMethodService.selectionStart = 0
            ShadowInputMethodService.selectionEnd = 0
            latinIME.onUpdateSelection(0, 0, 0, 0, -1, -1)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            ShadowInputMethodService.lastKeyEvent = null

            latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(1)
            assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, ShadowInputMethodService.lastKeyEvent?.keyCode)
        } finally {
            RichInputMethodManager.forceSubtype(fallback)
            keyboardSwitcher.reloadMainKeyboard()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2707
    @Test fun moveStepsToCharCountRecoversFromEmptyTextAndThrowingBreakIterator() {
        assertEquals(0, moveStepsToCharCount("", -1))
        assertEquals(0, moveStepsToCharCount("", 1))

        val field = Class.forName("helium314.keyboard.latin.common.StringUtilsKt")
            .getDeclaredField("LocalBreakIterator")
            .apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val localBreakIterator = field.get(null) as ThreadLocal<BreakIterator?>
        val original = localBreakIterator.get()
        val throwingIterator = object : BreakIterator() {
            override fun first() = throw IllegalArgumentException("offset out of bounds")
            override fun last() = throw IllegalArgumentException("offset out of bounds")
            override fun next(n: Int) = throw IllegalArgumentException("offset out of bounds")
            override fun next() = throw IllegalArgumentException("offset out of bounds")
            override fun previous() = throw IllegalArgumentException("offset out of bounds")
            override fun following(offset: Int) = throw IllegalArgumentException("offset out of bounds")
            override fun current() = throw IllegalArgumentException("offset out of bounds")
            override fun getText(): CharacterIterator = throw IllegalArgumentException("offset out of bounds")
            override fun setText(newText: CharacterIterator) {}
        }
        try {
            localBreakIterator.set(throwingIterator)
            assertEquals(-1, moveStepsToCharCount("abcd", -1))

            localBreakIterator.set(throwingIterator)
            assertEquals(2, moveStepsToCharCount("abcd", 2))

            localBreakIterator.set(throwingIterator)
            assertEquals(-1, moveStepsToCharCountChecked("abcd", -1, null))

            localBreakIterator.set(throwingIterator)
            assertEquals("d", "abcd".lastGrapheme)
        } finally {
            localBreakIterator.set(original)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2725
    // https://github.com/HeliBorg/HeliBoard/issues/2729
    @Test fun floatingResizeNearEdgeNeverSquishesBelowMinimumSize() {
        val prefs = latinIME.prefs()
        val screenWidth = latinIME.resources.displayMetrics.widthPixels
        val keys = listOf(
            Settings.PREF_FLOATING_ENABLED_PREFIX,
            Settings.PREF_FLOATING_WIDTH_PREFIX,
            Settings.PREF_FLOATING_HEIGHT_PREFIX,
            Settings.PREF_FLOATING_POS_X_PREFIX,
            Settings.PREF_FLOATING_POS_Y_PREFIX,
        ).map { it + screenWidth }
        val original = prefs.all.filterKeys { it in keys }
        try {
            val minWidth = latinIME.resources.getDimensionPixelSize(R.dimen.config_floating_min_width)
            val minHeight = latinIME.resources.getDimensionPixelSize(R.dimen.config_floating_min_height)
            val frameWidth = maxOf(minWidth + 200, 1080)
            val frameHeight = maxOf(minHeight + 400, 1920)

            val inputView = keyboardSwitcher.stripContainer.rootView
            val parent = FrameLayout(latinIME)
            (inputView.parent as? ViewGroup)?.removeView(inputView)
            parent.addView(inputView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            setFloatingSize(latinIME, minWidth + 80, minHeight + 80)
            setFloatingKeyboardEnabled(latinIME, true)
            keyboardSwitcher.reloadMainKeyboard()

            // Simulate floating window placed close to the bottom-right corner.
            val windowFrameField = FloatingKeyboardUtils::class.java.getDeclaredField("windowFrame").apply { isAccessible = true }
            (windowFrameField.get(FloatingKeyboardUtils) as Rect).set(0, 0, frameWidth, frameHeight)
            val lp = inputView.layoutParams as ViewGroup.MarginLayoutParams
            lp.leftMargin = frameWidth - (minWidth - 60)
            lp.topMargin = frameHeight - (minHeight - 40)

            val resizeHandle = inputView.findViewById<View>(R.id.resize_handle)
            resizeHandle.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 100f, 0))
            resizeHandle.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_MOVE, 130f, 130f, 0))

            val storedWidth = prefs.getInt(Settings.PREF_FLOATING_WIDTH_PREFIX + screenWidth, -1)
            val storedHeight = prefs.getInt(Settings.PREF_FLOATING_HEIGHT_PREFIX + screenWidth, -1)
            assertTrue(storedWidth >= minWidth, "Floating width $storedWidth squished below minimum $minWidth")
            assertTrue(storedHeight >= minHeight, "Floating height $storedHeight squished below minimum $minHeight")
            assertTrue(readFloatingWidth(latinIME) >= minWidth)
            assertTrue(readFloatingHeight(latinIME) >= minHeight)

            // Tapping the dock handle exits floating mode cleanly.
            val dockHandle = inputView.findViewById<View>(R.id.dock_handle)
            assertNotNull(dockHandle)
            assertTrue(dockHandle.performClick())
            assertFalse(Settings.getValues().mIsFloatingKeyboard, "Dock handle must exit floating keyboard mode")
        } finally {
            restorePrefs(prefs, keys, original)
            keyboardSwitcher.reloadMainKeyboard()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2725
    // https://github.com/HeliBorg/HeliBoard/issues/2729
    @Test fun floatingDragRefreshesMarginsAndHandlesNarrowFrameWithoutCrash() {
        val prefs = latinIME.prefs()
        val screenWidth = latinIME.resources.displayMetrics.widthPixels
        val keys = listOf(
            Settings.PREF_FLOATING_ENABLED_PREFIX,
            Settings.PREF_FLOATING_WIDTH_PREFIX,
            Settings.PREF_FLOATING_HEIGHT_PREFIX,
            Settings.PREF_FLOATING_POS_X_PREFIX,
            Settings.PREF_FLOATING_POS_Y_PREFIX,
        ).map { it + screenWidth }
        val original = prefs.all.filterKeys { it in keys }
        try {
            val minWidth = latinIME.resources.getDimensionPixelSize(R.dimen.config_floating_min_width)
            val minHeight = latinIME.resources.getDimensionPixelSize(R.dimen.config_floating_min_height)
            val inputView = keyboardSwitcher.stripContainer.rootView
            val parent = FrameLayout(latinIME)
            (inputView.parent as? ViewGroup)?.removeView(inputView)
            parent.addView(inputView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            setFloatingSize(latinIME, minWidth, minHeight)
            setFloatingKeyboardEnabled(latinIME, true)
            keyboardSwitcher.reloadMainKeyboard()

            // Verify drag starts from current lp margins (not stale margins captured at listener attach).
            val lp = inputView.layoutParams as ViewGroup.MarginLayoutParams
            lp.leftMargin = 40
            lp.topMargin = 30

            val dragHandle = inputView.findViewById<View>(R.id.drag_handle)
            dragHandle.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 200f, 200f, 0))
            dragHandle.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_MOVE, 225f, 215f, 0))
            assertEquals(65, lp.leftMargin, "Drag must start from current leftMargin instead of stale initial margin")
            assertEquals(45, lp.topMargin, "Drag must start from current topMargin instead of stale initial margin")

            // Floating size larger than display frame must clamp to 0 instead of throwing IllegalArgumentException.
            setFloatingSize(latinIME, screenWidth + 200, latinIME.resources.displayMetrics.heightPixels + 200)
            keyboardSwitcher.reloadMainKeyboard()
            dragHandle.dispatchTouchEvent(MotionEvent.obtain(0, 20, MotionEvent.ACTION_DOWN, 50f, 50f, 0))
            dragHandle.dispatchTouchEvent(MotionEvent.obtain(0, 30, MotionEvent.ACTION_MOVE, 60f, 60f, 0))
            assertEquals(0, lp.leftMargin)
            assertEquals(0, lp.topMargin)
        } finally {
            restorePrefs(prefs, keys, original)
            keyboardSwitcher.reloadMainKeyboard()
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2729
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun floatingComputeInsetsMatchesActualInputViewBounds() {
        val prefs = latinIME.prefs()
        val screenWidth = latinIME.resources.displayMetrics.widthPixels
        val keys = listOf(
            Settings.PREF_FLOATING_ENABLED_PREFIX,
            Settings.PREF_FLOATING_WIDTH_PREFIX,
            Settings.PREF_FLOATING_HEIGHT_PREFIX,
            Settings.PREF_FLOATING_POS_X_PREFIX,
            Settings.PREF_FLOATING_POS_Y_PREFIX,
        ).map { it + screenWidth }
        val original = prefs.all.filterKeys { it in keys }
        try {
            val minWidth = latinIME.resources.getDimensionPixelSize(R.dimen.config_floating_min_width)
            val minHeight = latinIME.resources.getDimensionPixelSize(R.dimen.config_floating_min_height)
            setFloatingSize(latinIME, minWidth + 100, minHeight + 100)
            setFloatingKeyboardEnabled(latinIME, true)
            latinIME.onStartInputView(EditorInfo(), false)

            val inputView = latinIME.onCreateInputView()
            latinIME.setInputView(inputView)
            // Put stale unclamped coords in prefs while actual laid-out view is at (120, 420, 620, 900).
            prefs.edit()
                .putInt(Settings.PREF_FLOATING_POS_X_PREFIX + screenWidth, 999)
                .putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + screenWidth, 1500)
                .commit()

            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            val container = FrameLayout(activity)
            (inputView.parent as? ViewGroup)?.removeView(inputView)
            container.addView(inputView)
            activity.setContentView(container)
            container.layout(0, 0, 1080, 2000)
            inputView.layout(120, 420, 620, 900)
            val wrapper = keyboardSwitcher.wrapperView
            wrapper.visibility = View.VISIBLE
            wrapper.layout(0, 0, 500, 400)
            assertTrue(wrapper.isShown, "wrapper must be attached and shown")

            val loc = IntArray(2)
            inputView.getLocationInWindow(loc)
            val expectedRect = Rect(loc[0], loc[1], loc[0] + inputView.width, loc[1] + inputView.height)
            assertTrue(expectedRect.width() == 500 && expectedRect.height() == 480)

            val insets = InputMethodService.Insets()
            latinIME.onComputeInsets(insets)
            assertEquals(expectedRect, insets.touchableRegion.bounds)
            activity.finish()
        } finally {
            restorePrefs(prefs, keys, original)
            latinIME.onStartInputView(EditorInfo(), false)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2805
    // https://github.com/HeliBorg/HeliBoard/issues/2956
    // https://github.com/HeliBorg/HeliBoard/issues/2757
    @Test fun suggestionStripAvoidsLayoutTransitionGhostsAndKeepsToolbarExclusive() {
        val root = keyboardSwitcher.stripContainer.rootView
        val strip = root.findViewById<SuggestionStripView>(R.id.suggestion_strip_view)
        val wrapper = strip.findViewById<ViewGroup>(R.id.suggestions_strip_wrapper)
        val toolbarContainer = strip.findViewById<View>(R.id.toolbar_container)
        val toolbar = strip.findViewById<View>(R.id.toolbar)
        val suggestionsStrip = strip.findViewById<ViewGroup>(R.id.suggestions_strip)

        // LayoutTransition leaves disappearing children stuck overlapping suggestions.
        assertNull(wrapper.layoutTransition, "suggestions_strip_wrapper must not use LayoutTransition")

        // First layout with width 0 followed by real width changes must keep toolbar.minimumWidth updated.
        toolbarContainer.layout(0, 0, 0, 80)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        toolbarContainer.layout(0, 0, 720, 80)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(720, toolbar.minimumWidth)
        toolbarContainer.layout(0, 0, 480, 80)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(480, toolbar.minimumWidth)

        // removeSuggestion must not make suggestionsStrip visible while toolbarContainer is visible.
        val word = SuggestedWordInfo("hello", "", 100, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0)
        val suggestedWords = SuggestedWords(arrayListOf(word), null, word, true, false, false, SuggestedWords.INPUT_STYLE_TYPING, 0)
        strip.setListener(latinIME, root)
        strip.setSuggestions(suggestedWords, false)
        strip.setToolbarVisibility(true)
        assertTrue(toolbarContainer.isVisible)
        assertFalse(suggestionsStrip.isVisible)

        val wordView = TextView(latinIME).apply { text = "hello" }
        ReflectionHelpers.callInstanceMethod<Any?>(
            strip,
            "removeSuggestion",
            ReflectionHelpers.ClassParameter.from(TextView::class.java, wordView)
        )
        assertTrue(toolbarContainer.isVisible)
        assertFalse(suggestionsStrip.isVisible, "suggestionsStrip must stay hidden while toolbar is visible")
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2642
    @Test fun toolbarRestoresAfterUnlockingFromLockedStartup() {
        val prefs = latinIME.prefs()
        val oldToolbarMode = prefs.getString(Settings.PREF_TOOLBAR_MODE, null)
        val keyguard = latinIME.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val shadowKeyguard = shadowOf(keyguard)
        try {
            prefs.edit().putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.TOOLBAR_KEYS.name).commit()
            shadowKeyguard.setIsDeviceLocked(true)
            // Load locked settings BEFORE inflating InputView, matching real lockscreen startup.
            val passwordEditor = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            Settings.getInstance().loadSettings(
                latinIME,
                Settings.getValues().mLocale,
                InputAttributes(passwordEditor, false, latinIME.packageName)
            )
            assertTrue(Settings.getValues().mIsLocked)

            // Recreate input view while device is locked (SuggestionStripView initialized in HIDDEN mode).
            val inputView = latinIME.onCreateInputView()
            latinIME.setInputView(inputView)
            latinIME.onStartInputView(passwordEditor, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertTrue(Settings.getValues().mIsLocked)
            assertFalse(latinIME.hasSuggestionStripView())

            // Unlock device and focus a normal text field.
            shadowKeyguard.setIsDeviceLocked(false)
            latinIME.onStartInputView(EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
            }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

            assertFalse(Settings.getValues().mIsLocked)
            assertFalse(Settings.getValues().mIncognitoModeEnabled)
            assertTrue(latinIME.hasSuggestionStripView())
            val toolbarContainer = keyboardSwitcher.stripContainer.rootView.findViewById<View>(R.id.toolbar_container)
            assertEquals(View.VISIBLE, toolbarContainer.visibility, "Toolbar must reappear after unlocking device")

            // Also verify EXPANDABLE toolbar mode restores the expand toggle after locked startup.
            prefs.edit().putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name).commit()
            shadowKeyguard.setIsDeviceLocked(true)
            Settings.getInstance().loadSettings(
                latinIME,
                Settings.getValues().mLocale,
                InputAttributes(passwordEditor, false, latinIME.packageName)
            )
            val lockedView2 = latinIME.onCreateInputView()
            latinIME.setInputView(lockedView2)
            latinIME.onStartInputView(passwordEditor, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            shadowKeyguard.setIsDeviceLocked(false)
            latinIME.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            val expandKey = keyboardSwitcher.stripContainer.rootView.findViewById<View>(R.id.suggestions_strip_toolbar_key)
            assertEquals(View.VISIBLE, expandKey.visibility, "Toolbar expand key must reappear after unlocking device")
        } finally {
            shadowKeyguard.setIsDeviceLocked(false)
            prefs.edit().putString(Settings.PREF_TOOLBAR_MODE, oldToolbarMode).commit()
            latinIME.onStartInputView(EditorInfo(), false)
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2642
    @Test fun noLearningImeFlagDifferenceInvalidatesSameInputType() {
        val incognitoEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
        }
        val normalEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = 0
        }
        val attrs = InputAttributes(incognitoEditor, false, latinIME.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertTrue(attrs.mNoLearning)
            assertFalse(attrs.isSameInputType(normalEditor), "Clearing IME_FLAG_NO_PERSONALIZED_LEARNING must reload settings")
        }
    }

    // https://github.com/HeliBorg/HeliBoard/issues/2697
    @Test fun expiredLargeClipboardDoesNotReadPrimaryClipPayload() {
        val prefs = latinIME.prefs()
        val oldSuggest = prefs.getBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, true)
        val clipboard = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        try {
            prefs.edit().putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, true).commit()
            latinIME.onStartInputView(EditorInfo(), false)
            val hugeText = "https://example.com/item\n".repeat(5_000) // ~125 KB
            val clip = ClipData.newPlainText("copied text", hugeText)
            val expiredTime = System.currentTimeMillis() - 10 * 60 * 1000L
            clipboard.setPrimaryClip(clip)
            ReflectionHelpers.callInstanceMethod<Any?>(
                clip.description,
                "setTimestamp",
                ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, expiredTime)
            )

            val parent = LinearLayout(latinIME)
            CountingShadowClipboardManager.primaryClipReads = 0
            assertNull(latinIME.clipboardHistoryManager.getClipboardSuggestionView(EditorInfo(), parent))
            assertEquals(0, CountingShadowClipboardManager.primaryClipReads,
                "Expired clipboard must be rejected using primaryClipDescription without transferring payload")

            // Now set fresh timestamp (after setPrimaryClip, because Robolectric stamps uptime) -> at most 1 read.
            val freshClip = ClipData.newPlainText("copied text", hugeText)
            clipboard.setPrimaryClip(freshClip)
            ReflectionHelpers.callInstanceMethod<Any?>(
                freshClip.description,
                "setTimestamp",
                ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis())
            )
            CountingShadowClipboardManager.primaryClipReads = 0
            val suggestionView = latinIME.clipboardHistoryManager.getClipboardSuggestionView(EditorInfo(), parent)
            assertNotNull(suggestionView)
            assertEquals(1, CountingShadowClipboardManager.primaryClipReads,
                "Recent clipboard suggestion should read primaryClip at most once")
        } finally {
            prefs.edit().putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, oldSuggest).commit()
        }
    }

    @Test fun clipboardDaoClearNotifiesActualRemovedCount() {
        val dao = ClipboardDao.getInstance(latinIME)!!
        dao.listener = null
        dao.clear()
        dao.insertNewEntry(System.currentTimeMillis(), false, "one", null, null, null)
        dao.insertNewEntry(System.currentTimeMillis() + 1, false, "two", null, null, null)
        var removedStart = -1
        var removedCount = -1
        dao.listener = object : ClipboardDao.Listener {
            override fun onClipInserted(position: Int) {}
            override fun onClipsRemoved(position: Int, count: Int) {
                removedStart = position
                removedCount = count
            }
            override fun onClipMoved(oldPosition: Int, newPosition: Int) {}
        }
        try {
            dao.clear()
            assertEquals(0, removedStart)
            assertEquals(2, removedCount, "ClipboardDao.clear() must report removed item count before clearing cache")
        } finally {
            dao.listener = null
            dao.clear()
        }
    }

    @Test fun sendIntentKeyDoesNotFallThroughToHideIme() {
        val spyIme = Mockito.spy(latinIME)
        Mockito.doNothing().`when`(spyIme).requestHideSelf(Mockito.anyInt())
        val inputLogic = ReflectionHelpers.getField<Any>(latinIME, "mInputLogic")
        val originalIme = ReflectionHelpers.getField<LatinIME>(inputLogic, "mLatinIME")
        try {
            ReflectionHelpers.setField(inputLogic, "mLatinIME", spyIme)
            latinIME.mKeyboardActionListener.onCodeInput(KeyCode.SEND_INTENT_ONE, 0, 0, false)
            Mockito.verify(spyIme, Mockito.never()).requestHideSelf(Mockito.anyInt())
        } finally {
            ReflectionHelpers.setField(inputLogic, "mLatinIME", originalIme)
        }
    }

    private fun restorePrefs(
        prefs: android.content.SharedPreferences,
        keys: List<String>,
        original: Map<String, Any?>,
    ) {
        prefs.edit().apply {
            keys.forEach { remove(it) }
            original.forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is String -> putString(key, value)
                }
            }
        }.commit()
    }
}
