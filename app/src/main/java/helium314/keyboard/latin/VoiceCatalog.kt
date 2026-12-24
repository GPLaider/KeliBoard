// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

internal val packs = listOf(
    VoicePack("ggml-tiny-q5_1", "Whisper Tiny (Q5_1)", Engine.WHISPER, 32152673L,
        "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7", R.string.voice_multi, "MIT"),
    VoicePack("ggml-base-q5_1", "Whisper Base (Q5_1)", Engine.WHISPER, 59707625L,
        "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898", R.string.voice_multi, "MIT"),
    VoicePack("ggml-small-q5_1", "Whisper Small (Q5_1)", Engine.WHISPER, 190085487L,
        "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb", R.string.voice_multi, "MIT"),
    VoicePack("ggml-large-v3-turbo-q5_0", "Whisper Large v3 Turbo (Q5_0)", Engine.WHISPER, 574041195L,
        "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2", R.string.voice_multi, "MIT"),
)
