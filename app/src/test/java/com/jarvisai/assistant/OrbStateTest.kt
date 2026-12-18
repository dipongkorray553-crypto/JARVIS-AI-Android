package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbStateReducer
import com.jarvisai.assistant.ui.components.OrbVisualState
import org.junit.Assert.assertEquals
import org.junit.Test

class OrbStateTest {

    @Test
    fun allVisualStatesAreRepresentable() {
        OrbVisualState.entries.forEach { state ->
            OrbStateBus.setState(state)
            assertEquals(state, OrbStateBus.state.value)
        }
    }

    @Test
    fun reducerTracksRealVoiceAndBrainActivity() {
        fun state(listening: Boolean = false, speaking: Boolean = false, generating: Boolean = false,
                  streamed: Boolean = false, status: String = "Ready", error: Boolean = false) =
            OrbStateReducer.resolve(listening, speaking, generating, streamed, status, error)

        assertEquals(OrbVisualState.LISTENING, state(listening = true))
        assertEquals(OrbVisualState.THINKING, state(generating = true, status = "Developer thinking"))
        assertEquals(OrbVisualState.PROCESSING, state(generating = true, streamed = true, status = "Developer thinking"))
        assertEquals(OrbVisualState.RESPONDING, state(speaking = true))
        assertEquals(OrbVisualState.OFFLINE, state(status = "Offline mode"))
        assertEquals(OrbVisualState.ERROR, state(error = true))
        assertEquals(OrbVisualState.ERROR, state(speaking = true, error = true))
    }

    @Test
    fun waveformIsClampedToZeroToOne() {
        OrbStateBus.setWaveform(3f)
        assertEquals(1f, OrbStateBus.waveform.value, 0.0001f)
        OrbStateBus.setWaveform(-2f)
        assertEquals(0f, OrbStateBus.waveform.value, 0.0001f)
    }

    @Test
    fun nonActiveStatesClearTheWaveform() {
        OrbStateBus.setWaveform(0.7f)
        OrbStateBus.setState(OrbVisualState.STOPPED)
        assertEquals(0f, OrbStateBus.waveform.value, 0.0001f)
    }

    @Test
    fun cameraEventsDriveVisionAnimationStates() {
        OrbStateBus.setCameraStatus(active = true)
        assertEquals(OrbVisualState.VISION, OrbStateBus.state.value)
        OrbStateBus.setCameraStatus(active = true, analyzing = true)
        assertEquals(OrbVisualState.ANALYZING, OrbStateBus.state.value)
        OrbStateBus.setCameraStatus(active = false)
        assertEquals(OrbVisualState.IDLE, OrbStateBus.state.value)
    }

    @Test
    fun phase4StatesCoverWakeWordReasoningSpeakingAndVision() {
        assertEquals(
            OrbVisualState.WAKE_WORD,
            OrbStateReducer.resolve(false, false, false, false, "Ready", false, isWakeWordActive = true)
        )
        assertEquals(
            OrbVisualState.REASONING,
            OrbStateReducer.resolve(false, false, true, false, "Thinking", false, isReasoning = true)
        )
        assertEquals(
            OrbVisualState.SPEAKING,
            OrbStateReducer.resolve(false, true, false, false, "Ready", false, useSpeakingState = true)
        )
        assertEquals(
            OrbVisualState.ANALYZING,
            OrbStateReducer.resolve(false, false, false, false, "Ready", false, isVisionActive = true, isVisionAnalyzing = true)
        )
        assertEquals(
            OrbVisualState.VISION,
            OrbStateReducer.resolve(false, false, false, false, "Ready", false, isVisionActive = true)
        )
        assertEquals(
            OrbVisualState.ERROR,
            OrbStateReducer.resolve(false, false, false, false, "Ready", true, isWakeWordActive = true)
        )
    }

    @Test
    fun backgroundWakeErrorCanRecoverButForegroundErrorIsPreserved() {
        // Wake-owned error may recover to wake-word listening.
        OrbStateBus.setState(OrbVisualState.IDLE)
        OrbStateBus.applyWakePhase(OrbVisualState.ERROR)
        assertEquals(OrbVisualState.ERROR, OrbStateBus.state.value)
        OrbStateBus.applyWakePhase(OrbVisualState.WAKE_WORD)
        assertEquals(OrbVisualState.WAKE_WORD, OrbStateBus.state.value)

        // Foreground error (set directly) must not be overwritten by a background wake update.
        OrbStateBus.setState(OrbVisualState.ERROR)
        OrbStateBus.applyWakePhase(OrbVisualState.WAKE_WORD)
        assertEquals(OrbVisualState.ERROR, OrbStateBus.state.value)
        OrbStateBus.setState(OrbVisualState.IDLE)
    }

    @Test
    fun orbServiceStateUpdatesDoNotOverwriteForegroundActivity() {
        OrbStateBus.setState(OrbVisualState.VISION)
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        OrbStateBus.applyServiceState(OrbVisualState.IDLE)
        assertEquals(OrbVisualState.VISION, OrbStateBus.state.value)

        OrbStateBus.setState(OrbVisualState.ERROR)
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        assertEquals(OrbVisualState.ERROR, OrbStateBus.state.value)

        OrbStateBus.setState(OrbVisualState.WAKE_WORD)
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        OrbStateBus.applyServiceState(OrbVisualState.IDLE)
        assertEquals(OrbVisualState.WAKE_WORD, OrbStateBus.state.value)

        OrbStateBus.setState(OrbVisualState.IDLE)
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        assertEquals(OrbVisualState.STOPPED, OrbStateBus.state.value)
        OrbStateBus.applyServiceState(OrbVisualState.ERROR)
        assertEquals(OrbVisualState.ERROR, OrbStateBus.state.value)
        OrbStateBus.applyServiceState(OrbVisualState.IDLE)
        assertEquals(OrbVisualState.IDLE, OrbStateBus.state.value)
    }

    @Test
    fun cameraStopDoesNotOverwriteSpeakingOrListeningStates() {
        OrbStateBus.setState(OrbVisualState.SPEAKING)
        OrbStateBus.setCameraStatus(active = false)
        assertEquals(OrbVisualState.SPEAKING, OrbStateBus.state.value)

        OrbStateBus.setState(OrbVisualState.LISTENING)
        OrbStateBus.setCameraStatus(active = true, analyzing = true)
        assertEquals(OrbVisualState.LISTENING, OrbStateBus.state.value)

        OrbStateBus.setState(OrbVisualState.ANALYZING)
        OrbStateBus.setCameraStatus(active = false)
        assertEquals(OrbVisualState.IDLE, OrbStateBus.state.value)
    }

    @Test
    fun wakeWordUpdatesDoNotOverwriteForegroundVisionOrChatStates() {
        OrbStateBus.setState(OrbVisualState.VISION)
        OrbStateBus.applyWakePhase(OrbVisualState.WAKE_WORD)
        assertEquals(OrbVisualState.VISION, OrbStateBus.state.value)

        OrbStateBus.setState(OrbVisualState.IDLE)
        OrbStateBus.applyWakePhase(OrbVisualState.WAKE_WORD)
        assertEquals(OrbVisualState.WAKE_WORD, OrbStateBus.state.value)
        OrbStateBus.applyWakePhase(OrbVisualState.PROCESSING)
        assertEquals(OrbVisualState.PROCESSING, OrbStateBus.state.value)
        OrbStateBus.setState(OrbVisualState.IDLE)
    }
}
