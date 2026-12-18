package com.jarvisai.assistant.ui.components

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.voice.VoiceSessionPhase

/**
 * Presentation-level brain states shown by [BrainSurface].
 *
 * These are mapped from real application state only (see [BrainStateMapper]);
 * nothing here is simulated.
 */
enum class BrainState {
    STOPPED,
    IDLE,
    LISTENING,
    HEARING,
    THINKING,
    EXECUTING,
    SPEAKING,
    PAUSED,
    ERROR
}

/**
 * Every fact the mapper may use, all taken from existing StateFlows.
 *
 * [isExecuting] has no public source yet: the sequence executor's guard is
 * private to ChatViewModel. Until that is exposed (separate approval), callers
 * pass false and the EXECUTING state simply cannot occur - it is never faked.
 */
data class BrainStateInput(
    val orbVisualState: OrbVisualState,
    val voicePhase: VoiceSessionPhase,
    val wakeServiceState: AssistantServiceState,
    val partialTranscript: String = "",
    val isGenerating: Boolean = false,
    val isSpeaking: Boolean = false,
    val hasError: Boolean = false,
    val isExecuting: Boolean = false
)

/**
 * Pure mapping from real state to one brain presentation state.
 * Priority: ERROR > SPEAKING > HEARING > LISTENING > EXECUTING > THINKING >
 * PAUSED > STOPPED > IDLE.
 */
object BrainStateMapper {

    fun map(input: BrainStateInput): BrainState {
        val listening = input.voicePhase == VoiceSessionPhase.LISTENING ||
            input.orbVisualState == OrbVisualState.LISTENING ||
            input.orbVisualState == OrbVisualState.WAKE_WORD
        val speaking = input.isSpeaking ||
            input.voicePhase == VoiceSessionPhase.SPEAKING ||
            input.orbVisualState == OrbVisualState.SPEAKING ||
            input.orbVisualState == OrbVisualState.RESPONDING
        val thinking = input.isGenerating ||
            input.voicePhase == VoiceSessionPhase.PROCESSING ||
            input.orbVisualState == OrbVisualState.THINKING ||
            input.orbVisualState == OrbVisualState.PROCESSING ||
            input.orbVisualState == OrbVisualState.REASONING ||
            input.orbVisualState == OrbVisualState.ANALYZING
        val hearing = listening && input.partialTranscript.isNotBlank()
        val error = input.hasError ||
            input.voicePhase == VoiceSessionPhase.ERROR ||
            input.orbVisualState == OrbVisualState.ERROR
        val paused = input.wakeServiceState == AssistantServiceState.PAUSED
        val stopped = input.wakeServiceState == AssistantServiceState.STOPPED &&
            input.orbVisualState == OrbVisualState.STOPPED

        return when {
            error -> BrainState.ERROR
            speaking -> BrainState.SPEAKING
            hearing -> BrainState.HEARING
            listening -> BrainState.LISTENING
            input.isExecuting -> BrainState.EXECUTING
            thinking -> BrainState.THINKING
            paused -> BrainState.PAUSED
            stopped -> BrainState.STOPPED
            else -> BrainState.IDLE
        }
    }

    fun label(state: BrainState): String = when (state) {
        BrainState.STOPPED -> "Stopped"
        BrainState.IDLE -> "Idle"
        BrainState.LISTENING -> "Listening"
        BrainState.HEARING -> "Hearing you"
        BrainState.THINKING -> "Thinking"
        BrainState.EXECUTING -> "Executing"
        BrainState.SPEAKING -> "Speaking"
        BrainState.PAUSED -> "Paused"
        BrainState.ERROR -> "Error"
    }
}
