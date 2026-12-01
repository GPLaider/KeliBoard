// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.UserDictionary.Words
import android.database.sqlite.SQLiteDatabase
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.utils.PersonalDictionaryBackup
import helium314.keyboard.latin.utils.PersonalDictionaryBackupTest
import helium314.keyboard.latin.utils.PersonalDictionaryEntry
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BackupArchiveRestoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val previousProvider = ShadowContentResolver.getProvider(Words.CONTENT_URI)
    private val provider = PersonalDictionaryBackupTest.WordProvider()
    private val originalPrefs = context.prefs().all.toMap()
    private val originalProtectedPrefs = context.protectedPrefs().all.toMap()
    private val files = mutableListOf<File>()

    @Before fun setup() {
        Robolectric.setupService(LatinIME::class.java)
        provider.attachInfo(context, ProviderInfo().apply { authority = Words.CONTENT_URI.authority })
        ShadowContentResolver.registerProviderInternal(Words.CONTENT_URI.authority, provider)
    }

    @After fun cleanup() {
        ShadowContentResolver.registerProviderInternal(Words.CONTENT_URI.authority, previousProvider)
        restorePreferenceSnapshot(context.prefs(), originalPrefs)
        restorePreferenceSnapshot(context.protectedPrefs(), originalProtectedPrefs)
        files.forEach { it.delete() }
    }

    private fun file(name: String, text: String): File = File(context.filesDir, name).apply {
        parentFile?.mkdirs(); writeText(text); files.add(this)
    }

    private fun archive(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().use { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
        out.toByteArray()
    }

    private fun preferences() = "boolean settings\n{\"regression_restore_flag\":true}".toByteArray()

    @Test fun personalDictionaryOnlyArchivePreservesExistingFilesAndWords() {
        val untouched = file("unrelated-${UUID.randomUUID()}", "keep")
        val existing = PersonalDictionaryEntry("existing", 250, null, null)
        PersonalDictionaryBackup.restore(context, listOf(existing))
        val added = PersonalDictionaryEntry("Long phrase\n".repeat(10), 123, "en_US", "long")
        val bytes = archive(PersonalDictionaryBackup.ENTRY_NAME to
            PersonalDictionaryBackup.encode(listOf(existing.copy(frequency = 1), added)).toByteArray())
        assertEquals(1, restoreBackupArchive(context, bytes.inputStream(), true).size)
        assertEquals(setOf(existing, added), PersonalDictionaryBackup.read(context).toSet())
        assertEquals("keep", untouched.readText())
    }

    @Test fun invalidDatabaseSchemaRollsBackAlreadyImportedWordsFilesAndPreferences() {
        val name = "blacklists/regression-${UUID.randomUUID()}.txt"
        val target = file(name, "original")
        val addedFile = File(context.filesDir, "blacklists/new-${UUID.randomUUID()}.txt").also { files.add(it) }
        val existing = PersonalDictionaryEntry("existing", 250, null, null)
        PersonalDictionaryBackup.restore(context, listOf(existing))
        context.prefs().edit().putBoolean("regression_restore_flag", false).commit()
        val before = context.prefs().all.toMap()
        val inserted = mutableListOf<Uri>()
        val bytes = archive(name to "replacement".toByteArray(),
            "blacklists/${addedFile.name}" to "new".toByteArray(),
            "preferences.json" to preferences(),
            PersonalDictionaryBackup.ENTRY_NAME to PersonalDictionaryBackup.encode(listOf(
                PersonalDictionaryEntry("new word", 200, null, "new"))).toByteArray(),
            Database.NAME to wrongSchemaDatabase())
        assertFailsWith<Exception> { restoreBackupArchive(context, bytes.inputStream(), true, inserted::add) }
        assertEquals(1, inserted.size)
        assertEquals(listOf(existing), PersonalDictionaryBackup.read(context))
        assertEquals("original", target.readText())
        assertFalse(addedFile.exists())
        assertEquals(before, context.prefs().all)
    }

    private fun wrongSchemaDatabase(): ByteArray {
        val path = context.getDatabasePath("schema-fixture-${UUID.randomUUID()}").also { files.add(it) }
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use {
            it.execSQL("CREATE TABLE UNRELATED (ID INTEGER PRIMARY KEY)")
            it.version = 3
        }
        return path.readBytes()
    }

    @Test fun corruptDatabaseIsRejectedBeforePersonalDictionaryWrites() {
        val name = "blacklists/regression-${UUID.randomUUID()}.txt"
        val target = file(name, "original")
        val before = context.prefs().all.toMap()
        val inserted = mutableListOf<Uri>()
        val bytes = archive(name to "replacement".toByteArray(), "preferences.json" to preferences(),
            PersonalDictionaryBackup.ENTRY_NAME to PersonalDictionaryBackup.encode(listOf(
                PersonalDictionaryEntry("new word", 200, null, "new"))).toByteArray(),
            Database.NAME to "not a sqlite database".toByteArray())
        assertFailsWith<IllegalStateException> { restoreBackupArchive(context, bytes.inputStream(), true, inserted::add) }
        assertTrue(inserted.isEmpty())
        assertTrue(PersonalDictionaryBackup.read(context).isEmpty())
        assertEquals("original", target.readText())
        assertEquals(before, context.prefs().all)
    }

    @Test fun legacyArchivesDoNotRequirePersonalDictionaryAccess() {
        provider.unavailable = true
        val untouched = file("unrelated-${UUID.randomUUID()}", "keep")
        assertTrue(restoreBackupArchive(context, archive("preferences.json" to preferences()).inputStream(), true).isEmpty())
        assertTrue(context.prefs().getBoolean("regression_restore_flag", false))
        assertEquals("keep", untouched.readText())
    }

    @Test fun deselectedPersonalDictionaryEntriesAreSkippedWithoutParsingOrAccessingTheProvider() {
        provider.unavailable = true
        val bytes = archive("preferences.json" to preferences(), PersonalDictionaryBackup.ENTRY_NAME to "invalid json".toByteArray())
        assertTrue(restoreBackupArchive(context, bytes.inputStream(), false).isEmpty())
        assertTrue(context.prefs().getBoolean("regression_restore_flag", false))
        assertEquals(0, provider.insertCalls)
    }

    @Test fun unknownPreferenceFormatDoesNotEraseSettingsOrFiles() {
        val name = "blacklists/regression-${UUID.randomUUID()}.txt"
        val target = file(name, "original")
        val before = context.prefs().all.toMap()
        val bytes = archive(name to "replacement".toByteArray(), "preferences.json" to "unknown format".toByteArray())
        assertFailsWith<IllegalStateException> { restoreBackupArchive(context, bytes.inputStream(), true) }
        assertEquals(before, context.prefs().all)
        assertEquals("original", target.readText())
    }
}
