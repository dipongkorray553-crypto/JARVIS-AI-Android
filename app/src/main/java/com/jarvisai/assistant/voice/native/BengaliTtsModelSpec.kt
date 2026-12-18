package com.jarvisai.assistant.voice.native

/**
 * Real, verified description of the on-device Bengali TTS model pack.
 *
 * Source: https://huggingface.co/Maximilian228/Geode-TTS-Indic (model card checked).
 * The acoustic model runs on sherpa-onnx's Matcha runtime; the vocoder is Vocos.
 *
 * No SHA-256 values are hardcoded here because the publisher does not ship a
 * checksum manifest: the downloader refuses to install a file unless the
 * caller supplies the expected hash (from the official release or a locally
 * computed `sha256sum`). Inventing hashes would make verification meaningless.
 */
data class BengaliTtsModelSpec(
    val id: String,
    val repoId: String,
    val baseUrl: String,
    val languageFolder: String,
    val speakerId: Int,
    val speakerLabel: String,
    val files: List<ModelFile>,
    val acousticLicense: String,
    val vocoderLicense: String,
    val runtime: String,
    val notes: List<String>
) {
    data class ModelFile(
        val path: String,
        val approxBytes: Long,
        val required: Boolean,
        val purpose: String
    )

    /** Files needed for the smallest working Bengali female voice. */
    fun requiredPaths(): List<String> = files.filter { it.required }.map { it.path }

    /** Files used when the int8 vocoder is preferred on low-end devices. */
    fun optionalPaths(): List<String> = files.filter { !it.required }.map { it.path }

    companion object {
        const val GEODE_BENGALI_ID = "geode-indic-bn-female"

        /** Verified from the model card: bn/ has one female (sid 0) and one male (sid 1) voice. */
        val GEODE_BENGALI_FEMALE = BengaliTtsModelSpec(
            id = GEODE_BENGALI_ID,
            repoId = "Maximilian228/Geode-TTS-Indic",
            baseUrl = "https://huggingface.co/Maximilian228/Geode-TTS-Indic/resolve/main/",
            languageFolder = "bn",
            speakerId = 0,
            speakerLabel = "female",
            files = listOf(
                ModelFile("bn/model.onnx", 36L * 1024 * 1024, true, "Matcha acoustic model (fp32, text encoder + 4-step flow decoder)"),
                ModelFile("bn/tokens.txt", 0L, true, "Character tokens (blank 0 interspersed); size not published"),
                ModelFile("vocos.onnx", 54L * 1024 * 1024, true, "Vocos 24 kHz vocoder (fp32)"),
                ModelFile("vocos.int8.onnx", 15L * 1024 * 1024, false, "Optional int8 vocoder (less natural, lower memory)")
            ),
            acousticLicense = "CC-BY-4.0 (Sulabh Katiyar, Rasa dataset © AI4Bharat)",
            vocoderLicense = "MIT (charactr/vocos-mel-24khz)",
            runtime = "sherpa-onnx >= 2.0.1 Matcha runtime (Kotlin/JNI, arm64-v8a)",
            notes = listOf(
                "Text front-end: pass characters via GenerationConfig.tokens after NFC normalization and number spelling (indic_tiny_tts textnorm, MIT). No G2P, no eSpeak.",
                "Round-trip CER on 30 FLEURS sentences (model card): Bengali 3.1 (recordings 3.5).",
                "The publisher does not provide SHA-256 checksums; compute them once with sha256sum and pin them."
            )
        )
    }
}
