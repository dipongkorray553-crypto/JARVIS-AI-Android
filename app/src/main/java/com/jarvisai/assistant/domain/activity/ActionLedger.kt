package com.jarvisai.assistant.domain.activity

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.domain.AssistantIntent
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * Local, privacy-safe audit event categories.
 *
 * The ledger is intentionally a closed model: labels and action ids are
 * derived from allowlists, never from raw user input, messages, contacts,
 * search queries or provider text.
 */
enum class LedgerCategory(val wire: String) {
    ACTION("action"),
    CONFIRMATION("confirmation"),
    SKILL("skill"),
    PROVIDER("provider"),
    WEB_RESEARCH("web_research"),
    VOICE("voice"),
    PRIVACY("privacy");

    companion object {
        fun fromWire(value: String?): LedgerCategory? = entries.firstOrNull { it.wire == value }
    }
}

enum class LedgerOutcome(val wire: String) {
    SUCCEEDED("succeeded"),
    FAILED("failed"),
    AWAITING_CONFIRMATION("awaiting_confirmation"),
    CONFIRMED("confirmed"),
    CANCELLED("cancelled");

    companion object {
        fun fromWire(value: String?): LedgerOutcome? = entries.firstOrNull { it.wire == value }
    }
}

/** Timeline filters exposed by the Activity Timeline screen. */
enum class LedgerFilter { ALL, ACTIONS, CONFIRMATIONS, SKILLS, PROVIDER, VOICE, PRIVACY }

/** One safe, local audit record. Raw user content is never part of this model. */
data class LedgerEvent(
    val id: String,
    val timestampMillis: Long,
    val category: LedgerCategory,
    val action: String,
    val label: String,
    val outcome: LedgerOutcome,
    val skillId: String? = null,
    /** Optional bounded safe metadata (allowlisted values only, never raw user content). */
    val detail: String? = null
)

/** Bounded, serialized local storage used by the automation layer. */
interface ActionLedger {
    val events: StateFlow<List<LedgerEvent>>

    /** Enqueues an event without blocking the caller. Never throws. */
    fun record(event: LedgerEvent)

    /** Deletes only the local ledger records. Returns true when storage is cleared. */
    suspend fun clear(): Boolean
}

/** Aggregate counts derived from the real current timeline records. */
data class LedgerSummary(
    val total: Int,
    val actions: Int,
    val confirmations: Int,
    val skills: Int,
    val succeeded: Int,
    val failed: Int,
    val awaitingConfirmation: Int,
    val confirmed: Int,
    val cancelled: Int,
    val provider: Int = 0,
    val webResearch: Int = 0,
    val voice: Int = 0,
    val privacy: Int = 0
)

/**
 * Pure allowlist and mapping policy for the action ledger.
 *
 * Every action id and display label is fixed here. No overload accepts raw
 * request text, message bodies, phone numbers, contact names, notes or
 * search queries, so sensitive content cannot enter the ledger by accident.
 */
object ActionLedgerPolicy {

    const val MAX_EVENTS = 500
    private const val MAX_SKILL_ID_CHARS = 80

    private val ACTION_LABELS: Map<String, String> = mapOf(
        "increase_volume" to "Increase volume",
        "decrease_volume" to "Decrease volume",
        "mute_media" to "Mute media",
        "increase_brightness" to "Increase brightness",
        "decrease_brightness" to "Decrease brightness",
        "flashlight_on" to "Flashlight on",
        "flashlight_off" to "Flashlight off",
        "battery_status" to "Check battery",
        "read_notifications" to "Read notifications",
        "open_wifi_settings" to "Open Wi-Fi settings",
        "open_bluetooth_settings" to "Open Bluetooth settings",
        "open_youtube" to "Open YouTube",
        "search_youtube" to "Search YouTube",
        "media_play_pause" to "Toggle media playback",
        "media_next" to "Skip media",
        "open_instagram" to "Open Instagram",
        "open_instagram_reels" to "Open Instagram Reels",
        "launch_app" to "Launch app",
        "save_note" to "Save note",
        "open_ocr_scanner" to "Open OCR scanner",
        "open_qr_scanner" to "Open QR scanner",
        "set_alarm" to "Set alarm",
        "enable_background_mode" to "Enable background mode",
        "disable_background_mode" to "Disable background mode",
        "take_screenshot" to "Take screenshot",
        "open_power_menu" to "Open power menu",
        "unsupported_command" to "Unsupported command",
        "set_volume" to "Set media volume",
        "set_brightness" to "Set brightness"
    )

    private val REQUEST_LABELS: Map<String, String> = mapOf(
        "call_request" to "Sensitive call",
        "sms_request" to "Sensitive SMS",
        "whatsapp_video_call_request" to "Sensitive WhatsApp video call",
        "whatsapp_message_request" to "Sensitive WhatsApp message"
    )

    private val CONFIRMED_LABELS: Map<String, String> = mapOf(
        "confirmed_call" to "Confirmed call",
        "confirmed_sms" to "Confirmed SMS",
        "confirmed_whatsapp_video_call" to "Confirmed WhatsApp video call",
        "confirmed_whatsapp_message" to "Confirmed WhatsApp message"
    )

    private val CANCELLED_LABELS: Map<String, String> = mapOf(
        "cancelled_call" to "Cancelled call",
        "cancelled_sms" to "Cancelled SMS",
        "cancelled_whatsapp_video_call" to "Cancelled WhatsApp video call",
        "cancelled_whatsapp_message" to "Cancelled WhatsApp message"
    )

    private val SKILL_LABELS: Set<String> = setOf(
        "Skill action succeeded",
        "Skill action failed",
        "Skill action needs confirmation",
        "Skill action cancelled",
        "Skill action denied",
        "Skill action unsupported",
        "Skill updated",
        "Skill already up to date",
        "Skill update failed",
        "Skill uninstalled",
        "Skill uninstall failed",
        "Skill rolled back",
        "Skill rollback failed",
        "Skill audit event"
    )

    private val PROVIDER_LABELS: Map<String, String> = mapOf(
        "provider_request_started" to "Provider request started",
        "provider_request_completed" to "Provider request completed",
        "provider_request_failed" to "Provider request failed",
        "provider_request_cancelled" to "Provider request cancelled",
        "provider_selected" to "Provider selected",
        "provider_failover" to "Provider failover",
        "provider_timeout" to "Provider timeout"
    )

    private val WEB_RESEARCH_LABELS: Map<String, String> = mapOf(
        "web_research_started" to "Web research started",
        "web_research_completed" to "Web research completed",
        "web_research_failed" to "Web research failed"
    )

    private val VOICE_LABELS: Map<String, String> = mapOf(
        "mic_session_started" to "Microphone session started",
        "mic_session_stopped" to "Microphone session stopped",
        "mic_session_failed" to "Microphone session failed",
        "tts_started" to "TTS started",
        "tts_completed" to "TTS completed",
        "tts_failed" to "TTS failed",
        "wake_word_error" to "Wake-word error"
    )

    private val PRIVACY_LABELS: Map<String, String> = mapOf(
        "data_exported" to "Data exported",
        "data_deleted" to "Data deleted",
        "ledger_cleared" to "Activity ledger cleared",
        "retention_applied" to "Retention applied",
        "permission_state_changed" to "Permission state changed"
    )

    private val ALLOWED_DETAILS: Set<String> = setOf(
        "openai", "gemini", "groq", "openrouter", "deepseek", "ollama_cloud", "termux_local", "local_brain",
        "timeout", "connection", "rate_limit", "server_error", "auth", "config", "invalid_request", "unknown", "cancelled",
        "consent_disabled", "local_only", "consented_cloud_failover",
        "stt", "tts", "wake_word", "microphone", "background_voice",
        "conversation_history", "notes", "reminders", "memory", "activity_ledger", "privacy_export",
        "granted", "denied", "unavailable"
    )

    private fun isSafeDetail(detail: String?): Boolean {
        if (detail == null) return true
        if (detail.length > 64) return false
        if (detail.any { it.code < 0x20 || it.code == 0x7F }) return false
        val normalized = detail.trim().lowercase()
        return normalized in ALLOWED_DETAILS
    }

    private fun sanitizeDetail(detail: String?): String? {
        val clean = detail?.trim()?.take(64)?.filter { it.code >= 0x20 && it.code != 0x7F }
        return clean?.takeIf { it.isNotBlank() && isSafeDetail(it) }
    }

    fun newId(): String = UUID.randomUUID().toString()

    /** Maps an executed/attempted intent to a fixed safe action id. */
    fun intentActionId(intent: AssistantIntent): String = when (intent) {
        AssistantIntent.IncreaseVolume -> "increase_volume"
        AssistantIntent.DecreaseVolume -> "decrease_volume"
        AssistantIntent.MuteMedia -> "mute_media"
        AssistantIntent.IncreaseBrightness -> "increase_brightness"
        AssistantIntent.DecreaseBrightness -> "decrease_brightness"
        is AssistantIntent.Flashlight -> if (intent.enabled) "flashlight_on" else "flashlight_off"
        AssistantIntent.BatteryStatus -> "battery_status"
        AssistantIntent.ReadNotifications -> "read_notifications"
        AssistantIntent.OpenWifiSettings -> "open_wifi_settings"
        AssistantIntent.OpenBluetoothSettings -> "open_bluetooth_settings"
        AssistantIntent.OpenYouTube -> "open_youtube"
        is AssistantIntent.SearchYouTube -> "search_youtube"
        AssistantIntent.MediaPlayPause -> "media_play_pause"
        AssistantIntent.MediaNext -> "media_next"
        AssistantIntent.OpenInstagram -> "open_instagram"
        AssistantIntent.OpenInstagramReels -> "open_instagram_reels"
        is AssistantIntent.LaunchAppByName -> "launch_app"
        is AssistantIntent.SaveNote -> "save_note"
        AssistantIntent.TakeScreenshot -> "take_screenshot"
        AssistantIntent.OpenPowerMenu -> "open_power_menu"
        AssistantIntent.OpenOcrScanner -> "open_ocr_scanner"
        AssistantIntent.OpenQrScanner -> "open_qr_scanner"
        is AssistantIntent.CallContactConfirm -> "call_request"
        is AssistantIntent.SendSmsConfirm -> "sms_request"
        is AssistantIntent.WhatsAppVideoCallConfirm -> "whatsapp_video_call_request"
        is AssistantIntent.WhatsAppMessageConfirm -> "whatsapp_message_request"
        is AssistantIntent.SetAlarm -> "set_alarm"
        AssistantIntent.EnableBackgroundMode -> "enable_background_mode"
        AssistantIntent.DisableBackgroundMode -> "disable_background_mode"
        AssistantIntent.None -> "unsupported_command"
    }

    fun requestActionId(action: PendingSensitiveAction): String = when (action) {
        is PendingSensitiveAction.Call -> "call_request"
        is PendingSensitiveAction.Sms -> "sms_request"
        is PendingSensitiveAction.WhatsAppVideoCall -> "whatsapp_video_call_request"
        is PendingSensitiveAction.WhatsAppMessage -> "whatsapp_message_request"
    }

    private fun confirmedActionId(action: PendingSensitiveAction): String = when (action) {
        is PendingSensitiveAction.Call -> "confirmed_call"
        is PendingSensitiveAction.Sms -> "confirmed_sms"
        is PendingSensitiveAction.WhatsAppVideoCall -> "confirmed_whatsapp_video_call"
        is PendingSensitiveAction.WhatsAppMessage -> "confirmed_whatsapp_message"
    }

    private fun cancelledActionId(action: PendingSensitiveAction): String = when (action) {
        is PendingSensitiveAction.Call -> "cancelled_call"
        is PendingSensitiveAction.Sms -> "cancelled_sms"
        is PendingSensitiveAction.WhatsAppVideoCall -> "cancelled_whatsapp_video_call"
        is PendingSensitiveAction.WhatsAppMessage -> "cancelled_whatsapp_message"
    }

    /** One event for an actual intent attempt, including pending requests. */
    fun eventForIntent(
        intent: AssistantIntent,
        success: Boolean,
        pending: PendingSensitiveAction? = null,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent {
        if (pending != null) {
            val action = requestActionId(pending)
            return LedgerEvent(
                id = id,
                timestampMillis = timestampMillis,
                category = LedgerCategory.CONFIRMATION,
                action = action,
                label = REQUEST_LABELS.getValue(action),
                outcome = LedgerOutcome.AWAITING_CONFIRMATION
            )
        }
        val action = intentActionId(intent)
        REQUEST_LABELS[action]?.let { label ->
            return LedgerEvent(
                id = id,
                timestampMillis = timestampMillis,
                category = LedgerCategory.CONFIRMATION,
                action = action,
                label = label,
                outcome = LedgerOutcome.AWAITING_CONFIRMATION
            )
        }
        return LedgerEvent(
            id = id,
            timestampMillis = timestampMillis,
            category = LedgerCategory.ACTION,
            action = action,
            label = ACTION_LABELS.getValue(action),
            outcome = if (success) LedgerOutcome.SUCCEEDED else LedgerOutcome.FAILED
        )
    }

    fun eventForVolumeSet(
        success: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent = fixedAction("set_volume", success, timestampMillis, id)

    fun eventForBrightnessSet(
        success: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent = fixedAction("set_brightness", success, timestampMillis, id)

    fun eventForFlashlight(
        enabled: Boolean,
        success: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent = fixedAction(
        action = if (enabled) "flashlight_on" else "flashlight_off",
        success = success,
        timestampMillis = timestampMillis,
        id = id
    )

    fun eventForBatteryCheck(
        success: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent = fixedAction("battery_status", success, timestampMillis, id)

    private fun fixedAction(
        action: String,
        success: Boolean,
        timestampMillis: Long,
        id: String
    ): LedgerEvent = LedgerEvent(
        id = id,
        timestampMillis = timestampMillis,
        category = LedgerCategory.ACTION,
        action = action,
        label = ACTION_LABELS.getValue(action),
        outcome = if (success) LedgerOutcome.SUCCEEDED else LedgerOutcome.FAILED
    )

    fun eventForConfirmedAction(
        action: PendingSensitiveAction,
        success: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent {
        val actionId = confirmedActionId(action)
        return LedgerEvent(
            id = id,
            timestampMillis = timestampMillis,
            category = LedgerCategory.CONFIRMATION,
            action = actionId,
            label = CONFIRMED_LABELS.getValue(actionId),
            outcome = if (success) LedgerOutcome.CONFIRMED else LedgerOutcome.FAILED
        )
    }

    fun eventForCancelledAction(
        action: PendingSensitiveAction,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent {
        val actionId = cancelledActionId(action)
        return LedgerEvent(
            id = id,
            timestampMillis = timestampMillis,
            category = LedgerCategory.CONFIRMATION,
            action = actionId,
            label = CANCELLED_LABELS.getValue(actionId),
            outcome = LedgerOutcome.CANCELLED
        )
    }

    fun eventForProvider(
        action: String,
        outcome: LedgerOutcome,
        detail: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent? {
        val label = PROVIDER_LABELS[action] ?: return null
        val safe = sanitizeDetail(detail)
        val event = LedgerEvent(id, timestampMillis, LedgerCategory.PROVIDER, action, label, outcome, detail = safe)
        return event.takeIf(::isValid)
    }

    fun eventForWebResearch(
        action: String,
        outcome: LedgerOutcome,
        detail: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent? {
        val label = WEB_RESEARCH_LABELS[action] ?: return null
        val safe = sanitizeDetail(detail)
        val event = LedgerEvent(id, timestampMillis, LedgerCategory.WEB_RESEARCH, action, label, outcome, detail = safe)
        return event.takeIf(::isValid)
    }

    fun eventForVoice(
        action: String,
        outcome: LedgerOutcome,
        detail: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent? {
        val label = VOICE_LABELS[action] ?: return null
        val safe = sanitizeDetail(detail)
        val event = LedgerEvent(id, timestampMillis, LedgerCategory.VOICE, action, label, outcome, detail = safe)
        return event.takeIf(::isValid)
    }

    fun eventForPrivacy(
        action: String,
        outcome: LedgerOutcome,
        detail: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
        id: String = newId()
    ): LedgerEvent? {
        val label = PRIVACY_LABELS[action] ?: return null
        val safe = sanitizeDetail(detail)
        val event = LedgerEvent(id, timestampMillis, LedgerCategory.PRIVACY, action, label, outcome, detail = safe)
        return event.takeIf(::isValid)
    }

    /** Projects an existing Room Skill audit row into a safe timeline event. */
    fun eventForSkill(
        rowId: Long,
        skillId: String,
        outcome: String,
        createdAt: Long
    ): LedgerEvent {
        val normalized = outcome.lowercase()
        val mappedOutcome = when (normalized) {
            "success", "update_success", "update_noop", "rollback_success", "uninstalled" ->
                LedgerOutcome.SUCCEEDED
            "confirmation_required" -> LedgerOutcome.AWAITING_CONFIRMATION
            "cancelled" -> LedgerOutcome.CANCELLED
            else -> LedgerOutcome.FAILED
        }
        val label = when (normalized) {
            "success" -> "Skill action succeeded"
            "failed" -> "Skill action failed"
            "confirmation_required" -> "Skill action needs confirmation"
            "cancelled" -> "Skill action cancelled"
            "denied" -> "Skill action denied"
            "unsupported" -> "Skill action unsupported"
            "update_success" -> "Skill updated"
            "update_noop" -> "Skill already up to date"
            "update_failed", "update_invalid", "update_rejected", "update_conflict" -> "Skill update failed"
            "uninstalled" -> "Skill uninstalled"
            "uninstall_failed" -> "Skill uninstall failed"
            "rollback_success" -> "Skill rolled back"
            "rollback_failed", "rollback_invalid" -> "Skill rollback failed"
            else -> "Skill audit event"
        }
        return LedgerEvent(
            id = "skill-$rowId",
            timestampMillis = createdAt,
            category = LedgerCategory.SKILL,
            action = "skill_execution",
            label = label,
            outcome = mappedOutcome,
            skillId = skillId.filter { it.code >= 0x20 && it.code != 0x7F }.take(MAX_SKILL_ID_CHARS)
        )
    }

    /** Structural and allowlist validation used when loading persisted records. */
    fun isValid(event: LedgerEvent): Boolean {
        if (event.id.isBlank() || event.id.length > 80 || event.timestampMillis < 0) return false
        if (event.id.any { it.code < 0x20 || it.code == 0x7F }) return false
        if (!isSafeDetail(event.detail)) return false
        if (event.action == "skill_execution") {
            val skillId = event.skillId ?: return false
            return event.category == LedgerCategory.SKILL &&
                event.label in SKILL_LABELS &&
                skillId.length <= MAX_SKILL_ID_CHARS &&
                skillId.none { it.code < 0x20 || it.code == 0x7F }
        }
        if (event.skillId != null) return false
        return when (event.category) {
            LedgerCategory.ACTION -> {
                val expected = ACTION_LABELS[event.action] ?: return false
                event.label == expected &&
                    (event.outcome == LedgerOutcome.SUCCEEDED || event.outcome == LedgerOutcome.FAILED)
            }
            LedgerCategory.CONFIRMATION -> {
                REQUEST_LABELS[event.action]?.let {
                    return event.label == it && event.outcome == LedgerOutcome.AWAITING_CONFIRMATION
                }
                CONFIRMED_LABELS[event.action]?.let {
                    return event.label == it &&
                        (event.outcome == LedgerOutcome.CONFIRMED || event.outcome == LedgerOutcome.FAILED)
                }
                CANCELLED_LABELS[event.action]?.let {
                    return event.label == it && event.outcome == LedgerOutcome.CANCELLED
                }
                false
            }
            LedgerCategory.SKILL -> false
            LedgerCategory.PROVIDER -> {
                val expected = PROVIDER_LABELS[event.action] ?: return false
                event.label == expected && event.outcome in setOf(
                    LedgerOutcome.SUCCEEDED, LedgerOutcome.FAILED, LedgerOutcome.CANCELLED
                )
            }
            LedgerCategory.WEB_RESEARCH -> {
                val expected = WEB_RESEARCH_LABELS[event.action] ?: return false
                event.label == expected && event.outcome in setOf(
                    LedgerOutcome.SUCCEEDED, LedgerOutcome.FAILED, LedgerOutcome.CANCELLED
                )
            }
            LedgerCategory.VOICE -> {
                val expected = VOICE_LABELS[event.action] ?: return false
                event.label == expected && event.outcome in setOf(
                    LedgerOutcome.SUCCEEDED, LedgerOutcome.FAILED, LedgerOutcome.CANCELLED
                )
            }
            LedgerCategory.PRIVACY -> {
                val expected = PRIVACY_LABELS[event.action] ?: return false
                event.label == expected && event.outcome in setOf(
                    LedgerOutcome.SUCCEEDED, LedgerOutcome.FAILED
                )
            }
        }
    }

    fun sortNewestFirst(events: List<LedgerEvent>): List<LedgerEvent> =
        events.sortedWith(
            compareByDescending<LedgerEvent> { it.timestampMillis }.thenByDescending { it.id }
        )

    fun filterEvents(events: List<LedgerEvent>, filter: LedgerFilter): List<LedgerEvent> = when (filter) {
        LedgerFilter.ALL -> events
        LedgerFilter.ACTIONS -> events.filter { it.category == LedgerCategory.ACTION }
        LedgerFilter.CONFIRMATIONS -> events.filter { it.category == LedgerCategory.CONFIRMATION }
        LedgerFilter.SKILLS -> events.filter { it.category == LedgerCategory.SKILL }
        LedgerFilter.PROVIDER -> events.filter { it.category == LedgerCategory.PROVIDER || it.category == LedgerCategory.WEB_RESEARCH }
        LedgerFilter.VOICE -> events.filter { it.category == LedgerCategory.VOICE }
        LedgerFilter.PRIVACY -> events.filter { it.category == LedgerCategory.PRIVACY }
    }

    fun summarize(events: List<LedgerEvent>): LedgerSummary = LedgerSummary(
        total = events.size,
        actions = events.count { it.category == LedgerCategory.ACTION },
        confirmations = events.count { it.category == LedgerCategory.CONFIRMATION },
        skills = events.count { it.category == LedgerCategory.SKILL },
        succeeded = events.count { it.outcome == LedgerOutcome.SUCCEEDED },
        failed = events.count { it.outcome == LedgerOutcome.FAILED },
        awaitingConfirmation = events.count { it.outcome == LedgerOutcome.AWAITING_CONFIRMATION },
        confirmed = events.count { it.outcome == LedgerOutcome.CONFIRMED },
        cancelled = events.count { it.outcome == LedgerOutcome.CANCELLED },
        provider = events.count { it.category == LedgerCategory.PROVIDER },
        webResearch = events.count { it.category == LedgerCategory.WEB_RESEARCH },
        voice = events.count { it.category == LedgerCategory.VOICE },
        privacy = events.count { it.category == LedgerCategory.PRIVACY }
    )
}

/** JSONL encoding/decoding and user-initiated export. No user content is stored. */
object ActionLedgerJson {

    const val FORMAT = "jarvis-action-timeline"
    const val FORMAT_VERSION = 1

    fun encodeEvent(event: LedgerEvent): String = Gson().toJson(eventToJson(event))

    fun decodeEvent(line: String): LedgerEvent? {
        return runCatching {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
            val obj = JsonParser.parseString(trimmed)
            if (!obj.isJsonObject) return null
            val json = obj.asJsonObject
            val event = LedgerEvent(
                id = json.stringField("id") ?: return null,
                timestampMillis = json.longField("timestampMillis") ?: return null,
                category = LedgerCategory.fromWire(json.stringField("category")) ?: return null,
                action = json.stringField("action") ?: return null,
                label = json.stringField("label") ?: return null,
                outcome = LedgerOutcome.fromWire(json.stringField("outcome")) ?: return null,
                skillId = json.stringField("skillId"),
                detail = json.stringField("detail")
            )
            event.takeIf(ActionLedgerPolicy::isValid)
        }.getOrNull()
    }

    fun export(events: List<LedgerEvent>, exportedAtMillis: Long): String {
        // Only allowlisted events may leave the app; forged labels are dropped.
        val safeEvents = events.filter(ActionLedgerPolicy::isValid)
        val root = JsonObject()
        root.addProperty("format", FORMAT)
        root.addProperty("version", FORMAT_VERSION)
        root.addProperty("exportedAtMillis", exportedAtMillis)
        root.addProperty("eventCount", safeEvents.size)
        val array = JsonArray()
        safeEvents.forEach { array.add(eventToJson(it)) }
        root.add("events", array)
        return Gson().toJson(root)
    }

    private fun eventToJson(event: LedgerEvent): JsonObject = JsonObject().apply {
        addProperty("id", event.id)
        addProperty("timestampMillis", event.timestampMillis)
        addProperty("category", event.category.wire)
        addProperty("action", event.action)
        addProperty("label", event.label)
        addProperty("outcome", event.outcome.wire)
        event.skillId?.let { addProperty("skillId", it) }
        event.detail?.let { addProperty("detail", it) }
    }

    private fun JsonObject.stringField(name: String): String? {
        val element = get(name) ?: return null
        if (element.isJsonNull || !element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        if (!primitive.isString) return null
        return primitive.asString
    }

    private fun JsonObject.longField(name: String): Long? {
        val element = get(name) ?: return null
        if (element.isJsonNull || !element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        if (!primitive.isNumber) return null
        return runCatching { primitive.asLong }.getOrNull()
    }
}
