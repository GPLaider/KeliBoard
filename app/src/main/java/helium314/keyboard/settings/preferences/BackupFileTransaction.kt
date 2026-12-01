// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.util.AtomicFile
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Preserve only files actually replaced, including when two Android storage roots alias. */
internal class BackupFileTransaction(cacheDir: File) {
    private val snapshots = File(cacheDir, "restore-${UUID.randomUUID()}")
    private val originals = linkedMapOf<File, File?>()

    fun restore(input: InputStream, baseDir: File, entryName: String): Boolean {
        val base = baseDir.canonicalFile
        val target = File(baseDir, entryName).canonicalFile
        if (!target.path.startsWith(base.path + File.separator)) return false
        if (target !in originals) {
            if (target.exists()) {
                check(target.isFile) { "Backup target is not a file" }
                check(snapshots.isDirectory || snapshots.mkdirs()) { "Could not prepare restore snapshots" }
                val snapshot = File(snapshots, originals.size.toString())
                target.copyTo(snapshot)
                originals[target] = snapshot
            } else originals[target] = null
        }
        writeAtomically(target, input)
        return true
    }

    fun commit() {
        originals.clear()
        snapshots.deleteRecursively()
    }

    fun rollback() {
        var failure: Exception? = null
        originals.entries.toList().asReversed().forEach { (target, snapshot) ->
            try {
                if (snapshot == null) {
                    check(!target.exists() || target.delete()) { "Could not remove restored file" }
                } else snapshot.inputStream().use { writeAtomically(target, it) }
            } catch (error: Exception) {
                if (failure == null) failure = error else failure!!.addSuppressed(error)
            }
        }
        if (failure != null) throw failure!! // Retain snapshots if rollback needs recovery.
        commit()
    }

    private fun writeAtomically(target: File, input: InputStream) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val parent = checkNotNull(target.parentFile)
            check(parent.isDirectory || parent.mkdirs()) { "Could not prepare restore directory" }
            val staged = File.createTempFile("restore-", ".tmp", parent)
            try {
                FileOutputStream(staged).use { out -> input.copyTo(out); out.fd.sync() }
                Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { staged.delete() }
            return
        }
        val file = AtomicFile(target)
        val out = file.startWrite()
        try {
            input.copyTo(out)
            file.finishWrite(out)
        } catch (error: Exception) {
            file.failWrite(out)
            throw error
        }
    }
}
