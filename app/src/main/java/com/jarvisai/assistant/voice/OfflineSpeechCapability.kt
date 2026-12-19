package com.jarvisai.assistant.voice

/**
 * Honest offline speech assessment. TTS offline status comes from the measured installed
 * Android TTS voices. Android SpeechRecognizer may use the network, so JARVIS never claims
 * guaranteed offline recognition without a bundled, tested offline STT runtime.
 */
data class OfflineSpeechStatus(
    val languageCode: String,
    val ttsOfflineAvailable: Boolean,
    val sttOfflineGuaranteed: Boolean = false,
    val sttSummary: String = "",
    val fallbackHint: String = ""
)

object OfflineSpeechCapability {
    fun assess(
        languageCode: String,
        capability: TtsCapability,
        recognitionServiceInstalled: Boolean = true
    ): OfflineSpeechStatus {
        val ttsOffline = capability.languageAvailable && capability.offlineVoiceAvailable
        val languageName = when {
            languageCode.startsWith("bn", ignoreCase = true) -> "Bangla"
            languageCode.startsWith("hi", ignoreCase = true) -> "Hindi"
            else -> "English"
        }
        val sttSummary = if (!recognitionServiceInstalled) {
            "No speech recognition service is installed, so offline or online speech input is unavailable."
        } else {
            "Guaranteed offline $languageName speech recognition is not available: Android SpeechRecognizer may use the network and no offline speech model is bundled. Without internet, input works only if the device recognizer supports offline speech for this language; otherwise an error is shown and typing remains available."
        }
        val fallbackHint = when {
            ttsOffline -> "Offline replies can still be spoken with the installed on-device $languageName voice."
            capability.languageAvailable -> "Only a network TTS voice is installed for $languageName; install on-device voice data for offline speech output."
            else -> "No $languageName TTS voice data is installed; install it in system TTS settings or use English/online fallback."
        }
        return OfflineSpeechStatus(
            languageCode = languageCode,
            ttsOfflineAvailable = ttsOffline,
            sttOfflineGuaranteed = false,
            sttSummary = sttSummary,
            fallbackHint = fallbackHint
        )
    }
}
