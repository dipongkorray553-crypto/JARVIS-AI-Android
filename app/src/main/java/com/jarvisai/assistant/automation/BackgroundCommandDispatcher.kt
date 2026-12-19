package com.jarvisai.assistant.automation

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.JarvisApplication
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.domain.IntentParser
import com.jarvisai.assistant.domain.PersonalizationReply
import com.jarvisai.assistant.domain.PersonalizationSettings
import com.jarvisai.assistant.presentation.MainActivity
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.voice.VoiceOutputEngine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/**
 * Executes allowlisted commands heard by the wake-word service while JARVIS is in the
 * background. It never parses raw AI output and never performs sensitive actions without the
 * existing confirmation screen.
 */
class BackgroundCommandDispatcher(
    private val context: Context,
    private val automationManager: PhoneAutomationManager,
    private val settingsStore: AppSettingsStore,
    private val voiceOutput: VoiceOutputEngine,
    private val personalizationStore: PersonalizationStore,
    private val productivityRepository: ProductivityRepository
) {

    suspend fun process(
        transcript: String,
        ignoreUnknown: Boolean = false,
        onProgress: (String) -> Unit = {}
    ) {
        val text = transcript.trim()
        if (text.isEmpty()) return

        val settings = settingsStore.settingsFlow.first()
        val personalization = personalizationStore.current()
        val intents = IntentParser.parseSequence(text, System.currentTimeMillis())
        if (intents.isEmpty()) return
        if (!DeviceActionPolicy.allowsChain(intents)) {
            speak(
                "This command chain contains a sensitive action before its last step. I stopped without running it. Give the sensitive action as a separate command.",
                personalization,
                settings.language.code
            )
            return
        }

        for ((index, intent) in intents.withIndex()) {
            currentCoroutineContext().ensureActive()
            onProgress(if (intents.size == 1) "Working on your voice request" else "Step ${index + 1} of ${intents.size}: ${intentLabel(intent)}")

            if (intent is AssistantIntent.SaveNote) {
                productivityRepository.saveNote("Voice Note", intent.content)
                continue
            }

            if (intent is AssistantIntent.WhatsAppMessageConfirm) {
                speak(
                    "I found a WhatsApp message request. Please review the contact and exact message in JARVIS before I prepare it.",
                    personalization,
                    settings.language.code
                )
                openUi(PendingSensitiveAction.WhatsAppMessage(intent.target, intent.body))
                notifyActionReview(PendingSensitiveAction.WhatsAppMessage(intent.target, intent.body))
                return
            }

            if (intent is AssistantIntent.OpenOcrScanner || intent is AssistantIntent.OpenQrScanner) {
                speak("Open JARVIS to use the scanner.", personalization, settings.language.code)
                return
            }

            if (intent == AssistantIntent.None && ignoreUnknown) {
                speak("I did not catch a supported command. You can say Hey Jarvis to start again.", personalization, settings.language.code)
                return
            }

            val outcome = automationManager.execute(intent)
            if (outcome.pendingConfirmation != null) {
                speak("Please review and confirm step ${index + 1} in JARVIS. I paused the remaining steps.", personalization, settings.language.code)
                openUi(outcome.pendingConfirmation)
                notifyActionReview(outcome.pendingConfirmation)
                return
            }

            if (intent == AssistantIntent.None || !outcome.success) {
                speak(
                    if (ignoreUnknown) "I did not catch a supported command. You can say Hey Jarvis to start again."
                    else "I could not complete step ${index + 1}: ${outcome.message}",
                    personalization,
                    settings.language.code
                )
                if (!ignoreUnknown) openUi()
                return
            }
        }

        speak(
            if (intents.size == 1) "Done. ${intents.last().let(::intentLabel)}"
            else "Done. Completed all ${intents.size} steps.",
            personalization,
            settings.language.code
        )
    }

    private fun speak(
        message: String,
        personalization: PersonalizationSettings,
        languageCode: String
    ) {
        voiceOutput.speak(
            PersonalizationReply.decorate(message, personalization, languageCode)
        )
    }

    private fun openUi(action: PendingSensitiveAction? = null) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            action?.let { putPendingActionExtras(it) }
        }
        runCatching { context.startActivity(intent) }
    }

    private fun notifyActionReview(action: PendingSensitiveAction) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val open = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putPendingActionExtras(action)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WHATSAPP_REVIEW_REQUEST,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            NotificationManagerCompat.from(context).notify(
                WHATSAPP_REVIEW_NOTIFICATION,
                NotificationCompat.Builder(context, JarvisApplication.CHANNEL_VOICE)
                    .setSmallIcon(com.jarvisai.assistant.R.drawable.ic_notification)
                    .setContentTitle("JARVIS · Action needs review")
                    .setContentText("Tap to review and confirm in JARVIS.")
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .build()
            )
        }
    }

    private fun Intent.putPendingActionExtras(action: PendingSensitiveAction) {
        val kind = when (action) {
            is PendingSensitiveAction.Call -> MainActivity.PENDING_ACTION_CALL
            is PendingSensitiveAction.Sms -> MainActivity.PENDING_ACTION_SMS
            is PendingSensitiveAction.WhatsAppVideoCall -> MainActivity.PENDING_ACTION_WHATSAPP_CALL
            is PendingSensitiveAction.WhatsAppMessage -> MainActivity.PENDING_ACTION_WHATSAPP_MESSAGE
        }
        val target = when (action) {
            is PendingSensitiveAction.Call -> action.target
            is PendingSensitiveAction.Sms -> action.recipient
            is PendingSensitiveAction.WhatsAppVideoCall -> action.target
            is PendingSensitiveAction.WhatsAppMessage -> action.target
        }
        val body = when (action) {
            is PendingSensitiveAction.Sms -> action.body
            is PendingSensitiveAction.WhatsAppMessage -> action.body
            else -> ""
        }
        putExtra(MainActivity.EXTRA_PENDING_ACTION_KIND, kind)
        putExtra(MainActivity.EXTRA_PENDING_ACTION_TARGET, target)
        putExtra(MainActivity.EXTRA_PENDING_ACTION_BODY, body)
    }

    private fun intentLabel(intent: AssistantIntent): String = when (intent) {
        is AssistantIntent.Flashlight -> if (intent.enabled) "turn on flashlight" else "turn off flashlight"
        AssistantIntent.IncreaseVolume -> "increase volume"
        AssistantIntent.DecreaseVolume -> "decrease volume"
        AssistantIntent.MuteMedia -> "mute media"
        AssistantIntent.IncreaseBrightness -> "increase brightness"
        AssistantIntent.DecreaseBrightness -> "decrease brightness"
        AssistantIntent.OpenYouTube -> "open YouTube"
        is AssistantIntent.SearchYouTube -> "search YouTube"
        AssistantIntent.OpenWifiSettings -> "open Wi-Fi settings"
        AssistantIntent.OpenBluetoothSettings -> "open Bluetooth settings"
        AssistantIntent.BatteryStatus -> "check battery"
        AssistantIntent.MediaPlayPause -> "toggle media playback"
        AssistantIntent.MediaNext -> "skip media"
        is AssistantIntent.SaveNote -> "save note"
        is AssistantIntent.SetAlarm -> "set reminder"
        is AssistantIntent.LaunchAppByName -> "open ${intent.appName}"
        is AssistantIntent.CallContactConfirm -> "call ${intent.target}"
        is AssistantIntent.SendSmsConfirm -> "send a text message"
        is AssistantIntent.WhatsAppVideoCallConfirm -> "open a WhatsApp call"
        is AssistantIntent.WhatsAppMessageConfirm -> "prepare a WhatsApp message"
        AssistantIntent.TakeScreenshot -> "take screenshot"
        AssistantIntent.OpenPowerMenu -> "open power menu"
        AssistantIntent.OpenInstagram -> "open Instagram"
        AssistantIntent.OpenInstagramReels -> "open Instagram Reels"
        AssistantIntent.OpenOcrScanner -> "open OCR scanner"
        AssistantIntent.OpenQrScanner -> "open QR scanner"
        AssistantIntent.EnableBackgroundMode -> "enable background mode"
        AssistantIntent.DisableBackgroundMode -> "disable background mode"
        AssistantIntent.ReadNotifications -> "read notifications"
        AssistantIntent.None -> "unknown command"
    }

    private companion object {
        const val WHATSAPP_REVIEW_REQUEST = 7621
        const val WHATSAPP_REVIEW_NOTIFICATION = 7622
    }
}
