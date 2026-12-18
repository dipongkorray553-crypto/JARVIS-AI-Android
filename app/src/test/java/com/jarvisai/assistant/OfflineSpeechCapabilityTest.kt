package com.jarvisai.assistant

import com.jarvisai.assistant.voice.OfflineSpeechCapability
import com.jarvisai.assistant.voice.TtsCapability
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSpeechCapabilityTest {

    @Test
    fun measuredOfflineTtsVoiceIsReportedAndOfflineSttIsNeverGuaranteed() {
        val measured = TtsCapability(
            languageCode = "bn-BD",
            languageAvailable = true,
            offlineVoiceAvailable = true,
            voiceName = "bn-BD-local"
        )
        val status = OfflineSpeechCapability.assess("bn-BD", measured)
        assertTrue(status.ttsOfflineAvailable)
        assertFalse(status.sttOfflineGuaranteed)
        assertTrue(status.sttSummary.contains("not available", ignoreCase = true))
        assertTrue(status.sttSummary.contains("may use the network", ignoreCase = true))
        assertTrue(status.fallbackHint.contains("offline replies", ignoreCase = true))
    }

    @Test
    fun networkOnlyTtsFallsBackHonestlyWithoutClaimingOfflineOutput() {
        val networkOnly = TtsCapability(
            languageCode = "hi-IN",
            languageAvailable = true,
            onlineVoiceAvailable = true
        )
        val status = OfflineSpeechCapability.assess("hi-IN", networkOnly)
        assertFalse(status.ttsOfflineAvailable)
        assertFalse(status.sttOfflineGuaranteed)
        assertTrue(status.fallbackHint.contains("network TTS", ignoreCase = true))
    }

    @Test
    fun missingVoiceDataAndMissingRecognizerAreDescribed() {
        val missingVoice = OfflineSpeechCapability.assess("en-US", TtsCapability("en-US"))
        assertFalse(missingVoice.ttsOfflineAvailable)
        assertTrue(missingVoice.fallbackHint.contains("No English TTS voice data", ignoreCase = true))

        val noRecognizer = OfflineSpeechCapability.assess(
            "bn-BD",
            TtsCapability("bn-BD", languageAvailable = true, offlineVoiceAvailable = true),
            recognitionServiceInstalled = false
        )
        assertTrue(noRecognizer.sttSummary.contains("No speech recognition service", ignoreCase = true))
    }
}
