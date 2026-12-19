package com.jarvisai.assistant.services

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * One place for start / pause / resume / stop / restart decisions used by the UI, notification
 * actions, boot recovery and diagnostics. This prevents duplicated service control logic and
 * prevents a second microphone capture session from being created.
 */
object JarvisServiceController {

    fun hasMicrophone(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun hasOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun hasRecognitionEngine(context: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    private fun checkWakePrerequisites(context: Context): Boolean {
        if (!hasMicrophone(context)) {
            ServiceStatusBus.updateWake(
                ServiceCommand.PERMISSION_MISSING,
                "Microphone permission required",
                "RECORD_AUDIO not granted"
            )
            return false
        }
        if (!hasRecognitionEngine(context)) {
            // Never start a microphone FGS that claims wake-word listening when no recognition
            // engine exists; report the missing dependency honestly instead.
            ServiceStatusBus.updateWake(
                ServiceCommand.ERROR,
                "Speech recognition unavailable",
                "No speech recognition engine is available on this device"
            )
            return false
        }
        return true
    }

    fun startWake(context: Context) {
        if (!checkWakePrerequisites(context)) return
        start(context, wakeIntent(context, VoiceWakeWordService.ACTION_START), isWake = true)
    }

    fun pauseWake(context: Context) = start(context, wakeIntent(context, VoiceWakeWordService.ACTION_PAUSE), true)

    fun resumeWake(context: Context) = start(context, wakeIntent(context, VoiceWakeWordService.ACTION_RESUME), true)

    fun stopWake(context: Context) = start(context, wakeIntent(context, VoiceWakeWordService.ACTION_STOP), true)

    fun restartWake(context: Context) {
        if (!checkWakePrerequisites(context)) return
        start(context, wakeIntent(context, VoiceWakeWordService.ACTION_RESTART), isWake = true)
    }

    fun startOrb(context: Context) {
        if (!hasOverlay(context)) {
            ServiceStatusBus.updateOrb(
                ServiceCommand.PERMISSION_MISSING,
                "Overlay permission required",
                "SYSTEM_ALERT_WINDOW not granted"
            )
            return
        }
        start(context, orbIntent(context, FloatingOrbService.ACTION_START), isWake = false)
    }

    fun pauseOrb(context: Context) = start(context, orbIntent(context, FloatingOrbService.ACTION_PAUSE), false)

    fun resumeOrb(context: Context) = start(context, orbIntent(context, FloatingOrbService.ACTION_RESUME), false)

    fun stopOrb(context: Context) = start(context, orbIntent(context, FloatingOrbService.ACTION_STOP), false)

    fun restartOrb(context: Context) {
        if (!hasOverlay(context)) {
            ServiceStatusBus.updateOrb(
                ServiceCommand.PERMISSION_MISSING,
                "Overlay permission required",
                "SYSTEM_ALERT_WINDOW not granted"
            )
            return
        }
        start(context, orbIntent(context, FloatingOrbService.ACTION_RESTART), isWake = false)
    }

    /** Diagnostics uses explicit restart actions so a running loop/window is recreated. */
    fun restartBoth(context: Context) {
        if (hasRecognitionEngine(context)) restartWake(context)
        if (hasOverlay(context)) restartOrb(context)
    }

    private fun wakeIntent(context: Context, action: String): Intent =
        Intent(context, VoiceWakeWordService::class.java).setAction(action)

    private fun orbIntent(context: Context, action: String): Intent =
        Intent(context, FloatingOrbService::class.java).setAction(action)

    private fun start(context: Context, intent: Intent, isWake: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }.onFailure { err ->
            val message = "Service start failed: ${err.message?.take(80)}"
            if (isWake) ServiceStatusBus.recordWakeError(message) else ServiceStatusBus.recordOrbError(message)
        }
    }
}
