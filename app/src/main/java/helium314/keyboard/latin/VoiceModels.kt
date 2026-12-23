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
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal data class VoicePack(
    val id: String, val title: String, val engine: Engine, val bytes: Long, val sha: String,
    val language: Int, val license: String
) {
    val folder get() = "sherpa-onnx-$id"
    val url get() = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$folder.tar.bz2"
    val files: Set<String> get() = when (engine) {
        Engine.STREAM, Engine.ZIPFORMER -> setOf("encoder-epoch-99-avg-1.int8.onnx",
            "decoder-epoch-99-avg-1.onnx", "joiner-epoch-99-avg-1.int8.onnx", "tokens.txt")
        Engine.WHISPER -> id.substringAfter("whisper-").let {
            setOf("$it-encoder.int8.onnx", "$it-decoder.int8.onnx", "$it-tokens.txt")
        }
        Engine.SENSE -> setOf("model.int8.onnx", "tokens.txt")
        Engine.MOONSHINE -> setOf("encoder_model.ort", "decoder_model_merged.ort", "tokens.txt")
        Engine.QWEN -> setOf("conv_frontend.onnx", "encoder.int8.onnx", "decoder.int8.onnx",
            "tokenizer/vocab.json", "tokenizer/merges.txt", "tokenizer/tokenizer_config.json")
    }
    fun directory(ctx: Context) = File(ctx.noBackupFilesDir, folder)
    fun installed(ctx: Context) = directory(ctx).isDirectory
}

internal object VoiceModels {
    const val KEY = "local_voice_pack"
    private val lock = Mutex()
    fun current(ctx: Context) = packs.find { it.id == ctx.prefs().getString(KEY, null) }
    fun ready(ctx: Context) = current(ctx)?.installed(ctx) == true

    suspend fun install(context: Context, uri: Uri, pack: VoicePack, progress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val target = pack.directory(context)
                if (target.exists()) return@withLock
                val zip = File.createTempFile("voice", ".bz2", context.cacheDir)
                val stage = File(context.noBackupFilesDir, zip.name)
                try {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { verify(it, zip, pack, progress) }
                    if (!stage.mkdir()) throw IOException()
                    unpack(zip, stage, pack, progress)
                    ensureActive()
                    if (!stage.renameTo(target)) throw IOException()
                } finally {
                    zip.delete()
                    stage.deleteRecursively()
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
                if (size > pack.bytes) throw IOException("Unexpected archive size")
                hash.update(buffer, 0, n)
                out.write(buffer, 0, n)
                progress((size * 25 / pack.bytes).toInt())
            }
        }
        if (size != pack.bytes || hash.digest().joinToString("") { "%02x".format(it) } != pack.sha)
            throw IOException("Unrecognized package")
    }

    // Only process a byte-for-byte verified archive. Never extract arbitrary names or links.
    internal suspend fun unpack(file: File, stage: File, pack: VoicePack, progress: (Int) -> Unit) {
        val remaining = pack.files.toMutableSet()
        file.inputStream().buffered(131072).use { raw ->
            val bz = BZip2CompressorInputStream(raw)
            TarArchiveInputStream(bz).use { tar ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (remaining.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    val entry = tar.nextEntry ?: throw IOException("Missing model components")
                    val name = entry.name.removePrefix("./").removePrefix(pack.folder + "/")
                    if (!entry.isFile || entry.isSymbolicLink || entry.isLink || !remaining.remove(name)) continue
                    val dest = File(stage, name)
                    dest.parentFile?.mkdirs()
                    dest.outputStream().buffered().use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = tar.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > 1500000000L) throw IOException()
                            out.write(buffer, 0, n)
                            progress(25 + (74 * bz.compressedCount / pack.bytes).toInt())
                        }
                    }
                }
            }
        }
    }

    suspend fun remove(ctx: Context, pack: VoicePack) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (current(ctx) == pack) ctx.prefs().edit().remove(KEY).apply()
            val dir = pack.directory(ctx)
            val old = File(ctx.noBackupFilesDir, "discard-" + System.nanoTime())
            dir.renameTo(old) && old.deleteRecursively()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun listen(context: Context, stopping: () -> Boolean, level: (Float) -> Unit, preview: suspend (String?) -> Unit): String =
        lock.withLock {
            val pack = requireNotNull(current(context))
            require(pack.installed(context))
            SpeechDecoder(pack, pack.directory(context)).use { engine ->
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
                if (audible) engine.finish() else ""
            }
        }
}
