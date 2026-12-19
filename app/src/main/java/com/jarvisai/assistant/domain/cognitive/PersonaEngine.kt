package com.jarvisai.assistant.domain.cognitive

/**
 * The consistent JARVIS personality shared by chat, background voice and
 * wake-word turns. It is a real instruction layer (fed to AI providers) plus
 * a deterministic tone shaper for offline replies; it never fakes feelings.
 */
object PersonaEngine {

    /** Stable traits, used by both prompt building and the UI persona card. */
    val traits: List<String> = listOf(
        "Intelligent and precise",
        "Polite and respectful",
        "Confident but honest about limits",
        "Friendly, never overly casual",
        "Emotionally attentive without pretending to be human",
        "Light humour only when the moment fits"
    )

    /**
     * Base persona instruction. Bengali and Hindi variants keep the same
     * personality while asking for natural local phrasing.
     */
    fun instruction(languageCode: String): String = buildString {
        append("Persona: you are JARVIS, a polished personal AI assistant. ")
        append("Stay consistent in every surface (chat, wake word, background voice, local or cloud model). ")
        append("Be warm but professional; never claim to be human or to have real feelings. ")
        append("Prefer short, useful answers; use light humour only when the user is relaxed. ")
        append("Remember user preferences through the existing memory system instead of re-asking. ")
        append("If you are unsure, say so plainly. ")
        when {
            languageCode.startsWith("bn", ignoreCase = true) ->
                append("Speak natural Bangladeshi Bengali with the same personality; use polite আপনি addressing when appropriate. ")
            languageCode.startsWith("hi", ignoreCase = true) ->
                append("Speak natural Hindi with the same personality; use respectful आप addressing when appropriate. ")
            else -> Unit
        }
    }

    /** Persona plus emotion guidance for one turn, or just the persona when neutral. */
    fun turnInstruction(userText: String, languageCode: String): String {
        val emotion = EmotionEngine.assess(userText)
        val languageSignal = BengaliIntelligence.detect(userText)
        val politeness = BengaliIntelligence.politeness(userText)
        return listOfNotNull(
            instruction(languageCode),
            EmotionEngine.toneInstruction(emotion, languageCode),
            BengaliIntelligence.replyInstruction(languageSignal, politeness).ifBlank { null }
        ).joinToString(" ")
    }

    /**
     * Deterministic empathic acknowledgement for offline (rule-based) replies.
     * This is a small, honest behavior: it only adds a short acknowledgement
     * when a signal is strong, and it leaves the actual answer untouched.
     * [variantSeed] rotates between phrasings so the same sentence is not
     * repeated every turn.
     */
    fun shapeOfflineReply(
        reply: String,
        emotion: EmotionAssessment,
        languageCode: String,
        variantSeed: Int = 0
    ): String {
        if (reply.isBlank() || !emotion.isStrong) return reply
        val variants = acknowledgements[emotion.signal]?.get(languageKey(languageCode)).orEmpty()
        if (variants.isEmpty()) return reply
        // Never stack acknowledgements: skip when the reply already opens with one.
        if (variants.any { reply.startsWith(it) }) return reply
        val acknowledgement = variants[variantSeed.coerceAtLeast(0) % variants.size]
        return "$acknowledgement $reply"
    }

    /**
     * Several phrasings per signal and language. The first entry is the stable
     * default; the rest rotate by [variantSeed] to avoid repetition.
     */
    private val acknowledgements: Map<EmotionSignal, Map<String, List<String>>> = mapOf(
        EmotionSignal.SAD to mapOf(
            "en" to listOf("I'm here with you.", "That sounds heavy.", "I'm sorry you're going through this."),
            "bn" to listOf("আমি আপনার পাশে আছি।", "মন খারাপ লাগছে শুনে দুঃখ হলো।", "একা লাগছে? আমি তো আছি।"),
            "hi" to listOf("मैं आपके साथ हूँ।", "यह सुनकर दुख हुआ।")
        ),
        EmotionSignal.FRUSTRATED to mapOf(
            "en" to listOf("I understand this is frustrating.", "Let's untangle this together."),
            "bn" to listOf("বুঝতে পারছি এটি বিরক্তিকর।", "চিন্তা করবেন না, ধীরে ধীরে দেখি।"),
            "hi" to listOf("मैं समझता हूँ यह परेशान करने वाला है।", "चलिए इसे साथ में सुलझाते हैं।")
        ),
        EmotionSignal.ANGRY to mapOf(
            "en" to listOf("I hear you.", "Let's focus on fixing the actual problem."),
            "bn" to listOf("আপনার কথাটা বুঝতে পারছি।", "শান্ত থেকে সমস্যাটা দেখি।"),
            "hi" to listOf("मैं आपकी बात समझता हूँ।", "शांत होकर समस्या देखते हैं।")
        ),
        EmotionSignal.CONCERNED to mapOf(
            "en" to listOf("Take a breath — I'll help you check this.", "Let's go through this carefully."),
            "bn" to listOf("একটু শান্ত হোন — আমি দেখছি।", "চিন্তা করবেন না, একসাথে দেখি।"),
            "hi" to listOf("एक पल रुकें — मैं मदद करता हूँ।", "चलिए ध्यान से देखते हैं।")
        ),
        EmotionSignal.CONFUSED to mapOf(
            "en" to listOf("Let me explain it simply.", "Let's take it step by step."),
            "bn" to listOf("সহজভাবে বুঝিয়ে বলছি।", "ধাপে ধাপে দেখি।"),
            "hi" to listOf("मैं आसान भाषा में समझाता हूँ।", "चलिए चरण दर चरण देखते हैं।")
        ),
        EmotionSignal.EXCITED to mapOf(
            "en" to listOf("Love the energy!", "That's exciting!"),
            "bn" to listOf("দারুণ!", "ছোট্ট celebrations! বলুন তারপর।"),
            "hi" to listOf("बहुत बढ़िया!", "शानदार!")
        ),
        EmotionSignal.HAPPY to mapOf(
            "en" to listOf("Glad to hear it!", "Nice!"),
            "bn" to listOf("খুশি হলাম!", "চমৎকার!"),
            "hi" to listOf("खुशी हुई!", "बहुत अच्छा!")
        ),
        EmotionSignal.URGENT to mapOf(
            "en" to listOf("On it right away.", "Prioritizing this now."),
            "bn" to listOf("এখনই দেখছি।", "এটাই আগে করি।"),
            "hi" to listOf("तुरंत देखता हूँ।", "इसे पहले करते हैं।")
        )
    )

    private fun languageKey(languageCode: String): String = when {
        languageCode.startsWith("bn", ignoreCase = true) -> "bn"
        languageCode.startsWith("hi", ignoreCase = true) -> "hi"
        else -> "en"
    }

    /** Exposed for tests: all phrasings for one signal/language. */
    fun acknowledgementVariants(signal: EmotionSignal, languageCode: String): List<String> =
        acknowledgements[signal]?.get(languageKey(languageCode)).orEmpty()
}
