// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import android.os.Build
import java.io.File

internal object WhisperNative {
    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        if (Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" && supportsFp16Dotprod()) {
            try {
                System.loadLibrary("jni_whisper_v8fp16")
                loaded = true
                return
            } catch (_: Throwable) {
                // fall back to baseline library
            }
        }
        System.loadLibrary("jni_whisper")
        loaded = true
    }

    private fun supportsFp16Dotprod(): Boolean {
        return try {
            val cpuInfo = File("/proc/cpuinfo")
            if (!cpuInfo.canRead()) return false
            cpuInfo.readLines().any { line ->
                val trimmed = line.trim()
                if (!trimmed.startsWith("Features")) return@any false
                val features = trimmed.substringAfter(':').trim().split(Regex("\\s+"))
                features.contains("fphp") && features.contains("asimdhp") && features.contains("asimddp")
            }
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    external fun nativeInitContext(modelPath: String): Long

    @JvmStatic
    external fun nativeFreeContext(handlePtr: Long)

    @JvmStatic
    external fun nativeRequestAbort(handlePtr: Long)

    @JvmStatic
    external fun nativeTranscribe(
        handlePtr: Long,
        samples: FloatArray,
        sampleCount: Int,
        language: String,
        threads: Int
    ): String

    fun optimalThreadCount(): Int {
        var result = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        try {
            val cpuDir = File("/sys/devices/system/cpu")
            val maxFreqFiles = cpuDir.listFiles { file -> file.name.matches(Regex("cpu\\d+")) }
                ?.map { File(it, "cpufreq/cpuinfo_max_freq") }
                ?.filter { it.canRead() }
                ?: emptyList()
            val freqs = maxFreqFiles.mapNotNull { file ->
                try {
                    file.readText().trim().toLongOrNull()
                } catch (_: Throwable) {
                    null
                }
            }
            if (freqs.isNotEmpty()) {
                val maxFreq = freqs.maxOrNull() ?: 0L
                if (maxFreq > 0L) {
                    val threshold = maxFreq * 9L / 10L
                    val fastCores = freqs.count { it >= threshold }
                    result = fastCores.coerceIn(2, 4)
                }
            }
        } catch (_: Throwable) {
            // keep fallback
        }
        return result
    }
}
