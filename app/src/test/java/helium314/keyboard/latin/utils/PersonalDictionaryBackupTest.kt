// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.UserDictionary.Words
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowContentResolver
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PersonalDictionaryBackupTest {
    private val context = RuntimeEnvironment.getApplication()
    private val previous = ShadowContentResolver.getProvider(Words.CONTENT_URI)
    private val provider = WordProvider()

    @Before fun register() {
        provider.attachInfo(context, ProviderInfo().apply { authority = Words.CONTENT_URI.authority })
        ShadowContentResolver.registerProviderInternal(Words.CONTENT_URI.authority, provider)
    }

    @After fun unregister() { ShadowContentResolver.registerProviderInternal(Words.CONTENT_URI.authority, previous) }

    @Test fun serializationPreservesLongPhrasesNewlinesLocalesAndBlankShortcuts() {
        val entries = listOf(
            PersonalDictionaryEntry("Long 😀 phrase\n".repeat(10), 250, null, "phrase"),
            PersonalDictionaryEntry("all languages", 0, "", ""),
            PersonalDictionaryEntry("čćš", 1000, "sr_RS_#Latn", null),
        )
        assertEquals(entries, PersonalDictionaryBackup.decode(PersonalDictionaryBackup.encode(entries)))
    }

    @Test fun restoringMergesExactTriplesWithoutDuplicatingOrReplacingExistingWords() {
        val old = PersonalDictionaryEntry("word", 250, null, null)
        PersonalDictionaryBackup.restore(context, listOf(old))
        val additions = listOf(old.copy(frequency = 10), old.copy(locale = ""), old.copy(shortcut = ""),
            PersonalDictionaryEntry("новое", 123, "ru", "new"))
        assertEquals(3, PersonalDictionaryBackup.restore(context, additions + additions).size)
        assertTrue(PersonalDictionaryBackup.restore(context, additions).isEmpty())
        assertEquals(setOf(old, additions[1], additions[2], additions[3]), PersonalDictionaryBackup.read(context).toSet())
    }

    @Test fun failedInsertRollsBackOnlyNewRows() {
        val old = PersonalDictionaryEntry("existing", 250, "en_US", null)
        PersonalDictionaryBackup.restore(context, listOf(old))
        provider.failWord = "fail"
        assertFailsWith<IllegalStateException> {
            PersonalDictionaryBackup.restore(context, listOf(
                PersonalDictionaryEntry("new", 200, null, "n"), PersonalDictionaryEntry("fail", 200, null, "f")))
        }
        assertEquals(listOf(old), PersonalDictionaryBackup.read(context))
        assertEquals(1, provider.deletedIds.size)
        assertTrue(1L !in provider.deletedIds)
    }

    @Test fun invalidDocumentsAreRejectedBeforeWritingAnyRows() {
        assertFailsWith<IllegalArgumentException> { PersonalDictionaryBackup.decode("not json") }
        assertFailsWith<IllegalArgumentException> { PersonalDictionaryBackup.decode("""{"version":2,"entries":[]}""") }
        assertFailsWith<IllegalArgumentException> {
            PersonalDictionaryBackup.restore(context, listOf(PersonalDictionaryEntry("valid", 200, null, null),
                PersonalDictionaryEntry("", 250, null, null)))
        }
        assertEquals(0, provider.insertCalls)
    }

    @Test fun unavailableProviderIsReportedInsteadOfCreatingAnEmptySuccessfulBackup() {
        provider.unavailable = true
        assertFailsWith<IllegalStateException> { PersonalDictionaryBackup.read(context) }
        assertFailsWith<IllegalStateException> { PersonalDictionaryBackup.restore(context, emptyList()) }
        assertEquals(0, provider.insertCalls)
    }

    @Test fun oldProvidersWithoutTheShortcutColumnCanStillBeBackedUp() {
        val entry = PersonalDictionaryEntry("legacy", 100, null, null)
        PersonalDictionaryBackup.restore(context, listOf(entry))
        provider.withoutShortcuts = true
        assertEquals(listOf(entry), PersonalDictionaryBackup.read(context))
    }

    internal class WordProvider : ContentProvider() {
        val rows = linkedMapOf<Long, ContentValues>()
        val deletedIds = mutableListOf<Long>()
        var insertCalls = 0
        var failWord: String? = null
        var unavailable = false
        var withoutShortcuts = false
        private var nextId = 1L
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
            if (unavailable) return null
            val columns = checkNotNull(projection)
            if (withoutShortcuts && Words.SHORTCUT in columns) throw IllegalArgumentException("Unsupported column")
            return MatrixCursor(columns).apply { rows.values.forEach { row -> addRow(columns.map { row[it] }) } }
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            insertCalls++
            val copy = ContentValues(checkNotNull(values))
            check(copy.getAsString(Words.WORD) != failWord) { "Controlled insert failure" }
            val id = nextId++
            rows[id] = copy
            return Uri.withAppendedPath(Words.CONTENT_URI, id.toString())
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val id = checkNotNull(uri.lastPathSegment?.toLongOrNull())
            deletedIds.add(id)
            return if (rows.remove(id) == null) 0 else 1
        }
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
