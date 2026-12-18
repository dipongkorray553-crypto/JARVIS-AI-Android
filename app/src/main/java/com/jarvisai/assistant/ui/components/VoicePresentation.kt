package com.jarvisai.assistant.ui.components

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.voice.VoiceSessionPhase

/**
 * Pure labels for the voice UI. Every screen uses these helpers so the wake
 * service, the in-app session and the notifications can never disagree.
 */
object VoicePresentation {

    fun phaseLabel(phase: VoiceSessionPhase): String = when (phase) {
        VoiceSessionPhase.IDLE -> "Idle"
        VoiceSessionPhase.LISTENING -> "Listening"
        VoiceSessionPhase.PROCESSING -> "Thinking"
        VoiceSessionPhase.SPEAKING -> "Speaking"
        VoiceSessionPhase.ERROR -> "Error"
    }

    fun wakeLabel(state: AssistantServiceState): String = when (state) {
        AssistantServiceState.RUNNING -> "Voice ON"
        AssistantServiceState.PAUSED -> "Voice paused"
        AssistantServiceState.PERMISSION_REQUIRED -> "Microphone needed"
        AssistantServiceState.STOPPED -> "Voice OFF"
    }

    /** The microphone is capturing only during the listening phase (real evidence). */
    fun isMicActive(phase: VoiceSessionPhase): Boolean = phase == VoiceSessionPhase.LISTENING

    /** Persistent mode is active (running or intentionally paused) until the user turns it off. */
    fun isPersistentMode(state: AssistantServiceState): Boolean =
        state == AssistantServiceState.RUNNING || state == AssistantServiceState.PAUSED
}
