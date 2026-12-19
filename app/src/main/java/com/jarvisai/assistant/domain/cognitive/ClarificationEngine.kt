package com.jarvisai.assistant.domain.cognitive

/**
 * Pure, testable clarification state machine for incomplete voice commands.
 *
 * It never executes anything: it only collects the missing slots (recipient,
 * message body, contact, app name) across turns and finally returns a draft
 * that the caller must show for explicit confirmation. Recipients, contacts
 * and message content are never invented - every value comes from the user.
 */
enum class CommandSlot {
    RECIPIENT,
    CONTACT,
    MESSAGE_BODY,
    APP_NAME
}

/** The kind of sensitive command being clarified. */
enum class PendingCommandKind {
    SMS,
    WHATSAPP_MESSAGE,
    CALL,
    OPEN_APP
}

/** Collected data for one pending command. */
data class PendingCommand(
    val kind: PendingCommandKind,
    val languageCode: String = "en-US",
    val recipient: String? = null,
    val body: String? = null,
    val appName: String? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    fun missingSlots(): List<CommandSlot> = when (kind) {
        PendingCommandKind.SMS,
        PendingCommandKind.WHATSAPP_MESSAGE -> listOfNotNull(
            CommandSlot.RECIPIENT.takeIf { recipient.isNullOrBlank() },
            CommandSlot.MESSAGE_BODY.takeIf { body.isNullOrBlank() }
        )
        PendingCommandKind.CALL -> listOfNotNull(
            CommandSlot.CONTACT.takeIf { recipient.isNullOrBlank() }
        )
        PendingCommandKind.OPEN_APP -> listOfNotNull(
            CommandSlot.APP_NAME.takeIf { appName.isNullOrBlank() }
        )
    }

    fun isComplete(): Boolean = missingSlots().isEmpty()
}

/** Outcome of one clarification turn. Nothing here sends or calls. */
sealed interface ClarificationResult {
    data class NeedsSlot(
        val slot: CommandSlot,
        val question: String,
        val pending: PendingCommand
    ) : ClarificationResult

    /** All slots collected: the caller must show [summary] and ask before acting. */
    data class ReadyForConfirmation(
        val pending: PendingCommand,
        val summary: String
    ) : ClarificationResult

    data class Cancelled(val message: String) : ClarificationResult

    data class Expired(val message: String) : ClarificationResult

    data class Rejected(val reason: String, val pending: PendingCommand?) : ClarificationResult
}

/**
 * Multi-turn slot filling with cancel and timeout.
 *
 * [timeoutMillis] bounds how long a pending command lives; an answer after the
 * timeout clears it and returns [ClarificationResult.Expired] instead of acting
 * on stale context.
 */
class ClarificationEngine(private val timeoutMillis: Long = 2 * 60 * 1000L) {

    private var pending: PendingCommand? = null

    fun current(nowMillis: Long = System.currentTimeMillis()): PendingCommand? {
        val active = pending ?: return null
        if (isExpired(active, nowMillis)) {
            pending = null
            return null
        }
        return active
    }

    fun cancel(): ClarificationResult {
        pending = null
        return ClarificationResult.Cancelled("Pending command cancelled.")
    }

    /**
     * Clears the pending command once it has been handed to the confirmation
     * dialog, so the next turn cannot be mistaken for an answer to it.
     */
    fun reset(): PendingCommand? {
        val previous = pending
        pending = null
        return previous
    }

    /** Starts a new clarification, replacing any previous pending command. */
    fun start(
        kind: PendingCommandKind,
        languageCode: String = "en-US",
        seedRecipient: String? = null,
        seedBody: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): ClarificationResult {
        val command = PendingCommand(
            kind = kind,
            languageCode = languageCode,
            recipient = seedRecipient?.trim()?.ifBlank { null },
            body = seedBody?.trim()?.ifBlank { null },
            createdAtMillis = nowMillis,
            updatedAtMillis = nowMillis
        )
        pending = command
        return nextResult(command)
    }

    /** Feeds the user's answer for the currently missing slot. */
    fun onAnswer(answer: String, nowMillis: Long = System.currentTimeMillis()): ClarificationResult {
        val active = pending
            ?: return ClarificationResult.Rejected("There is no pending command to clarify.", null)
        if (isExpired(active, nowMillis)) {
            pending = null
            return ClarificationResult.Expired("The pending command expired. Please start again.")
        }
        val clean = answer.trim()
        if (clean.isEmpty()) {
            return ClarificationResult.NeedsSlot(
                slot = active.missingSlots().first(),
                question = question(active.missingSlots().first(), active.languageCode),
                pending = active
            )
        }
        if (isCancel(clean)) {
            return cancel()
        }
        val slot = active.missingSlots().firstOrNull()
            ?: return ClarificationResult.Rejected("Nothing is missing; review the draft instead.", active)
        if (isAmbiguous(clean, slot)) {
            // The answer did not identify a real recipient/contact: ask again, never invent one.
            return ClarificationResult.NeedsSlot(
                slot = slot,
                question = question(slot, active.languageCode),
                pending = active
            )
        }
        val updated = when (slot) {
            CommandSlot.RECIPIENT, CommandSlot.CONTACT -> active.copy(
                recipient = clean.take(60),
                updatedAtMillis = nowMillis
            )
            CommandSlot.MESSAGE_BODY -> active.copy(
                body = clean.take(500),
                updatedAtMillis = nowMillis
            )
            CommandSlot.APP_NAME -> active.copy(
                appName = clean.take(60),
                updatedAtMillis = nowMillis
            )
        }
        pending = updated
        return nextResult(updated)
    }

    private fun nextResult(command: PendingCommand): ClarificationResult {
        val missing = command.missingSlots().firstOrNull()
        return if (missing == null) {
            ClarificationResult.ReadyForConfirmation(
                pending = command,
                summary = summary(command)
            )
        } else {
            ClarificationResult.NeedsSlot(
                slot = missing,
                question = question(missing, command.languageCode),
                pending = command
            )
        }
    }

    private fun isExpired(command: PendingCommand, nowMillis: Long): Boolean =
        timeoutMillis > 0 && nowMillis - command.updatedAtMillis > timeoutMillis

    private fun isCancel(text: String): Boolean {
        val lower = text.lowercase()
        val words = listOf("cancel", "never mind", "stop", "abort", "বাতিল", "থাক", "থামো", "रद्द", "छोड़ो", "रुको")
        return words.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
    }

    /** Answers that name nothing concrete cannot fill an identity slot. */
    private fun isAmbiguous(text: String, slot: CommandSlot): Boolean {
        if (slot != CommandSlot.RECIPIENT && slot != CommandSlot.CONTACT) return false
        if (text.endsWith("?") || text.length > 40) return true
        val vague = listOf("someone", "somebody", "anyone", "কাউকে", "কেউ", "किसी को", "कोई")
        return vague.any { text.lowercase() == it }
    }

    private fun question(slot: CommandSlot, languageCode: String): String {
        val bn = languageCode.startsWith("bn", ignoreCase = true)
        val hi = languageCode.startsWith("hi", ignoreCase = true)
        return when (slot) {
            CommandSlot.RECIPIENT -> when {
                bn -> "কাকে পাঠাব?"
                hi -> "किसे भेजना है?"
                else -> "Who should I send it to?"
            }
            CommandSlot.CONTACT -> when {
                bn -> "কাকে কল করব?"
                hi -> "किसे कॉल करना है?"
                else -> "Who should I call?"
            }
            CommandSlot.MESSAGE_BODY -> when {
                bn -> "কী মেসেজ পাঠাতে চাও?"
                hi -> "क्या संदेश भेजना है?"
                else -> "What message should I send?"
            }
            CommandSlot.APP_NAME -> when {
                bn -> "কোন অ্যাপ খুলব?"
                hi -> "कौन सा ऐप खोलना है?"
                else -> "Which app should I open?"
            }
        }
    }

    /** Draft shown for explicit confirmation; it always states that nothing was sent. */
    private fun summary(command: PendingCommand): String {
        val bn = command.languageCode.startsWith("bn", ignoreCase = true)
        val hi = command.languageCode.startsWith("hi", ignoreCase = true)
        val draft = when (command.kind) {
            PendingCommandKind.SMS -> "SMS → ${command.recipient}: \u201C${command.body}\u201D"
            PendingCommandKind.WHATSAPP_MESSAGE -> "WhatsApp → ${command.recipient}: \u201C${command.body}\u201D"
            PendingCommandKind.CALL -> "Call → ${command.recipient}"
            PendingCommandKind.OPEN_APP -> "Open app → ${command.appName}"
        }
        val confirm = when {
            bn -> "এখনো কিছু পাঠানো হয়নি। নিশ্চিত করলে তবেই কার্যকর হবে।"
            hi -> "अभी कुछ नहीं भेजा गया। पुष्टि करने पर ही आगे बढ़ेगा।"
            else -> "Nothing has been sent yet. It runs only after you confirm."
        }
        return "$draft\n$confirm"
    }

    companion object {
        /**
         * Recognizes an *incomplete* sensitive command that needs more slots.
         * Anything else - ordinary chat, complete commands - returns null.
         * Callers must still check the real parser first.
         */
        fun detectIncompleteCommand(text: String): PendingCommandKind? {
            val lower = text.lowercase().trim()
            if (lower.isEmpty()) return null
            val whatsapp = listOf("whatsapp", "হোয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ", "व्हाट्सएप", "वाट्सएप")
                .any { lower.contains(it) }
            val messageWords = listOf("message", "sms", "text", "মেসেজ", "বার্তা", "संदेश", "मैसेज")
            val sendWords = listOf("send", "পাঠাও", "পাঠাতে", "दे पठाओ", "भेजो", "भेज")
            if (messageWords.any { lower.contains(it) } && sendWords.any { lower.contains(it) }) {
                return if (whatsapp) PendingCommandKind.WHATSAPP_MESSAGE else PendingCommandKind.SMS
            }
            val callOnly = listOf(
                "call", "make a call", "give a call",
                "কল করো", "ফোন করো", "कॉल करो", "फोन करो"
            )
            if (callOnly.any { lower == it }) return PendingCommandKind.CALL
            return null
        }
    }
}
