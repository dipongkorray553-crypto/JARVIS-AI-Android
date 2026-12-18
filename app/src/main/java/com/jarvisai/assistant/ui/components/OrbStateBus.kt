package com.jarvisai.assistant.ui.components

import com.jarvisai.assistant.domain.CameraBrainState
import com.jarvisai.assistant.domain.VisionContextEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for the holographic orb visuals. The in-app Compose orb and the
 * floating overlay both observe this bus, so they can never disagree about the current state.
 */
enum class OrbVisualState {
    IDLE,
    LISTENING,
    THINKING,
    PROCESSING,
    RESPONDING,
    OFFLINE,
    SPEAKING,
    ERROR,
    VISION,
    ANALYZING,
    STOPPED,
    WAKE_WORD,
    REASONING
}

/** Maps app-observed activity to animation state without inventing progress or percentages. */
object OrbStateReducer {
    fun resolve(
        isListening: Boolean,
        isSpeaking: Boolean,
        isGenerating: Boolean,
        hasStreamedOutput: Boolean,
        status: String,
        hasError: Boolean,
        isWakeWordActive: Boolean = false,
        isVisionActive: Boolean = false,
        isVisionAnalyzing: Boolean = false,
        isReasoning: Boolean = false,
        useSpeakingState: Boolean = false
    ): OrbVisualState = when {
        hasError -> OrbVisualState.ERROR
        isListening -> OrbVisualState.LISTENING
        isSpeaking -> if (useSpeakingState) OrbVisualState.SPEAKING else OrbVisualState.RESPONDING
        isReasoning -> OrbVisualState.REASONING
        isGenerating && !hasStreamedOutput && status.contains("thinking", ignoreCase = true) -> OrbVisualState.THINKING
        isGenerating -> OrbVisualState.PROCESSING
        isVisionAnalyzing -> OrbVisualState.ANALYZING
        isVisionActive -> OrbVisualState.VISION
        isWakeWordActive -> OrbVisualState.WAKE_WORD
        status.equals("Offline mode", ignoreCase = true) -> OrbVisualState.OFFLINE
        status.startsWith("Step ", ignoreCase = true) -> OrbVisualState.PROCESSING
        else -> OrbVisualState.IDLE
    }
}

object OrbStateBus {
    private val _state = MutableStateFlow(OrbVisualState.IDLE)
    val state: StateFlow<OrbVisualState> = _state.asStateFlow()

    private val _lowPower = MutableStateFlow(false)
    val lowPower: StateFlow<Boolean> = _lowPower.asStateFlow()

    private val _waveform = MutableStateFlow(0f)
    val waveform: StateFlow<Float> = _waveform.asStateFlow()

    // Tracks whether the current ERROR visual came from the background wake service, so only
    // wake-owned errors may transition back to WAKE_WORD. Foreground errors stay untouched.
    private var wakeOwnedError = false

    fun setState(state: OrbVisualState) {
        _state.value = state
        wakeOwnedError = false
        if (state != OrbVisualState.LISTENING && state != OrbVisualState.SPEAKING && state != OrbVisualState.RESPONDING) {
            _waveform.value = 0f
        }
    }

    private fun publish(state: OrbVisualState) {
        _state.value = state
        if (state != OrbVisualState.LISTENING && state != OrbVisualState.SPEAKING && state != OrbVisualState.RESPONDING) {
            _waveform.value = 0f
        }
    }

    /**
     * Background wake-word updates must not overwrite foreground chat/vision activity.
     * Only applies when the orb is idle/waiting for the wake word, or when recovering from an
     * error that the wake service itself published.
     */
    fun applyWakePhase(state: OrbVisualState?) {
        if (state == null) return
        val current = _state.value
        val canApply = current == OrbVisualState.IDLE ||
            current == OrbVisualState.WAKE_WORD ||
            (current == OrbVisualState.ERROR && wakeOwnedError)
        if (canApply) {
            publish(state)
            wakeOwnedError = state == OrbVisualState.ERROR
        } else if (current != OrbVisualState.ERROR) {
            wakeOwnedError = false
        }
    }

    /**
     * Service start/pause/stop notifications from the floating orb service must not clear an
     * active foreground voice, chat, vision or error state.
     */
    fun applyServiceState(state: OrbVisualState?) {
        when (state) {
            null -> return
            OrbVisualState.IDLE ->
                // A service-owned error may recover to idle; a foreground error must not.
                if (_state.value == OrbVisualState.STOPPED || _state.value == OrbVisualState.IDLE ||
                    (_state.value == OrbVisualState.ERROR && wakeOwnedError)
                ) {
                    setState(OrbVisualState.IDLE)
                }
            OrbVisualState.STOPPED ->
                if (_state.value == OrbVisualState.IDLE || _state.value == OrbVisualState.STOPPED) {
                    setState(OrbVisualState.STOPPED)
                }
            OrbVisualState.ERROR ->
                if (_state.value == OrbVisualState.IDLE || _state.value == OrbVisualState.STOPPED) {
                    publish(OrbVisualState.ERROR)
                    wakeOwnedError = true
                }
            else -> applyWakePhase(state)
        }
    }

    fun setCameraStatus(active: Boolean, analyzing: Boolean = false) {
        val target = when (VisionContextEngine.cameraState(active, analyzing)) {
            CameraBrainState.IDLE -> OrbVisualState.IDLE
            CameraBrainState.VISION -> OrbVisualState.VISION
            CameraBrainState.ANALYZING -> OrbVisualState.ANALYZING
        }
        if (active) {
            // Do not overwrite an active voice interaction with a camera analysis update.
            if (_state.value != OrbVisualState.LISTENING &&
                _state.value != OrbVisualState.SPEAKING &&
                _state.value != OrbVisualState.RESPONDING
            ) {
                setState(target)
            }
        } else if (_state.value == OrbVisualState.VISION || _state.value == OrbVisualState.ANALYZING) {
            setState(target)
        }
    }

    fun setWaveform(level: Float) {
        _waveform.value = level.coerceIn(0f, 1f)
    }

    fun setLowPower(enabled: Boolean) {
        _lowPower.value = enabled
    }
}
