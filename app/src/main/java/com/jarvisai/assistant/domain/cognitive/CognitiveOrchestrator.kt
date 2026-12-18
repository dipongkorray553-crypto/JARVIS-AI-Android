package com.jarvisai.assistant.domain.cognitive

import com.jarvisai.assistant.domain.CognitiveBrain

/**
 * Concise self-monitoring snapshot for diagnostics. It exposes mode and
 * counts only — never private reasoning traces or raw user content.
 */
data class CognitiveHealthSnapshot(
    val mode: IntelligenceMode,
    val localModelAvailable: Boolean,
    val memoryItemCount: Int,
    val noteItemCount: Int,
    val lastTurnAtMillis: Long
)

/**
 * Central cognitive orchestrator facade. It coordinates the existing
 * [CognitiveBrain] routing with multi-turn conversation state and local
 * knowledge retrieval. Cloud streaming, cancellation and retries remain in
 * the existing ChatViewModel/stream job; this orchestrator never simulates
 * provider work and never fabricates intelligence — offline answers are
 * built only from the existing offline message, real saved items, and
 * follow-up questions derived from the user's own answers.
 */
class CognitiveOrchestrator(
    val brain: CognitiveBrain = CognitiveBrain()
) {
    val conversationEngine: ConversationEngine = ConversationEngine()

    fun observeUserTurn(text: String) {
        conversationEngine.observeUserTurn(text)
    }

    fun observeAssistantReply(text: String) {
        conversationEngine.observeAssistantTurn(text)
    }

    /**
     * Enriches the existing offline reply with (1) real saved items that match
     * the user's words, attributed by source, and (2) the next contextual
     * follow-up question when the conversation engine has one. Returns the
     * base message unchanged when neither applies.
     */
    fun enrichOfflineReply(
        baseMessage: String,
        userText: String,
        languageCode: String,
        knowledgeItems: List<LocalKnowledgeItem>,
        nowMillis: Long
    ): String {
        val parts = mutableListOf(baseMessage)
        val hits = KnowledgeRetrievalEngine.search(userText, knowledgeItems, nowMillis)
        if (hits.isNotEmpty()) {
            val header = when {
                languageCode.startsWith("bn", ignoreCase = true) -> "সংরক্ষিত তথ্যে মিলেছে:"
                languageCode.startsWith("hi", ignoreCase = true) -> "सहेजी गई जानकारी में मिला:"
                else -> "Found in your saved items:"
            }
            val lines = hits.joinToString("\n") { hit ->
                "• ${hit.item.title} (${hit.item.source})"
            }
            parts += "$header\n$lines"
        }
        val followUp = conversationEngine.nextFollowUp(languageCode)
            ?: conversationEngine.clarificationQuestion(languageCode)
        if (followUp != null && followUp !in baseMessage) {
            parts += followUp
        }
        return parts.joinToString("\n\n")
    }

    fun healthSnapshot(
        mode: IntelligenceMode,
        localAvailable: Boolean,
        memoryItemCount: Int,
        noteItemCount: Int,
        lastTurnAtMillis: Long
    ): CognitiveHealthSnapshot = CognitiveHealthSnapshot(
        mode = mode,
        localModelAvailable = localAvailable,
        memoryItemCount = memoryItemCount,
        noteItemCount = noteItemCount,
        lastTurnAtMillis = lastTurnAtMillis
    )
}
