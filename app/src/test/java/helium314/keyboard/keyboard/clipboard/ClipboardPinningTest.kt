// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.ShadowInputMethodService
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.getEnabledClipboardToolbarKeys
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.upgradeToolbarPrefs
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowInputMethodService::class])
class ClipboardPinningTest {
    private lateinit var ime: LatinIME
    private lateinit var dao: ClipboardDao

    @Before fun setup() {
        ShadowInputMethodService.text = ""
        ime = Robolectric.setupService(LatinIME::class.java)
        dao = ClipboardDao.getInstance(ime)!!.apply {
            listener = null
            clear()
        }
    }

    @After fun cleanup() {
        dao.listener = null
        dao.clear()
        ime.prefs().edit()
            .remove(Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST)
            .remove(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS)
            .remove(Settings.PREF_ENABLE_CLIPBOARD_HISTORY)
            .commit()
        Settings.getInstance().onSharedPreferenceChanged(ime.prefs(), null)
    }

    @Test fun displayItemsGroupPinnedAndRecentSectionsInConfiguredOrder() {
        assertTrue(buildClipboardDisplayItems(emptyList(), pinnedFirst = true).isEmpty())

        val pinned = ClipboardHistoryEntry(1L, 100L, true, "pinned", null, null)
        val recent = ClipboardHistoryEntry(2L, 200L, false, "recent", null, null)

        val onlyRecent = buildClipboardDisplayItems(listOf(recent), pinnedFirst = true)
        assertEquals(2, onlyRecent.size)
        assertEquals(ClipboardListItem.SectionHeader(false), onlyRecent[0])
        assertEquals(2L, (onlyRecent[1] as ClipboardListItem.ClipItem).id)

        val onlyPinned = buildClipboardDisplayItems(listOf(pinned), pinnedFirst = false)
        assertEquals(2, onlyPinned.size)
        assertEquals(ClipboardListItem.SectionHeader(true), onlyPinned[0])
        assertEquals(1L, (onlyPinned[1] as ClipboardListItem.ClipItem).id)

        val pinnedFirst = buildClipboardDisplayItems(listOf(pinned, recent), pinnedFirst = true)
        assertEquals(
            listOf(
                ClipboardListItem.SectionHeader(true),
                1L,
                ClipboardListItem.SectionHeader(false),
                2L,
            ),
            pinnedFirst.map { if (it is ClipboardListItem.ClipItem) it.id else it }
        )

        val recentFirst = buildClipboardDisplayItems(listOf(recent, pinned), pinnedFirst = false)
        assertEquals(
            listOf(
                ClipboardListItem.SectionHeader(false),
                2L,
                ClipboardListItem.SectionHeader(true),
                1L,
            ),
            recentFirst.map { if (it is ClipboardListItem.ClipItem) it.id else it }
        )
    }

    @Test fun pinToolbarKeyIsClipboardOnlyStatefulAndEnabledOnUpgrade() {
        val prefs = ime.prefs()
        val clipboardDefaults = getEnabledClipboardToolbarKeys(prefs)
        assertTrue(ToolbarKey.PIN_CLIPBOARD in clipboardDefaults)
        assertEquals(
            clipboardDefaults.indexOf(ToolbarKey.CLEAR_CLIPBOARD) - 1,
            clipboardDefaults.indexOf(ToolbarKey.PIN_CLIPBOARD),
        )
        assertFalse(ToolbarKey.PIN_CLIPBOARD in getEnabledToolbarKeys(prefs))
        assertFalse(ToolbarKey.PIN_CLIPBOARD in getPinnedToolbarKeys(prefs))

        for (style in listOf(KeyboardTheme.STYLE_HOLO, KeyboardTheme.STYLE_MATERIAL, KeyboardTheme.STYLE_ROUNDED)) {
            prefs.edit().putString(Settings.PREF_ICON_STYLE, style).commit()
            KeyboardIconsSet.instance.loadIcons(ime)
            val button = createToolbarKey(ime, ToolbarKey.PIN_CLIPBOARD)
            var dispatchedCode = 0
            onClickToolbarKey(button) { dispatchedCode = it }
            assertEquals(KeyCode.CLIPBOARD_PIN_MODE, dispatchedCode)
            assertTrue(button.drawable.isStateful)
            button.isSelected = false
            val unselected = button.drawable.current
            button.isSelected = true
            assertNotSame(unselected, button.drawable.current)
        }

        // Existing users upgrading from an older clipboard toolbar pref receive PIN_CLIPBOARD enabled before CLEAR_CLIPBOARD.
        val legacyClipboardPref = listOf(
            "${ToolbarKey.CLEAR_CLIPBOARD.name}${Separators.KV}true",
            "${ToolbarKey.CLOSE_HISTORY.name}${Separators.KV}true",
        ).joinToString(Separators.ENTRY)
        prefs.edit().putString(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS, legacyClipboardPref).commit()
        upgradeToolbarPrefs(prefs)
        val upgraded = getEnabledClipboardToolbarKeys(prefs)
        assertEquals(listOf(ToolbarKey.PIN_CLIPBOARD, ToolbarKey.CLEAR_CLIPBOARD, ToolbarKey.CLOSE_HISTORY), upgraded)

        // Explicit user opt-out is preserved on subsequent upgrades.
        val optedOutPref = prefs.getString(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS, "")!!
            .replace("${ToolbarKey.PIN_CLIPBOARD.name}${Separators.KV}true", "${ToolbarKey.PIN_CLIPBOARD.name}${Separators.KV}false")
        prefs.edit().putString(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS, optedOutPref).commit()
        upgradeToolbarPrefs(prefs)
        assertFalse(ToolbarKey.PIN_CLIPBOARD in getEnabledClipboardToolbarKeys(prefs))
    }

    @Test fun pinModeTogglesItemsWithoutPastingAndUpdatesSections() {
        val now = System.currentTimeMillis()
        dao.insertNewEntry(now - 2000, true, "pinned clip", null, null, null)
        dao.insertNewEntry(now - 1000, false, "recent clip", null, null, null)
        val pinnedId = dao.findByText("pinned clip")!!.id
        val recentId = dao.findByText("recent clip")!!.id

        val switcher = KeyboardSwitcher.getInstance()
        switcher.onCreateInputView(ime, false)
        switcher.reloadMainKeyboard()
        switcher.setClipboardKeyboard()

        val clipboardView = ReflectionHelpers.getField<ClipboardHistoryView>(switcher, "mClipboardHistoryView")
        val recyclerView = clipboardView.findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list)
        val adapter = recyclerView.adapter as ClipboardAdapter
        val clipboardStripScroll = ReflectionHelpers.getField<View>(switcher, "mClipboardStripScrollView")
        val pinModeBar = switcher.clipboardPinModeBar
        assertNotNull(pinModeBar)
        val doneButton = pinModeBar.findViewById<View>(R.id.clipboard_pin_mode_done)
        val pinToolbarButton = switcher.clipboardStrip.findViewWithTag<ImageButton>(ToolbarKey.PIN_CLIPBOARD)
        assertNotNull(pinToolbarButton)

        // Initial sectioned state: [Pinned header, pinned clip, Recent header, recent clip]
        assertEquals(4, adapter.itemCount)
        assertEquals(ClipboardAdapter.VIEW_TYPE_SECTION_HEADER, adapter.getItemViewType(0))
        assertEquals(ClipboardAdapter.VIEW_TYPE_CLIP_ENTRY, adapter.getItemViewType(1))
        assertEquals(ClipboardAdapter.VIEW_TYPE_SECTION_HEADER, adapter.getItemViewType(2))
        assertEquals(ClipboardAdapter.VIEW_TYPE_CLIP_ENTRY, adapter.getItemViewType(3))
        assertFalse(clipboardView.isPinMode)
        assertFalse(pinModeBar.isVisible)
        assertTrue(clipboardStripScroll.isVisible)
        assertFalse(pinToolbarButton.isSelected)

        // Enter Pin Mode via toolbar action -> top strip swaps to Pin Mode bar without shrinking the list.
        switcher.toggleClipboardPinMode()
        assertTrue(clipboardView.isPinMode)
        assertTrue(adapter.isPinMode)
        assertTrue(pinModeBar.isVisible)
        assertFalse(clipboardStripScroll.isVisible)
        assertTrue(pinToolbarButton.isSelected)

        // Tap recent clip in Pin Mode -> pins it without pasting and removes empty Recent section header.
        clipboardView.onKeyUp(recentId)
        assertEquals("", ShadowInputMethodService.text)
        assertTrue(dao.get(recentId)!!.isPinned)
        assertEquals(3, adapter.itemCount) // [Pinned header, recent clip, pinned clip]
        assertEquals(ClipboardAdapter.VIEW_TYPE_SECTION_HEADER, adapter.getItemViewType(0))
        assertTrue(clipboardView.isPinMode)

        // Tap pinned clip in Pin Mode -> unpins it and restores Recent section header.
        clipboardView.onKeyUp(pinnedId)
        assertEquals("", ShadowInputMethodService.text)
        assertFalse(dao.get(pinnedId)!!.isPinned)
        assertEquals(4, adapter.itemCount)

        // Tapping Done exits Pin Mode cleanly and restores the clipboard toolbar strip.
        doneButton.performClick()
        assertFalse(clipboardView.isPinMode)
        assertFalse(adapter.isPinMode)
        assertFalse(pinModeBar.isVisible)
        assertTrue(clipboardStripScroll.isVisible)
        assertFalse(pinToolbarButton.isSelected)

        // Closing clipboard always resets Pin Mode.
        switcher.toggleClipboardPinMode()
        assertTrue(clipboardView.isPinMode)
        clipboardView.stopClipboardHistory()
        assertFalse(clipboardView.isPinMode)
        assertFalse(pinModeBar.isVisible)
    }

    @Test fun deleteByIdPreservesPinnedAndRemovesEmptyRecentSectionHeader() {
        val now = System.currentTimeMillis()
        dao.insertNewEntry(now - 2000, true, "keep pinned", null, null, null)
        dao.insertNewEntry(now - 1000, false, "delete me", null, null, null)
        val pinnedId = dao.findByText("keep pinned")!!.id
        val recentId = dao.findByText("delete me")!!.id

        val switcher = KeyboardSwitcher.getInstance()
        switcher.onCreateInputView(ime, false)
        switcher.reloadMainKeyboard()
        switcher.setClipboardKeyboard()

        val clipboardView = ReflectionHelpers.getField<ClipboardHistoryView>(switcher, "mClipboardHistoryView")
        val adapter = clipboardView.findViewById<RecyclerView>(R.id.clipboard_list).adapter as ClipboardAdapter
        assertEquals(4, adapter.itemCount)

        assertFalse(ime.clipboardHistoryManager.canRemoveById(pinnedId))
        assertFalse(ime.clipboardHistoryManager.removeEntryById(pinnedId))
        assertTrue(ime.clipboardHistoryManager.canRemoveById(recentId))
        assertTrue(ime.clipboardHistoryManager.removeEntryById(recentId))
        adapter.refreshItems()

        assertEquals(2, adapter.itemCount) // [Pinned header, keep pinned]
        assertEquals("keep pinned", adapter.getEntryAt(1)?.text)
    }

    @Test fun suggestionStripQuickPinTogglesClipAndRespectsHistoryAndSensitivity() {
        val prefs = ime.prefs()
        prefs.edit().putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true).commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_ENABLE_CLIPBOARD_HISTORY)

        val clipboard = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("snippet", "quick pin snippet")
        clipboard.setPrimaryClip(clip)
        // Robolectric 4.16 stamps clips with uptime inside setPrimaryClip, while Android uses wall time.
        ReflectionHelpers.callInstanceMethod<Any?>(
            clip.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis())
        )
        ime.clipboardHistoryManager.onPrimaryClipChanged()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val parent = FrameLayout(ime)
        val normalEditor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        val suggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(normalEditor, parent)
        assertNotNull(suggestion)
        val pinButton = suggestion.findViewById<ImageView>(R.id.clipboard_suggestion_pin)
        assertTrue(pinButton.isVisible)
        assertFalse(pinButton.isSelected)

        // First tap pins the clip.
        pinButton.performClick()
        assertTrue(pinButton.isSelected)
        assertTrue(dao.findByText("quick pin snippet")!!.isPinned)

        // Second tap unpins it.
        pinButton.performClick()
        assertFalse(pinButton.isSelected)
        assertFalse(dao.findByText("quick pin snippet")!!.isPinned)

        // Password fields hide the quick-pin button.
        val passwordEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val passwordSuggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(passwordEditor, parent)
        assertNotNull(passwordSuggestion)
        assertTrue(passwordSuggestion.findViewById<View>(R.id.clipboard_suggestion_pin).isGone)

        // Clips flagged sensitive by the source app also hide the quick-pin button.
        val sensitiveClip = ClipData.newPlainText("secret", "top secret token")
        sensitiveClip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(sensitiveClip)
        ReflectionHelpers.callInstanceMethod<Any?>(
            sensitiveClip.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis())
        )
        ime.clipboardHistoryManager.onPrimaryClipChanged()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val sensitiveSuggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(normalEditor, parent)
        assertNotNull(sensitiveSuggestion)
        assertTrue(sensitiveSuggestion.findViewById<View>(R.id.clipboard_suggestion_pin).isGone)

        // Disabling clipboard history hides the quick-pin button.
        clipboard.setPrimaryClip(clip)
        ReflectionHelpers.callInstanceMethod<Any?>(
            clip.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis())
        )
        ime.clipboardHistoryManager.onPrimaryClipChanged()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        prefs.edit().putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, false).commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_ENABLE_CLIPBOARD_HISTORY)
        val noHistorySuggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(normalEditor, parent)
        assertNotNull(noHistorySuggestion)
        assertTrue(noHistorySuggestion.findViewById<View>(R.id.clipboard_suggestion_pin).isGone)
    }

    @Test fun sensitiveClipboardItemsAreExcludedFromHistoryPersistenceAndMaskedInSuggestions() {
        val prefs = ime.prefs()
        prefs.edit()
            .putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            .putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, true)
            .commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_ENABLE_CLIPBOARD_HISTORY)
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_SUGGEST_CLIPBOARD_CONTENT)

        val clipboard = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val parent = FrameLayout(ime)
        val normalEditor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        val passwordEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        // 1. EXTRA_IS_SENSITIVE clip via onPrimaryClipChanged must not be stored in ClipboardDao,
        //    while still rendering as a masked suggestion chip with quick-pin hidden.
        val sensitiveClip = ClipData.newPlainText("password", "hunter2-secret")
        sensitiveClip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(sensitiveClip)
        ReflectionHelpers.callInstanceMethod<Any?>(
            sensitiveClip.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis())
        )
        ime.clipboardHistoryManager.onPrimaryClipChanged()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertNull(dao.findByText("hunter2-secret"), "Sensitive clip must not be persisted via onPrimaryClipChanged")
        assertEquals(0, dao.count())
        val suggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(normalEditor, parent)
        assertNotNull(suggestion)
        assertEquals("*".repeat("hunter2-secret".length), suggestion.findViewById<TextView>(R.id.clipboard_suggestion_text).text.toString())
        assertTrue(suggestion.findViewById<View>(R.id.clipboard_suggestion_pin).isGone)

        // 2. EXTRA_IS_SENSITIVE clip via syncPrimaryClipIfNeeded (both timestamped and timestamp == 0)
        //    must not be persisted to ClipboardDao either.
        val syncedSensitive = ClipData.newPlainText("token", "api-key-999")
        syncedSensitive.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(syncedSensitive)
        ReflectionHelpers.callInstanceMethod<Any?>(
            syncedSensitive.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis() + 1000L)
        )
        ime.clipboardHistoryManager.syncPrimaryClipIfNeeded()
        assertNull(dao.findByText("api-key-999"), "Timestamped sensitive clip must not be persisted via syncPrimaryClipIfNeeded")

        val legacySensitive = ClipData.newPlainText("legacy-secret", "legacy-pw-123")
        legacySensitive.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(legacySensitive)
        ReflectionHelpers.callInstanceMethod<Any?>(
            legacySensitive.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, 0L)
        )
        ime.clipboardHistoryManager.syncPrimaryClipIfNeeded()
        assertNull(dao.findByText("legacy-pw-123"), "Legacy timestamp==0 sensitive clip must not be persisted")

        // 3. Clip copied while IME is shown in an active password field must not be persisted even
        //    if the source app omitted EXTRA_IS_SENSITIVE, and syncPrimaryClipIfNeeded must not save it later.
        clipboard.removePrimaryClipChangedListener(ime.clipboardHistoryManager)
        val spyIme = org.mockito.Mockito.spy(ime)
        org.mockito.Mockito.doReturn(true).`when`(spyIme).isInputViewShown
        org.mockito.Mockito.doReturn(passwordEditor).`when`(spyIme).currentInputEditorInfo
        val manager = helium314.keyboard.latin.ClipboardHistoryManager(spyIme)
        manager.onCreate()
        try {
            val passwordFieldClip = ClipData.newPlainText("pw-box", "copied-from-pw-field")
            clipboard.setPrimaryClip(passwordFieldClip)
            ReflectionHelpers.callInstanceMethod<Any?>(
                passwordFieldClip.description,
                "setTimestamp",
                ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, 0L)
            )
            manager.onPrimaryClipChanged()
            assertNull(dao.findByText("copied-from-pw-field"), "Clip copied in active password field must not be persisted")

            // Switching to a normal editor and running syncPrimaryClipIfNeeded must still exclude it.
            org.mockito.Mockito.doReturn(normalEditor).`when`(spyIme).currentInputEditorInfo
            manager.syncPrimaryClipIfNeeded()
            assertNull(dao.findByText("copied-from-pw-field"), "Password-field clip must not be persisted on subsequent sync")
        } finally {
            manager.onDestroy()
            clipboard.addPrimaryClipChangedListener(ime.clipboardHistoryManager)
        }

        // 4. Normal non-sensitive clips still persist cleanly and mask when displayed in a password editor.
        val normalClip = ClipData.newPlainText("plain", "regular-note")
        clipboard.setPrimaryClip(normalClip)
        ReflectionHelpers.callInstanceMethod<Any?>(
            normalClip.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis() + 2000L)
        )
        ime.clipboardHistoryManager.onPrimaryClipChanged()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNotNull(dao.findByText("regular-note"), "Normal non-sensitive clip must still be persisted")

        val pwSuggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(passwordEditor, parent)
        assertNotNull(pwSuggestion)
        assertEquals("*".repeat("regular-note".length), pwSuggestion.findViewById<TextView>(R.id.clipboard_suggestion_text).text.toString())
        assertTrue(pwSuggestion.findViewById<View>(R.id.clipboard_suggestion_pin).isGone)
    }

    @Test fun sensitiveClipboardContentPatternsAreDetected() {
        val sensitive = listOf(
            "123456",
            " 1234 ",
            "4111 1111 1111 1111",
            "4111-1111-1111-1111",
            "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U",
            "0123456789abcdef0123456789abcdef",
            "-----BEGIN RSA PRIVATE KEY-----\nMIIEowIBAAKCAQEA",
            "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAA",
            "abandon ability able about above absent absorb abstract absurd abuse access accident",
            "password=hunter2",
            "api_key: abc123",
            "Bearer abcdef123456",
            "secret-token",
        )
        val nonSensitive = listOf(
            "",
            "a".repeat(5001),
            "hello world",
            "regular-note",
            "1234567890",
            "4111111111111112",
            "the quick brown fox",
            "abandon ability able about above absent absorb abstract absurd abuse access",
        )
        sensitive.forEach { assertTrue(helium314.keyboard.latin.ClipboardHistoryManager.isContentSensitive(it), it) }
        nonSensitive.forEach { assertFalse(helium314.keyboard.latin.ClipboardHistoryManager.isContentSensitive(it), it) }
    }

    @Test fun contentSensitiveClipboardSuggestionIsMaskedAndNotPinnable() {
        val prefs = ime.prefs()
        prefs.edit()
            .putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            .putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, true)
            .commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_ENABLE_CLIPBOARD_HISTORY)
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_SUGGEST_CLIPBOARD_CONTENT)

        val clipboard = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val content = "4111 1111 1111 1111"
        val clip = ClipData.newPlainText("numbers", content)
        clipboard.setPrimaryClip(clip)
        ReflectionHelpers.callInstanceMethod<Any?>(
            clip.description,
            "setTimestamp",
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType!!, System.currentTimeMillis())
        )
        ime.clipboardHistoryManager.onPrimaryClipChanged()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        // Persistence is intentionally unchanged; only the displayed suggestion and pin action are masked.
        assertNotNull(dao.findByText(content))
        val parent = FrameLayout(ime)
        val normalEditor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        val suggestion = ime.clipboardHistoryManager.getClipboardSuggestionView(normalEditor, parent)
        assertNotNull(suggestion)
        assertEquals(
            "*".repeat(content.length),
            suggestion.findViewById<TextView>(R.id.clipboard_suggestion_text).text.toString()
        )
        assertTrue(suggestion.findViewById<View>(R.id.clipboard_suggestion_pin).isGone)
    }
}
