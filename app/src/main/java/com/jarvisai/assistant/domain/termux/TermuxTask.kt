package com.jarvisai.assistant.domain.termux

/**
 * Task kinds the Termux gateway model router must be able to classify.
 * Classification is keyword based and conservative: anything not clearly one of
 * the specialized kinds is GENERAL.
 */
enum class TermuxTask(val displayName: String) {
    GENERAL("General conversation"),
    REASONING("Reasoning"),
    CODING("Coding"),
    TRANSLATION("Translation"),
    SUMMARIZATION("Summarization"),
    VISION("Vision");

    companion object {
        fun fromText(text: String): TermuxTask {
            val lower = text.lowercase()
            if (lower.contains("translate") || lower.contains("translation")) return TRANSLATION
            if (lower.contains("summar")) return SUMMARIZATION
            if (lower.contains("vision") || lower.contains("what do you see") || lower.contains("describe the image")) return VISION
            if (lower.contains("code") || lower.contains("function") || lower.contains("bug") || lower.contains("compile") || lower.contains("debug") || lower.contains("program")) return CODING
            if (lower.contains("why") || lower.contains("reasoning") || lower.contains("think") || lower.contains("analy") || lower.contains("analyse")) return REASONING
            return GENERAL
        }
    }
}
