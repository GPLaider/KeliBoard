// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.UserDictionary.Words
import helium314.keyboard.latin.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PersonalDictionaryEntry(
    val word: String,
    val frequency: Int,
    val locale: String?,
    val shortcut: String?,
) {
    val identity get() = Triple(word, locale, shortcut)
}

@Serializable
private data class PersonalDictionaryDocument(val version: Int = 1, val entries: List<PersonalDictionaryEntry>)

internal object PersonalDictionaryBackup {
    const val ENTRY_NAME = "personal_dictionary.json"

    fun read(context: Context, selection: String? = null, args: Array<String>? = null): List<PersonalDictionaryEntry> {
        val resolver = context.contentResolver
        val columns = arrayOf(Words.WORD, Words.FREQUENCY, Words.LOCALE, Words.SHORTCUT)
        val cursor = try {
            try { resolver.query(Words.CONTENT_URI, columns, selection, args, null) }
            catch (_: IllegalArgumentException) {
                resolver.query(Words.CONTENT_URI, columns.dropLast(1).toTypedArray(), selection, args, null)
            }
        } catch (_: Exception) { null }
        checkNotNull(cursor) { context.getString(R.string.personal_dictionary_unavailable) }
        return cursor.use {
            val wordIndex = it.getColumnIndexOrThrow(Words.WORD)
            val frequencyIndex = it.getColumnIndexOrThrow(Words.FREQUENCY)
            val localeIndex = it.getColumnIndexOrThrow(Words.LOCALE)
            val shortcutIndex = it.getColumnIndex(Words.SHORTCUT)
            buildList {
                while (it.moveToNext()) {
                    val word = it.getString(wordIndex) ?: continue
                    if (word.isEmpty()) continue
                    add(PersonalDictionaryEntry(word, it.getInt(frequencyIndex), it.getString(localeIndex),
                        if (shortcutIndex < 0) null else it.getString(shortcutIndex)))
                }
            }
        }
    }

    fun encode(entries: List<PersonalDictionaryEntry>): String {
        validate(entries)
        return Json.encodeToString(PersonalDictionaryDocument(entries = entries))
    }

    fun decode(json: String): List<PersonalDictionaryEntry> {
        val document = try { Json.decodeFromString<PersonalDictionaryDocument>(json) }
        catch (_: Exception) { throw IllegalArgumentException("Invalid personal dictionary backup") }
        require(document.version == 1) { "Unsupported personal dictionary backup version" }
        validate(document.entries)
        return document.entries
    }

    private fun validate(entries: List<PersonalDictionaryEntry>) {
        require(entries.all { it.word.isNotEmpty() && it.frequency >= 0 }) { "Invalid personal dictionary entry" }
    }

    /** Add missing triples; preserve existing entries, including their current frequencies. */
    fun restore(context: Context, entries: List<PersonalDictionaryEntry>, onInserted: (Uri) -> Unit = {}): List<Uri> {
        validate(entries)
        val existing = read(context).mapTo(HashSet()) { it.identity }
        val inserted = mutableListOf<Uri>()
        try {
            for (entry in entries) {
                if (!existing.add(entry.identity)) continue
                val values = ContentValues().apply {
                    put(Words.WORD, entry.word)
                    put(Words.FREQUENCY, entry.frequency)
                    put(Words.LOCALE, entry.locale)
                    put(Words.SHORTCUT, entry.shortcut)
                }
                val uri = checkNotNull(context.contentResolver.insert(Words.CONTENT_URI, values))
                inserted.add(uri)
                onInserted(uri)
            }
        } catch (_: Exception) {
            val failure = IllegalStateException(context.getString(R.string.personal_dictionary_restore_failed))
            try { rollback(context, inserted) } catch (error: Exception) { failure.addSuppressed(error) }
            throw failure
        }
        return inserted
    }

    fun rollback(context: Context, inserted: List<Uri>) {
        var failed = false
        inserted.asReversed().forEach {
            try { context.contentResolver.delete(it, null, null) }
            catch (_: Exception) { failed = true }
        }
        check(!failed) { context.getString(R.string.personal_dictionary_rollback_failed) }
    }
}
