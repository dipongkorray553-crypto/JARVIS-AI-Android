package com.jarvisai.assistant.domain.cognitive

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.domain.skills.SkillTool

/** Outcome of one Skill-requested action. */
sealed interface SkillActionResult {
    data class Executed(val intent: AssistantIntent, val message: String) : SkillActionResult
    /** The action is sensitive: it must go through the existing dialog first. */
    data class RequiresConfirmation(val intent: AssistantIntent) : SkillActionResult
    data class Denied(val reason: String) : SkillActionResult
    data class Unsupported(val toolId: String, val reason: String) : SkillActionResult
    data object Cancelled : SkillActionResult
}

/**
 * Executes only declarative actions that map to existing [AssistantIntent]
 * values and existing handlers.
 *
 * Hard limits:
 *  - no shell, Python, JavaScript, binaries or downloaded scripts,
 *  - no access to SecretStore, API keys or private files,
 *  - sensitive intents are never executed here; they are returned for the
 *    existing confirmation dialog,
 *  - DeviceActionPolicy stays the final authority,
 *  - every attempt is audited with a safe summary (never note/message content).
 */
class SkillExecutionAdapter(
    private val executeIntent: (AssistantIntent) -> String?,
    private val isCancelled: () -> Boolean = { false },
    private val recordAudit: suspend (
        skillId: String,
        version: String,
        action: String,
        result: String,
        detail: String
    ) -> Unit = { _, _, _, _, _ -> }
) {

    suspend fun execute(
        skillId: String,
        skillVersion: String,
        tool: SkillTool,
        argument: String? = null
    ): SkillActionResult {
        val action = tool.id
        if (isCancelled()) {
            audit(skillId, skillVersion, action, "cancelled", "Cancelled before execution")
            return SkillActionResult.Cancelled
        }
        val argumentProblem = validateArgument(argument, tool)
        if (argumentProblem != null) {
            audit(skillId, skillVersion, action, "denied", argumentProblem)
            return SkillActionResult.Denied(argumentProblem)
        }
        val intent = mapToIntent(tool, argument)
        if (intent == null) {
            val reason = "This Skill action is not supported by JARVIS yet."
            audit(skillId, skillVersion, action, "unsupported", reason)
            return SkillActionResult.Unsupported(tool.id, reason)
        }
        if (DeviceActionPolicy.requiresConfirmation(intent)) {
            audit(skillId, skillVersion, action, "confirmation_required", "Sensitive action deferred to the user")
            return SkillActionResult.RequiresConfirmation(intent)
        }
        val message = try {
            executeIntent(intent)
        } catch (err: Exception) {
            null
        }
        return if (message != null) {
            audit(skillId, skillVersion, action, "success", safeDetail(tool, argument))
            SkillActionResult.Executed(intent, message)
        } else {
            audit(skillId, skillVersion, action, "failed", "Handler did not confirm the action")
            SkillActionResult.Denied("The device action did not complete.")
        }
    }

    /** The exact allowlist: every tool maps to one existing intent or is unsupported. */
    fun supportedTools(): List<SkillTool> =
        SkillTool.values().filter { mapToIntent(it, "x") != null }

    private fun mapToIntent(tool: SkillTool, argument: String?): AssistantIntent? {
        val arg = argument?.trim().orEmpty()
        return when (tool) {
            SkillTool.OPEN_APP -> arg.takeIf { it.isNotEmpty() }?.let { AssistantIntent.LaunchAppByName(it) }
            SkillTool.OPEN_YOUTUBE -> AssistantIntent.OpenYouTube
            SkillTool.SEARCH_YOUTUBE -> arg.takeIf { it.isNotEmpty() }?.let { AssistantIntent.SearchYouTube(it) }
            SkillTool.OPEN_INSTAGRAM -> AssistantIntent.OpenInstagram
            SkillTool.OPEN_INSTAGRAM_REELS -> AssistantIntent.OpenInstagramReels
            SkillTool.OPEN_WIFI_SETTINGS -> AssistantIntent.OpenWifiSettings
            SkillTool.OPEN_BLUETOOTH_SETTINGS -> AssistantIntent.OpenBluetoothSettings
            SkillTool.TAKE_SCREENSHOT -> AssistantIntent.TakeScreenshot
            SkillTool.FLASHLIGHT -> AssistantIntent.Flashlight(true)
            SkillTool.VOLUME -> when (arg.lowercase()) {
                "down", "lower" -> AssistantIntent.DecreaseVolume
                "mute" -> AssistantIntent.MuteMedia
                else -> AssistantIntent.IncreaseVolume
            }
            SkillTool.MEDIA_CONTROLS -> if (arg.equals("next", ignoreCase = true)) {
                AssistantIntent.MediaNext
            } else {
                AssistantIntent.MediaPlayPause
            }
            SkillTool.SAVE_NOTE -> arg.takeIf { it.isNotEmpty() }?.let { AssistantIntent.SaveNote(it) }
            SkillTool.READ_NOTIFICATIONS -> AssistantIntent.ReadNotifications
            // Sensitive: returned to the caller for the existing dialog, never executed here.
            SkillTool.CALL_CONFIRMED -> arg.takeIf { it.isNotEmpty() }?.let { AssistantIntent.CallContactConfirm(it) }
            // Multi-argument or time-based tools stay unavailable until a
            // dedicated, reviewed mapping exists - never a guessed one.
            SkillTool.SET_ALARM,
            SkillTool.SEND_SMS_CONFIRMED,
            SkillTool.SEND_WHATSAPP_CONFIRMED -> null
        }
    }

    private fun validateArgument(argument: String?, tool: SkillTool): String? {
        val arg = argument.orEmpty()
        if (arg.length > MAX_ARGUMENT_CHARS) {
            return "Argument exceeds $MAX_ARGUMENT_CHARS characters."
        }
        if (arg.any { it.code < 0x20 && it != '\n' }) {
            return "Argument contains control characters."
        }
        val needsArgument = tool == SkillTool.OPEN_APP ||
            tool == SkillTool.SEARCH_YOUTUBE ||
            tool == SkillTool.SAVE_NOTE
        if (needsArgument && arg.isBlank()) {
            return "This action requires a non-blank argument."
        }
        return null
    }

    /** Audit detail must never contain user content (notes, messages, contacts). */
    private fun safeDetail(tool: SkillTool, argument: String?): String = when (tool) {
        SkillTool.SAVE_NOTE -> "note saved (${argument.orEmpty().length} chars)"
        SkillTool.OPEN_APP, SkillTool.SEARCH_YOUTUBE -> "argument length ${argument.orEmpty().length}"
        else -> "completed"
    }

    private suspend fun audit(
        skillId: String,
        version: String,
        action: String,
        result: String,
        detail: String
    ) {
        runCatching { recordAudit(skillId, version, action, result, detail) }
    }

    companion object {
        const val MAX_ARGUMENT_CHARS = 300
    }
}
