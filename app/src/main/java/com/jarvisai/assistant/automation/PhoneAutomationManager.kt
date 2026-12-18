package com.jarvisai.assistant.automation

import android.Manifest
import android.provider.AlarmClock
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.CallLaunchMode
import com.jarvisai.assistant.domain.DeviceActionDisposition
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.services.AlarmScheduler
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.utils.VisionScannerHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

data class AutomationOutcome(
    val success: Boolean,
    val message: String,
    val pendingConfirmation: PendingSensitiveAction? = null
)

/** One verified execution audit record. Success is only recorded from the real outcome. */
data class ActionAuditRecord(
    val actionId: String,
    val intentLabel: String,
    val success: Boolean,
    val message: String,
    val timestampMillis: Long,
    val requiresConfirmation: Boolean,
    val pendingConfirmation: Boolean
)

sealed interface PendingSensitiveAction {
    data class Call(val target: String) : PendingSensitiveAction
    data class Sms(val recipient: String, val body: String) : PendingSensitiveAction
    data class WhatsAppVideoCall(val target: String) : PendingSensitiveAction
    data class WhatsAppMessage(val target: String, val body: String) : PendingSensitiveAction
}

class PhoneAutomationManager(
    private val context: Context,
    private val settingsStore: AppSettingsStore
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastSettings = JarvisSettings()

    init {
        scope.launch {
            settingsStore.settingsFlow.collect { lastSettings = it }
        }
    }

    private val _flashlightOn = MutableStateFlow(false)
    val flashlightOn: StateFlow<Boolean> = _flashlightOn.asStateFlow()

    private val _auditLog = MutableStateFlow<List<ActionAuditRecord>>(emptyList())
    val auditLog: StateFlow<List<ActionAuditRecord>> = _auditLog.asStateFlow()

    private fun recordAudit(intent: AssistantIntent, outcome: AutomationOutcome) {
        val label = intent.javaClass.simpleName ?: "UnknownAction"
        val record = ActionAuditRecord(
            actionId = label.lowercase(),
            intentLabel = label,
            success = outcome.success,
            message = outcome.message,
            timestampMillis = System.currentTimeMillis(),
            requiresConfirmation = DeviceActionPolicy.requiresConfirmation(intent),
            pendingConfirmation = outcome.pendingConfirmation != null
        )
        _auditLog.value = (_auditLog.value + record).takeLast(50)
    }

    fun execute(intent: AssistantIntent): AutomationOutcome {
        val outcome = when (intent) {
            AssistantIntent.IncreaseVolume -> adjustVolume(AudioManager.ADJUST_RAISE, "Increased media volume.")
            AssistantIntent.DecreaseVolume -> adjustVolume(AudioManager.ADJUST_LOWER, "Decreased media volume.")
            AssistantIntent.MuteMedia -> adjustVolume(AudioManager.ADJUST_MUTE, "Muted media volume.")
            AssistantIntent.IncreaseBrightness -> adjustBrightness(delta = 45)
            AssistantIntent.DecreaseBrightness -> adjustBrightness(delta = -45)
            is AssistantIntent.Flashlight -> setFlashlight(intent.enabled)
            AssistantIntent.BatteryStatus -> readBatteryStatus()
            AssistantIntent.ReadNotifications -> readRecentNotifications()
            AssistantIntent.OpenWifiSettings -> openWifiPanel()
            AssistantIntent.OpenBluetoothSettings -> openBluetoothSettings()
            AssistantIntent.OpenYouTube -> {
                val outcome = launchPackageOrWeb("com.google.android.youtube", "https://www.youtube.com", "YouTube")
                keepBackgroundReady()
                if (lastSettings.backgroundCommandMode) {
                    outcome.copy(message = "YouTube opened. JARVIS will keep listening in the background.")
                } else {
                    outcome
                }
            }
            is AssistantIntent.SearchYouTube -> {
                val outcome = searchYouTube(intent.query)
                keepBackgroundReady()
                outcome
            }
            AssistantIntent.MediaPlayPause -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled media playback.")
            AssistantIntent.MediaNext -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to next track.")
            AssistantIntent.OpenInstagram -> {
                val outcome = launchPackageOrWeb("com.instagram.android", "https://www.instagram.com/reels/", "Instagram")
                keepBackgroundReady()
                outcome
            }
            AssistantIntent.OpenInstagramReels -> {
                val outcome = openInstagramReels()
                keepBackgroundReady()
                outcome
            }
            AssistantIntent.EnableBackgroundMode -> enableBackgroundMode()
            AssistantIntent.DisableBackgroundMode -> disableBackgroundMode()
            is AssistantIntent.SetAlarm -> setAlarm(intent)
            is AssistantIntent.WhatsAppVideoCallConfirm -> AutomationOutcome(
                success = true,
                message = "Confirmation required before opening a WhatsApp video call to ${intent.target}.",
                pendingConfirmation = PendingSensitiveAction.WhatsAppVideoCall(intent.target)
            )
            is AssistantIntent.WhatsAppMessageConfirm -> AutomationOutcome(
                success = true,
                message = "Review the recipient and message before preparing the WhatsApp draft.",
                pendingConfirmation = PendingSensitiveAction.WhatsAppMessage(intent.target, intent.body)
            )
            AssistantIntent.TakeScreenshot -> triggerAccessibilityScreenshot()
            AssistantIntent.OpenPowerMenu -> triggerAccessibilityPowerMenu()
            is AssistantIntent.CallContactConfirm -> AutomationOutcome(
                success = true,
                message = "Confirmation required before placing a call to ${intent.target}.",
                pendingConfirmation = PendingSensitiveAction.Call(intent.target)
            )
            is AssistantIntent.SendSmsConfirm -> AutomationOutcome(
                success = true,
                message = "Confirmation required before composing SMS to ${intent.recipient}.",
                pendingConfirmation = PendingSensitiveAction.Sms(intent.recipient, intent.body)
            )
            is AssistantIntent.LaunchAppByName -> launchAppByLabel(intent.appName)
            else -> when (DeviceActionPolicy.disposition(intent)) {
                DeviceActionDisposition.RUNS_IN_UI ->
                    AutomationOutcome(false, DeviceActionPolicy.nonExecutableReason(intent).orEmpty())
                DeviceActionDisposition.UNSUPPORTED ->
                    AutomationOutcome(false, DeviceActionPolicy.nonExecutableReason(intent).orEmpty())
                DeviceActionDisposition.REQUIRES_CONFIRMATION ->
                    AutomationOutcome(false, DeviceActionPolicy.nonExecutableReason(intent).orEmpty())
                DeviceActionDisposition.EXECUTE_DIRECTLY ->
                    AutomationOutcome(false, "Action is not available in this automation layer.")
            }
        }
        recordAudit(intent, outcome)
        return outcome
    }

    fun getCurrentVolumePercent(): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (current * 100) / max
    }

    fun setVolumePercent(percent: Int): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        return AutomationOutcome(true, "Media volume set to $percent%.")
    }

    private fun adjustVolume(direction: Int, msg: String): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return AutomationOutcome(true, msg)
    }

    fun getCurrentBrightnessPercent(): Int {
        val raw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return (raw * 100) / 255
    }

    fun setBrightnessPercent(percent: Int): AutomationOutcome {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return AutomationOutcome(false, "Allow 'Modify system settings' permission to adjust brightness.")
        }
        val clamped = ((percent.coerceIn(5, 100) / 100f) * 255).toInt()
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, clamped)
        return AutomationOutcome(true, "Screen brightness set to $percent%.")
    }

    private fun adjustBrightness(delta: Int): AutomationOutcome {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return AutomationOutcome(false, "Modify system settings permission is required to control brightness.")
        }
        val current = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val next = (current + delta).coerceIn(10, 255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
        val pct = (next * 100) / 255
        return AutomationOutcome(true, "Screen brightness adjusted to $pct%.")
    }

    fun setFlashlight(enabled: Boolean): AutomationOutcome {
        return runCatching {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return AutomationOutcome(false, "No camera flash hardware found on this device.")

            cameraManager.setTorchMode(cameraId, enabled)
            _flashlightOn.value = enabled
            AutomationOutcome(true, if (enabled) "Flashlight turned ON." else "Flashlight turned OFF.")
        }.getOrElse { err ->
            AutomationOutcome(false, "Unable to toggle flashlight: ${err.message}")
        }
    }

    fun readBatteryStatus(): AutomationOutcome {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = tempTenths / 10f
        val stateLabel = if (charging) "Charging" else "Discharging"
        return AutomationOutcome(true, "Battery is at $pct% ($stateLabel, ${tempC}°C).")
    }

    /**
     * Reads only what the authorized notification listener already captured.
     * It never asks Android for more access and reports the real blocker.
     */
    fun readRecentNotifications(): AutomationOutcome {
        if (!com.jarvisai.assistant.services.JarvisNotificationListenerService.connected.value) {
            return AutomationOutcome(
                false,
                "Notification access is not enabled. Grant Notification Access in Android settings to let JARVIS read notifications."
            )
        }
        val items = com.jarvisai.assistant.services.JarvisNotificationListenerService.recentNotifications.value
        if (items.isEmpty()) {
            return AutomationOutcome(false, "No notifications available right now.")
        }
        val spoken = items.take(5).joinToString(". ") { item ->
            val app = item.packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            val body = item.title.ifBlank { item.text }.take(60)
            "$app: $body"
        }
        return AutomationOutcome(true, "You have ${items.size} recent notifications. $spoken")
    }

    private fun openWifiPanel(): AutomationOutcome {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return AutomationOutcome(true, "Opened Wi-Fi settings panel (Android prohibits silent background toggling).")
    }

    private fun openBluetoothSettings(): AutomationOutcome {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return AutomationOutcome(true, "Opened Bluetooth settings.")
    }

    private fun searchYouTube(query: String): AutomationOutcome {
        val cleanQuery = query.trim()
        val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}")
        val ytIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(ytIntent)
            AutomationOutcome(true, "Searching YouTube for \"$cleanQuery\".")
        }.getOrElse {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            AutomationOutcome(true, "Opened YouTube web search for \"$cleanQuery\".")
        }
    }

    private fun dispatchMediaKey(keyCode: Int, message: String): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return AutomationOutcome(true, message)
    }

    private fun launchPackageOrWeb(pkg: String, fallbackUrl: String, label: String): AutomationOutcome {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return AutomationOutcome(true, "Launched $label.")
    }

    private fun launchAppByLabel(appName: String): AutomationOutcome {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().contains(appName.trim(), ignoreCase = true)
        }
        if (match != null) {
            val pkg = match.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return AutomationOutcome(true, "Launched ${match.loadLabel(pm)}.")
            }
        }
        return AutomationOutcome(false, "Could not find an installed app matching \"$appName\".")
    }

    private fun triggerAccessibilityScreenshot(): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Permissions to take screenshots.")
        val ok = service.takeSystemScreenshot()
        return AutomationOutcome(ok, if (ok) "Screenshot captured." else "Screenshot action failed on this Android version.")
    }

    private fun triggerAccessibilityPowerMenu(): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Permissions to open the power menu.")
        val ok = service.openSystemPowerDialog()
        return AutomationOutcome(ok, if (ok) "Opened power dialog." else "Could not open power dialog.")
    }

    fun executeConfirmedCall(target: String): AutomationOutcome {
        val sanitized = DeviceActionPolicy.sanitizedPhoneTarget(target)
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val mode = DeviceActionPolicy.callLaunchMode(hasCallPerm, target)
        val action = if (mode == CallLaunchMode.DIRECT_CALL) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(sanitized.ifEmpty { target })}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            AutomationOutcome(true, if (action == Intent.ACTION_CALL) "Calling $target..." else "Opened dialer for $target.")
        }.getOrElse { err ->
            AutomationOutcome(false, "Could not open the dialer or place the call: ${err.message ?: "no activity available"}")
        }
    }

    fun executeConfirmedSms(recipient: String, body: String): AutomationOutcome {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(recipient)}")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            AutomationOutcome(true, "Opened messaging composer for $recipient with your message pre-filled.")
        }.getOrElse { err ->
            AutomationOutcome(false, "Could not open a messaging composer: ${err.message ?: "no SMS app available"}")
        }
    }

    fun executeConfirmedWhatsAppVideoCall(target: String): AutomationOutcome {
        val digits = DeviceActionPolicy.sanitizedPhoneTarget(target)
        if (digits.replace("+", "").length >= 7) {
            val chatUri = Uri.parse("https://wa.me/${digits.trimStart('+')}")
            val appIntent = Intent(Intent.ACTION_VIEW, chatUri).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(appIntent)
                AutomationOutcome(
                    true,
                    "WhatsApp chat with $digits is open. Tap the video-call button to start the call."
                )
            }.getOrElse {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, chatUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    AutomationOutcome(true, "Opened WhatsApp chat link for $digits in a browser.")
                }.getOrElse { err ->
                    AutomationOutcome(false, "Could not open WhatsApp: ${err.message}")
                }
            }
        }

        val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
            ?: return AutomationOutcome(false, "WhatsApp is not installed. Install it to place a video call.")
        return runCatching {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            AutomationOutcome(true, "WhatsApp is open. Find \"$target\" and tap the video-call button.")
        }.getOrElse { err ->
            AutomationOutcome(false, "Could not open WhatsApp: ${err.message}")
        }
    }

    /** Opens WhatsApp and fills a draft after the user has reviewed the exact recipient and text.
     * JARVIS deliberately leaves the final Send action to the user inside WhatsApp. */
    fun executeConfirmedWhatsAppMessage(target: String, body: String): AutomationOutcome {
        val cleanTarget = target.trim().take(100)
        val cleanBody = body.trim().take(4000)
        if (cleanTarget.isBlank() || cleanBody.isBlank()) {
            return AutomationOutcome(false, "A contact name and message are required.")
        }
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(
                false,
                "Enable JARVIS Accessibility in Permissions to prepare a WhatsApp draft."
            )
        return service.openWhatsAppDraft(cleanTarget, cleanBody)
    }

    private fun keepBackgroundReady() {
        if (!lastSettings.backgroundCommandMode) return
        JarvisServiceController.resumeWake(context)
        if (lastSettings.floatingOrbEnabled) JarvisServiceController.resumeOrb(context)
    }

    private fun enableBackgroundMode(): AutomationOutcome {
        scope.launch {
            settingsStore.setBackgroundCommandMode(true)
            settingsStore.setWakeWordEnabled(true)
        }
        JarvisServiceController.startWake(context)
        if (lastSettings.floatingOrbEnabled) JarvisServiceController.resumeOrb(context)
        return AutomationOutcome(
            true,
            "Background command mode is on. I will keep listening for your commands."
        )
    }

    private fun disableBackgroundMode(): AutomationOutcome {
        scope.launch { settingsStore.setBackgroundCommandMode(false) }
        JarvisServiceController.stopWake(context)
        return AutomationOutcome(true, "Background command mode is off.")
    }

    private fun openInstagramReels(): AutomationOutcome {
        val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("instagram://reels")).apply {
            setPackage("com.instagram.android")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(deepLink)
            AutomationOutcome(true, "Opened Instagram Reels.")
        }.getOrElse {
            val launcher = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
            if (launcher != null) {
                runCatching {
                    launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launcher)
                    AutomationOutcome(true, "Instagram is open. Reels is available from the bottom bar.")
                }.getOrElse {
                    openReelsWebFallback()
                }
            } else {
                openReelsWebFallback()
            }
        }
    }

    private fun openReelsWebFallback(): AutomationOutcome = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/reels/"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        AutomationOutcome(true, "Opened Instagram Reels in your browser.")
    }.getOrElse { err ->
        AutomationOutcome(false, "Could not open Instagram Reels: ${err.message}")
    }

    private fun setAlarm(intent: AssistantIntent.SetAlarm): AutomationOutcome {
        val calendar = Calendar.getInstance().apply { timeInMillis = intent.triggerAtMillis }
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val formatted = VisionScannerHelper.formatTimestamp(intent.triggerAtMillis)

        // Android's Clock intent sets a time but cannot carry a calendar date. Use it only for
        // time-only requests; dated commands go straight to the exact in-app alarm.
        if (!intent.hasExplicitDate) {
            val clockIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, intent.label.take(80))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (clockIntent.resolveActivity(context.packageManager) != null) {
                return runCatching {
                    context.startActivity(clockIntent)
                    AutomationOutcome(true, "System Clock alarm set for $formatted.")
                }.getOrElse {
                    AlarmScheduler.schedule(context, intent.triggerAtMillis, intent.label)
                }
            }
        }
        return AlarmScheduler.schedule(context, intent.triggerAtMillis, intent.label)
    }

    private fun openWriteSettingsPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
