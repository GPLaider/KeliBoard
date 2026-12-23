// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

internal val packs = listOf(
    VoicePack("streaming-zipformer-korean-2024-06-16", "Zipformer Streaming", Engine.STREAM, 418218652L,
        "e346a5882a409650472be17326237e24df7bf409db6b4a8a52e1a61422bf2500", R.string.voice_stream, "Apache 2.0"),
    VoicePack("zipformer-korean-2024-06-24", "Zipformer", Engine.ZIPFORMER, 329740690L,
        "24bd409318f389cd2de0e295eb1acf91f4e8dfcc0d650490dd2a01f5b50d2c77", R.string.voice_ko, "Apache 2.0"),
    VoicePack("whisper-tiny", "Whisper Tiny", Engine.WHISPER, 116204861L,
        "c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1", R.string.voice_multi, "MIT"),
    VoicePack("whisper-base", "Whisper Base", Engine.WHISPER, 207557382L,
        "911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de", R.string.voice_multi, "MIT"),
    VoicePack("whisper-small", "Whisper Small", Engine.WHISPER, 639387718L,
        "486a46afbb7ba798507190ffe02fea2dd726049af212e774537efac6afb210a6", R.string.voice_multi, "MIT"),
    VoicePack("sense-voice-zh-en-ja-ko-yue-int8-2025-09-09", "SenseVoice Small", Engine.SENSE, 165783878L,
        "7305f7905bfcf77fa0b39388a313f3da35c68d971661a65475b56fb2162c8e63", R.string.voice_five, "FunASR Model License"),
    VoicePack("moonshine-tiny-ko-quantized-2026-02-27", "Moonshine Tiny", Engine.MOONSHINE, 49153415L,
        "d3b6c5390a7859c9ef20ff4f20b0766fcbad1dc06c0f509fe4840a3a302112dc", R.string.voice_nc, "Moonshine Community"),
    VoicePack("qwen3-asr-0.6B-int8-2026-03-25", "Qwen3-ASR 0.6B", Engine.QWEN, 878702423L,
        "393f8a14e2f5fb96746aaab342997a40641001fbd5bf9592a080a8329178ee96", R.string.voice_multi, "Apache 2.0"),
)
