// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Activity
import android.os.Looper
import android.widget.LinearLayout
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.clipboard.clipboardColumnCount
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.preferences.clipboardRetentionValues
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ToolbarAndClipboardRegressionTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val prefs = activity.prefs()

    @Before fun setup() {
        Robolectric.setupService(LatinIME::class.java)
        ClipboardDao.getInstance(activity)!!.apply { listener = null; clear() }
    }

    @After fun cleanup() {
        ClipboardDao.getInstance(activity)!!.apply { listener = null; clear() }
        activity.finish()
    }

    @Test fun newToolbarActionsDispatchAndRemainOptInAfterUpgrade() {
        for ((key, expected) in listOf(ToolbarKey.LANGUAGE_SWITCH to KeyCode.LANGUAGE_SWITCH,
                ToolbarKey.HIDE_KEYBOARD to KeyCode.IME_HIDE_UI)) {
            val button = createToolbarKey(activity, key)
            var code = 0
            onClickToolbarKey(button) { code = it }
            assertEquals(expected, code)
            assertFalse(key in getEnabledToolbarKeys(prefs))
        }
        assertEquals(KeyCode.SYSTEM_INPUT_METHOD_PICKER, getCodeForToolbarKeyLongClick(ToolbarKey.LANGUAGE_SWITCH))
        prefs.edit().putString(Settings.PREF_PINNED_TOOLBAR_KEYS, "COPY:true").commit()
        upgradeToolbarPrefs(prefs)
        assertEquals(listOf(ToolbarKey.COPY), getPinnedToolbarKeys(prefs))
        assertTrue(prefs.getString(Settings.PREF_PINNED_TOOLBAR_KEYS, "")!!.contains("LANGUAGE_SWITCH"))
    }

    @Test fun autocorrectIconChangesWithActivationInEveryIconStyle() {
        for (style in listOf(KeyboardTheme.STYLE_HOLO, KeyboardTheme.STYLE_MATERIAL, KeyboardTheme.STYLE_ROUNDED)) {
            prefs.edit().putString(Settings.PREF_ICON_STYLE, style).commit()
            KeyboardIconsSet.instance.loadIcons(activity)
            val button = createToolbarKey(activity, ToolbarKey.AUTOCORRECT)
            assertTrue(button.drawable.isStateful)
            button.isActivated = false
            val off = button.drawable.current
            button.isActivated = true
            assertNotSame(off, button.drawable.current)
        }
    }

    @Test fun autocorrectActivationReadsUpdatedPreferenceBeforeGlobalReload() {
        prefs.edit().putBoolean(Settings.PREF_AUTO_CORRECTION, false).commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_AUTO_CORRECTION)
        val button = createToolbarKey(activity, ToolbarKey.AUTOCORRECT)
        val group = LinearLayout(activity).apply { addView(button) }
        activity.setContentView(group)
        Settings.getInstance().stopListener()
        try {
            onClickToolbarKey(button) { prefs.edit().putBoolean(Settings.PREF_AUTO_CORRECTION, true).commit() }
            assertTrue(button.isActivated)
            assertFalse(Settings.getValues().mAutoCorrectionEnabledPerUserSettings)
            button.isActivated = false
            setToolbarButtonsActivatedStateOnPrefChange(group, Settings.PREF_AUTO_CORRECTION)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            assertTrue(button.isActivated)
        } finally { Settings.getInstance().startListener() }
    }

    @Test fun singleColumnKeepsTheConfiguredGridAsTheDefault() {
        val original = activity.resources.getInteger(R.integer.config_clipboard_keyboard_col_count)
        assertEquals(original, clipboardColumnCount(activity))
        prefs.edit().putBoolean(Settings.PREF_CLIPBOARD_SINGLE_COLUMN, true).commit()
        assertEquals(1, clipboardColumnCount(activity))
        prefs.edit().putBoolean(Settings.PREF_CLIPBOARD_SINGLE_COLUMN, false).commit()
        assertEquals(original, clipboardColumnCount(activity))
    }

    @Test fun dayRetentionDeletesExpiredClipsAndKeepsRecentAndPinnedClips() {
        val dao = ClipboardDao.getInstance(activity)!!
        dao.listener = null
        val now = System.currentTimeMillis()
        dao.insertNewEntry(now - 2 * 86400000L, false, "expired", null, null, null)
        dao.insertNewEntry(now - 6 * 3600000L, false, "recent", null, null, null)
        dao.insertNewEntry(now - 2 * 86400000L, true, "pinned", null, null, null)
        prefs.edit().putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 1440).commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
        dao.clearOldClips(true)
        assertEquals(setOf("recent", "pinned"), dao.getAll().map { it.text }.toSet())
    }

    @Test fun unlimitedRetentionInExistingBackupsStillKeepsOldClips() {
        val dao = ClipboardDao.getInstance(activity)!!
        dao.insertNewEntry(System.currentTimeMillis() - 90 * 86400000L, false, "old", null, null, null)
        prefs.edit().putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 121).commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
        dao.clearOldClips(true)
        assertEquals(listOf("old"), dao.getAll().map { it.text })
        assertTrue(clipboardRetentionValues.containsAll(listOf(1, 120, 720, 1440, 10080, 43200, 121)))
        assertEquals(121, clipboardRetentionValues.last())
    }
    @Test fun entryLimitKeepsNewestUnpinnedAndAllPinnedWithUnlimitedTime() {
        val dao = ClipboardDao.getInstance(activity)!!
        prefs.edit().putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 121)
            .putInt(Settings.PREF_CLIPBOARD_MAX_ENTRIES, 3).commit()
        Settings.getInstance().onSharedPreferenceChanged(prefs, null)
        val now = System.currentTimeMillis()
        for (i in 1..8) dao.insertNewEntry(now + i, false, "entry $i", null, null, null)
        for (i in 1..5) dao.insertNewEntry(now - i, true, "pinned $i", null, null, null)
        dao.clearOldClips(true)
        assertEquals(setOf("entry 6", "entry 7", "entry 8"), dao.getAll().filter { !it.isPinned }.map { it.text }.toSet())
        assertEquals(5, dao.getAll().count { it.isPinned })
        prefs.edit().putInt(Settings.PREF_CLIPBOARD_MAX_ENTRIES, 0).commit()
        for (i in 9..14) dao.insertNewEntry(now + i, false, "entry $i", null, null, null)
        assertEquals(9, dao.getAll().count { !it.isPinned })
    }

    @Test fun entryLimitWaitsUntilClipboardClosesBeforeRemovingVisibleRows() {
        val dao = ClipboardDao.getInstance(activity)!!
        prefs.edit().putInt(Settings.PREF_CLIPBOARD_MAX_ENTRIES, 1).commit()
        val events = mutableListOf<Int>()
        dao.listener = object : ClipboardDao.Listener {
            override fun onClipInserted(position: Int) { events.add(position) }
            override fun onClipsRemoved(position: Int, count: Int) { }
            override fun onClipMoved(oldPosition: Int, newPosition: Int) { }
        }
        for (i in 1..3) dao.insertNewEntry(System.currentTimeMillis() + i, false, "entry $i", null, null, null)
        dao.clearOldClips(true)
        assertEquals(3, dao.count())
        assertEquals(3, events.size)
        dao.listener = null
        dao.clearOldClips(true)
        assertEquals(listOf("entry 3"), dao.getAll().map { it.text })
    }

}
