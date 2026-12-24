// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import java.io.File
import java.io.IOException
import java.util.Locale

internal enum class Engine { WHISPER }

internal interface SpeechEngine : AutoCloseable {
    val limit: Int
    val ended: Boolean
    fun accept(samples: FloatArray): String
    fun abort()
    fun finish(languageHint: String): String
}

internal object WhisperEngineCache {
    private const val EXPIRY_MS = 90_000L

    private data class Entry(
        val handlePtr: Long,
        val modelPath: String,
        val lastModified: Long,
        val length: Long,
        val lastUsedAtMs: Long
    )

    private var entry: Entry? = null

    @Synchronized
    fun acquire(modelFile: File): Long {
        WhisperNative.ensureLoaded()
        val now = System.currentTimeMillis()
        val path = modelFile.absolutePath
        val modified = modelFile.lastModified()
        val length = modelFile.length()
        val cached = entry
        if (cached != null && now - cached.lastUsedAtMs <= EXPIRY_MS &&
            cached.modelPath == path && cached.lastModified == modified && cached.length == length) {
            entry = cached.copy(lastUsedAtMs = now)
            return cached.handlePtr
        }
        if (cached != null) {
            entry = null
            free(cached.handlePtr)
        }
        val handle = WhisperNative.nativeInitContext(path)
        if (handle == 0L) throw IOException("Failed to load Whisper model")
        entry = Entry(handle, path, modified, length, now)
        return handle
    }

    @Synchronized
    fun requestAbort(handlePtr: Long) {
        if (handlePtr == 0L) return
        try {
            WhisperNative.nativeRequestAbort(handlePtr)
        } catch (_: Throwable) {
            // handle may already be gone
        }
    }

    @Synchronized
    fun clear() {
        val cached = entry ?: return
        entry = null
        free(cached.handlePtr)
    }

    @Synchronized
    fun evictIfMatches(modelFile: File) {
        val cached = entry ?: return
        if (cached.modelPath == modelFile.absolutePath) {
            entry = null
            free(cached.handlePtr)
        }
    }

    private fun free(handlePtr: Long) {
        if (handlePtr == 0L) return
        try {
            WhisperNative.nativeFreeContext(handlePtr)
        } catch (_: Throwable) {
            // nothing else to release
        }
    }
}

internal class SpeechDecoder(private val modelFile: File) : SpeechEngine {
    override val limit = 30
    private val audio = FloatArray(limit * 16000)
    private var used = 0
    override var ended = false
        private set

    @Volatile
    private var activeHandle: Long = 0L

    @Volatile
    private var aborted = false

    init {
        activeHandle = WhisperEngineCache.acquire(modelFile)
    }

    override fun accept(samples: FloatArray): String {
        val count = minOf(audio.size - used, samples.size)
        if (count > 0) {
            samples.copyInto(audio, used, 0, count)
            used += count
        }
        return ""
    }

    override fun abort() {
        aborted = true
        val handle = activeHandle
        if (handle != 0L) WhisperEngineCache.requestAbort(handle)
    }

    override fun finish(languageHint: String): String {
        if (aborted || used < 1600) return ""
        val handle = activeHandle
        if (handle == 0L) return ""
        return WhisperNative.nativeTranscribe(
            handle,
            audio,
            used,
            languageHint,
            WhisperNative.optimalThreadCount()
        ).trim()
    }

    override fun close() {
        // The native handle is owned by WhisperEngineCache, not by this recording session.
        audio.fill(0f)
    }
}

internal fun whisperLanguage(rawTag: String, autoDetect: Boolean = false): String {
    if (autoDetect || rawTag.isBlank()) return "auto"
    val language = Locale.forLanguageTag(rawTag.replace('_', '-')).language.lowercase(Locale.ROOT)
    return if (language.isBlank() || language.length < 2) "auto" else language
}
