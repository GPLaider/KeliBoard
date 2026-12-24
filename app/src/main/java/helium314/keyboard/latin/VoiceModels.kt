// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

internal data class VoicePack(
    val id: String,
    val title: String,
    val engine: Engine,
    val bytes: Long,
    val sha: String,
    val language: Int,
    val license: String,
    val custom: Boolean = false
) {
    val fileName get() = "$id.bin"
    val url get() = if (custom) "" else "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$fileName"
    fun modelFile(ctx: Context): File = File(
        if (custom) VoiceModels.customDir(ctx) else VoiceModels.curatedDir(ctx),
        fileName
    )
    fun installed(ctx: Context) = modelFile(ctx).isFile
}

internal object VoiceModels {
    const val KEY = "local_voice_pack"
    const val KEY_AUTO_LANG = "local_voice_auto_lang"
    internal const val GGML_FILE_MAGIC_LE = 0x67676d6c
    private const val MAX_CUSTOM_BYTES = 4_294_967_296L
    private const val DEFAULT_MIN_CUSTOM_BYTES = 1_048_576L
    private val lock = Mutex()

    fun curatedDir(ctx: Context) = File(ctx.noBackupFilesDir, "voice-models")
    fun customDir(ctx: Context) = File(ctx.noBackupFilesDir, "voice-models/custom")

    fun isValidWhisperHeader(header: ByteArray, length: Int = header.size): Boolean {
        if (length < 4 || header.size < 4) return false
        val magic = (header[0].toInt() and 0xff) or
            ((header[1].toInt() and 0xff) shl 8) or
            ((header[2].toInt() and 0xff) shl 16) or
            ((header[3].toInt() and 0xff) shl 24)
        return magic == GGML_FILE_MAGIC_LE
    }

    fun customPacks(ctx: Context): List<VoicePack> {
        val files = customDir(ctx).listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && it.name.endsWith(".bin") && !it.name.startsWith(".") }
            .sortedBy { it.name }
            .map { file ->
                val id = file.nameWithoutExtension
                VoicePack(
                    id = id,
                    title = displayNameFromId(id),
                    engine = Engine.WHISPER,
                    bytes = file.length(),
                    sha = "",
                    language = R.string.voice_custom_label,
                    license = "Custom",
                    custom = true
                )
            }
    }

    fun allInstalled(ctx: Context): List<VoicePack> =
        packs.filter { it.installed(ctx) } + customPacks(ctx)

    fun current(ctx: Context): VoicePack? {
        val id = ctx.prefs().getString(KEY, null) ?: return null
        return packs.find { it.id == id } ?: customPacks(ctx).find { it.id == id }
    }

    fun ready(ctx: Context) = current(ctx)?.installed(ctx) == true

    private fun displayNameFromId(id: String): String =
        id.removePrefix("custom-").split('-', '_', '.')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { token ->
                token.replaceFirstChar { c ->
                    if (c.isLowerCase()) c.titlecase(Locale.ROOT) else c.toString()
                }
            }
            .ifBlank { id }

    private fun readHeader(file: File): ByteArray =
        file.inputStream().use { input ->
            val header = ByteArray(4)
            var read = 0
            while (read < 4) {
                val n = input.read(header, read, 4 - read)
                if (n < 0) break
                read += n
            }
            if (read == 4) header else header.copyOf(read)
        }

    internal fun verifyHeader(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        return isValidWhisperHeader(readHeader(file))
    }

    suspend fun install(context: Context, uri: Uri, pack: VoicePack, progress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val dir = curatedDir(context)
                if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) throw IOException()
                val target = pack.modelFile(context)
                val stage = File(dir, ".staging-${pack.id}-${System.nanoTime()}")
                try {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { verify(it, stage, pack, progress) }
                    ensureActive()
                    if (!verifyHeader(stage)) throw IOException("Not a whisper.cpp GGML model")
                    if (target.exists() && !target.delete()) throw IOException()
                    if (!stage.renameTo(target)) throw IOException()
                    progress(100)
                } finally {
                    if (stage.exists()) stage.delete()
                }
            }
        }

    internal suspend fun verify(input: InputStream, file: File, pack: VoicePack, progress: (Int) -> Unit) {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var size = 0L
        file.outputStream().use { out ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                size += n
                if (size > pack.bytes) throw IOException("Unexpected model size")
                hash.update(buffer, 0, n)
                out.write(buffer, 0, n)
                if (pack.bytes > 0) progress((size * 100 / pack.bytes).toInt().coerceIn(0, 99))
            }
        }
        if (size != pack.bytes || hash.digest().joinToString("") { "%02x".format(it) } != pack.sha)
            throw IOException("Unrecognized package")
    }

    private fun sanitizeCustomName(rawName: String?): String {
        val base = (rawName ?: "model").trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("(?i)\\.(bin|gguf)$"), "")
            .replace(Regex("(?i)^custom[-_]"), "")
        val clean = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("\\.+"), ".")
            .trim('.', '_', '-')
            .take(48)
            .ifBlank { "model" }
        return clean
    }

    suspend fun installCustom(
        context: Context,
        uri: Uri,
        displayName: String?,
        expectedBytes: Long? = null,
        progress: (Int) -> Unit
    ): VoicePack =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val dir = customDir(context)
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                val file = input.use {
                    installCustomFromStream(it, dir, displayName, DEFAULT_MIN_CUSTOM_BYTES, expectedBytes, progress)
                }
                val id = file.nameWithoutExtension
                VoicePack(
                    id = id,
                    title = displayNameFromId(id),
                    engine = Engine.WHISPER,
                    bytes = file.length(),
                    sha = "",
                    language = R.string.voice_custom_label,
                    license = "Custom",
                    custom = true
                )
            }
        }

    internal suspend fun installCustomFromStream(
        input: InputStream,
        targetDir: File,
        rawName: String?,
        minBytes: Long = DEFAULT_MIN_CUSTOM_BYTES,
        expectedBytes: Long? = null,
        progress: (Int) -> Unit
    ): File {
        val denom = expectedBytes?.takeIf { it > 0L } ?: MAX_CUSTOM_BYTES
        if (!targetDir.exists() && !targetDir.mkdirs() && !targetDir.isDirectory) throw IOException()
        val base = sanitizeCustomName(rawName)
        var index = 1
        var target: File
        while (true) {
            val name = if (index == 1) "custom-$base.bin" else "custom-$base-$index.bin"
            target = File(targetDir, name)
            if (!target.exists()) break
            index++
        }
        val stage = File(targetDir, ".staging-${System.nanoTime()}")
        try {
            var size = 0L
            var headerFill = 0
            var headerVerified = false
            val header = ByteArray(4)
            stage.outputStream().use { out ->
                val buffer = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    var offset = 0
                    if (!headerVerified) {
                        val need = minOf(4 - headerFill, n)
                        buffer.copyInto(header, headerFill, 0, need)
                        headerFill += need
                        offset = need
                        if (headerFill == 4) {
                            if (!isValidWhisperHeader(header, 4))
                                throw IOException("Not a valid whisper.cpp GGML model file.")
                            headerVerified = true
                            out.write(header, 0, 4)
                            size += 4
                        }
                    }
                    val remaining = n - offset
                    if (remaining > 0) {
                        size += remaining
                        if (size > MAX_CUSTOM_BYTES) throw IOException("Model file too large")
                        out.write(buffer, offset, remaining)
                    }
                    progress((size * 100 / denom).toInt().coerceIn(0, 99))
                }
            }
            if (!headerVerified || size < minBytes) throw IOException("Invalid model file")
            currentCoroutineContext().ensureActive()
            if (!stage.renameTo(target)) throw IOException()
            progress(100)
            return target
        } finally {
            if (stage.exists()) stage.delete()
        }
    }

    suspend fun remove(ctx: Context, pack: VoicePack) = withContext(Dispatchers.IO) {
        lock.withLock {
            WhisperEngineCache.evictIfMatches(pack.modelFile(ctx))
            if (current(ctx) == pack) ctx.prefs().edit().remove(KEY).apply()
            val file = pack.modelFile(ctx)
            if (file.exists()) {
                val old = File(file.parentFile, ".discard-" + System.nanoTime())
                if (file.renameTo(old)) old.delete() else file.delete()
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun listen(
        context: Context,
        languageTag: String,
        stopping: () -> Boolean,
        onEngineReady: ((SpeechEngine) -> Unit)? = null,
        level: (Float) -> Unit,
        preview: suspend (String?) -> Unit
    ): String = lock.withLock {
        val pack = requireNotNull(current(context))
        require(pack.installed(context))
        SpeechDecoder(pack.modelFile(context)).use { engine ->
            onEngineReady?.invoke(engine)
            currentCoroutineContext().ensureActive()
            if (stopping()) return@withLock ""
            val rate = 16000
            val channel = AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.ENCODING_PCM_16BIT
            val min = AudioRecord.getMinBufferSize(rate, channel, format)
            check(min > 0)
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, channel,
                format, maxOf(min, 32768))
            var audible = false
            try {
                currentCoroutineContext().ensureActive()
                mic.startRecording()
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                preview("")
                val buffer = ShortArray(1600)
                var count = 0
                while (!stopping() && !engine.ended && count < rate * engine.limit) {
                    currentCoroutineContext().ensureActive()
                    val n = mic.read(buffer, 0, buffer.size)
                    check(n > 0)
                    count += n
                    var peak = 0
                    val samples = FloatArray(n) {
                        peak = maxOf(peak, kotlin.math.abs(buffer[it].toInt()))
                        buffer[it] / 32768f
                    }
                    if (peak > 120) audible = true
                    level(peak / 6500f)
                    val partial = engine.accept(samples)
                    if (partial.isNotBlank()) preview(partial)
                }
            } finally {
                mic.release()
            }
            currentCoroutineContext().ensureActive()
            preview(null)
            val language = whisperLanguage(languageTag, context.prefs().getBoolean(KEY_AUTO_LANG, false))
            if (audible) engine.finish(language) else ""
        }
    }
}
