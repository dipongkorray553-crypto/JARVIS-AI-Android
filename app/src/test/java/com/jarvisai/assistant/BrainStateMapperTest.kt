package com.jarvisai.assistant

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.ui.components.BrainState
import com.jarvisai.assistant.ui.components.BrainStateInput
import com.jarvisai.assistant.ui.components.BrainStateMapper
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.voice.VoiceSessionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainStateMapperTest {

    private fun input(
        orb: OrbVisualState = OrbVisualState.IDLE,
        phase: VoiceSessionPhase = VoiceSessionPhase.IDLE,
        wake: AssistantServiceState = AssistantServiceState.RUNNING,
        partial: String = "",
        generating: Boolean = false,
        speaking: Boolean = false,
        error: Boolean = false,
        executing: Boolean = false
    ) = BrainStateInput(
        orbVisualState = orb,
        voicePhase = phase,
        wakeServiceState = wake,
        partialTranscript = partial,
        isGenerating = generating,
        isSpeaking = speaking,
        hasError = error,
        isExecuting = executing
    )

    @Test
    fun errorHasHighestPriority() {
        assertEquals(BrainState.ERROR, BrainStateMapper.map(input(orb = OrbVisualState.ERROR)))
        assertEquals(BrainState.ERROR, BrainStateMapper.map(input(phase = VoiceSessionPhase.ERROR)))
        assertEquals(BrainState.ERROR, BrainStateMapper.map(input(error = true, speaking = true)))
    }

    @Test
    fun speakingComesFromRealTtsState() {
        assertEquals(BrainState.SPEAKING, BrainStateMapper.map(input(speaking = true)))
        assertEquals(BrainState.SPEAKING, BrainStateMapper.map(input(phase = VoiceSessionPhase.SPEAKING)))
        assertEquals(BrainState.SPEAKING, BrainStateMapper.map(input(orb = OrbVisualState.RESPONDING)))
        assertEquals(BrainState.SPEAKING, BrainStateMapper.map(input(orb = OrbVisualState.SPEAKING)))
    }

    @Test
    fun hearingRequiresAnActualPartialTranscript() {
        assertEquals(
            BrainState.LISTENING,
            BrainStateMapper.map(input(orb = OrbVisualState.LISTENING))
        )
        assertEquals(
            BrainState.HEARING,
            BrainStateMapper.map(input(orb = OrbVisualState.LISTENING, partial = "আমি বলছি"))
        )
        // Partial text without listening evidence does not fabricate HEARING.
        assertNotEquals(
            BrainState.HEARING,
            BrainStateMapper.map(input(partial = "আমি বলছি", wake = AssistantServiceState.STOPPED, orb = OrbVisualState.STOPPED))
        )
    }

    @Test
    fun listeningComesFromSessionOrWakeWord() {
        assertEquals(BrainState.LISTENING, BrainStateMapper.map(input(phase = VoiceSessionPhase.LISTENING)))
        assertEquals(BrainState.LISTENING, BrainStateMapper.map(input(orb = OrbVisualState.WAKE_WORD)))
    }

    @Test
    fun thinkingComesFromGenerationProcessingOrReasoning() {
        assertEquals(BrainState.THINKING, BrainStateMapper.map(input(generating = true)))
        assertEquals(BrainState.THINKING, BrainStateMapper.map(input(phase = VoiceSessionPhase.PROCESSING)))
        assertEquals(BrainState.THINKING, BrainStateMapper.map(input(orb = OrbVisualState.REASONING)))
        assertEquals(BrainState.THINKING, BrainStateMapper.map(input(orb = OrbVisualState.ANALYZING)))
    }

    @Test
    fun executingOnlyWithARealFlag() {
        assertEquals(BrainState.EXECUTING, BrainStateMapper.map(input(executing = true)))
        // Without the flag, normal idle state is never labelled EXECUTING.
        assertEquals(BrainState.IDLE, BrainStateMapper.map(input()))
    }

    @Test
    fun pausedAndStoppedHaveExplicitConditions() {
        assertEquals(
            BrainState.PAUSED,
            BrainStateMapper.map(input(wake = AssistantServiceState.PAUSED))
        )
        assertEquals(
            BrainState.STOPPED,
            BrainStateMapper.map(input(wake = AssistantServiceState.STOPPED, orb = OrbVisualState.STOPPED))
        )
        // Wake stopped but the orb is not stopped: still something is active → not STOPPED.
        assertNotEquals(
            BrainState.STOPPED,
            BrainStateMapper.map(input(wake = AssistantServiceState.STOPPED, orb = OrbVisualState.IDLE))
        )
        assertEquals(
            BrainState.IDLE,
            BrainStateMapper.map(input(wake = AssistantServiceState.STOPPED, orb = OrbVisualState.IDLE))
        )
    }

    @Test
    fun priorityOrderIsStable() {
        // Speaking wins over listening; listening wins over thinking.
        assertEquals(BrainState.SPEAKING, BrainStateMapper.map(input(speaking = true, phase = VoiceSessionPhase.LISTENING)))
        assertEquals(BrainState.LISTENING, BrainStateMapper.map(input(phase = VoiceSessionPhase.LISTENING, generating = true)))
    }

    @Test
    fun everyStateHasANonBlankLabel() {
        BrainState.values().forEach { state ->
            assertTrue(BrainStateMapper.label(state).isNotBlank())
        }
    }
}
