package com.jarvisai.assistant.services

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.SpeechRecognizer
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.jarvisai.assistant.JarvisApplication
import com.jarvisai.assistant.R
import com.jarvisai.assistant.automation.BackgroundCommandDispatcher
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.IntentParser
import com.jarvisai.assistant.presentation.MainActivity
import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import com.jarvisai.assistant.voice.VoiceSessionPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

object WakeWordEventBus {
    private val _wakeEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val wakeEvents = _wakeEvents.asSharedFlow()

    fun emitWake(transcript: String) {
        _wakeEvents.tryEmit(transcript)
    }
}

/**
 * Lifecycle-safe foreground microphone service for "Hey Jarvis" wake-word monitoring.
 * The foreground service type is microphone on Android 10+, matching the permission used.
 * A partial wake lock keeps recognition available with the screen off where Android permits.
 * Android can still stop the process under memory pressure; on return, START_STICKY plus the
 * persistent desired-state setting restores monitoring. Force Stop is never bypassed.
 */
class VoiceWakeWordService : LifecycleService() {

    private val settingsStore: AppSettingsStore by inject()
    private val recognizer: VoiceRecognizerManager by inject()
    private val backgroundCommandDispatcher: BackgroundCommandDispatcher by inject()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loopJob: Job? = null
    private var foregroundStarted = false
    private var startContractSatisfied = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var followUpUntilMillis = 0L

    override fun onCreate() {
        super.onCreate()
        ServiceStatusBus.updateWake(ServiceCommand.STOP, "Initializing")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Each startForegroundService request must be answered by startForeground or a stop.
        startContractSatisfied = false

        when (intent?.action) {
            ACTION_CANCEL_TASK -> {
                cancelActiveTask()
                return START_STICKY
            }
            ACTION_STOP -> {
                stopService("Stopped by user")
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                pauseService()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                if (!checkStartupPrerequisites()) return START_NOT_STICKY
                startWakeLoop()
                return START_STICKY
            }
            ACTION_RESTART -> {
                if (!checkStartupPrerequisites()) return START_NOT_STICKY
                restartLoop()
                return START_STICKY
            }
        }

        if (!checkStartupPrerequisites()) return START_NOT_STICKY

        // Repeated starts (notification tap, boot recovery, sticky restart) must not create
        // a second recognition loop or a second microphone capture session.
        if (loopJob?.isActive == true) return START_STICKY
        startWakeLoop()
        return START_STICKY
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun isEngineAvailable(): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)

    /** Refuses to claim wake-word listening when permission or the platform STT engine is missing. */
    private fun checkStartupPrerequisites(): Boolean =
        when (WakeWordPolicy.startupStatus(hasMicrophonePermission(), isEngineAvailable())) {
            WakeWordStartupStatus.READY -> true
            WakeWordStartupStatus.PERMISSION_REQUIRED -> {
                markPermissionRequired()
                false
            }
            WakeWordStartupStatus.ENGINE_UNAVAILABLE -> {
                markEngineUnavailable()
                false
            }
        }

    private fun markPermissionRequired() {
        loopJob?.cancel()
        loopJob = null
        releaseWakeLock()
        recognizer.stopListening(MicOwner.WAKE_WORD)
        ServiceStatusBus.updateWake(
            ServiceCommand.PERMISSION_MISSING,
            "Microphone permission required",
            "RECORD_AUDIO was not granted"
        )
        // Do not claim the microphone FGS type without the while-in-use microphone grant.
        // Demoting to a visible notification frees the FGS slot so a later user-initiated
        // start can promote again with the microphone type after permission is granted.
        demoteToNotification("Microphone permission required")
        recognizer.setWakeWordServiceActive(false)
        OrbStateBus.applyWakePhase(OrbVisualState.ERROR)
        _isRunning.value = false
        stopSelf()
    }

    private fun markEngineUnavailable() {
        loopJob?.cancel()
        loopJob = null
        releaseWakeLock()
        recognizer.stopListening(MicOwner.WAKE_WORD)
        ServiceStatusBus.updateWake(
            ServiceCommand.ERROR,
            "Speech recognition unavailable",
            "No speech recognition engine is available on this device"
        )
        demoteToNotification("Speech recognition unavailable")
        recognizer.setWakeWordServiceActive(false)
        OrbStateBus.applyWakePhase(OrbVisualState.ERROR)
        _isRunning.value = false
        stopSelf()
    }

    /** Stops only the old loop; the service stays alive so no duplicate FGS is created. */
    private fun restartLoop() {
        loopJob?.cancel()
        loopJob = null
        releaseWakeLock()
        recognizer.stopListening(MicOwner.WAKE_WORD)
        ServiceStatusBus.updateWake(ServiceCommand.RESTART, "Restarting wake-word monitoring")
        startWakeLoop()
    }

    private fun startWakeLoop() {
        if (loopJob?.isActive == true) return
        if (!checkStartupPrerequisites()) return
        promoteToForeground("Listening for wake word…", microphonePermitted = true)
        ServiceStatusBus.updateWake(ServiceCommand.START, "Listening for wake word")
        recognizer.setWakeWordServiceActive(true)
        publishWakeOrbState()
        _isRunning.value = true
        loopJob = serviceScope.launch {
            while (isActive) {
                val settings = settingsStore.settingsFlow.first()
                if (!settings.wakeWordEnabled) {
                    stopService("Wake word disabled in settings")
                    break
                }
                if (!hasMicrophonePermission()) {
                    markPermissionRequired()
                    break
                }
                if (!isEngineAvailable()) {
                    markEngineUnavailable()
                    break
                }
                // The app's visible Voice Console or camera owns the microphone while listening.
                // Wake-word monitoring waits instead of creating a second capture session.
                val session = recognizer.session.value
                val micBusy = session.phase == VoiceSessionPhase.LISTENING ||
                    (session.owner != MicOwner.NONE && session.owner != MicOwner.WAKE_WORD)
                val assistantSpeaking = session.phase == VoiceSessionPhase.SPEAKING
                if (!WakeWordPolicy.shouldListen(
                        serviceRunning = true,
                        permissionGranted = true,
                        micBusy = micBusy,
                        assistantSpeaking = assistantSpeaking
                    )
                ) {
                    delay(500)
                    continue
                }

                val followUpActive = System.currentTimeMillis() < followUpUntilMillis
                val listenStatus = if (followUpActive) {
                    "Listening for your next instruction"
                } else {
                    "Listening for wake word"
                }
                if (ServiceStatusBus.wake.value.detail != listenStatus) {
                    ServiceStatusBus.updateWake(ServiceCommand.START, listenStatus)
                    promoteToForeground(
                        if (followUpActive) "Listening for your next instruction…" else "Listening for wake word…",
                        microphonePermitted = true
                    )
                    publishWakeOrbState()
                }

                val targetPhrase = settings.wakeWordPhrase.lowercase()
                var cycleCompleted = false
                var cycleError = false
                val powerSaveMode = getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
                if (WakeWordPolicy.shouldAcquireWakeLock(powerSaveMode)) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                }

                recognizer.startListening(
                    language = settings.language,
                    owner = MicOwner.WAKE_WORD,
                    onFinalResult = { text ->
                        val includesWakePhrase = targetPhrase in text.lowercase()
                        val isInFollowUpWindow = System.currentTimeMillis() < followUpUntilMillis
                        if (includesWakePhrase || isInFollowUpWindow) {
                            WakeWordEventBus.emitWake(text)
                            if (includesWakePhrase) {
                                followUpUntilMillis = System.currentTimeMillis() + WakeWordPolicy.FOLLOW_UP_WINDOW_MS
                            }
                            val command = if (includesWakePhrase) {
                                IntentParser.stripWakePhrase(text, settings.wakeWordPhrase)
                            } else {
                                text.trim()
                            }
                            val isFollowUpCommand = !includesWakePhrase
                            if (command.isBlank()) {
                                // Only the wake phrase was spoken. Listen once more for the actual
                                // command and execute it without pulling JARVIS to the foreground.
                                recognizer.startListening(
                                    language = settings.language,
                                    owner = MicOwner.WAKE_WORD,
                                    onFinalResult = { spokenCommand ->
                                        loopJob?.let { parentJob ->
                                            serviceScope.launch(parentJob) {
                                                try {
                                                    processBackgroundCommand(spokenCommand, ignoreUnknown = true)
                                                } finally {
                                                    cycleCompleted = true
                                                }
                                            }
                                        } ?: run { cycleCompleted = true }
                                    },
                                    onError = { message ->
                                        cycleError = true
                                        cycleCompleted = true
                                        if (WakeWordPolicy.isPermissionError(message)) {
                                            ServiceStatusBus.recordWakeError(message)
                                        }
                                    }
                                )
                            } else {
                                loopJob?.let { parentJob ->
                                    serviceScope.launch(parentJob) {
                                        try {
                                            processBackgroundCommand(command, ignoreUnknown = isFollowUpCommand)
                                        } finally {
                                            cycleCompleted = true
                                        }
                                    }
                                } ?: run { cycleCompleted = true }
                            }
                        } else {
                            cycleCompleted = true
                        }
                    },
                    onError = { message ->
                        cycleCompleted = true
                        cycleError = true
                        if (WakeWordPolicy.isPermissionError(message)) {
                            ServiceStatusBus.recordWakeError(message)
                        }
                    }
                )

                var waited = 0
                while (!cycleCompleted && waited < WakeWordPolicy.RECOGNITION_CYCLE_TIMEOUT_MS) {
                    delay(250)
                    waited += 250
                }
                recognizer.stopListening(MicOwner.WAKE_WORD)
                releaseWakeLock()
                if (cycleError) publishWakeOrbState()
                delay(WakeWordPolicy.nextCycleDelayMillis(powerSaveMode, previousError = cycleError))
            }
        }
    }

    private fun publishWakeOrbState() {
        val phase = WakeWordPolicy.phaseFor(
            status = ServiceStatusBus.wake.value,
            followUpActive = System.currentTimeMillis() < followUpUntilMillis
        )
        OrbStateBus.applyWakePhase(WakeWordPolicy.orbStateFor(phase))
    }

    private suspend fun processBackgroundCommand(command: String, ignoreUnknown: Boolean = false) {
        ServiceStatusBus.updateWake(ServiceCommand.START, "Working on a voice request")
        promoteToForeground("Working on your request…", microphonePermitted = true)
        publishWakeOrbState()
        try {
            backgroundCommandDispatcher.process(command, ignoreUnknown) { progress ->
                ServiceStatusBus.updateWake(ServiceCommand.START, progress)
                promoteToForeground(progress, microphonePermitted = true)
                publishWakeOrbState()
            }
        } finally {
            if (currentCoroutineContext().isActive && loopJob?.isActive == true && hasMicrophonePermission()) {
                followUpUntilMillis = System.currentTimeMillis() + WakeWordPolicy.FOLLOW_UP_WINDOW_MS
                ServiceStatusBus.updateWake(ServiceCommand.START, "Listening for your next instruction")
                promoteToForeground("Listening for your next instruction…", microphonePermitted = true)
                publishWakeOrbState()
            }
        }
    }

    private fun pauseService() {
        loopJob?.cancel()
        loopJob = null
        releaseWakeLock()
        recognizer.stopListening(MicOwner.WAKE_WORD)
        ServiceStatusBus.updateWake(ServiceCommand.PAUSE, "Paused by user")
        recognizer.setWakeWordServiceActive(false)
        OrbStateBus.applyWakePhase(OrbVisualState.IDLE)
        demoteToNotification("Paused — microphone released")
    }

    private fun cancelActiveTask() {
        loopJob?.cancel()
        loopJob = null
        recognizer.stopListening(MicOwner.WAKE_WORD)
        releaseWakeLock()
        followUpUntilMillis = 0L
        ServiceStatusBus.updateWake(ServiceCommand.START, "Task canceled; listening for wake word")
        publishWakeOrbState()
        if (checkStartupPrerequisites()) startWakeLoop()
    }

    private fun stopService(detail: String) {
        loopJob?.cancel()
        loopJob = null
        releaseWakeLock()
        recognizer.stopListening(MicOwner.WAKE_WORD)
        satisfyForegroundStartContract("Stopping wake-word service")
        ServiceStatusBus.updateWake(ServiceCommand.STOP, detail)
        ServiceStatusBus.updateWakeRuntime(foregroundActive = false, wakeLockHeld = false)
        recognizer.setWakeWordServiceActive(false)
        OrbStateBus.applyWakePhase(OrbVisualState.IDLE)
        _isRunning.value = false
        cancelNotification()
        stopSelf()
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(PowerManager::class.java) ?: return
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:wake_word").apply {
                setReferenceCounted(false)
            }
        }
        runCatching { wakeLock?.takeIf { !it.isHeld }?.acquire(60_000L) }
        ServiceStatusBus.updateWakeRuntime(wakeLockHeld = wakeLock?.isHeld == true)
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        ServiceStatusBus.updateWakeRuntime(wakeLockHeld = wakeLock?.isHeld == true)
    }

    private fun startForegroundWithType(notification: Notification, microphonePermitted: Boolean) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !microphonePermitted ->
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && microphonePermitted ->
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else -> startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun promoteToForeground(statusText: String, microphonePermitted: Boolean) {
        val notification = buildNotification(statusText)
        if (foregroundStarted && startContractSatisfied) {
            try {
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                ServiceStatusBus.recordWakeError("Notification update blocked")
            }
            ServiceStatusBus.updateWakeRuntime(foregroundActive = true)
            return
        }
        try {
            startForegroundWithType(notification, microphonePermitted)
        } catch (err: SecurityException) {
            // Android 14+/16 rejects a microphone FGS when the app is not eligible
            // (background while-in-use restriction) or the type permission is missing.
            onForegroundStartRejected(err)
            return
        } catch (err: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) is an IllegalStateException.
            onForegroundStartRejected(err)
            return
        }
        foregroundStarted = true
        startContractSatisfied = true
        ServiceStatusBus.updateWakeRuntime(foregroundActive = true)
    }

    /**
     * The platform refused the foreground start. Report it honestly instead of
     * crashing, and stop the loop so a retry cannot spin in the background.
     */
    private fun onForegroundStartRejected(err: Exception) {
        ServiceStatusBus.recordWakeError(
            "Foreground voice blocked by Android: ${err.message?.take(80) ?: err.javaClass.simpleName}"
        )
        ServiceStatusBus.updateWake(
            ServiceCommand.ERROR,
            "Background voice not permitted right now",
            "Open JARVIS and start voice from the app, or check battery restrictions"
        )
        loopJob?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * If the service was launched with startForegroundService (for example Pause/Stop or a
     * permission-revoked start), Android requires startForeground() before the service can
     * demote or stop. Use the non-microphone special-use type when available and detach/remove
     * immediately so no foreground microphone or long-lived FGS is kept without permission.
     */
    private fun satisfyForegroundStartContract(statusText: String) {
        if (startContractSatisfied) return
        runCatching {
            startForegroundWithType(buildNotification(statusText), microphonePermitted = false)
            startContractSatisfied = true
            foregroundStarted = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        ServiceStatusBus.updateWakeRuntime(foregroundActive = false)
    }

    /** Keeps a visible status notification while paused without holding the microphone FGS type. */
    private fun demoteToNotification(statusText: String) {
        val notification = buildNotification(statusText)
        // Every startForegroundService request (including pause or permission loss) must be
        // answered with startForeground before the service can demote to a plain notification.
        if (!startContractSatisfied) {
            runCatching {
                startForegroundWithType(notification, microphonePermitted = false)
                startContractSatisfied = true
                foregroundStarted = false
            }.onFailure {
                ServiceStatusBus.recordWakeError("Notification update failed")
            }
        }
        if (startContractSatisfied) {
            // Detach so the notification stays visible after leaving the foreground state.
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        }
        foregroundStarted = false
        ServiceStatusBus.updateWakeRuntime(foregroundActive = false)
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            ServiceStatusBus.recordWakeError("Notification update blocked")
        }
    }

    private fun cancelNotification() {
        satisfyForegroundStartContract("Stopping wake-word service")
        if (foregroundStarted) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        ServiceStatusBus.updateWakeRuntime(foregroundActive = false)
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceWakeWordService::class.java).setAction(ACTION_STOP),
            flags
        )
        val pauseIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, VoiceWakeWordService::class.java).setAction(ACTION_PAUSE),
            flags
        )
        val resumeIntent = PendingIntent.getForegroundService(
            this,
            4,
            Intent(this, VoiceWakeWordService::class.java).setAction(ACTION_RESUME),
            flags
        )
        val cancelTaskIntent = PendingIntent.getService(
            this,
            5,
            Intent(this, VoiceWakeWordService::class.java).setAction(ACTION_CANCEL_TASK),
            flags
        )
        val state = ServiceStatusBus.wake.value.state
        val taskActive = ServiceStatusBus.wake.value.detail.startsWith("Step ") ||
            ServiceStatusBus.wake.value.detail.contains("Working", ignoreCase = true)
        val primaryActionLabel = when {
            state == AssistantServiceState.PAUSED -> "Resume"
            taskActive -> "Cancel task"
            else -> "Pause"
        }
        return NotificationCompat.Builder(this, JarvisApplication.CHANNEL_VOICE)
            .setContentTitle("JARVIS AI · ${state.name.replace('_', ' ')}")
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(
                0,
                primaryActionLabel,
                when {
                    state == AssistantServiceState.PAUSED -> resumeIntent
                    taskActive -> cancelTaskIntent
                    else -> pauseIntent
                }
            )
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        loopJob?.cancel()
        releaseWakeLock()
        recognizer.stopListening(MicOwner.WAKE_WORD)
        _isRunning.value = false
        recognizer.setWakeWordServiceActive(false)
        OrbStateBus.applyWakePhase(OrbVisualState.IDLE)
        if (ServiceStatusBus.wake.value.state != AssistantServiceState.STOPPED) {
            ServiceStatusBus.updateWake(ServiceCommand.STOP, "Service destroyed")
        }
        cancelNotification()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.jarvisai.assistant.action.START_WAKE"
        const val ACTION_PAUSE = "com.jarvisai.assistant.action.PAUSE_WAKE"
        const val ACTION_RESUME = "com.jarvisai.assistant.action.RESUME_WAKE"
        const val ACTION_STOP = "com.jarvisai.assistant.action.STOP_WAKE"
        const val ACTION_RESTART = "com.jarvisai.assistant.action.RESTART_WAKE"
        const val ACTION_CANCEL_TASK = "com.jarvisai.assistant.action.CANCEL_TASK"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
        const val EXTRA_WAKE_TRANSCRIPT = "extra_wake_transcript"
        private const val NOTIFICATION_ID = 2001

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}

data class CapturedNotification(
    val packageName: String,
    val title: String,
    val text: String,
    val timestamp: Long
)

class JarvisNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _connected.value = true
    }

    override fun onListenerDisconnected() {
        _connected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val extras = sbn?.notification?.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val item = CapturedNotification(
            packageName = sbn.packageName.orEmpty(),
            title = title,
            text = text,
            timestamp = sbn.postTime
        )
        _recentNotifications.value = (listOf(item) + _recentNotifications.value).take(20)
    }

    companion object {
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private val _recentNotifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
        val recentNotifications: StateFlow<List<CapturedNotification>> = _recentNotifications.asStateFlow()
    }
}
