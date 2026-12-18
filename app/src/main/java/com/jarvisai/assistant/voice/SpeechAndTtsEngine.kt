package com.jarvisai.assistant.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.domain.ProfessionalVoice
import com.jarvisai.assistant.network.ElevenLabsClient
import com.jarvisai.assistant.security.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class VoiceRecognizerManager(
    private val context: Context,
    private val sessionCoordinator: VoiceSessionCoordinator = VoiceSessionCoordinator()
) {

    private var speechRecognizer: SpeechRecognizer? = null
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    /** Shared lifecycle state for listening/processing/speaking/interruption. */
    val session: StateFlow<VoiceSessionSnapshot> = sessionCoordinator.state

    fun isAvailable(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startListening(
        language: AssistantLanguage,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
        owner: MicOwner = MicOwner.CHAT
    ) {
        if (!hasMicrophonePermission()) {
            _isListening.value = false
            _rmsLevel.value = 0f
            onError("Microphone permission is required.")
            return
        }
        if (!isAvailable()) {
            _isListening.value = false
            _rmsLevel.value = 0f
            onError("No speech recognition service is installed on this device.")
            return
        }

        val request = sessionCoordinator.requestListening(owner)
        if (request is MicRequestResult.Denied) {
            _isListening.value = false
            _rmsLevel.value = 0f
            onError(request.reason)
            return
        }
        val sessionId = (request as MicRequestResult.Granted).sessionId

        // Replace any previous recognizer instance owned by this manager, but keep the new token.
        releaseRecognizer(stopFirst = true)
        _partialTranscript.value = ""
        _rmsLevel.value = 0f
        _isListening.value = false

        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        } catch (err: Exception) {
            val message = "Speech recognition could not be created: ${err.message ?: "unavailable"}"
            sessionCoordinator.fail(sessionId, message)
            onError(message)
            return
        }
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!sessionCoordinator.isListeningSession(sessionId)) return
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!sessionCoordinator.isListeningSession(sessionId)) return
                // Normalize dB (-2..12) to 0..1 range for the holographic waveform.
                _rmsLevel.value = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (!sessionCoordinator.isListeningSession(sessionId)) return
                _isListening.value = false
                _rmsLevel.value = 0f
            }

            override fun onError(error: Int) {
                // Ignore callbacks from a cancelled or superseded session.
                if (!sessionCoordinator.isListeningSession(sessionId)) return
                _isListening.value = false
                _rmsLevel.value = 0f
                val message = errorMessage(error)
                sessionCoordinator.fail(sessionId, message)
                releaseRecognizer(stopFirst = false)
                onError(message)
            }

            override fun onResults(results: Bundle?) {
                if (!sessionCoordinator.isListeningSession(sessionId)) return
                _isListening.value = false
                _rmsLevel.value = 0f
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    _partialTranscript.value = text
                    sessionCoordinator.completeRecognition(sessionId)
                    releaseRecognizer(stopFirst = false)
                    onFinalResult(text)
                } else {
                    val message = "No speech recognized."
                    sessionCoordinator.fail(sessionId, message)
                    releaseRecognizer(stopFirst = false)
                    onError(message)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!sessionCoordinator.isListeningSession(sessionId)) return
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    _partialTranscript.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        // bn-BD is sent as-is; the recognizer falls back to its own supported Bengali locale.
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.code)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.code)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { recognizer.startListening(intent) }.onFailure { err ->
            val message = "Speech recognition could not start: ${err.message ?: "recognizer error"}"
            _isListening.value = false
            _rmsLevel.value = 0f
            sessionCoordinator.fail(sessionId, message)
            releaseRecognizer(stopFirst = false)
            onError(message)
        }
    }

    /**
     * Stops a listening session. Passing [owner] only stops that owner's session so the
     * background wake-word service can never cancel a foreground chat or vision capture.
     * With no owner the active session is force-stopped.
     */
    fun stopListening(owner: MicOwner? = null) {
        val snapshot = sessionCoordinator.current()
        val microphoneActive = snapshot.phase == VoiceSessionPhase.LISTENING
        val processing = snapshot.phase == VoiceSessionPhase.PROCESSING
        if (owner != null && (!(microphoneActive || processing) || snapshot.owner != owner)) {
            return
        }
        sessionCoordinator.cancelSession(owner)
        if (owner == null || microphoneActive) {
            releaseRecognizer(stopFirst = true)
        }
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    fun markProcessingComplete() {
        sessionCoordinator.completeProcessing()
    }

    fun clearError() {
        sessionCoordinator.clearError()
    }

    fun setWakeWordServiceActive(active: Boolean) {
        sessionCoordinator.setWakeWordServiceActive(active)
    }

    private fun releaseRecognizer(stopFirst: Boolean) {
        val current = speechRecognizer
        speechRecognizer = null
        if (current != null) {
            runCatching {
                if (stopFirst) current.stopListening()
                current.destroy()
            }
        }
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Please try speaking again."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again in a moment."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition was interrupted."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition service error."
        else -> "Speech recognition error ($error)."
    }
}

/**
 * Hybrid Bengali-capable voice output:
 *  1. Android TextToSpeech (offline when a real on-device voice is installed)
 *  2. Optional online TTS endpoint when the selected engine or a fallback needs it
 *  3. ElevenLabs as an explicitly selected premium provider
 * All failures degrade to the next available route instead of failing silently.
 */
class VoiceOutputEngine(
    private val context: Context,
    private val elevenLabsClient: ElevenLabsClient,
    private val settingsStore: AppSettingsStore,
    private val secretStore: SecretStore,
    private val productivityRepository: ProductivityRepository,
    private val onlineTtsClient: OnlineTtsClient,
    private val ttsInspector: TtsVoiceInspector,
    private val sessionCoordinator: VoiceSessionCoordinator = VoiceSessionCoordinator(),
    private val neuralTtsClient: TermuxNeuralTtsClient? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var androidTts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null
    private var lastSettings = JarvisSettings()
    private var activeUtteranceId: String? = null
    private var utteranceCounter = 0L

    // Neural TTS health cache (re-checked after 30 s so a restarted server recovers).
    private var neuralAvailableCache = false
    private var neuralAvailableCheckedAt = 0L

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _lastEngineNote = MutableStateFlow("Checking installed voice engines…")
    val lastEngineNote: StateFlow<String> = _lastEngineNote.asStateFlow()

    private val _voiceStatus = MutableStateFlow(VoiceStatusSnapshot())
    val voiceStatus: StateFlow<VoiceStatusSnapshot> = _voiceStatus.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    /** Shared lifecycle state for speaking, interruption and playback ownership. */
    val session: StateFlow<VoiceSessionSnapshot> = sessionCoordinator.state

    init {
        androidTts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                androidTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val active = activeUtteranceId
                        if (active != null && (utteranceId == null || utteranceId == active)) {
                            _isSpeaking.value = true
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        endSpeaking(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        endSpeaking(utteranceId)
                    }
                })
            } else {
                _lastEngineNote.value = "Android TextToSpeech could not be initialized."
            }
            scope.launch { refreshVoiceStatus() }
        }
        scope.launch {
            settingsStore.settingsFlow.collect { settings ->
                lastSettings = settings
                refreshVoiceStatus()
            }
        }
    }

    /** Re-measures installed voices; call after Settings changes or when returning to the app. */
    fun refreshVoiceStatus() {
        scope.launch { updateStatus(lastSettings) }
    }

    private suspend fun updateStatus(settings: JarvisSettings) {
        val tts = androidTts?.takeIf { ttsReady }
        val capability = ttsInspector.inspect(settings.language, tts)
        val english = ttsInspector.inspect(AssistantLanguage.ENGLISH, tts)
        val bengali = ttsInspector.inspect(AssistantLanguage.BENGALI, tts)
        val keyPresent = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty().isNotBlank()
        val route = VoiceRouting.choose(
            preference = settings.voiceEngine,
            languageCode = settings.language.code,
            capability = capability,
            hasElevenLabsKey = keyPresent,
            networkAvailable = ttsInspector.isNetworkAvailable(),
            elevenLabsEnabled = settings.elevenLabsEnabled,
            englishCapability = english
        )
        val voices = ttsInspector.voiceOptions(settings.language, tts)
        _availableVoices.value = voices
        val recognitionInstalled = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        val offline = OfflineSpeechCapability.assess(settings.language.code, capability, recognitionInstalled)
        _voiceStatus.value = VoiceStatusSnapshot(
            preference = settings.voiceEngine,
            delivery = route.delivery,
            languageCode = settings.language.code,
            engineLabel = capability.engineLabel,
            voiceName = capability.voiceName ?: settings.systemVoiceName,
            note = "${route.reason}. ${capability.note}",
            bengaliVoiceInstalled = bengali.languageAvailable,
            bengaliOfflineVoiceInstalled = bengali.offlineVoiceAvailable,
            availableVoices = voices.map { "${it.name} (${it.localeTag})${if (it.offline) " · offline" else " · network"}" },
            networkAvailable = ttsInspector.isNetworkAvailable(),
            lastUpdatedMillis = System.currentTimeMillis(),
            sttOfflineGuaranteed = offline.sttOfflineGuaranteed,
            sttSummary = offline.sttSummary,
            ttsOfflineFallbackHint = offline.fallbackHint
        )
        _lastEngineNote.value = "${route.delivery.label} · ${route.reason}"
    }

    fun speak(text: String) {
        // Speak the meaning, not the Markdown; no content is invented.
        val clean = SpeechOutputFormatter.format(text).trim()
        if (clean.isEmpty()) {
            sessionCoordinator.completeProcessing()
            return
        }

        stop()

        // Claim the speaking phase before the first suspension point so background wake-word
        // monitoring cannot grab the microphone while the TTS route is still being resolved.
        val utteranceId = beginSpeaking() ?: return

        scope.launch {
            val settings = settingsStore.settingsFlow.first()
            lastSettings = settings
            updateStatus(settings)

            if (!sessionCoordinator.isSpeakingUtterance(utteranceId)) return@launch

            val tts = androidTts?.takeIf { ttsReady }
            val capability = ttsInspector.inspect(settings.language, tts)
            val english = ttsInspector.inspect(AssistantLanguage.ENGLISH, tts)
            val key = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty()
            val route = VoiceRouting.choose(
                preference = settings.voiceEngine,
                languageCode = settings.language.code,
                capability = capability,
                hasElevenLabsKey = key.isNotBlank(),
                networkAvailable = ttsInspector.isNetworkAvailable(),
                elevenLabsEnabled = settings.elevenLabsEnabled,
                englishCapability = english
            )
            _lastEngineNote.value = "${route.delivery.label} · ${route.reason}"

            when {
                route.delivery == VoiceDelivery.PREMIUM -> playPremium(clean, settings, key, utteranceId)
                settings.voiceEngine == VoiceEnginePreference.ONLINE_TTS && route.delivery == VoiceDelivery.ONLINE ->
                    playOnline(clean, settings, null, allowOnlineRetry = true, utteranceId = utteranceId)
                settings.localNeuralTtsEnabled &&
                    neuralTtsClient != null &&
                    settings.language.code.startsWith("bn", ignoreCase = true) -> {
                    if (neuralServerAvailable(settings)) {
                        val neuralOk = runCatching {
                            val voice = settings.localNeuralVoice
                            val token = if (key.isNotBlank()) key else ""
                            val prepared = BengaliSpeechPreprocessor.prepare(clean, settings.language.code)
                            val synthesized = neuralTtsClient!!
                                .synthesize(settings.localNeuralServerUrl, prepared, voice, token)
                            synthesized.fold(
                                onSuccess = { data ->
                                    if (sessionCoordinator.isSpeakingUtterance(utteranceId)) {
                                        playMp3File(
                                            neuralTtsClient!!.playbackCopy(data.file),
                                            utteranceId
                                        )
                                        true
                                    } else {
                                        false
                                    }
                                },
                                onFailure = { err ->
                                    _lastEngineNote.value = "Neural TTS failed (${err.message?.take(40)})"
                                    false
                                }
                            )
                        }.getOrDefault(false)
                        if (!neuralOk) {
                            neuralAvailableCache = false
                            speakWithAndroidTts(clean, route.useLanguageCode, settings, capability, utteranceId)
                        }
                    } else {
                        speakWithAndroidTts(clean, route.useLanguageCode, settings, capability, utteranceId)
                    }
                }
                route.delivery == VoiceDelivery.NONE -> {
                    endSpeaking(utteranceId)
                    _lastEngineNote.value = route.reason
                }
                else -> speakWithAndroidTts(clean, route.useLanguageCode, settings, capability, utteranceId)
            }
        }
    }

    private fun beginSpeaking(): String? {
        val id = "jarvis_${System.currentTimeMillis()}_${++utteranceCounter}"
        val claimed = sessionCoordinator.startSpeaking(id)
        if (claimed == null) {
            activeUtteranceId = null
            _isSpeaking.value = false
            _lastEngineNote.value = "Speech skipped · microphone or another voice session is active"
            return null
        }
        activeUtteranceId = claimed
        _isSpeaking.value = true
        return claimed
    }

    private fun endSpeaking(utteranceId: String? = null) {
        val current = activeUtteranceId
        if (utteranceId != null && utteranceId != current) return
        val target = utteranceId ?: current
        if (target != null && current == target) {
            activeUtteranceId = null
            _isSpeaking.value = false
        } else if (target == null) {
            // Late completion callback after the utterance was already cleared.
            sessionCoordinator.completeProcessing()
            return
        }
        sessionCoordinator.stopSpeaking(target)
        sessionCoordinator.completeProcessing()
    }

    /**
     * Whether the local neural TTS server responded to /health recently.
     * Cached for 30 s so a down server does not add a 3 s connect timeout to
     * every Bengali utterance.
     */
    private suspend fun neuralServerAvailable(settings: JarvisSettings): Boolean {
        val client = neuralTtsClient ?: return false
        val now = System.currentTimeMillis()
        if (now - neuralAvailableCheckedAt < 30_000L) return neuralAvailableCache
        val health = client.health(settings.localNeuralServerUrl)
        val ok = health.fold(onSuccess = { it.ok }, onFailure = { false })
        neuralAvailableCache = ok
        neuralAvailableCheckedAt = now
        _lastEngineNote.value = if (ok) {
            "Neural TTS · ${settings.localNeuralVoice}"
        } else {
            "Neural TTS unavailable"
        }
        return ok
    }

    private suspend fun playPremium(
        text: String,
        settings: JarvisSettings,
        key: String,
        utteranceId: String
    ) {
        val profile = productivityRepository.getVoiceProfile(settings.activeVoiceProfileId)
            ?: JarvisDatabase.defaultVoiceProfiles().first()
        val result = elevenLabsClient.synthesizeToFile(key, profile, text)
        if (!sessionCoordinator.isSpeakingUtterance(utteranceId)) {
            result.getOrNull()?.delete()
            return
        }
        result.fold(
            onSuccess = { file ->
                _lastEngineNote.value = "Premium online · ElevenLabs (${profile.name})"
                playMp3File(file, utteranceId)
            },
            onFailure = { err ->
                endSpeaking(utteranceId)
                _lastEngineNote.value = "ElevenLabs failed (${err.message?.take(40)}); switching to local voice"
                fallbackAfterFailure(text, settings, err.message.orEmpty())
            }
        )
    }

    private suspend fun playOnline(
        text: String,
        settings: JarvisSettings,
        failureReason: String?,
        allowOnlineRetry: Boolean = true,
        utteranceId: String
    ) {
        val endpoint = settings.onlineTtsEndpoint.ifBlank { VoiceRouting.DEFAULT_ONLINE_ENDPOINT }
        val result = onlineTtsClient.synthesizeToFile(text, settings.language.code, endpoint)
        if (!sessionCoordinator.isSpeakingUtterance(utteranceId)) {
            result.getOrNull()?.delete()
            return
        }
        result.fold(
            onSuccess = { file ->
                _lastEngineNote.value = "Online · cloud TTS (${settings.language.code})"
                playMp3File(file, utteranceId)
            },
            onFailure = { err ->
                endSpeaking(utteranceId)
                val message = listOfNotNull(failureReason, err.message).joinToString("; ").take(80)
                fallbackAfterFailure(text, settings, message, allowOnlineRetry = false)
            }
        )
    }

    private suspend fun fallbackAfterFailure(
        text: String,
        settings: JarvisSettings,
        reason: String,
        allowOnlineRetry: Boolean = true
    ) {
        val tts = androidTts?.takeIf { ttsReady }
        val capability = ttsInspector.inspect(settings.language, tts)
        if (capability.languageAvailable) {
            _lastEngineNote.value = "Fallback · Android TTS (${reason.take(40)})"
            val id = beginSpeaking() ?: return
            speakWithAndroidTts(text, settings.language.code, settings, capability, id)
            return
        }
        if (allowOnlineRetry && ttsInspector.isNetworkAvailable()) {
            val id = beginSpeaking() ?: return
            playOnline(text, settings, reason, allowOnlineRetry = false, utteranceId = id)
            return
        }
        val english = ttsInspector.inspect(AssistantLanguage.ENGLISH, tts)
        if (english.languageAvailable) {
            _lastEngineNote.value = "Fallback · English TTS (requested voice unavailable)"
            val id = beginSpeaking() ?: return
            speakWithAndroidTts(text, "en-US", settings, english, id)
        } else {
            sessionCoordinator.completeProcessing()
            _lastEngineNote.value = "No voice engine available: $reason"
        }
    }

    fun previewElevenLabsProfile(
        voiceId: String,
        sampleText: String = "Systems online. I am JARVIS, ready to assist you."
    ) {
        scope.launch {
            stop()
            val key = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty()
            if (key.isBlank()) {
                _lastEngineNote.value = "Add an ElevenLabs API key to preview neural voices"
                val id = beginSpeaking() ?: return@launch
                speakWithAndroidTts(
                    sampleText,
                    "en-US",
                    lastSettings,
                    ttsInspector.inspect(AssistantLanguage.ENGLISH, androidTts?.takeIf { ttsReady }),
                    id
                )
                return@launch
            }
            val profile = productivityRepository.getVoiceProfile(voiceId)
                ?: JarvisDatabase.defaultVoiceProfiles().first()
            val id = beginSpeaking() ?: return@launch
            val result = elevenLabsClient.synthesizeToFile(key, profile, sampleText)
            if (!sessionCoordinator.isSpeakingUtterance(id)) {
                result.getOrNull()?.delete()
                return@launch
            }
            result.fold(
                onSuccess = { file ->
                    _lastEngineNote.value = "Previewing ${profile.name}"
                    playMp3File(file, id)
                },
                onFailure = { err ->
                    endSpeaking(id)
                    _lastEngineNote.value = "Preview error: ${err.message}"
                }
            )
        }
    }

    private fun playMp3File(file: File, utteranceId: String) {
        if (!sessionCoordinator.isSpeakingUtterance(utteranceId)) {
            file.delete()
            return
        }
        runCatching {
            activeTempFile?.delete()
            activeTempFile = file
            val player = MediaPlayer()
            mediaPlayer = player
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { mp ->
                endSpeaking(utteranceId)
                if (mediaPlayer === mp) mediaPlayer = null
                runCatching { mp.release() }
                file.delete()
            }
            player.setOnErrorListener { mp, _, _ ->
                endSpeaking(utteranceId)
                if (mediaPlayer === mp) mediaPlayer = null
                runCatching { mp.release() }
                file.delete()
                true
            }
            player.prepare()
            player.start()
        }.onFailure {
            endSpeaking(utteranceId)
            _lastEngineNote.value = "Audio playback failed: ${it.message?.take(60)}"
        }
    }

    private fun speakWithAndroidTts(
        text: String,
        languageCode: String,
        settings: JarvisSettings,
        capability: TtsCapability,
        utteranceId: String
    ) {
        val tts = androidTts
        if (!ttsReady || tts == null) {
            endSpeaking(utteranceId)
            _lastEngineNote.value = "Android TTS is not installed or could not start."
            return
        }
        if (!sessionCoordinator.isSpeakingUtterance(utteranceId)) return
        val locale = Locale.forLanguageTag(languageCode)
        val availability = runCatching { tts.isLanguageAvailable(locale) }.getOrElse { TextToSpeech.LANG_NOT_SUPPORTED }
        if (availability < TextToSpeech.LANG_AVAILABLE) {
            endSpeaking(utteranceId)
            _lastEngineNote.value = "Voice data missing for $languageCode (${capability.note.take(60)})"
            return
        }
        runCatching {
            tts.language = locale
            if (settings.systemVoiceName.isNotBlank()) {
                tts.voices?.firstOrNull { it.name == settings.systemVoiceName }?.let { tts.voice = it }
            }
            val cadence = ProfessionalVoice.cadence(
                enabled = settings.professionalBengaliVoice,
                languageCode = settings.language.code,
                baseRate = settings.speechRate,
                basePitch = settings.speechPitch
            )
            // Emotion-aware delivery: only real TTS rate/pitch controls are used,
            // and engines that ignore them simply keep their defaults.
            val emotionTone = com.jarvisai.assistant.domain.cognitive.EmotionEngine.prosodyFor(
                text,
                com.jarvisai.assistant.domain.cognitive.EmotionEngine.assess(text).signal
            )
            tts.setSpeechRate((cadence.rate * emotionTone.rateFactor).coerceIn(0.5f, 2.0f))
            tts.setPitch((cadence.pitch * emotionTone.pitchFactor).coerceIn(0.5f, 2.0f))
            // Bengali-aware preparation: numbers, dates, times and currency become
            // words; English technical terms are preserved exactly.
            val spokenText = BengaliSpeechPreprocessor.prepare(text, settings.language.code)
            val result = tts.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            check(result != TextToSpeech.ERROR) { "TTS engine rejected the utterance" }
        }.onFailure { err ->
            endSpeaking(utteranceId)
            _lastEngineNote.value = "TTS error: ${err.message?.take(60)}"
        }
    }

    private fun stopPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        activeTempFile?.delete()
        activeTempFile = null
        androidTts?.stop()
    }

    fun stop() {
        stopPlayback()
        activeUtteranceId = null
        _isSpeaking.value = false
        sessionCoordinator.stopSpeaking()
        // If a processing turn was waiting for speech, clear it so the microphone is not stuck.
        sessionCoordinator.completeProcessing()
    }

    /** User-initiated mute/barge-in: stops playback and records interruption state. */
    fun interruptByUser() {
        val wasSpeaking = _isSpeaking.value || sessionCoordinator.current().phase == VoiceSessionPhase.SPEAKING
        sessionCoordinator.interruptSpeakingByUser()
        if (!wasSpeaking) sessionCoordinator.completeProcessing()
        stopPlayback()
        activeUtteranceId = null
        _isSpeaking.value = false
        if (wasSpeaking) _lastEngineNote.value = "Speech interrupted by user"
    }

    fun shutdown() {
        stop()
        androidTts?.shutdown()
        androidTts = null
        ttsReady = false
    }
}
