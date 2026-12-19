package com.jarvisai.assistant.services

import com.jarvisai.assistant.ui.components.OrbVisualState

/**
 * Pure-Kotlin wake-word lifecycle policy: phase mapping, orb sync, mic gating and
 * battery-aware scheduling. Android service code performs all side effects.
 */
enum class WakeWordPhase {
    OFF,
    STOPPED,
    PERMISSION_REQUIRED,
    WAITING,
    LISTENING,
    FOLLOW_UP,
    PROCESSING,
    PAUSED,
    ERROR
}

enum class WakeWordStartupStatus {
    READY,
    PERMISSION_REQUIRED,
    ENGINE_UNAVAILABLE
}

object WakeWordPolicy {
    const val FOLLOW_UP_WINDOW_MS = 45_000L
    const val RECOGNITION_CYCLE_TIMEOUT_MS = 6_000L
    const val DEFAULT_CYCLE_DELAY_MS = 650L
    const val POWER_SAVER_CYCLE_DELAY_MS = 1_500L
    const val ERROR_RETRY_DELAY_MS = 1_200L
    const val POWER_SAVER_ERROR_DELAY_MS = 2_500L

    fun phaseFor(status: ServiceStatus, followUpActive: Boolean = false): WakeWordPhase {
        val detail = status.detail
        return when {
            status.state == AssistantServiceState.STOPPED ->
                if (detail.contains("disabled", ignoreCase = true)) WakeWordPhase.OFF else WakeWordPhase.STOPPED
            status.state == AssistantServiceState.PERMISSION_REQUIRED -> WakeWordPhase.PERMISSION_REQUIRED
            status.state == AssistantServiceState.PAUSED ->
                if (detail.contains("error", ignoreCase = true) ||
                    detail.contains("unavailable", ignoreCase = true)
                ) WakeWordPhase.ERROR else WakeWordPhase.PAUSED
            detail.contains("Working", ignoreCase = true) || detail.startsWith("Step ", ignoreCase = true) ->
                WakeWordPhase.PROCESSING
            detail.contains("next instruction", ignoreCase = true) -> WakeWordPhase.FOLLOW_UP
            followUpActive -> WakeWordPhase.FOLLOW_UP
            detail.contains("Listening", ignoreCase = true) && detail.contains("wake word", ignoreCase = true) ->
                WakeWordPhase.LISTENING
            status.state == AssistantServiceState.RUNNING -> WakeWordPhase.LISTENING
            else -> WakeWordPhase.STOPPED
        }
    }

    /** Visual state for the floating orb while the app is not driving its own state. */
    fun orbStateFor(phase: WakeWordPhase): OrbVisualState? = when (phase) {
        WakeWordPhase.LISTENING -> OrbVisualState.WAKE_WORD
        WakeWordPhase.FOLLOW_UP -> OrbVisualState.LISTENING
        WakeWordPhase.PROCESSING -> OrbVisualState.PROCESSING
        WakeWordPhase.ERROR -> OrbVisualState.ERROR
        WakeWordPhase.WAITING -> OrbVisualState.IDLE
        WakeWordPhase.OFF, WakeWordPhase.STOPPED, WakeWordPhase.PAUSED, WakeWordPhase.PERMISSION_REQUIRED -> null
    }

    /** Startup gate checked before claiming the microphone foreground service. */
    fun startupStatus(permissionGranted: Boolean, engineAvailable: Boolean): WakeWordStartupStatus = when {
        !permissionGranted -> WakeWordStartupStatus.PERMISSION_REQUIRED
        !engineAvailable -> WakeWordStartupStatus.ENGINE_UNAVAILABLE
        else -> WakeWordStartupStatus.READY
    }

    fun shouldListen(
        serviceRunning: Boolean,
        permissionGranted: Boolean,
        micBusy: Boolean,
        assistantSpeaking: Boolean
    ): Boolean = serviceRunning && permissionGranted && !micBusy && !assistantSpeaking

    /** Battery saver reduces background reliability instead of hiding wake-lock use. */
    fun shouldAcquireWakeLock(powerSaveMode: Boolean): Boolean = !powerSaveMode

    fun nextCycleDelayMillis(powerSaveMode: Boolean, previousError: Boolean = false): Long = when {
        powerSaveMode && previousError -> POWER_SAVER_ERROR_DELAY_MS
        powerSaveMode -> POWER_SAVER_CYCLE_DELAY_MS
        previousError -> ERROR_RETRY_DELAY_MS
        else -> DEFAULT_CYCLE_DELAY_MS
    }

    fun isPermissionError(message: String): Boolean = message.contains("permission", ignoreCase = true)
}
