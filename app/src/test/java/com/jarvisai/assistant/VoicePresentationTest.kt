package com.jarvisai.assistant

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.ui.components.VoicePresentation
import com.jarvisai.assistant.voice.VoiceSessionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePresentationTest {

    @Test
    fun everyPhaseHasALabelAndOnlyListeningShowsMicActivity() {
        VoiceSessionPhase.values().forEach { phase ->
            assertTrue(VoicePresentation.phaseLabel(phase).isNotBlank())
            assertEquals(phase == VoiceSessionPhase.LISTENING, VoicePresentation.isMicActive(phase))
        }
    }

    @Test
    fun wakeStatesMapToHonestLabels() {
        assertEquals("Voice ON", VoicePresentation.wakeLabel(AssistantServiceState.RUNNING))
        assertEquals("Voice paused", VoicePresentation.wakeLabel(AssistantServiceState.PAUSED))
        assertEquals("Microphone needed", VoicePresentation.wakeLabel(AssistantServiceState.PERMISSION_REQUIRED))
        assertEquals("Voice OFF", VoicePresentation.wakeLabel(AssistantServiceState.STOPPED))
    }

    @Test
    fun persistentModeCoversRunningAndPausedOnly() {
        assertTrue(VoicePresentation.isPersistentMode(AssistantServiceState.RUNNING))
        assertTrue(VoicePresentation.isPersistentMode(AssistantServiceState.PAUSED))
        assertFalse(VoicePresentation.isPersistentMode(AssistantServiceState.STOPPED))
        assertFalse(VoicePresentation.isPersistentMode(AssistantServiceState.PERMISSION_REQUIRED))
    }
}
