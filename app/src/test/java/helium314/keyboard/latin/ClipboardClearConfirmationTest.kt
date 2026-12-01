// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import helium314.keyboard.latin.database.ClipboardDao
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
class ClipboardClearConfirmationTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val ime = Robolectric.setupService(LatinIME::class.java)
    private val dao = ClipboardDao.getInstance(activity)!!.apply { listener = null; clear() }
    private val clipboard = activity.getSystemService(ClipboardManager::class.java)

    private fun prepare(): AlertDialog {
        clipboard.setPrimaryClip(ClipData.newPlainText("fixture", "current"))
        dao.clear()
        dao.insertNewEntry(System.currentTimeMillis(), false, "unpinned", null, null, null)
        dao.insertNewEntry(System.currentTimeMillis() - 1, true, "pinned", null, null, null)
        return createClipboardClearDialog(activity, activity.window.decorView.windowToken) {
            ime.clipboardHistoryManager.clearHistory()
        }.apply { show() }
    }

    @Test fun cancelAndBackPreserveHistoryAndPrimaryClip() {
        for (cancel in listOf(true, false)) {
            val dialog = prepare()
            if (cancel) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick() else dialog.cancel()
            assertEquals(setOf("unpinned", "pinned"), dao.getAll().map { it.text }.toSet())
            assertEquals("current", clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
    }

    @Test fun confirmClearsOnlyUnpinnedHistoryAndPrimaryClip() {
        val dialog = prepare()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(listOf("pinned"), dao.getAll().map { it.text })
        assertFalse(clipboard.hasPrimaryClip())
    }
}
