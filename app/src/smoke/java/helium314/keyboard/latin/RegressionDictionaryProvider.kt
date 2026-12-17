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
import helium314.keyboard.latin.utils.PersonalDictionaryBackup
import helium314.keyboard.latin.utils.PersonalDictionaryEntry
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.settings.preferences.BackupFileTransaction
import java.io.File
import java.util.UUID
import helium314.keyboard.settings.preferences.restoreBackupArchive
import helium314.keyboard.latin.database.Database
import helium314.keyboard.keyboard.emoji.EmojiSearchActivity
import helium314.keyboard.keyboard.emoji.RecentEmojis
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.view.View
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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
                var removed = 0
                prefs.getString("inserted-row", null)?.let { saved ->
                    val uri = Uri.parse(saved)
                    check(uri.authority == Words.CONTENT_URI.authority && uri.lastPathSegment?.toLongOrNull() != null)
                    removed += ctx.contentResolver.delete(uri, "${Words.WORD}=? AND ${Words.SHORTCUT}=?", arrayOf(PHRASE, SHORTCUT))
                    prefs.edit(commit = true) { remove("inserted-row") }
                }
                val prefix = prefs.getString("backup-prefix", null)
                for (saved in prefs.getStringSet("backup-rows", emptySet()).orEmpty()) {
                    val uri = Uri.parse(saved)
                    check(prefix != null && uri.authority == Words.CONTENT_URI.authority && uri.lastPathSegment?.toLongOrNull() != null)
                    removed += ctx.contentResolver.delete(uri, "${Words.WORD} LIKE ?", arrayOf("$prefix%"))
                }
                prefs.edit(commit = true) { remove("backup-rows"); remove("backup-prefix") }
                DictionaryInfoUtils.getCacheDirectoryForLocale(Locale.US, ctx)?.let { dir ->
                    File(dir, "emoji_en-US.dict").delete()
                }
                EmojiSearchActivity.closeDictionaryFacilitator()
                for (night in listOf(false, true)) {
                    for (landscape in listOf(false, true)) {
                        Settings.getCustomBackgroundFile(ctx, night, landscape).delete()
                    }
                }
                Settings.clearCachedBackgroundImages()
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
                "prepare-personal-backup" -> onMain {
                    cleanup()
                    val prefix = "KeliBoard backup regression ${UUID.randomUUID()}: "
                    check(prefs.edit().putString("backup-prefix", prefix).commit())
                    val track: (Uri) -> Unit = { uri ->
                        val rows = prefs.getStringSet("backup-rows", emptySet()).orEmpty() + uri.toString()
                        check(prefs.edit().putStringSet("backup-rows", rows).commit())
                    }
                    val phrase = prefix + "Restored phrase.\nSecond line. 😀"
                    val entries = listOf(
                        PersonalDictionaryEntry(prefix + "existing", 17, null, null),
                        PersonalDictionaryEntry(phrase, 250, "en_US", SHORTCUT),
                        PersonalDictionaryEntry(prefix + "blank", 0, "", ""),
                        PersonalDictionaryEntry(prefix + "čćš", 1000, "sr_RS_#Latn", null),
                    )
                    try {
                        val seeded = PersonalDictionaryBackup.restore(ctx, entries, track)
                        val captured = PersonalDictionaryBackup.read(ctx, "${Words.WORD} LIKE ?", arrayOf("$prefix%"))
                        val decoded = PersonalDictionaryBackup.decode(PersonalDictionaryBackup.encode(captured))
                        check(decoded.toSet() == entries.toSet())
                        PersonalDictionaryBackup.rollback(ctx, seeded.drop(1)) // Keep the pre-existing entry.
                        val archiveName = "blacklists/backup-regression-${UUID.randomUUID()}.txt"
                        val destinations = listOf(File(ctx.filesDir, archiveName), File(DeviceProtectedUtils.getFilesDir(ctx), archiveName))
                            .map { it.canonicalFile }.distinct()
                        destinations.forEach { it.parentFile?.mkdirs(); it.writeText("original") }
                        val untouched = File(ctx.filesDir, "unrelated-backup-${UUID.randomUUID()}").apply { writeText("keep") }
                        val document = PersonalDictionaryBackup.encode(decoded).toByteArray()
                        val restored: List<Uri>
                        try {
                            val invalid = archive(archiveName to "replacement".toByteArray(),
                                "unprotected/$archiveName" to "replacement in device storage".toByteArray(),
                                PersonalDictionaryBackup.ENTRY_NAME to document,
                                Database.NAME to "not a sqlite database".toByteArray())
                            var failed = false
                            try { restoreBackupArchive(ctx, invalid.inputStream(), true, track) }
                            catch (_: Exception) { failed = true }
                            check(failed)
                            check(destinations.all { it.readText() == "original" } && untouched.readText() == "keep")
                            check(PersonalDictionaryBackup.read(ctx, "${Words.WORD} LIKE ?", arrayOf("$prefix%")) == listOf(entries[0]))
                            val valid = archive(archiveName to "restored".toByteArray(),
                                "unprotected/$archiveName" to "restored in device storage".toByteArray(),
                                PersonalDictionaryBackup.ENTRY_NAME to document)
                            restored = restoreBackupArchive(ctx, valid.inputStream(), true, track)
                            check(restored.size == 3)
                            check(restoreBackupArchive(ctx, valid.inputStream(), true, track).isEmpty())
                            check(destinations.all { it.readText().startsWith("restored") } && untouched.readText() == "keep")
                        } finally {
                            destinations.forEach { check(it.delete()) }
                            check(untouched.delete())
                        }
                        check(PersonalDictionaryBackup.read(ctx, "${Words.WORD} LIKE ?", arrayOf("$prefix%")).toSet() == entries.toSet())

                        val roots = listOf(ctx.filesDir, DeviceProtectedUtils.getFilesDir(ctx))
                        val name = "backup-regression-${UUID.randomUUID()}.txt"
                        val originals = roots.map { File(it, name).canonicalFile }.distinct()
                        originals.forEach { it.parentFile?.mkdirs(); it.writeText("original") }
                        val files = BackupFileTransaction(ctx.cacheDir)
                        try {
                            roots.forEachIndexed { index, root -> files.restore("replacement $index".byteInputStream(), root, name) }
                            files.rollback()
                            check(originals.all { it.readText() == "original" })
                        } finally {
                            files.rollback()
                            originals.forEach { check(it.delete()) }
                        }
                        Bundle().apply {
                            putBoolean("roundTrip", true)
                            putBoolean("fileRollback", true)
                            putBoolean("storageRootsAlias", roots[0].canonicalFile == roots[1].canonicalFile)
                            putInt("restored", restored.size)
                            putString("phrase", phrase)
                        }
                    } catch (error: Exception) {
                        cleanup()
                        throw error
                    }
                }
                "toolbar-state" -> onMain {
                    val button = KeyboardSwitcher.getInstance().mainKeyboardView?.rootView
                        ?.findViewWithTag<ImageButton>(ToolbarKey.AUTOCORRECT)
                    Bundle().apply {
                        putBoolean("autocorrect", Settings.getValues().mAutoCorrectionEnabledPerUserSettings)
                        putBoolean("activated", button?.isActivated == true)
                        putBoolean("drawableActivated", button?.drawable?.state?.contains(android.R.attr.state_activated) == true)
                    }
                }
                "selection-state" -> onMain {
                    val field = KeyboardSwitcher::class.java.getDeclaredField("mLatinIME").apply { isAccessible = true }
                    val ime = field.get(KeyboardSwitcher.getInstance()) as LatinIME
                    val connection = ime.mInputLogic.mConnection
                    Bundle().apply {
                        putInt("anchor", connection.expectedSelectionStart)
                        putInt("focus", connection.expectedSelectionEnd)
                    }
                }
                "strip-style" -> onMain {
                    val view = checkNotNull(KeyboardSwitcher.getInstance().mainKeyboardView?.rootView)
                        .findViewById<helium314.keyboard.latin.suggestions.SuggestionStripView>(R.id.suggestion_strip_view)
                    val field = view.javaClass.getDeclaredField("wordViews").apply { isAccessible = true }
                    val words = field.get(view) as List<*>
                    Bundle().apply {
                        putFloat("textSize", (words.first() as android.widget.TextView).textSize)
                        putInt("height", view.height)
                        putInt("padding", view.paddingLeft)
                    }
                }
                "symbols-label" -> onMain {
                    Bundle().apply { putString("label", KeyboardSwitcher.getInstance().mainKeyboardView?.keyboard
                        ?.getKey(helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.SYMBOL_ALPHA)?.label.toString()) }
                }
                "utility-key-state" -> onMain {
                    val keyboard = checkNotNull(KeyboardSwitcher.getInstance().mainKeyboardView?.keyboard)
                    Bundle().apply {
                        putBoolean("numpad", keyboard.getKey(helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.NUMPAD) != null)
                        putBoolean("dpad", keyboard.getKey(helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.DPAD) != null)
                        putBoolean("numpadPreference", Settings.getValues().mShowsNumpadKey)
                    }
                }
                "key-bounds" -> onMain {
                    val switcher = KeyboardSwitcher.getInstance()
                    val panel = switcher.visibleKeyboardView.findViewById<helium314.keyboard.keyboard.MainKeyboardView>(R.id.bottom_row_keyboard)
                    val view = panel ?: checkNotNull(switcher.mainKeyboardView)
                    val code = if (arg == "panel-return")
                        helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.ALPHA
                    else checkNotNull(arg).toInt()
                    val key = checkNotNull(view.keyboard?.getKey(code)) {
                        "Key code $arg is missing from ${view.keyboard?.mId?.element}"
                    }
                    val location = IntArray(2).also(view::getLocationOnScreen)
                    Bundle().apply {
                        putIntArray("bounds", intArrayOf(location[0] + view.paddingLeft + key.x,
                            location[1] + view.paddingTop + key.y, key.width, key.height))
                    }
                }
                "navigation-tint-state" -> onMain {
                    val ime = KeyboardSwitcher::class.java.getDeclaredField("mLatinIME").apply { isAccessible = true }
                        .get(KeyboardSwitcher.getInstance()) as LatinIME
                    val background = LatinIME::class.java.getDeclaredField("mNavigationBarBackground").apply { isAccessible = true }
                        .get(ime) as? View
                    val loc = IntArray(2)
                    background?.getLocationOnScreen(loc)
                    Bundle().apply {
                        putInt("themeColor", Settings.getValues().mColors.get(helium314.keyboard.latin.common.ColorType.NAVIGATION_BAR))
                        putInt("layerHeight", background?.height ?: -1)
                        putInt("layerTop", loc[1])
                    }
                }
                "check-clipboard-entry-limit" -> onMain {
                    val dao = checkNotNull(ClipboardDao.getInstance(ctx))
                    dao.listener = null
                    dao.clear()
                    val original = ctx.prefs().getInt(Settings.PREF_CLIPBOARD_MAX_ENTRIES, 0)
                    try {
                        ctx.prefs().edit(commit = true) { putInt(Settings.PREF_CLIPBOARD_MAX_ENTRIES, 3) }
                        val now = System.currentTimeMillis()
                        for (i in 1..8) dao.insertNewEntry(now + i, false, "limit $i", null, null, null)
                        for (i in 1..5) dao.insertNewEntry(now - i, true, "pinned limit $i", null, null, null)
                        dao.clearOldClips(true)
                        check(dao.getAll().filter { !it.isPinned }.map { it.text }.toSet() == setOf("limit 6", "limit 7", "limit 8"))
                        check(dao.getAll().count { it.isPinned } == 5)
                        Bundle().apply { putBoolean("passed", true) }
                    } finally { ctx.prefs().edit(commit = true) { putInt(Settings.PREF_CLIPBOARD_MAX_ENTRIES, original) } }
                }
                "check-repeat-feedback" -> onMain {
                    val preferences = ctx.prefs()
                    val old = preferences.all.toMap()
                    try {
                        val feedback = AudioAndHapticFeedbackManager.getInstance()
                        val counts = mutableListOf<Int>()
                        for (repeat in listOf(true, false)) {
                            preferences.edit(commit = true) {
                                putBoolean(Settings.PREF_VIBRATE_ON, true)
                                putBoolean(Settings.PREF_VIBRATE_IN_DND_MODE, true)
                                putBoolean(Settings.PREF_VIBRATE_ON_REPEAT, repeat)
                                putInt(Settings.PREF_VIBRATION_DURATION_SETTINGS, -1)
                            }
                            Settings.getInstance().onSharedPreferenceChanged(preferences, null)
                            feedback.onSettingsChanged(Settings.getValues())
                            var count = 0
                            val probe = object : android.view.View(ctx) {
                                override fun performHapticFeedback(constant: Int, flags: Int): Boolean { count++; return true }
                            }
                            feedback.performHapticFeedback(probe, helium314.keyboard.event.HapticEvent.KEY_PRESS)
                            feedback.performHapticFeedback(probe, helium314.keyboard.event.HapticEvent.KEY_REPEAT)
                            counts.add(count)
                        }
                        check(counts == listOf(2, 1))
                        Bundle().apply { putBoolean("passed", true) }
                    } finally {
                        helium314.keyboard.settings.preferences.restorePreferenceSnapshot(preferences, old)
                        Settings.getInstance().onSharedPreferenceChanged(preferences, null)
                        AudioAndHapticFeedbackManager.getInstance().onSettingsChanged(Settings.getValues())
                    }
                }
                "seed-clear-clipboard" -> onMain {
                    val dao = checkNotNull(ClipboardDao.getInstance(ctx))
                    dao.listener = null
                    dao.clear()
                    val now = System.currentTimeMillis()
                    dao.insertNewEntry(now, false, "KeliBoard unpinned fixture", null, null, null)
                    dao.insertNewEntry(now - 1, true, "KeliBoard pinned fixture", null, null, null)
                    Bundle.EMPTY
                }
                "clipboard-clear-state" -> onMain {
                    val entries = checkNotNull(ClipboardDao.getInstance(ctx)).getAll()
                    Bundle().apply {
                        putBoolean("unpinned", entries.any { it.text == "KeliBoard unpinned fixture" })
                        putBoolean("pinned", entries.any { it.text == "KeliBoard pinned fixture" && it.isPinned })
                    }
                }
                "clipboard-pin-state" -> onMain {
                    val entries = checkNotNull(ClipboardDao.getInstance(ctx)).getAll()
                    Bundle().apply {
                        putBoolean("unpinnedIsPinned", entries.firstOrNull { it.text == "KeliBoard unpinned fixture" }?.isPinned == true)
                        putBoolean("pinnedIsPinned", entries.firstOrNull { it.text == "KeliBoard pinned fixture" }?.isPinned == true)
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
                "seed-emoji-dict" -> onMain {
                    val dir = checkNotNull(DictionaryInfoUtils.getCacheDirectoryForLocale(Locale.US, ctx))
                    val dictFile = File(dir, "emoji_en-US.dict")
                    dictFile.writeBytes(buildTinyEmojiDictV202())
                    EmojiSearchActivity.closeDictionaryFacilitator()
                    val loaded = DictionaryFactory.getDictionary(dictFile, Locale.US)
                    val valid = loaded != null
                    loaded?.close()
                    Bundle().apply {
                        putBoolean("valid", valid)
                        putString("path", dictFile.absolutePath)
                        putInt("localesCount", DictionaryInfoUtils.getLocalesWithEmojiDicts(ctx).size)
                    }
                }
                "seed-custom-background" -> onMain {
                    val bitmap = Bitmap.createBitmap(1080, 600, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    val paint = Paint()
                    paint.color = Color.rgb(220, 40, 40)
                    canvas.drawRect(0f, 0f, 1080f, 200f, paint)
                    paint.color = Color.rgb(40, 200, 40)
                    canvas.drawRect(0f, 200f, 1080f, 400f, paint)
                    paint.color = Color.rgb(40, 80, 220)
                    canvas.drawRect(0f, 400f, 1080f, 600f, paint)
                    for (night in listOf(false, true)) {
                        val file = Settings.getCustomBackgroundFile(ctx, night, false)
                        file.parentFile?.mkdirs()
                        FileOutputStream(file).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                    }
                    bitmap.recycle()
                    Settings.clearCachedBackgroundImages()
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                    Bundle().apply { putBoolean("seeded", true) }
                }
                "clear-recent-emojis" -> onMain {
                    RecentEmojis.set(emptyList())
                    Bundle().apply { putBoolean("cleared", RecentEmojis.get().isEmpty()) }
                }
                "seed-recent-fire" -> onMain {
                    RecentEmojis.set(listOf("\uD83D\uDD25"))
                    Bundle().apply { putStringArrayList("recentEmojis", ArrayList(RecentEmojis.get())) }
                }
                "app-light", "app-dark" -> onMain {
                    check(android.os.Build.VERSION.SDK_INT >= 31)
                    // Override only this disposable package, never the phone's system mode.
                    ctx.getSystemService(android.app.UiModeManager::class.java).setApplicationNightMode(
                        if (method == "app-dark") android.app.UiModeManager.MODE_NIGHT_YES
                        else android.app.UiModeManager.MODE_NIGHT_NO
                    )
                    Bundle.EMPTY
                }
                "theme-state" -> onMain {
                    val dark = helium314.keyboard.latin.utils.ResourceUtils.isNight(ctx.resources)
                    val selection = helium314.keyboard.keyboard.ColorThemeSelection(ctx.prefs(), dark)
                    val colors = Settings.getValues().mColors
                    Bundle().apply {
                        putBoolean("dark", dark)
                        putBoolean("automatic", selection.automatic)
                        putString("active", selection.active)
                        putBoolean("both", selection.usesBoth(selection.active))
                        putString("preview", helium314.keyboard.settings.SettingsActivity.forceTheme)
                        for (type in helium314.keyboard.latin.common.ColorType.entries) {
                            putInt(type.name, colors.get(type))
                        }
                    }
                }
                "keyboard-shift-state" -> onMain {
                    val kb = KeyboardSwitcher.getInstance().keyboard
                    val elem = kb?.mId?.element
                    Bundle().apply {
                        putString("element", elem?.name ?: "NULL")
                        putBoolean("isAlphabet", elem?.isAlphabet == true)
                        putBoolean("isAutoShifted", elem == helium314.keyboard.keyboard.KeyboardElement.ALPHABET_AUTOMATIC_SHIFTED)
                        putBoolean("isManualShifted", elem == helium314.keyboard.keyboard.KeyboardElement.ALPHABET_MANUAL_SHIFTED)
                        putBoolean("isShiftLocked", elem == helium314.keyboard.keyboard.KeyboardElement.ALPHABET_SHIFT_LOCKED)
                        putBoolean("isSymbols", elem == helium314.keyboard.keyboard.KeyboardElement.SYMBOLS
                                || elem == helium314.keyboard.keyboard.KeyboardElement.SYMBOLS_SHIFTED)
                        putString("switchState", KeyboardSwitcher.getInstance().keyboardSwitchState.name)
                        putBoolean("inlineEmojiSearch", kb?.mId?.internalAction?.code ==
                            helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.INLINE_EMOJI_SEARCH_DONE)
                    }
                }
                "background-and-emoji-state" -> onMain {
                    val switcher = KeyboardSwitcher.getInstance()
                    val imeField = KeyboardSwitcher::class.java.getDeclaredField("mLatinIME").apply { isAccessible = true }
                    val ime = imeField.get(switcher) as LatinIME
                    val frameField = KeyboardSwitcher::class.java.getDeclaredField("mMainKeyboardFrame").apply { isAccessible = true }
                    val mainFrame = frameField.get(switcher) as? View
                    val bg = mainFrame?.background
                    val bmp = (bg as? BitmapDrawable)?.bitmap
                    Bundle().apply {
                        putBoolean("isInputViewShown", ime.isInputViewShown)
                        putBoolean("isEmojiSearch", ime.isEmojiSearch)
                        putString("switchState", switcher.keyboardSwitchState.name)
                        putStringArrayList("recentEmojis", ArrayList(RecentEmojis.get()))
                        putInt("mainFrameWidth", mainFrame?.width ?: -1)
                        putInt("mainFrameHeight", mainFrame?.height ?: -1)
                        putString("mainBgClass", bg?.javaClass?.name ?: "NULL")
                        putParcelable("mainBgBounds", bg?.bounds?.let { Rect(it) })
                        putInt("mainBgBitmapWidth", bmp?.width ?: -1)
                        putInt("mainBgBitmapHeight", bmp?.height ?: -1)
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

    private fun archive(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().use { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
        out.toByteArray()
    }

    private fun buildTinyEmojiDictV202(): ByteArray {
        fun writeCodePoints(out: ByteArrayOutputStream, text: String) {
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                if (cp in 0x20..0xFF) {
                    out.write(cp)
                } else {
                    out.write((cp ushr 16) and 0xFF)
                    out.write((cp ushr 8) and 0xFF)
                    out.write(cp and 0xFF)
                }
                i += Character.charCount(cp)
            }
            out.write(0x1F)
        }
        val attrs = ByteArrayOutputStream()
        for ((k, v) in listOf(
            "date" to "1700000000",
            "dictionary" to "emoji:en_us",
            "description" to "Emoji regression fixture",
            "locale" to "en_US",
            "version" to "1"
        )) {
            writeCodePoints(attrs, k)
            writeCodePoints(attrs, v)
        }
        val headerSize = 12 + attrs.size()
        val dict = ByteArrayOutputStream()
        // Magic 0x9BC13AFE
        dict.write(0x9B); dict.write(0xC1); dict.write(0x3A); dict.write(0xFE)
        // Version 202 (0x00CA)
        dict.write(0x00); dict.write(0xCA)
        // Flags (2 bytes)
        dict.write(0x00); dict.write(0x00)
        // Header size (4 bytes big-endian)
        dict.write((headerSize ushr 24) and 0xFF)
        dict.write((headerSize ushr 16) and 0xFF)
        dict.write((headerSize ushr 8) and 0xFF)
        dict.write(headerSize and 0xFF)
        dict.write(attrs.toByteArray())

        // Root PtNodeArray: 2 sorted entries ("fire" -> 🔥, "smile" -> 😀)
        val entries = listOf("fire" to "\uD83D\uDD25", "smile" to "\uD83D\uDE00")
        dict.write(entries.size)
        for ((word, emoji) in entries) {
            // FLAG_HAS_MULTIPLE_CHARS (0x20) | FLAG_IS_TERMINAL (0x10) | FLAG_HAS_SHORTCUT_TARGETS (0x08) | FLAG_IS_NOT_A_WORD (0x02)
            dict.write(0x3A)
            writeCodePoints(dict, word)
            dict.write(200) // frequency
            val shortcutBody = ByteArrayOutputStream()
            shortcutBody.write(0x0E) // no next, prob 14
            writeCodePoints(shortcutBody, emoji)
            val shortcutListSize = 2 + shortcutBody.size()
            dict.write((shortcutListSize ushr 8) and 0xFF)
            dict.write(shortcutListSize and 0xFF)
            dict.write(shortcutBody.toByteArray())
        }
        return dict.toByteArray()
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
