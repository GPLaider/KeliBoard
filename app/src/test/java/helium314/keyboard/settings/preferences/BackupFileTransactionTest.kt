// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BackupFileTransactionTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun partialRestorePreservesFilesNotPresentInTheArchive() {
        val base = temporary.newFolder("files")
        val unrelated = File(base, "unrelated").apply { writeText("keep") }
        val target = File(base, "layout").apply { writeText("old") }
        val transaction = BackupFileTransaction(temporary.newFolder("cache"))
        assertTrue(transaction.restore("new".byteInputStream(), base, "layout"))
        transaction.commit()
        assertEquals("new", target.readText())
        assertEquals("keep", unrelated.readText())
    }

    @Test fun rollbackRestoresOneOriginalWhenStorageDirectoriesAlias() {
        val base = temporary.newFolder("files")
        val original = File(base, "layout").apply { writeText("original") }
        val transaction = BackupFileTransaction(temporary.newFolder("cache"))
        transaction.restore("first".byteInputStream(), base, "layout")
        transaction.restore("second".byteInputStream(), File(base, "../files"), "layout")
        transaction.restore("added".byteInputStream(), base, "new-file")
        transaction.rollback()
        assertEquals("original", original.readText())
        assertFalse(File(base, "new-file").exists())
    }

    @Test fun interruptedEntryWritePreservesBothStorageRoots() {
        val first = temporary.newFolder("credential")
        val second = temporary.newFolder("device")
        File(first, "layout").writeText("first original")
        File(second, "layout").writeText("second original")
        val transaction = BackupFileTransaction(temporary.newFolder("cache"))
        transaction.restore("replacement".byteInputStream(), first, "layout")
        assertFailsWith<IOException> {
            transaction.restore(object : InputStream() {
                override fun read(): Int = throw IOException("Controlled stream failure")
            }, second, "layout")
        }
        transaction.rollback()
        assertEquals("first original", File(first, "layout").readText())
        assertEquals("second original", File(second, "layout").readText())
    }

    @Test fun archiveEntriesCannotEscapeTheirDestinationDirectory() {
        val base = temporary.newFolder("files")
        val transaction = BackupFileTransaction(temporary.newFolder("cache"))
        assertFalse(transaction.restore("outside".byteInputStream(), base, "../escaped"))
        transaction.commit()
        assertFalse(File(base.parentFile, "escaped").exists())
    }
}
