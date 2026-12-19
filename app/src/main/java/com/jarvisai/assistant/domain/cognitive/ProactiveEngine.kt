package com.jarvisai.assistant.domain.cognitive

/** User-configurable proactive initiative level (persisted as its enum name). */
enum class InitiativeLevel {
    OFF,
    LOW,
    BALANCED,
    PROACTIVE;

    companion object {
        fun fromStored(value: String?): InitiativeLevel =
            entries.firstOrNull { it.name == value } ?: BALANCED

        /** Cooldown between proactive suggestions for this level. */
        fun cooldownMillis(level: InitiativeLevel): Long = when (level) {
            OFF -> Long.MAX_VALUE
            LOW -> 6 * 60 * 60 * 1000L
            BALANCED -> 2 * 60 * 60 * 1000L
            PROACTIVE -> 30 * 60 * 1000L
        }

        /** Minimum relevance score before any proactive action is allowed. */
        fun relevanceThreshold(level: InitiativeLevel): Double = when (level) {
            OFF -> Double.MAX_VALUE
            LOW -> 0.90
            BALANCED -> 0.70
            PROACTIVE -> 0.40
        }
    }
}

enum class ProactiveAction {
    SPEAK_NOW,
    SHOW_SUGGESTION,
    CREATE_REMINDER,
    STAY_SILENT
}

/**
 * Inputs for one proactive decision. Every field is a real, observable signal;
 * the engine never invents context. Quiet hours use minutes since midnight.
 */
data class ProactiveSignals(
    val nowMillis: Long,
    val minuteOfDay: Int,
    val quietStartMinute: Int? = null,
    val quietEndMinute: Int? = null,
    val lastSuggestionAtMillis: Long? = null,
    val recentSuggestionKeys: List<String> = emptyList(),
    val callActive: Boolean = false,
    val mediaActive: Boolean = false,
    val microphoneBusy: Boolean = false,
    val generating: Boolean = false,
    val relevanceScore: Double = 0.0,
    val taskDueSoon: Boolean = false
)

data class ProactiveDecision(
    val action: ProactiveAction,
    val reason: String
)

/**
 * Adaptive initiative policy: decides whether JARVIS may speak, suggest,
 * remind, or must stay silent. Hard rules (disabled, quiet hours, calls,
 * media, busy microphone, active generation, duplicates, cooldown) always
 * win over relevance. The engine only decides — callers perform effects.
 */
object ProactiveEngine {

    fun decide(
        level: InitiativeLevel,
        signals: ProactiveSignals,
        candidateKey: String
    ): ProactiveDecision {
        if (level == InitiativeLevel.OFF) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "Proactive initiative is disabled")
        }
        if (inQuietHours(signals.minuteOfDay, signals.quietStartMinute, signals.quietEndMinute)) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "Quiet hours are active")
        }
        if (signals.callActive) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "A phone call is in progress")
        }
        if (signals.mediaActive) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "Media playback is active")
        }
        if (signals.microphoneBusy || signals.generating) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "A voice conversation is already active")
        }
        if (candidateKey.isNotBlank() && candidateKey in signals.recentSuggestionKeys) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "This suggestion was already shown")
        }
        val last = signals.lastSuggestionAtMillis
        if (last != null && signals.nowMillis - last in 0 until InitiativeLevel.cooldownMillis(level)) {
            return ProactiveDecision(ProactiveAction.STAY_SILENT, "Cooldown since the last suggestion")
        }
        if (signals.relevanceScore < InitiativeLevel.relevanceThreshold(level)) {
            return lowRelevanceDecision()
        }
        return when {
            signals.taskDueSoon && level >= InitiativeLevel.BALANCED ->
                ProactiveDecision(ProactiveAction.CREATE_REMINDER, "A task is due soon and initiative allows reminding")
            level == InitiativeLevel.PROACTIVE && signals.relevanceScore >= 0.85 ->
                ProactiveDecision(ProactiveAction.SPEAK_NOW, "Highly relevant at proactive level")
            else ->
                ProactiveDecision(ProactiveAction.SHOW_SUGGESTION, "Relevant suggestion for quiet display")
        }
    }

    private fun lowRelevanceDecision(): ProactiveDecision =
        ProactiveDecision(ProactiveAction.STAY_SILENT, "Relevance is below the threshold for this level")

    /** Quiet-hours window test; supports windows that cross midnight. */
    fun inQuietHours(minuteOfDay: Int, startMinute: Int?, endMinute: Int?): Boolean {
        val start = startMinute ?: return false
        val end = endMinute ?: return false
        if (start == end) return false
        return if (start < end) {
            minuteOfDay in start until end
        } else {
            minuteOfDay >= start || minuteOfDay < end
        }
    }
}
