package com.jarvisai.assistant.domain

/** How a parsed device action is allowed to be executed. */
enum class DeviceActionDisposition {
    /** Safe, allowlisted local action that can run without additional confirmation. */
    EXECUTE_DIRECTLY,
    /** Sensitive action (call/SMS/WhatsApp) that must be reviewed and confirmed by the user first. */
    REQUIRES_CONFIRMATION,
    /** Action that requires the JARVIS app UI (scanner, note editor). */
    RUNS_IN_UI,
    /** Unknown or unsupported action; report honestly instead of guessing. */
    UNSUPPORTED
}

enum class CallLaunchMode {
    DIRECT_CALL,
    DIALER
}

/**
 * Pure safety policy for allowlisted device actions. It never bypasses Android permissions,
 * confirmation dialogs, or background execution restrictions; UI adapters only perform effects.
 */
object DeviceActionPolicy {

    fun disposition(intent: AssistantIntent): DeviceActionDisposition = when (intent) {
        is AssistantIntent.CallContactConfirm,
        is AssistantIntent.SendSmsConfirm,
        is AssistantIntent.WhatsAppVideoCallConfirm,
        is AssistantIntent.WhatsAppMessageConfirm -> DeviceActionDisposition.REQUIRES_CONFIRMATION
        is AssistantIntent.SaveNote,
        AssistantIntent.OpenOcrScanner,
        AssistantIntent.OpenQrScanner -> DeviceActionDisposition.RUNS_IN_UI
        // Only reads the buffer of the already-authorized notification listener:
        // it cannot grant itself access, so no confirmation or bypass is needed.
        AssistantIntent.ReadNotifications -> DeviceActionDisposition.EXECUTE_DIRECTLY
        AssistantIntent.None -> DeviceActionDisposition.UNSUPPORTED
        else -> DeviceActionDisposition.EXECUTE_DIRECTLY
    }

    fun requiresConfirmation(intent: AssistantIntent): Boolean =
        disposition(intent) == DeviceActionDisposition.REQUIRES_CONFIRMATION

    /**
     * A command chain may run only when no sensitive action appears before its last step.
     * Sensitive actions must be issued as a separate, explicitly confirmed command.
     */
    fun allowsChain(intents: List<AssistantIntent>): Boolean {
        if (intents.isEmpty()) return false
        val sensitiveIndex = intents.indexOfFirst(::requiresConfirmation)
        return sensitiveIndex < 0 || sensitiveIndex == intents.lastIndex
    }

    /** Uses ACTION_CALL only when CALL_PHONE is granted and the target has dialable characters. */
    fun callLaunchMode(permissionGranted: Boolean, target: String): CallLaunchMode =
        if (permissionGranted && sanitizedPhoneTarget(target).isNotEmpty()) {
            CallLaunchMode.DIRECT_CALL
        } else {
            CallLaunchMode.DIALER
        }

    fun sanitizedPhoneTarget(target: String): String =
        target.filter { it.isDigit() || it == '+' }

    /** Honest explanation for actions that cannot be executed directly by automation. */
    fun nonExecutableReason(intent: AssistantIntent): String? = when (disposition(intent)) {
        DeviceActionDisposition.UNSUPPORTED ->
            "That command is not supported by the on-device automation allowlist."
        DeviceActionDisposition.RUNS_IN_UI ->
            "This action runs inside the JARVIS app screen, not from the background service."
        DeviceActionDisposition.REQUIRES_CONFIRMATION ->
            "This action requires explicit user confirmation before it can run."
        DeviceActionDisposition.EXECUTE_DIRECTLY -> null
    }
}
