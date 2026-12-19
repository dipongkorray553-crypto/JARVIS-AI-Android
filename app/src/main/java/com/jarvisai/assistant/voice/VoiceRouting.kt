package com.jarvisai.assistant.voice

/**
 * Pure Kotlin voice-routing model. No Android classes here so the decision logic can be
 * unit-tested on the JVM without a device or Robolectric.
 */
enum class VoiceEnginePreference(val id: String, val label: String) {
    SYSTEM_TTS("system", "Android system TTS (offline-capable)"),
    ONLINE_TTS("online", "Online TTS fallback"),
    ELEVENLABS_PREMIUM("elevenlabs", "ElevenLabs premium voice");

    companion object {
        fun fromId(id: String?): VoiceEnginePreference =
            entries.firstOrNull { it.id == id } ?: SYSTEM_TTS
    }
}

enum class VoiceDelivery(val label: String) {
    OFFLINE("Offline (on-device voice)"),
    ONLINE("Online (network voice / cloud)"),
    PREMIUM("Online (ElevenLabs premium)"),
    NONE("Unavailable")
}

/** Snapshot of what the installed Android TextToSpeech engine can actually do. */
data class TtsCapability(
    val languageCode: String,
    val languageAvailable: Boolean = false,
    val offlineVoiceAvailable: Boolean = false,
    val onlineVoiceAvailable: Boolean = false,
    val voiceName: String? = null,
    val engineLabel: String = "Android TextToSpeech",
    val note: String = ""
)

/** The route chosen for one utterance, including an honest offline/online label. */
data class VoiceRoute(
    val delivery: VoiceDelivery,
    val reason: String,
    val useLanguageCode: String,
    val usedFallback: Boolean = false
)

/** UI/dashboard snapshot of the currently selected voice chain. */
data class VoiceStatusSnapshot(
    val preference: VoiceEnginePreference = VoiceEnginePreference.SYSTEM_TTS,
    val delivery: VoiceDelivery = VoiceDelivery.NONE,
    val languageCode: String = "en-US",
    val engineLabel: String = "Android TextToSpeech",
    val voiceName: String = "",
    val note: String = "Voice status not checked yet.",
    val bengaliVoiceInstalled: Boolean = false,
    val bengaliOfflineVoiceInstalled: Boolean = false,
    val availableVoices: List<String> = emptyList(),
    val networkAvailable: Boolean = false,
    val lastUpdatedMillis: Long = 0L,
    val sttOfflineGuaranteed: Boolean = false,
    val sttSummary: String = "",
    val ttsOfflineFallbackHint: String = ""
)

object VoiceRouting {

    /**
     * Google/Translate-style short language tags used by the default online TTS endpoint.
     * Bengali is intentionally mapped to the Bangladesh locale first (bn-BD priority).
     */
    fun shortLanguageCode(languageCode: String): String = when {
        languageCode.startsWith("bn", ignoreCase = true) -> "bn"
        languageCode.startsWith("hi", ignoreCase = true) -> "hi"
        languageCode.startsWith("en", ignoreCase = true) -> "en"
        else -> languageCode.take(2).ifBlank { "en" }
    }

    const val DEFAULT_ONLINE_ENDPOINT =
        "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl={lang}&q={text}"

    /**
     * Decides which engine will speak. The caller must pass the *measured* capability of the
     * installed TTS engine; we never advertise offline support unless a non-network voice was
     * actually found for the locale.
     */
    fun choose(
        preference: VoiceEnginePreference,
        languageCode: String,
        capability: TtsCapability,
        hasElevenLabsKey: Boolean,
        networkAvailable: Boolean,
        elevenLabsEnabled: Boolean = true,
        hasOnlineEndpoint: Boolean = true,
        englishCapability: TtsCapability? = null
    ): VoiceRoute {
        val onlineUsable = networkAvailable && hasOnlineEndpoint
        val premiumUsable = preference == VoiceEnginePreference.ELEVENLABS_PREMIUM &&
            elevenLabsEnabled && hasElevenLabsKey

        if (premiumUsable) {
            return VoiceRoute(
                delivery = VoiceDelivery.PREMIUM,
                reason = "ElevenLabs premium voice selected",
                useLanguageCode = languageCode
            )
        }

        if (preference == VoiceEnginePreference.SYSTEM_TTS && capability.languageAvailable &&
            (capability.offlineVoiceAvailable || onlineUsable)
        ) {
            return VoiceRoute(
                delivery = if (capability.offlineVoiceAvailable) VoiceDelivery.OFFLINE else VoiceDelivery.ONLINE,
                reason = when {
                    capability.offlineVoiceAvailable ->
                        "Installed on-device voice found for $languageCode"
                    else ->
                        "Android engine supports $languageCode but only through a network voice"
                },
                useLanguageCode = languageCode,
                usedFallback = false
            )
        }

        if (preference == VoiceEnginePreference.ELEVENLABS_PREMIUM && capability.languageAvailable &&
            (capability.offlineVoiceAvailable || onlineUsable)
        ) {
            return VoiceRoute(
                delivery = if (capability.offlineVoiceAvailable) VoiceDelivery.OFFLINE else VoiceDelivery.ONLINE,
                reason = when {
                    !elevenLabsEnabled -> "ElevenLabs synthesis disabled; using installed Android voice"
                    !hasElevenLabsKey -> "ElevenLabs key unavailable; using installed Android voice"
                    capability.offlineVoiceAvailable -> "Installed on-device voice found for $languageCode"
                    else -> "Android engine supports $languageCode but only through a network voice"
                },
                useLanguageCode = languageCode,
                usedFallback = true
            )
        }

        if (preference == VoiceEnginePreference.ONLINE_TTS && onlineUsable) {
            return VoiceRoute(
                delivery = VoiceDelivery.ONLINE,
                reason = "Online TTS engine selected",
                useLanguageCode = languageCode
            )
        }

        // Graceful degradation for ElevenLabs key failure, network failure or missing voice data.
        if (onlineUsable) {
            return VoiceRoute(
                delivery = VoiceDelivery.ONLINE,
                reason = when {
                    preference == VoiceEnginePreference.ELEVENLABS_PREMIUM -> "ElevenLabs unavailable; online TTS fallback"
                    preference == VoiceEnginePreference.SYSTEM_TTS -> "Requested voice unavailable; online TTS fallback"
                    else -> "Online TTS failed; retrying as fallback route"
                },
                useLanguageCode = languageCode,
                usedFallback = true
            )
        }

        if (capability.languageAvailable && capability.offlineVoiceAvailable) {
            return VoiceRoute(
                delivery = VoiceDelivery.OFFLINE,
                reason = "Network unavailable; using installed on-device Android voice",
                useLanguageCode = languageCode,
                usedFallback = true
            )
        }

        val fallback = englishCapability
        return if (fallback?.languageAvailable == true && fallback.offlineVoiceAvailable) {
            VoiceRoute(
                delivery = VoiceDelivery.OFFLINE,
                reason = "No usable voice for $languageCode; falling back to on-device English TTS",
                useLanguageCode = "en-US",
                usedFallback = true
            )
        } else {
            VoiceRoute(
                delivery = VoiceDelivery.NONE,
                reason = "No usable voice engine for $languageCode and no network fallback",
                useLanguageCode = languageCode,
                usedFallback = true
            )
        }
    }
}
