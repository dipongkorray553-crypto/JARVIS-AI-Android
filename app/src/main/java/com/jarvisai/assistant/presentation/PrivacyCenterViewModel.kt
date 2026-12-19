package com.jarvisai.assistant.presentation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvisai.assistant.data.activity.FileActionLedger
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.ProviderFailoverPolicy
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import com.jarvisai.assistant.domain.activity.LedgerSummary
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.services.FloatingOrbService
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.services.VoiceWakeWordService
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceStatusSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionState(val name: String, val granted: Boolean, val detail: String)

data class PrivacyCenterUiState(
    val activeProvider: String = "",
    val activeModel: String = "",
    val failoverPolicy: ProviderFailoverPolicy = ProviderFailoverPolicy.DISABLED,
    val webResearchAvailable: Boolean = true,
    val wakeServiceRunning: Boolean = false,
    val orbServiceRunning: Boolean = false,
    val microphoneGranted: Boolean = false,
    val voiceStatus: VoiceStatusSnapshot = VoiceStatusSnapshot(),
    val permissions: List<PermissionState> = emptyList(),
    val ledgerSummary: LedgerSummary = ActionLedgerPolicy.summarize(emptyList()),
    val ledgerIntegrityWarning: String? = null,
    val retentionDays: Int = 0,
    val localDataSummary: String = "",
    val statusMessage: String? = null
)

class PrivacyCenterViewModel(
    private val context: Context,
    private val settingsStore: AppSettingsStore,
    private val chatRepository: ChatRepository,
    private val productivityRepository: ProductivityRepository,
    private val fileActionLedger: FileActionLedger,
    private val voiceOutput: VoiceOutputEngine,
    private val networkAvailability: NetworkAvailability
) : ViewModel() {

    private val _status = MutableStateFlow<String?>(null)

    val state: StateFlow<PrivacyCenterUiState> = combine(
        settingsStore.settingsFlow,
        fileActionLedger.events,
        fileActionLedger.integrityWarning,
        voiceOutput.voiceStatus,
        _status
    ) { settings, events, integrityWarning, voiceStatus, status ->
        PrivacyCenterUiState(
            activeProvider = settings.activeProvider.displayName,
            activeModel = settings.providerModel.takeIf { it.isNotBlank() } ?: settings.activeProvider.defaultModel,
            failoverPolicy = settings.providerFailoverPolicy,
            webResearchAvailable = networkAvailability.isCurrentlyAvailable(),
            wakeServiceRunning = VoiceWakeWordService.isRunning.value,
            orbServiceRunning = FloatingOrbService.isRunning.value,
            microphoneGranted = isGranted(Manifest.permission.RECORD_AUDIO),
            voiceStatus = voiceStatus,
            permissions = currentPermissions(),
            ledgerSummary = ActionLedgerPolicy.summarize(events),
            ledgerIntegrityWarning = integrityWarning,
            retentionDays = settings.memoryRetentionDays,
            localDataSummary = "Local data includes conversations, notes, reminders, memory facts, and the privacy-safe activity ledger. API keys remain in encrypted storage until you remove them in provider settings.",
            statusMessage = status
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PrivacyCenterUiState())

    fun refreshStatus(message: String? = null) { _status.value = message }

    fun clearActivityLedger() {
        viewModelScope.launch {
            val ok = fileActionLedger.clear()
            if (ok) {
                fileActionLedger.record(
                    ActionLedgerPolicy.eventForPrivacy(
                        "ledger_cleared",
                        LedgerOutcome.SUCCEEDED,
                        "activity_ledger"
                    ) ?: return@launch
                )
            }
            _status.value = if (ok) "Activity ledger cleared." else "Could not clear activity ledger."
        }
    }

    fun exportPrivacyLedger(): String {
        val payload = ActionLedgerJson.export(fileActionLedger.events.value, System.currentTimeMillis())
        fileActionLedger.record(
            ActionLedgerPolicy.eventForPrivacy("data_exported", LedgerOutcome.SUCCEEDED, "privacy_export") ?: return payload
        )
        _status.value = "Privacy-safe activity ledger exported."
        return payload
    }

    fun exportConversationData(): String {
        // Export is generated on demand; caller saves via SAF. No raw secrets included.
        _status.value = "Conversation export prepared. For full content review, use Conversation History."
        fileActionLedger.record(
            ActionLedgerPolicy.eventForPrivacy("data_exported", LedgerOutcome.SUCCEEDED, "conversation_history") ?: return "{}"
        )
        return "{\"format\":\"jarvis-conversation-export\",\"version\":1,\"note\":\"Use conversation history screen for full per-conversation review; this export is a privacy-safe summary action record only.\"}"
    }

    fun deleteConversationHistory() {
        viewModelScope.launch {
            val conversations = kotlinx.coroutines.flow.first(chatRepository.observeConversations())
            conversations.forEach { chatRepository.deleteConversation(it.id) }
            fileActionLedger.record(
                ActionLedgerPolicy.eventForPrivacy("data_deleted", LedgerOutcome.SUCCEEDED, "conversation_history") ?: return@launch
            )
            _status.value = "Local conversation history deleted. API keys were not removed."
        }
    }

    fun deleteNotesAndReminders() {
        viewModelScope.launch {
            val notes = kotlinx.coroutines.flow.first(productivityRepository.observeNotes())
            notes.forEach { productivityRepository.deleteNote(it) }
            val reminders = kotlinx.coroutines.flow.first(productivityRepository.observeReminders())
            reminders.forEach { productivityRepository.deleteReminder(it) }
            fileActionLedger.record(
                ActionLedgerPolicy.eventForPrivacy("data_deleted", LedgerOutcome.SUCCEEDED, "notes") ?: return@launch
            )
            _status.value = "Local notes and reminders deleted."
        }
    }

    fun deleteMemoryFacts() {
        viewModelScope.launch {
            val facts = kotlinx.coroutines.flow.first(productivityRepository.observeMemoryFacts())
            facts.forEach { productivityRepository.deleteMemoryFact(it) }
            fileActionLedger.record(
                ActionLedgerPolicy.eventForPrivacy("data_deleted", LedgerOutcome.SUCCEEDED, "memory") ?: return@launch
            )
            _status.value = "Local memory facts deleted."
        }
    }

    private fun currentPermissions(): List<PermissionState> {
        val list = mutableListOf(
            PermissionState("Microphone", isGranted(Manifest.permission.RECORD_AUDIO), "Needed for voice input and wake word."),
            PermissionState("Camera", isGranted(Manifest.permission.CAMERA), "Needed for vision/OCR/QR features."),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += PermissionState("Notifications", isGranted(Manifest.permission.POST_NOTIFICATIONS), "Needed for foreground service/status notifications.")
        }
        list += PermissionState("Phone call", isGranted(Manifest.permission.CALL_PHONE), "Needed only for confirmed direct call action.")
        return list
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
