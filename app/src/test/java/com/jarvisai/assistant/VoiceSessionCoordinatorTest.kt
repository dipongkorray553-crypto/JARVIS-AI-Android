package com.jarvisai.assistant

import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.MicRequestResult
import com.jarvisai.assistant.voice.VoiceSessionCoordinator
import com.jarvisai.assistant.voice.VoiceSessionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionCoordinatorTest {

    @Test fun onlyOneOwnerCanHoldTheMicrophoneAtATime() {
        val coordinator = VoiceSessionCoordinator()
        val first = coordinator.requestListening(MicOwner.CHAT)
        assertTrue(first is MicRequestResult.Granted)
        val sessionId = (first as MicRequestResult.Granted).sessionId
        assertEquals(MicOwner.CHAT, coordinator.current().owner)
        assertEquals(VoiceSessionPhase.LISTENING, coordinator.current().phase)

        val denied = coordinator.requestListening(MicOwner.VISION)
        assertTrue(denied is MicRequestResult.Denied)
        assertTrue((denied as MicRequestResult.Denied).reason.contains("chat console"))
        assertEquals(sessionId, coordinator.current().sessionId)
        assertTrue(coordinator.isListeningSession(sessionId))

        val wakeDenied = coordinator.requestListening(MicOwner.WAKE_WORD)
        assertTrue(wakeDenied is MicRequestResult.Denied)
    }

    @Test fun sameOwnerReplacesItsOwnSessionAndOldTokenIsStale() {
        val coordinator = VoiceSessionCoordinator()
        val first = (coordinator.requestListening(MicOwner.CHAT) as MicRequestResult.Granted).sessionId
        val second = (coordinator.requestListening(MicOwner.CHAT) as MicRequestResult.Granted).sessionId
        assertTrue(second > first)
        assertFalse(coordinator.isSessionCurrent(first))
        assertFalse(coordinator.completeRecognition(first))
        assertTrue(coordinator.isSessionCurrent(second))
        assertTrue(coordinator.completeRecognition(second))
        assertEquals(VoiceSessionPhase.PROCESSING, coordinator.current().phase)
        assertFalse(coordinator.isListeningSession(second))
    }

    @Test fun cancellationReleasesMicAndIgnoresOldCallbacks() {
        val coordinator = VoiceSessionCoordinator()
        val chatId = (coordinator.requestListening(MicOwner.CHAT) as MicRequestResult.Granted).sessionId
        assertFalse(coordinator.cancelSession(MicOwner.WAKE_WORD))
        assertTrue(coordinator.cancelSession(MicOwner.CHAT))
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
        assertEquals(MicOwner.NONE, coordinator.current().owner)
        assertFalse(coordinator.isSessionCurrent(chatId))

        val vision = coordinator.requestListening(MicOwner.VISION)
        assertTrue(vision is MicRequestResult.Granted)
    }

    @Test fun speakingIsBlockedWhileListeningAndClaimsStateAfterRecognition() {
        val coordinator = VoiceSessionCoordinator()
        val session = (coordinator.requestListening(MicOwner.CHAT) as MicRequestResult.Granted).sessionId
        assertNull(coordinator.startSpeaking("speak-1"))
        coordinator.completeRecognition(session)
        val utterance = coordinator.startSpeaking("speak-1")
        assertEquals("speak-1", utterance)
        assertEquals(VoiceSessionPhase.SPEAKING, coordinator.current().phase)
        assertEquals(MicOwner.NONE, coordinator.current().owner)
        assertTrue(coordinator.isSpeakingUtterance("speak-1"))
        assertFalse(coordinator.stopSpeaking("other"))
        assertTrue(coordinator.stopSpeaking("speak-1"))
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
    }

    @Test fun completeProcessingReturnsToIdleOnlyFromProcessing() {
        val coordinator = VoiceSessionCoordinator()
        assertFalse(coordinator.completeProcessing())
        val session = (coordinator.requestListening(MicOwner.VISION) as MicRequestResult.Granted).sessionId
        assertFalse(coordinator.completeProcessing())
        coordinator.completeRecognition(session)
        assertTrue(coordinator.completeProcessing())
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
        assertEquals(MicOwner.NONE, coordinator.current().owner)
    }

    @Test fun wakeWordDoesNotBargeInButForegroundVoiceDoes() {
        val coordinator = VoiceSessionCoordinator()
        val utterance = coordinator.startSpeaking("tts-1")
        assertNotNull(utterance)

        val wakeAttempt = coordinator.requestListening(MicOwner.WAKE_WORD)
        assertTrue(wakeAttempt is MicRequestResult.Denied)

        val chatAttempt = coordinator.requestListening(MicOwner.CHAT)
        assertTrue(chatAttempt is MicRequestResult.Granted)
        assertEquals(VoiceSessionPhase.LISTENING, coordinator.current().phase)
        assertTrue(coordinator.current().interruptedByUser)
        assertEquals(MicOwner.CHAT, coordinator.current().owner)
        assertNull(coordinator.current().speakingUtteranceId)
    }

    @Test fun explicitUserInterruptionStopsSpeakingAndIsRecorded() {
        val coordinator = VoiceSessionCoordinator()
        assertFalse(coordinator.interruptSpeakingByUser())
        coordinator.startSpeaking("tts-2")
        assertTrue(coordinator.interruptSpeakingByUser())
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
        assertTrue(coordinator.current().interruptedByUser)
        assertNull(coordinator.current().speakingUtteranceId)

        val fresh = coordinator.requestListening(MicOwner.CHAT)
        assertTrue(fresh is MicRequestResult.Granted)
        assertFalse(coordinator.current().interruptedByUser)
    }

    @Test fun errorStateIsRecoverableWithNewSessionOrExplicitClear() {
        val coordinator = VoiceSessionCoordinator()
        val session = (coordinator.requestListening(MicOwner.CHAT) as MicRequestResult.Granted).sessionId
        coordinator.fail(session, "No speech detected")
        assertEquals(VoiceSessionPhase.ERROR, coordinator.current().phase)
        assertEquals("No speech detected", coordinator.current().lastError)
        assertFalse(coordinator.fail(999L, "stale"))
        assertTrue(coordinator.clearError())
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
        assertNull(coordinator.current().lastError)

        val next = coordinator.requestListening(MicOwner.VISION)
        assertTrue(next is MicRequestResult.Granted)
        assertEquals(MicOwner.VISION, coordinator.current().owner)
    }

    @Test fun foregroundTakeoverOfWakeMicSurvivesBackgroundCleanup() {
        val coordinator = VoiceSessionCoordinator()
        val wake = (coordinator.requestListening(MicOwner.WAKE_WORD) as MicRequestResult.Granted).sessionId
        // User opens chat/vision while wake-word monitoring owns the microphone.
        val chat = coordinator.requestListening(MicOwner.CHAT)
        assertTrue(chat is MicRequestResult.Granted)
        assertEquals(MicOwner.CHAT, coordinator.current().owner)
        assertFalse(coordinator.isSessionCurrent(wake))

        // Background lifecycle cleanup passes its own owner and must not cancel foreground chat.
        assertFalse(coordinator.cancelSession(MicOwner.WAKE_WORD))
        assertEquals(VoiceSessionPhase.LISTENING, coordinator.current().phase)
        assertEquals(MicOwner.CHAT, coordinator.current().owner)
        assertTrue(coordinator.cancelSession(MicOwner.CHAT))
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
    }

    @Test fun resetClearsSessionButNeverReusesOldSessionTokens() {
        val coordinator = VoiceSessionCoordinator()
        val oldSession = (coordinator.requestListening(MicOwner.CHAT) as MicRequestResult.Granted).sessionId
        coordinator.completeRecognition(oldSession)
        coordinator.startSpeaking("old-utterance")
        coordinator.reset()
        assertEquals(VoiceSessionPhase.IDLE, coordinator.current().phase)
        assertEquals(MicOwner.NONE, coordinator.current().owner)
        assertFalse(coordinator.isSessionCurrent(oldSession))
        assertFalse(coordinator.isSpeakingUtterance("old-utterance"))
        assertFalse(coordinator.completeRecognition(oldSession))

        val fresh = (coordinator.requestListening(MicOwner.VISION) as MicRequestResult.Granted).sessionId
        assertTrue(fresh > oldSession)
        assertFalse(coordinator.isListeningSession(oldSession))
        assertTrue(coordinator.isListeningSession(fresh))
        // Speaking is only claimed once the microphone session has finished recognizing.
        assertTrue(coordinator.completeRecognition(fresh))
        val freshUtterance = coordinator.startSpeaking()!!
        assertTrue(freshUtterance.isNotBlank())
        assertFalse(coordinator.isSpeakingUtterance("old-utterance"))
    }

    @Test fun wakeServiceActiveFlagIsTracked() {
        val coordinator = VoiceSessionCoordinator()
        assertFalse(coordinator.current().wakeWordServiceActive)
        coordinator.setWakeWordServiceActive(true)
        assertTrue(coordinator.current().wakeWordServiceActive)
        coordinator.setWakeWordServiceActive(false)
        assertFalse(coordinator.current().wakeWordServiceActive)
    }
}
