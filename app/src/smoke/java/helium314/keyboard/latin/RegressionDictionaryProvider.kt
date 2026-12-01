// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.UserDictionary.Words
import androidx.core.content.edit
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.utils.ToolbarKey
import android.widget.ImageButton

/** Fixed test data only. Android 16 restricts the system provider to enabled IME UIDs. */
class RegressionDictionaryProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = checkNotNull(context)
        check(ctx.packageName.endsWith(".smoke"))
        val identity = Binder.clearCallingIdentity()
        try {
            val prefs = ctx.getSharedPreferences("regression-provider", 0)
            fun cleanup(): Int {
                val saved = prefs.getString("inserted-row", null) ?: return 0
                val uri = Uri.parse(saved)
                check(uri.authority == Words.CONTENT_URI.authority && uri.lastPathSegment?.toLongOrNull() != null)
                val removed = ctx.contentResolver.delete(uri, "${Words.WORD}=? AND ${Words.SHORTCUT}=?",
                    arrayOf(PHRASE, SHORTCUT))
                prefs.edit(commit = true) { remove("inserted-row") }
                return removed
            }
            return when (method) {
                "seed-long-shortcut" -> {
                    cleanup()
                    val values = ContentValues().apply {
                        put(Words.WORD, PHRASE)
                        put(Words.SHORTCUT, SHORTCUT)
                        put(Words.LOCALE, "en_US")
                        put(Words.FREQUENCY, 250)
                    }
                    val uri = checkNotNull(ctx.contentResolver.insert(Words.CONTENT_URI, values))
                    prefs.edit(commit = true) { putString("inserted-row", uri.toString()) }
                    Bundle().apply { putString("row", uri.toString()) }
                }
                "cleanup" -> Bundle().apply { putInt("removed", cleanup()) }
                "toolbar-state" -> onMain {
                    val button = KeyboardSwitcher.getInstance().mainKeyboardView?.rootView
                        ?.findViewWithTag<ImageButton>(ToolbarKey.AUTOCORRECT)
                    Bundle().apply {
                        putBoolean("autocorrect", Settings.getValues().mAutoCorrectionEnabledPerUserSettings)
                        putBoolean("activated", button?.isActivated == true)
                        putBoolean("drawableActivated", button?.drawable?.state?.contains(android.R.attr.state_activated) == true)
                    }
                }
                "seed-clipboard" -> onMain {
                    val dao = checkNotNull(ClipboardDao.getInstance(ctx))
                    dao.listener = null
                    dao.clear() // disposable .smoke database only; never clear Android's clipboard
                    val now = System.currentTimeMillis()
                    dao.insertNewEntry(now, true, "KeliBoard clip alpha", null, null, null)
                    dao.insertNewEntry(now - 1, true, "KeliBoard clip beta", null, null, null)
                    Bundle.EMPTY
                }
                "check-clipboard-retention" -> onMain {
                    val dao = checkNotNull(ClipboardDao.getInstance(ctx))
                    dao.listener = null
                    dao.clear()
                    val key = Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME
                    val original = ctx.prefs().getInt(key, 10)
                    try {
                        ctx.prefs().edit(commit = true) { putInt(key, 1440) }
                        Settings.getInstance().onSharedPreferenceChanged(ctx.prefs(), key)
                        val now = System.currentTimeMillis()
                        dao.insertNewEntry(now - 2 * 86400000L, false, "expired", null, null, null)
                        dao.insertNewEntry(now - 6 * 3600000L, false, "recent", null, null, null)
                        dao.insertNewEntry(now - 2 * 86400000L, true, "pinned", null, null, null)
                        dao.clearOldClips(true)
                        val texts = dao.getAll().map { it.text }
                        Bundle().apply {
                            putBoolean("expiredRemoved", "expired" !in texts)
                            putBoolean("recentKept", "recent" in texts)
                            putBoolean("pinnedKept", "pinned" in texts)
                        }
                    } finally {
                        ctx.prefs().edit(commit = true) { putInt(key, original) }
                    }
                }
                else -> error("Unknown fixed dictionary fixture: $method")
            }
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun onMain(block: () -> Bundle): Bundle {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val task = FutureTask(block)
        Handler(Looper.getMainLooper()).post(task)
        return task.get(15, TimeUnit.SECONDS)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    companion object {
        private const val PHRASE = "KeliBoard regression phrase with more than forty-eight characters.\nSecond line."
        private const val SHORTCUT = "qzxqzx"
    }
}
