package com.jarvisai.assistant.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure-Kotlin speech interaction state machine shared by recognition, wake-word and TTS output.
 * It enforces a single microphone owner, issues session tokens so stale recognizer callbacks are
 * ignored, and tracks speaking/interruption state without any Android dependencies.
 */
enum class MicOwner {
    NONE,
    CHAT,
    VISION,
    WAKE_WORD
}

enum class VoiceSessionPhase {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR
}

data class VoiceSessionSnapshot(
    val phase: VoiceSessionPhase = VoiceSessionPhase.IDLE,
    val owner: MicOwner = MicOwner.NONE,
    val sessionId: Long = 0L,
    val speakingUtteranceId: String? = null,
    val lastError: String? = null,
    val interruptedByUser: Boolean = false,
    val wakeWordServiceActive: Boolean = false
)

sealed interface MicRequestResult {
    data class Granted(val sessionId: Long) : MicRequestResult
    data class Denied(val reason: String) : MicRequestResult
}

class VoiceSessionCoordinator {
    private val lock = Any()
    private val _state = MutableStateFlow(VoiceSessionSnapshot())
    val state: StateFlow<VoiceSessionSnapshot> = _state.asStateFlow()

    private var nextSessionId = 0L
    private var nextUtterance = 0L

    fun current(): VoiceSessionSnapshot = _state.value

    /**
     * Requests ownership of the microphone. A different active listener is never interrupted.
     * User-initiated foreground sessions may barge in over TTS; wake-word monitoring waits.
     */
    fun requestListening(
        owner: MicOwner,
        allowInterruptSpeech: Boolean = owner != MicOwner.WAKE_WORD
    ): MicRequestResult = synchronized(lock) {
        require(owner != MicOwner.NONE) { "A microphone owner is required" }
        val current = _state.value
        if (current.phase == VoiceSessionPhase.LISTENING && current.owner != MicOwner.NONE && current.owner != owner) {
            // Explicit foreground use may take the microphone from background wake-word
            // monitoring; wake-word monitoring itself never interrupts the foreground.
            val foregroundTakesOverWake = current.owner == MicOwner.WAKE_WORD && owner != MicOwner.WAKE_WORD
            if (!foregroundTakesOverWake) {
                return MicRequestResult.Denied(
                    "Microphone is already in use by ${ownerLabel(current.owner)}."
                )
            }
        }
        if (current.phase == VoiceSessionPhase.SPEAKING && !allowInterruptSpeech) {
            return MicRequestResult.Denied("The assistant is still speaking.")
        }
        val wasSpeaking = current.phase == VoiceSessionPhase.SPEAKING
        val id = ++nextSessionId
        _state.value = current.copy(
            phase = VoiceSessionPhase.LISTENING,
            owner = owner,
            sessionId = id,
            speakingUtteranceId = null,
            lastError = null,
            interruptedByUser = wasSpeaking && allowInterruptSpeech
        )
        MicRequestResult.Granted(id)
    }

    fun isListeningSession(sessionId: Long): Boolean {
        val current = _state.value
        return current.sessionId == sessionId && current.phase == VoiceSessionPhase.LISTENING
    }

    fun isSessionCurrent(sessionId: Long): Boolean {
        val current = _state.value
        return current.sessionId == sessionId &&
            (current.phase == VoiceSessionPhase.LISTENING || current.phase == VoiceSessionPhase.PROCESSING)
    }

    fun completeRecognition(sessionId: Long): Boolean = synchronized(lock) {
        val current = _state.value
        if (current.sessionId != sessionId || current.phase != VoiceSessionPhase.LISTENING) return false
        _state.value = current.copy(phase = VoiceSessionPhase.PROCESSING)
        true
    }

    fun completeProcessing(): Boolean = synchronized(lock) {
        val current = _state.value
        if (current.phase != VoiceSessionPhase.PROCESSING) return false
        _state.value = current.copy(phase = VoiceSessionPhase.IDLE, owner = MicOwner.NONE)
        true
    }

    /** Claims TTS playback. Returns null while a microphone session is listening. */
    fun startSpeaking(utteranceId: String? = null): String? = synchronized(lock) {
        val current = _state.value
        if (current.phase == VoiceSessionPhase.LISTENING) return null
        val id = utteranceId ?: "utterance_${++nextUtterance}"
        _state.value = current.copy(
            phase = VoiceSessionPhase.SPEAKING,
            owner = MicOwner.NONE,
            speakingUtteranceId = id,
            lastError = null,
            interruptedByUser = false
        )
        id
    }

    fun isSpeakingUtterance(utteranceId: String?): Boolean {
        if (utteranceId == null) return false
        val current = _state.value
        return current.phase == VoiceSessionPhase.SPEAKING && current.speakingUtteranceId == utteranceId
    }

    fun stopSpeaking(utteranceId: String? = null): Boolean = synchronized(lock) {
        val current = _state.value
        if (current.phase != VoiceSessionPhase.SPEAKING) return false
        if (utteranceId != null && current.speakingUtteranceId != utteranceId) return false
        _state.value = current.copy(
            phase = VoiceSessionPhase.IDLE,
            owner = MicOwner.NONE,
            speakingUtteranceId = null
        )
        true
    }

    /** Explicit user interruption (mute button, tapping mic while speaking, barge-in). */
    fun interruptSpeakingByUser(): Boolean = synchronized(lock) {
        val current = _state.value
        if (current.phase != VoiceSessionPhase.SPEAKING) return false
        _state.value = current.copy(
            phase = VoiceSessionPhase.IDLE,
            owner = MicOwner.NONE,
            speakingUtteranceId = null,
            interruptedByUser = true
        )
        true
    }

    fun fail(sessionId: Long?, message: String): Boolean = synchronized(lock) {
        val current = _state.value
        if (sessionId != null && current.sessionId != sessionId) return false
        _state.value = current.copy(
            phase = VoiceSessionPhase.ERROR,
            owner = MicOwner.NONE,
            speakingUtteranceId = null,
            lastError = message
        )
        true
    }

    fun clearError(): Boolean = synchronized(lock) {
        val current = _state.value
        if (current.phase != VoiceSessionPhase.ERROR) return false
        _state.value = current.copy(phase = VoiceSessionPhase.IDLE, owner = MicOwner.NONE, lastError = null)
        true
    }

    /** Cancels a listening/processing session. With owner=null any owner is cancelled. */
    fun cancelSession(owner: MicOwner? = null): Boolean = synchronized(lock) {
        val current = _state.value
        val active = current.phase == VoiceSessionPhase.LISTENING || current.phase == VoiceSessionPhase.PROCESSING
        if (!active) return false
        if (owner != null && current.owner != owner) return false
        _state.value = current.copy(
            phase = VoiceSessionPhase.IDLE,
            owner = MicOwner.NONE,
            speakingUtteranceId = null,
            lastError = null
        )
        true
    }

    fun setWakeWordServiceActive(active: Boolean) {
        synchronized(lock) {
            _state.value = _state.value.copy(wakeWordServiceActive = active)
        }
    }

    /**
     * Clears the active session while keeping session/utterance counters monotonic so a stale
     * callback from before the reset can never match a new session that reused an old token.
     */
    fun reset() {
        synchronized(lock) {
            _state.value = VoiceSessionSnapshot()
        }
    }

    private fun ownerLabel(owner: MicOwner): String = when (owner) {
        MicOwner.CHAT -> "the chat console"
        MicOwner.VISION -> "the camera vision screen"
        MicOwner.WAKE_WORD -> "wake-word monitoring"
        MicOwner.NONE -> "no owner"
    }
}
