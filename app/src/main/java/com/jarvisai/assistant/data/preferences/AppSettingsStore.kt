package com.jarvisai.assistant.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.voice.VoiceEnginePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

enum class AssistantLanguage(
    val code: String,
    val displayName: String,
    val nativeLabel: String
) {
    ENGLISH("en-US", "English", "English (US)"),
    BENGALI("bn-BD", "Bengali", "বাংলা (Bangladesh)"),
    HINDI("hi-IN", "Hindi", "हिन्दी (India)");

    companion object {
        /** bn-BD is the canonical Bengali locale; legacy/short tags map to it. */
        fun fromCode(code: String?): AssistantLanguage = when {
            code.isNullOrBlank() -> ENGLISH
            code.equals("bn-BD", ignoreCase = true) -> BENGALI
            code.startsWith("bn", ignoreCase = true) -> BENGALI
            code.startsWith("hi", ignoreCase = true) -> HINDI
            code.startsWith("en", ignoreCase = true) -> ENGLISH
            else -> ENGLISH
        }
    }
}

enum class AssistantAvatarMode {
    ORB,
    FEMALE,
    MALE;

    companion object {
        fun fromStored(value: String?): AssistantAvatarMode =
            entries.firstOrNull { it.name == value } ?: ORB
    }
}

data class JarvisSettings(
    val onboardingCompleted: Boolean = false,
    val activeProvider: AiProviderType = AiProviderType.OPENAI,
    val language: AssistantLanguage = AssistantLanguage.ENGLISH,
    val elevenLabsEnabled: Boolean = false,
    val voiceEngine: VoiceEnginePreference = VoiceEnginePreference.SYSTEM_TTS,
    val activeVoiceProfileId: String = "21m00Tcm4TlvDq8ikWAM",
    val systemVoiceName: String = "",
    val onlineTtsEndpoint: String = "",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val lowPowerMode: Boolean = false,
    val avatarMode: AssistantAvatarMode = AssistantAvatarMode.ORB,
    val initiativeLevel: String = "BALANCED",
    /** Encoded BrainStateSnapshot: JARVIS's own context, independent of any LLM provider. */
    val brainStateJson: String = "",
    val orbDoubleTapEnabled: Boolean = false,
    val orbLongPressEnabled: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val resumeAfterBoot: Boolean = false,
    val bootRecoveryPending: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val wakeWordPhrase: String = "Hey Jarvis",
    val professionalBengaliVoice: Boolean = false,
    val backgroundCommandMode: Boolean = false,
    val streamingEnabled: Boolean = true,
    /** Optional local neural (Mithi) TTS via the Termux loopback server. Off by default. */
    val localNeuralTtsEnabled: Boolean = false,
    val localNeuralVoice: String = "charvi",
    val localNeuralServerUrl: String = "http://127.0.0.1:3002",
    val memoryEnabled: Boolean = true,
    val memoryRetentionDays: Int = 0,
    val customSystemPrompt: String = ""
)

class AppSettingsStore(private val context: Context) {

    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val ELEVENLABS_ENABLED = booleanPreferencesKey("elevenlabs_enabled")
        val VOICE_ENGINE = stringPreferencesKey("voice_engine")
        val ACTIVE_VOICE_ID = stringPreferencesKey("active_voice_id")
        val SYSTEM_VOICE_NAME = stringPreferencesKey("system_voice_name")
        val ONLINE_TTS_ENDPOINT = stringPreferencesKey("online_tts_endpoint")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val LOW_POWER_MODE = booleanPreferencesKey("low_power_mode")
        val AVATAR_MODE = stringPreferencesKey("avatar_mode")
        val INITIATIVE_LEVEL = stringPreferencesKey("initiative_level")
        val BRAIN_STATE = stringPreferencesKey("brain_state")
        val ORB_DOUBLE_TAP = booleanPreferencesKey("orb_double_tap_enabled")
        val ORB_LONG_PRESS = booleanPreferencesKey("orb_long_press_enabled")
        val FLOATING_ORB_ENABLED = booleanPreferencesKey("floating_orb_enabled")
        val RESUME_AFTER_BOOT = booleanPreferencesKey("resume_after_boot")
        val BOOT_RECOVERY_PENDING = booleanPreferencesKey("boot_recovery_pending")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_WORD_PHRASE = stringPreferencesKey("wake_word_phrase")
        val PROFESSIONAL_BENGALI_VOICE = booleanPreferencesKey("professional_bengali_voice")
        val BACKGROUND_COMMAND_MODE = booleanPreferencesKey("background_command_mode")
        val STREAMING_ENABLED = booleanPreferencesKey("streaming_enabled")
        val LOCAL_NEURAL_TTS_ENABLED = booleanPreferencesKey("local_neural_tts_enabled")
        val LOCAL_NEURAL_VOICE = stringPreferencesKey("local_neural_voice")
        val LOCAL_NEURAL_SERVER_URL = stringPreferencesKey("local_neural_server_url")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val MEMORY_RETENTION_DAYS = intPreferencesKey("memory_retention_days")
        val CUSTOM_SYSTEM_PROMPT = stringPreferencesKey("custom_system_prompt")

        fun modelFor(providerId: String) = stringPreferencesKey("model_$providerId")
        val TERMUX_MODELS = stringPreferencesKey("termux_models")
        fun endpointFor(providerId: String) = stringPreferencesKey("endpoint_$providerId")
    }

    val settingsFlow: Flow<JarvisSettings> = context.dataStore.data.map { prefs ->
        JarvisSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            activeProvider = AiProviderType.fromId(prefs[Keys.ACTIVE_PROVIDER]),
            language = AssistantLanguage.fromCode(prefs[Keys.LANGUAGE_CODE]),
            elevenLabsEnabled = prefs[Keys.ELEVENLABS_ENABLED] ?: false,
            voiceEngine = VoiceEnginePreference.fromId(prefs[Keys.VOICE_ENGINE]),
            activeVoiceProfileId = prefs[Keys.ACTIVE_VOICE_ID] ?: "21m00Tcm4TlvDq8ikWAM",
            systemVoiceName = prefs[Keys.SYSTEM_VOICE_NAME] ?: "",
            onlineTtsEndpoint = prefs[Keys.ONLINE_TTS_ENDPOINT] ?: "",
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.0f,
            lowPowerMode = prefs[Keys.LOW_POWER_MODE] ?: false,
            avatarMode = AssistantAvatarMode.fromStored(prefs[Keys.AVATAR_MODE]),
            initiativeLevel = prefs[Keys.INITIATIVE_LEVEL] ?: "BALANCED",
            brainStateJson = prefs[Keys.BRAIN_STATE] ?: "",
            orbDoubleTapEnabled = prefs[Keys.ORB_DOUBLE_TAP] ?: false,
            orbLongPressEnabled = prefs[Keys.ORB_LONG_PRESS] ?: false,
            floatingOrbEnabled = prefs[Keys.FLOATING_ORB_ENABLED] ?: false,
            resumeAfterBoot = prefs[Keys.RESUME_AFTER_BOOT] ?: false,
            bootRecoveryPending = prefs[Keys.BOOT_RECOVERY_PENDING] ?: false,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            wakeWordPhrase = prefs[Keys.WAKE_WORD_PHRASE] ?: "Hey Jarvis",
            professionalBengaliVoice = prefs[Keys.PROFESSIONAL_BENGALI_VOICE] ?: false,
            backgroundCommandMode = prefs[Keys.BACKGROUND_COMMAND_MODE] ?: false,
            streamingEnabled = prefs[Keys.STREAMING_ENABLED] ?: true,
            localNeuralTtsEnabled = prefs[Keys.LOCAL_NEURAL_TTS_ENABLED] ?: false,
            localNeuralVoice = prefs[Keys.LOCAL_NEURAL_VOICE] ?: "charvi",
            localNeuralServerUrl = prefs[Keys.LOCAL_NEURAL_SERVER_URL] ?: "http://127.0.0.1:3002",
            memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
            memoryRetentionDays = prefs[Keys.MEMORY_RETENTION_DAYS] ?: 0,
            customSystemPrompt = prefs[Keys.CUSTOM_SYSTEM_PROMPT] ?: ""
        )
    }

    fun providerModelFlow(provider: AiProviderType): Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.modelFor(provider.id)]?.ifBlank { provider.defaultModel } ?: provider.defaultModel
    }

    fun providerEndpointFlow(provider: AiProviderType): Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.endpointFor(provider.id)] ?: ""
    }

    val termuxModelsFlow: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.TERMUX_MODELS]
            ?.split("\n")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }

    suspend fun setActiveProvider(provider: AiProviderType) {
        context.dataStore.edit { it[Keys.ACTIVE_PROVIDER] = provider.id }
    }

    suspend fun setProviderModel(provider: AiProviderType, model: String) {
        context.dataStore.edit { it[Keys.modelFor(provider.id)] = model.trim() }
    }

    suspend fun setProviderEndpoint(provider: AiProviderType, endpoint: String) {
        context.dataStore.edit { it[Keys.endpointFor(provider.id)] = endpoint.trim() }
    }

    suspend fun setTermuxModels(models: List<String>) {
        context.dataStore.edit { prefs ->
            val cleaned = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleaned.isEmpty()) prefs.remove(Keys.TERMUX_MODELS)
            else prefs[Keys.TERMUX_MODELS] = cleaned.joinToString("\n")
        }
    }

    suspend fun setLanguage(language: AssistantLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun setElevenLabsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ELEVENLABS_ENABLED] = enabled }
    }

    suspend fun setVoiceEngine(engine: VoiceEnginePreference) {
        context.dataStore.edit {
            it[Keys.VOICE_ENGINE] = engine.id
            if (engine == VoiceEnginePreference.ELEVENLABS_PREMIUM) {
                it[Keys.ELEVENLABS_ENABLED] = true
            }
        }
    }

    suspend fun setSystemVoiceName(name: String) {
        context.dataStore.edit { it[Keys.SYSTEM_VOICE_NAME] = name.trim() }
    }

    suspend fun setOnlineTtsEndpoint(endpoint: String) {
        context.dataStore.edit { it[Keys.ONLINE_TTS_ENDPOINT] = endpoint.trim() }
    }

    suspend fun setActiveVoiceProfileId(voiceId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_VOICE_ID] = voiceId.trim() }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.dataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.5f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.dataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setInitiativeLevel(level: String) {
        val allowed = setOf("OFF", "LOW", "BALANCED", "PROACTIVE")
        context.dataStore.edit { it[Keys.INITIATIVE_LEVEL] = level.uppercase().takeIf { v -> v in allowed } ?: "BALANCED" }
    }

    suspend fun setAvatarMode(mode: AssistantAvatarMode) {
        context.dataStore.edit { it[Keys.AVATAR_MODE] = mode.name }
    }

    /** Persists the brain snapshot so context survives restarts and provider switches. */
    suspend fun setBrainState(encoded: String) {
        context.dataStore.edit { it[Keys.BRAIN_STATE] = encoded.take(16_000) }
    }

    suspend fun setLowPowerMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOW_POWER_MODE] = enabled }
    }

    suspend fun setOrbDoubleTapEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ORB_DOUBLE_TAP] = enabled }
    }

    suspend fun setOrbLongPressEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ORB_LONG_PRESS] = enabled }
    }

    suspend fun setFloatingOrbEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FLOATING_ORB_ENABLED] = enabled }
    }

    suspend fun setResumeAfterBoot(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.RESUME_AFTER_BOOT] = enabled
            if (!enabled) it[Keys.BOOT_RECOVERY_PENDING] = false
        }
    }

    suspend fun setBootRecoveryPending(pending: Boolean) {
        context.dataStore.edit { it[Keys.BOOT_RECOVERY_PENDING] = pending }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setWakeWordPhrase(phrase: String) {
        context.dataStore.edit { it[Keys.WAKE_WORD_PHRASE] = phrase.trim().ifBlank { "Hey Jarvis" } }
    }

    suspend fun setProfessionalBengaliVoice(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROFESSIONAL_BENGALI_VOICE] = enabled }
    }

    suspend fun setBackgroundCommandMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_COMMAND_MODE] = enabled }
    }

    suspend fun setStreamingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.STREAMING_ENABLED] = enabled }
    }

    suspend fun setLocalNeuralTtsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOCAL_NEURAL_TTS_ENABLED] = enabled }
    }

    suspend fun setLocalNeuralVoice(voice: String) {
        val allowed = setOf("charvi", "ahana", "vaidehi", "malini", "jahnavi")
        val safe = voice.lowercase().takeIf { it in allowed } ?: "charvi"
        context.dataStore.edit { it[Keys.LOCAL_NEURAL_VOICE] = safe }
    }

    suspend fun setLocalNeuralServerUrl(url: String) {
        context.dataStore.edit { it[Keys.LOCAL_NEURAL_SERVER_URL] = url.trim() }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MEMORY_ENABLED] = enabled }
    }

    suspend fun setMemoryRetentionDays(days: Int) {
        context.dataStore.edit { it[Keys.MEMORY_RETENTION_DAYS] = days.coerceIn(0, 365) }
    }

    suspend fun setCustomSystemPrompt(prompt: String) {
        context.dataStore.edit { it[Keys.CUSTOM_SYSTEM_PROMPT] = prompt.trim() }
    }
}
