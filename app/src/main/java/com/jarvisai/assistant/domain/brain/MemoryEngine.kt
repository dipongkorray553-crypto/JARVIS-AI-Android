package com.jarvisai.assistant.domain.brain

/** What happened when a new fact was compared with the stored one. */
enum class MemoryConflict {
    NEW,
    DUPLICATE,
    UPDATED,
    REJECTED_SENSITIVE
}

/** Result of resolving one incoming fact against an existing one. */
data class MemoryResolution(
    val conflict: MemoryConflict,
    val key: String,
    val value: String,
    val replacedValue: String? = null
) {
    /** True when the caller should write the fact (new or changed). */
    val shouldPersist: Boolean
        get() = conflict == MemoryConflict.NEW || conflict == MemoryConflict.UPDATED
}

/**
 * Provider-independent memory policies: conflict handling, sensitive-data
 * screening for *automatically inferred* facts, conversation summaries and
 * explicit forget requests. Pure Kotlin so every rule is unit-testable.
 */
object MemoryEngine {

    /**
     * Same key + same value is a duplicate; same key + different value is an
     * update (the newer statement wins, the old value is reported back).
     */
    fun resolve(
        existingValue: String?,
        incomingKey: String,
        incomingValue: String
    ): MemoryResolution {
        val key = incomingKey.trim()
        val value = incomingValue.trim()
        if (key.isEmpty() || value.isEmpty()) {
            return MemoryResolution(MemoryConflict.DUPLICATE, key, value)
        }
        val existing = existingValue?.trim()
        return when {
            existing == null -> MemoryResolution(MemoryConflict.NEW, key, value)
            existing.equals(value, ignoreCase = true) ->
                MemoryResolution(MemoryConflict.DUPLICATE, key, value)
            else -> MemoryResolution(MemoryConflict.UPDATED, key, value, replacedValue = existing)
        }
    }

    /**
     * Secrets must never be auto-inferred into durable memory. Conservative
     * patterns only: a false positive just means the user can still add the
     * fact manually, while a false negative would leak a secret.
     */
    private val SENSITIVE_PATTERNS: List<Regex> = listOf(
        Regex("""(?i)\b(otp|one[- ]time (password|code)|verification code)\b"""),
        Regex("""(?i)\b(password|passwd|passphrase|pin)\b"""),
        Regex("""(?i)\b(api[ _-]?key|secret key|access token|private key)\b"""),
        Regex("""\b(?:\d{4}[ -]?){3}\d{4}\b"""),
        Regex("""(?i)\b(cvv|cvc)\b"""),
        Regex("""(?i)\b(account|card)\s*(number|no\.?)\b""")
    )

    fun isSensitive(text: String): Boolean =
        text.isNotBlank() && SENSITIVE_PATTERNS.any { it.containsMatchIn(text) }

    /**
     * Filters automatically inferred candidates: anything whose source message
     * looks like a secret is dropped before it can be proposed.
     */
    fun screenCandidates(
        sourceMessage: String,
        candidates: List<MemoryCandidate>
    ): List<MemoryCandidate> =
        if (isSensitive(sourceMessage)) emptyList() else candidates

    /**
     * Extractive conversation summary for the short-term → summary handoff.
     * It never invents content: sentences are taken verbatim from the turns.
     */
    fun summarize(turns: List<String>, maxSentences: Int = 3): String {
        if (maxSentences <= 0) return ""
        val sentences = turns
            .flatMap { turn -> turn.split(Regex("""(?<=[.!?।])\s+""")) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (sentences.isEmpty()) return ""
        // Keep the earliest statement plus the most recent ones: context + latest state.
        val picked = LinkedHashSet<String>()
        picked += sentences.first()
        if (maxSentences > 1) {
            sentences.takeLast(maxSentences - 1).forEach { picked += it }
        }
        return picked.take(maxSentences).joinToString(" ")
    }

    // Group 1 is always the topic. Bengali/Hindi put the verb last, so the
    // topic is captured *before* the verb for those languages.
    private val FORGET_PATTERNS = listOf(
        Regex("""(?i)\bforget\s+(?:about\s+)?(?:my\s+)?(.{2,60})"""),
        Regex("""(.{2,60}?)\s*ভুলে যাও"""),
        Regex("""(.{2,60}?)\s*भूल जाओ""")
    )

    /**
     * Detects an explicit "forget X" request and returns X (trimmed), so the
     * caller can ask for confirmation and delete matching facts. Returns null
     * when the user did not ask to forget anything.
     */
    fun forgetRequest(text: String): String? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        for (pattern in FORGET_PATTERNS) {
            val match = pattern.find(clean) ?: continue
            val topic = match.groupValues.getOrNull(1)
                ?.trim()
                ?.trimEnd('.', '!', '?', ',', ';', ':', '।')
                ?.trim()
            if (!topic.isNullOrEmpty()) return topic
        }
        return null
    }

    /** Facts whose key or value matches a forget topic (user-controlled forgetting). */
    fun matchingForgetTopic(
        topic: String,
        facts: List<MemoryFact>
    ): List<MemoryFact> {
        val needle = topic.lowercase().trim()
        if (needle.isEmpty()) return emptyList()
        return facts.filter { fact ->
            fact.text.lowercase().contains(needle) || fact.keywords.any { it.lowercase() == needle }
        }
    }
}
