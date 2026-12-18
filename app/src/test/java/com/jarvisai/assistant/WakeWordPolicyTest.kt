package com.jarvisai.assistant

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.services.ServiceStatus
import com.jarvisai.assistant.services.WakeWordPhase
import com.jarvisai.assistant.services.WakeWordPolicy
import com.jarvisai.assistant.services.WakeWordStartupStatus
import com.jarvisai.assistant.ui.components.OrbVisualState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordPolicyTest {

    private fun status(state: AssistantServiceState, detail: String) =
        ServiceStatus(state = state, detail = detail)

    @Test fun phasesFollowServiceStatusAndDetail() {
        assertEquals(WakeWordPhase.LISTENING, WakeWordPolicy.phaseFor(status(AssistantServiceState.RUNNING, "Listening for wake word")))
        assertEquals(WakeWordPhase.FOLLOW_UP, WakeWordPolicy.phaseFor(status(AssistantServiceState.RUNNING, "Listening for your next instruction")))
        assertEquals(WakeWordPhase.PROCESSING, WakeWordPolicy.phaseFor(status(AssistantServiceState.RUNNING, "Working on your voice request")))
        assertEquals(WakeWordPhase.PROCESSING, WakeWordPolicy.phaseFor(status(AssistantServiceState.RUNNING, "Step 1 of 2: flashlight")))
        assertEquals(WakeWordPhase.PERMISSION_REQUIRED, WakeWordPolicy.phaseFor(status(AssistantServiceState.PERMISSION_REQUIRED, "Microphone permission required")))
        assertEquals(WakeWordPhase.PAUSED, WakeWordPolicy.phaseFor(status(AssistantServiceState.PAUSED, "Paused by user")))
        assertEquals(WakeWordPhase.ERROR, WakeWordPolicy.phaseFor(status(AssistantServiceState.PAUSED, "Recoverable error")))
        assertEquals(WakeWordPhase.ERROR, WakeWordPolicy.phaseFor(status(AssistantServiceState.PAUSED, "Speech recognition unavailable")))
        assertEquals(WakeWordPhase.STOPPED, WakeWordPolicy.phaseFor(status(AssistantServiceState.STOPPED, "Stopped by user")))
        assertEquals(WakeWordPhase.OFF, WakeWordPolicy.phaseFor(status(AssistantServiceState.STOPPED, "Wake word disabled in settings")))
        assertEquals(WakeWordPhase.FOLLOW_UP, WakeWordPolicy.phaseFor(status(AssistantServiceState.RUNNING, "Listening for wake word"), followUpActive = true))
    }

    @Test fun wakePhasesMapToOrbVisualStates() {
        assertEquals(OrbVisualState.WAKE_WORD, WakeWordPolicy.orbStateFor(WakeWordPhase.LISTENING))
        assertEquals(OrbVisualState.LISTENING, WakeWordPolicy.orbStateFor(WakeWordPhase.FOLLOW_UP))
        assertEquals(OrbVisualState.PROCESSING, WakeWordPolicy.orbStateFor(WakeWordPhase.PROCESSING))
        assertEquals(OrbVisualState.ERROR, WakeWordPolicy.orbStateFor(WakeWordPhase.ERROR))
        assertNull(WakeWordPolicy.orbStateFor(WakeWordPhase.PAUSED))
        assertNull(WakeWordPolicy.orbStateFor(WakeWordPhase.STOPPED))
    }

    @Test fun micGatingRequiresPermissionAndNoOwnerOrSpeech() {
        assertTrue(WakeWordPolicy.shouldListen(serviceRunning = true, permissionGranted = true, micBusy = false, assistantSpeaking = false))
        assertFalse(WakeWordPolicy.shouldListen(serviceRunning = false, permissionGranted = true, micBusy = false, assistantSpeaking = false))
        assertFalse(WakeWordPolicy.shouldListen(serviceRunning = true, permissionGranted = false, micBusy = false, assistantSpeaking = false))
        assertFalse(WakeWordPolicy.shouldListen(serviceRunning = true, permissionGranted = true, micBusy = true, assistantSpeaking = false))
        assertFalse(WakeWordPolicy.shouldListen(serviceRunning = true, permissionGranted = true, micBusy = false, assistantSpeaking = true))
    }

    @Test fun batterySaverUsesLongerDelaysAndSkipsWakeLock() {
        assertTrue(WakeWordPolicy.shouldAcquireWakeLock(powerSaveMode = false))
        assertFalse(WakeWordPolicy.shouldAcquireWakeLock(powerSaveMode = true))
        assertEquals(WakeWordPolicy.DEFAULT_CYCLE_DELAY_MS, WakeWordPolicy.nextCycleDelayMillis(false))
        assertEquals(WakeWordPolicy.ERROR_RETRY_DELAY_MS, WakeWordPolicy.nextCycleDelayMillis(false, previousError = true))
        assertEquals(WakeWordPolicy.POWER_SAVER_CYCLE_DELAY_MS, WakeWordPolicy.nextCycleDelayMillis(true))
        assertEquals(WakeWordPolicy.POWER_SAVER_ERROR_DELAY_MS, WakeWordPolicy.nextCycleDelayMillis(true, previousError = true))
    }

    @Test fun permissionErrorsAreClassified() {
        assertTrue(WakeWordPolicy.isPermissionError("Microphone permission is required."))
        assertFalse(WakeWordPolicy.isPermissionError("No speech detected."))
    }

    @Test fun startupGateRequiresPermissionAndAvailableEngine() {
        assertEquals(
            WakeWordStartupStatus.READY,
            WakeWordPolicy.startupStatus(permissionGranted = true, engineAvailable = true)
        )
        assertEquals(
            WakeWordStartupStatus.PERMISSION_REQUIRED,
            WakeWordPolicy.startupStatus(permissionGranted = false, engineAvailable = true)
        )
        assertEquals(
            WakeWordStartupStatus.ENGINE_UNAVAILABLE,
            WakeWordPolicy.startupStatus(permissionGranted = true, engineAvailable = false)
        )
        // Permission failure is reported before engine availability when both are missing.
        assertEquals(
            WakeWordStartupStatus.PERMISSION_REQUIRED,
            WakeWordPolicy.startupStatus(permissionGranted = false, engineAvailable = false)
        )
    }
}
