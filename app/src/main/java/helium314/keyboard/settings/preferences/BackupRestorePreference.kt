// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.ActivityResult
import androidx.compose.material3.Text
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.latin.utils.PersonalDictionaryBackup
import helium314.keyboard.latin.utils.PersonalDictionaryEntry
import android.net.Uri
import java.util.UUID
import android.database.sqlite.SQLiteDatabase
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.filePicker
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import androidx.core.content.edit
import helium314.keyboard.latin.checkVersionUpgrade
import helium314.keyboard.latin.transferOldPinnedClips

@Composable
fun BackupRestorePreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    var error: String? by rememberSaveable { mutableStateOf(null) }
    var includePersonalDictionary by rememberSaveable { mutableStateOf(true) }
    var includeClipboardHistory by rememberSaveable { mutableStateOf(false) }
    var includeTypingHistory by rememberSaveable { mutableStateOf(false) }
    val backupLauncher = backupLauncher(includePersonalDictionary, includeClipboardHistory, includeTypingHistory) { error = it }
    val restoreLauncher = restoreLauncher(includePersonalDictionary, includeClipboardHistory, includeTypingHistory) { error = it }
    Preference(name = setting.title, onClick = { showDialog = true })
    if (showDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.backup_restore_title)) },
            content = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.backup_restore_message))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(includePersonalDictionary, { includePersonalDictionary = it })
                        Text(stringResource(R.string.backup_personal_dictionary))
                    }
                    Text(stringResource(R.string.backup_personal_dictionary_summary))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(includeClipboardHistory, { includeClipboardHistory = it })
                        Text(stringResource(R.string.backup_clipboard_history))
                    }
                    Text(stringResource(R.string.backup_clipboard_history_summary))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(includeTypingHistory, { includeTypingHistory = it })
                        Text(stringResource(R.string.backup_typing_history))
                    }
                    Text(stringResource(R.string.backup_typing_history_summary))
                }
            },
            confirmButtonText = stringResource(R.string.button_backup),
            neutralButtonText = stringResource(R.string.button_restore),
            onNeutral = {
                showDialog = false
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip")
                restoreLauncher.launch(intent)
            },
            onConfirmed = {
                val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Calendar.getInstance().time)
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(
                        Intent.EXTRA_TITLE,
                        ctx.getString(R.string.english_ime_name)
                            .replace(" ", "_") + "_backup_$currentDate.zip"
                    )
                    .setType("application/zip")
                backupLauncher.launch(intent)
            }
        )
    }
    if (error != null) {
        InfoDialog(
            if (error!!.startsWith("b"))
                stringResource(R.string.backup_error, error!!.drop(1))
            else stringResource(R.string.restore_error, error!!.drop(1))
        ) { error = null }
    }
}

@Composable
private fun backupLauncher(
    includePersonalDictionary: Boolean,
    includeClipboardHistory: Boolean,
    includeTypingHistory: Boolean,
    onError: (String) -> Unit,
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    return filePicker { uri ->
        val wait = CountDownLatch(1)
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.use { os ->
                    createBackupArchive(
                        ctx = ctx,
                        output = os,
                        includePersonalDictionary = includePersonalDictionary,
                        includeClipboardHistory = includeClipboardHistory,
                        includeTypingHistory = includeTypingHistory,
                    )
                }
            } catch (t: Throwable) {
                onError("b" + t.message)
                Log.w("AdvancedScreen", "error during backup", t)
            } finally {
                wait.countDown()
            }
        }
        wait.await()
    }
}

internal fun createBackupArchive(
    ctx: Context,
    output: OutputStream,
    includePersonalDictionary: Boolean,
    includeClipboardHistory: Boolean = false,
    includeTypingHistory: Boolean = false,
) {
    val patterns = activeBackupFilePatterns(includeClipboardHistory, includeTypingHistory)
    val filesDir = ctx.filesDir ?: error("Files directory unavailable")
    val filesPath = filesDir.path + File.separator
    val files = mutableListOf<File>()
    filesDir.walk().forEach { file ->
        val path = file.path.replace(filesPath, "").replace('\\', '/')
        if (file.isFile && patterns.any { path.matches(it) })
            files.add(file)
    }
    val protectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
    val protectedFilesPath = protectedFilesDir.path + File.separator
    val protectedFiles = mutableListOf<File>()
    protectedFilesDir.walk().forEach { file ->
        val path = file.path.replace(protectedFilesPath, "").replace('\\', '/')
        if (file.isFile && patterns.any { path.matches(it) })
            protectedFiles.add(file)
    }
    val personalDictionary = if (includePersonalDictionary)
        PersonalDictionaryBackup.encode(PersonalDictionaryBackup.read(ctx)) else null
    ZipOutputStream(output).use { zipStream ->
        files.forEach {
            FileInputStream(it).buffered().use { fileStream ->
                zipStream.putNextEntry(ZipEntry(it.path.replace(filesPath, "").replace('\\', '/')))
                fileStream.copyTo(zipStream, 1024)
                zipStream.closeEntry()
            }
        }
        protectedFiles.forEach {
            FileInputStream(it).buffered().use { fileStream ->
                zipStream.putNextEntry(ZipEntry(it.path.replace(protectedFilesDir.path, "unprotected").replace('\\', '/')))
                fileStream.copyTo(zipStream, 1024)
                zipStream.closeEntry()
            }
        }
        if (includeClipboardHistory) {
            val dbFile = ctx.getDatabasePath(Database.NAME)
            if (dbFile.exists()) {
                FileInputStream(dbFile).buffered().use { fileStream ->
                    zipStream.putNextEntry(ZipEntry(Database.NAME))
                    fileStream.copyTo(zipStream, 1024)
                    zipStream.closeEntry()
                }
            }
        }
        zipStream.putNextEntry(ZipEntry(PREFS_FILE_NAME))
        settingsToJsonStream(ctx.prefs().all, zipStream)
        zipStream.closeEntry()
        zipStream.putNextEntry(ZipEntry(PROTECTED_PREFS_FILE_NAME))
        settingsToJsonStream(ctx.protectedPrefs().all, zipStream)
        zipStream.closeEntry()
        if (personalDictionary != null) {
            zipStream.putNextEntry(ZipEntry(PersonalDictionaryBackup.ENTRY_NAME))
            zipStream.write(personalDictionary.toByteArray(Charsets.UTF_8))
            zipStream.closeEntry()
        }
    }
}

@Composable
private fun restoreLauncher(
    includePersonalDictionary: Boolean,
    includeClipboardHistory: Boolean,
    includeTypingHistory: Boolean,
    onError: (String) -> Unit,
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    return filePicker { uri ->
        val wait = CountDownLatch(1)
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                checkNotNull(ctx.contentResolver.openInputStream(uri)) { "Could not open backup" }.use {
                    restoreBackupArchive(
                        ctx = ctx,
                        input = it,
                        includePersonalDictionary = includePersonalDictionary,
                        includeClipboardHistory = includeClipboardHistory,
                        includeTypingHistory = includeTypingHistory,
                    )
                }
                ctx.getActivity()?.runOnUiThread {
                    Toast.makeText(ctx, ctx.getString(R.string.backup_restored), Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                onError("r" + error.message)
                Log.w("AdvancedScreen", "error during restore", error)
            } finally { wait.countDown() }
        }
        wait.await()
        checkVersionUpgrade(ctx)
        transferOldPinnedClips(ctx)
        Settings.getInstance().startListener()
        SubtypeSettings.reloadEnabledSubtypes(ctx)
        val newDictBroadcast = Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
        ctx.getActivity()?.sendBroadcast(newDictBroadcast)
        LayoutUtilsCustom.onLayoutFileChanged()
        LayoutUtilsCustom.removeMissingLayouts(ctx)
        (ctx.getActivity() as? SettingsActivity)?.prefChanged()
        SupportedEmojis.load(ctx)
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
    }
}

/** Restore recognized entries; absent components and unrelated files are preserved. */
internal fun restoreBackupArchive(
    ctx: Context,
    input: java.io.InputStream,
    includePersonalDictionary: Boolean,
    onPersonalRowInserted: (Uri) -> Unit = {},
    includeClipboardHistory: Boolean = true,
    includeTypingHistory: Boolean = true,
): List<Uri> {
    val patterns = activeBackupFilePatterns(includeClipboardHistory, includeTypingHistory)
    val restoredDb = ctx.getDatabasePath(Database.NAME + "_restored_" + UUID.randomUUID())
    val oldPrefs = ctx.prefs().all.toMap()
    val oldProtectedPrefs = ctx.protectedPrefs().all.toMap()
    val files = BackupFileTransaction(ctx.cacheDir)
    var personalDictionary: List<PersonalDictionaryEntry>? = null
    var insertedPersonalWords = emptyList<Uri>()
    Settings.getInstance().stopListener()
    try {
        var anyMatch = false
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            LayoutUtilsCustom.onLayoutFileChanged()
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (name.startsWith("unprotected/")) {
                    val adjustedName = name.substringAfter("unprotected/")
                    if (patterns.any { adjustedName.matches(it) }
                        && files.restore(zip, DeviceProtectedUtils.getFilesDir(ctx), adjustedName)) anyMatch = true
                } else if (patterns.any { name.matches(it) }) {
                    if (files.restore(zip, ctx.filesDir, name)) anyMatch = true
                } else if (name == Database.NAME && includeClipboardHistory) {
                    FileUtils.copyStreamToNewFile(zip, restoredDb)
                    anyMatch = true
                } else if (name == PREFS_FILE_NAME || name == PROTECTED_PREFS_FILE_NAME) {
                    val preferences = if (name == PREFS_FILE_NAME) ctx.prefs() else ctx.protectedPrefs()
                    val lines = zip.readBytes().toString(Charsets.UTF_8).split("\n")
                    check(readJsonLinesToSettings(lines, preferences)) { "Invalid backup preferences" }
                    anyMatch = true
                } else if (name == PersonalDictionaryBackup.ENTRY_NAME && includePersonalDictionary) {
                    personalDictionary = PersonalDictionaryBackup.decode(zip.readBytes().toString(Charsets.UTF_8))
                    anyMatch = true
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        check(anyMatch) { "Nothing to restore in the given file" }
        if (restoredDb.exists()) {
            // SQLiteOpenHelper can silently replace corrupt input with an empty database.
            // Validate the staged copy read-only before it can clear current clipboard data.
            val expected = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
            val header = ByteArray(expected.size)
            check(restoredDb.inputStream().use { it.read(header) } == expected.size && header.contentEquals(expected)) {
                "Invalid database in backup"
            }
            SQLiteDatabase.openDatabase(restoredDb.path, null, SQLiteDatabase.OPEN_READONLY).use {
                check(it.isDatabaseIntegrityOk) { "Corrupt database in backup" }
            }
        }
        personalDictionary?.let { insertedPersonalWords = PersonalDictionaryBackup.restore(ctx, it, onPersonalRowInserted) }
        Database.copyFromDb(restoredDb, ctx)
        files.commit()
        return insertedPersonalWords
    } catch (error: Exception) {
        runCatching { files.rollback() }.onFailure { error.addSuppressed(it) }
        runCatching { PersonalDictionaryBackup.rollback(ctx, insertedPersonalWords) }.onFailure { error.addSuppressed(it) }
        restorePreferenceSnapshot(ctx.prefs(), oldPrefs)
        restorePreferenceSnapshot(ctx.protectedPrefs(), oldProtectedPrefs)
        throw error
    } finally {
        restoredDb.delete()
        Settings.getInstance().startListener()
    }
}

internal fun restorePreferenceSnapshot(preferences: SharedPreferences, snapshot: Map<String, *>) {
    preferences.edit {
        clear()
        snapshot.forEach { (key, value) ->
            when (value) {
                is String -> putString(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is Float -> putFloat(key, value)
                is Boolean -> putBoolean(key, value)
                is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
    }
}

@Suppress("UNCHECKED_CAST") // it is checked... but whatever (except string set, because can't check for that))
private fun settingsToJsonStream(settings: Map<String?, Any?>, out: OutputStream) {
    val booleans = settings.filter { it.key is String && it.value is Boolean } as Map<String, Boolean>
    val ints = settings.filter { it.key is String && it.value is Int } as Map<String, Int>
    val longs = settings.filter { it.key is String && it.value is Long } as Map<String, Long>
    val floats = settings.filter { it.key is String && it.value is Float } as Map<String, Float>
    val strings = settings.filter { it.key is String && it.value is String } as Map<String, String>
    val stringSets = settings.filter { it.key is String && it.value is Set<*> } as Map<String, Set<String>>
    // now write
    out.write("boolean settings\n".toByteArray())
    out.write(Json.encodeToString(booleans).toByteArray())
    out.write("\nint settings\n".toByteArray())
    out.write(Json.encodeToString(ints).toByteArray())
    out.write("\nlong settings\n".toByteArray())
    out.write(Json.encodeToString(longs).toByteArray())
    out.write("\nfloat settings\n".toByteArray())
    out.write(Json.encodeToString(floats).toByteArray())
    out.write("\nstring settings\n".toByteArray())
    out.write(Json.encodeToString(strings).toByteArray())
    out.write("\nstring set settings\n".toByteArray())
    out.write(Json.encodeToString(stringSets).toByteArray())
}

private fun readJsonLinesToSettings(list: List<String>, prefs: SharedPreferences): Boolean {
    val i = list.iterator()
    val e = prefs.edit().clear()
    var groups = 0
    try {
        while (i.hasNext()) {
            when (val group = i.next()) {
                "boolean settings" -> Json.decodeFromString<Map<String, Boolean>>(i.next()).forEach { e.putBoolean(it.key, it.value) }
                "int settings" -> Json.decodeFromString<Map<String, Int>>(i.next()).forEach { e.putInt(it.key, it.value) }
                "long settings" -> Json.decodeFromString<Map<String, Long>>(i.next()).forEach { e.putLong(it.key, it.value) }
                "float settings" -> Json.decodeFromString<Map<String, Float>>(i.next()).forEach { e.putFloat(it.key, it.value) }
                "string settings" -> Json.decodeFromString<Map<String, String>>(i.next()).forEach { e.putString(it.key, it.value) }
                "string set settings" -> Json.decodeFromString<Map<String, Set<String>>>(i.next()).forEach { e.putStringSet(it.key, it.value) }
                else -> if (group.isBlank()) continue else return false
            }
            groups++
        }
        if (groups == 0) return false
        e.apply()
        return true
    } catch (e: Exception) {
        return false
    }
}

private const val PREFS_FILE_NAME = "preferences.json"
private const val PROTECTED_PREFS_FILE_NAME = "protected_preferences.json"

private val coreBackupFilePatterns by lazy { listOf(
    "layouts/.*${LayoutUtilsCustom.CUSTOM_LAYOUT_PREFIX}+\\..{0,4}".toRegex(), // can't expect a period at the end, as this would break restoring older backups
    "custom_background_image.*".toRegex(),
    "custom_font".toRegex(),
    "custom_emoji_font".toRegex(),
) }

private val clipboardBackupFilePatterns by lazy { listOf(
    "clipboard/.*".toRegex(),
) }

private val typingHistoryBackupFilePatterns by lazy { listOf(
    "blacklists/.*\\.txt".toRegex(),
    "dicts/.*/.*user\\.dict".toRegex(),
    "UserHistoryDictionary.*/UserHistoryDictionary.*\\.(body|header)".toRegex(),
) }

private fun activeBackupFilePatterns(
    includeClipboardHistory: Boolean,
    includeTypingHistory: Boolean,
): List<Regex> = buildList {
    addAll(coreBackupFilePatterns)
    if (includeClipboardHistory) addAll(clipboardBackupFilePatterns)
    if (includeTypingHistory) addAll(typingHistoryBackupFilePatterns)
}
