// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import com.k2fsa.sherpa.onnx.*
import java.io.File

internal enum class Engine { STREAM, ZIPFORMER, WHISPER, SENSE, MOONSHINE, QWEN }

internal class SpeechDecoder(private val model: VoicePack, private val root: File) : AutoCloseable {
    private fun path(name: String) = File(root, name).absolutePath
    private val tokens = path("tokens.txt")
    private val encoder = path("encoder-epoch-99-avg-1.int8.onnx")
    private val decoder = path("decoder-epoch-99-avg-1.onnx")
    private val joiner = path("joiner-epoch-99-avg-1.int8.onnx")

    private val online = if (model.engine == Engine.STREAM) OnlineRecognizer(
        config = OnlineRecognizerConfig(modelConfig = OnlineModelConfig(
            transducer = OnlineTransducerModelConfig(encoder, decoder, joiner),
            tokens = tokens, modelType = "zipformer", numThreads = 2
        ))
    ) else null
    private val live = try { online?.createStream() } catch (e: Throwable) {
        online?.release()
        throw e
    }
    private val offline = if (online == null)
        OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = offlineConfig())) else null

    private fun offlineConfig(): OfflineModelConfig {
        val config = OfflineModelConfig(tokens = tokens, numThreads = 2)
        when (model.engine) {
            Engine.ZIPFORMER -> {
                config.transducer = OfflineTransducerModelConfig(encoder, decoder, joiner)
                config.modelType = "transducer"
            }
            Engine.WHISPER -> {
                val size = model.id.substringAfter("whisper-")
                config.whisper = OfflineWhisperModelConfig(
                    encoder = path("$size-encoder.int8.onnx"),
                    decoder = path("$size-decoder.int8.onnx"), language = "", task = "transcribe")
                config.tokens = path("$size-tokens.txt")
                config.modelType = "whisper"
            }
            Engine.SENSE -> config.senseVoice = OfflineSenseVoiceModelConfig(
                model = path("model.int8.onnx"), language = "auto")
            Engine.MOONSHINE -> config.moonshine = OfflineMoonshineModelConfig(
                encoder = path("encoder_model.ort"), mergedDecoder = path("decoder_model_merged.ort"))
            Engine.QWEN -> {
                config.tokens = ""
                config.qwen3Asr = OfflineQwen3AsrModelConfig(
                    convFrontend = path("conv_frontend.onnx"), encoder = path("encoder.int8.onnx"),
                    decoder = path("decoder.int8.onnx"), tokenizer = path("tokenizer"))
            }
            Engine.STREAM -> error("Use the streaming recognizer")
        }
        return config
    }

    val limit = if (online == null) 28 else 60
    private val audio = FloatArray(if (offline != null) limit * 16000 else 0)
    private var used = 0
    var ended = false
        private set

    fun accept(samples: FloatArray): String {
        if (online != null && live != null) {
            live.acceptWaveform(samples, 16000)
            while (online.isReady(live)) online.decode(live)
            val text = online.getResult(live).text
            ended = text.isNotBlank() && online.isEndpoint(live)
            return text
        }
        val count = minOf(audio.size - used, samples.size)
        samples.copyInto(audio, used, 0, count)
        used += count
        return ""
    }

    fun finish(): String {
        if (online != null && live != null) {
            live.acceptWaveform(FloatArray(8000), 16000)
            live.inputFinished()
            while (online.isReady(live)) online.decode(live)
            return online.getResult(live).text.trim()
        }
        if (used < 1600) return ""
        val engine = requireNotNull(offline)
        val stream = engine.createStream()
        try {
            stream.acceptWaveform(audio.copyOf(used), 16000)
            engine.decode(stream)
            return engine.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() {
        audio.fill(0f)
        live?.release()
        online?.release()
        offline?.release()
    }
}
