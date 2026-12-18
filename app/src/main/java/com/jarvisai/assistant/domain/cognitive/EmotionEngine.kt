package com.jarvisai.assistant.domain.cognitive

/**
 * Probable conversational emotion derived from text cues.
 *
 * Text alone can never prove how a person feels, so every assessment is a
 * *signal with a confidence*, never a claim of certainty. The engine only
 * feeds tone choices; it never states an emotion as fact to the user.
 */
enum class EmotionSignal {
    HAPPY,
    SAD,
    FRUSTRATED,
    ANGRY,
    CONFUSED,
    EXCITED,
    CONCERNED,
    URGENT,
    JOKING,
    NEUTRAL
}

/** One probable emotion with its supporting evidence. */
data class EmotionAssessment(
    val signal: EmotionSignal,
    val confidence: Float,
    val matchedCues: List<String> = emptyList()
) {
    val isNeutral: Boolean get() = signal == EmotionSignal.NEUTRAL
    val isStrong: Boolean get() = confidence >= 0.5f
}

/** Real TTS parameters the emotion layer may adjust (only where the engine supports them). */
data class VoiceTone(
    val rateFactor: Float = 1f,
    val pitchFactor: Float = 1f
)

/**
 * Deterministic, provider-independent emotion cues for English, Bengali and
 * Hindi. Multilingual lexicons are matched on lowercase text; punctuation
 * (question marks, exclamation marks, ellipses) contributes weaker cues.
 */
object EmotionEngine {

    private data class Cue(val token: String, val weight: Float = 1f)

    private val lexicons: Map<EmotionSignal, List<Cue>> = mapOf(
        EmotionSignal.HAPPY to listOf(
            Cue("happy"), Cue("great news"), Cue("good news"), Cue("awesome"),
            Cue("wonderful"), Cue("thank you"), Cue("thanks a lot"),
            Cue("খুশি"), Cue("দারুণ"), Cue("ধন্যবাদ"), Cue("চমৎকার"),
            Cue("खुश"), Cue("धन्यवाद"), Cue("शानदार")
        ),
        EmotionSignal.SAD to listOf(
            Cue("sad"), Cue("unhappy"), Cue("lonely"), Cue("miss "), Cue("lost my"),
            Cue("depressed"), Cue("crying"), Cue("heartbroken"),
            Cue("দুঃখ"), Cue("কষ্ট"), Cue("একা"), Cue("কাঁদ"),
            Cue("दुख"), Cue("उदास"), Cue("अकेला")
        ),
        EmotionSignal.FRUSTRATED to listOf(
            Cue("stuck"), Cue("not working"), Cue("doesn't work"), Cue("still broken"),
            Cue("again and again"), Cue("annoying"), Cue("frustrat"),
            Cue("কাজ করছে না"), Cue("বারবার"), Cue("বিরক্ত"),
            Cue("काम नहीं कर रहा"), Cue("परेशान")
        ),
        EmotionSignal.ANGRY to listOf(
            Cue("angry"), Cue("furious"), Cue("hate"), Cue("ridiculous"), Cue("useless"),
            Cue("রাগ"), Cue("বিরক্ত"), Cue("গজব"),
            Cue("गुस्सा"), Cue("बकवास")
        ),
        EmotionSignal.CONFUSED to listOf(
            Cue("confused"), Cue("don't understand"), Cue("not sure"), Cue("what does"),
            Cue("how do i"), Cue("explain"),
            Cue("বুঝতে পারছি না"), Cue("কীভাবে"), Cue("কি মানে"),
            Cue("समझ नहीं"), Cue("कैसे")
        ),
        EmotionSignal.EXCITED to listOf(
            Cue("can't wait"), Cue("exciting"), Cue("amazing"), Cue("finally"),
            Cue("let's go"), Cue("yay"),
            Cue("দারুণ খবর"), Cue("অবশেষে"), Cue("চলো"),
            Cue("शानदार"), Cue("आखिरकार")
        ),
        EmotionSignal.CONCERNED to listOf(
            Cue("worried"), Cue("afraid"), Cue("scared"), Cue("anxious"), Cue("unsafe"),
            Cue("emergency"),
            Cue("ভয়"), Cue("চিন্তা"), Cue("আশঙ্কা"),
            Cue("डर"), Cue("चिंता")
        ),
        EmotionSignal.URGENT to listOf(
            Cue("urgent"), Cue("asap"), Cue("right now"), Cue("immediately"), Cue("quickly"),
            Cue("এখনই"), Cue("দ্রুত"), Cue("জরুরি"),
            Cue("तुरंत"), Cue("जल्दी"), Cue("ज़रूरी")
        ),
        EmotionSignal.JOKING to listOf(
            Cue("haha"), Cue("lol"), Cue("joking"), Cue("funny"), Cue("😂"),
            Cue("হাহা"), Cue("মজা"),
            Cue("हाहा"), Cue("मज़ाक")
        )
    )

    /** Priority when several signals tie: safety-relevant ones win over mood ones. */
    private val priority = listOf(
        EmotionSignal.URGENT,
        EmotionSignal.CONCERNED,
        EmotionSignal.ANGRY,
        EmotionSignal.FRUSTRATED,
        EmotionSignal.SAD,
        EmotionSignal.CONFUSED,
        EmotionSignal.EXCITED,
        EmotionSignal.HAPPY,
        EmotionSignal.JOKING
    )

    fun assess(text: String): EmotionAssessment {
        val normalized = text.lowercase().trim()
        if (normalized.isEmpty()) return EmotionAssessment(EmotionSignal.NEUTRAL, 0f)

        val scores = linkedMapOf<EmotionSignal, Float>()
        val cues = linkedMapOf<EmotionSignal, MutableList<String>>()

        lexicons.forEach { (signal, signalCues) ->
            signalCues.forEach { cue ->
                if (cue.token.isNotBlank() && normalized.contains(cue.token) && !isNegated(normalized, cue.token)) {
                    scores[signal] = (scores[signal] ?: 0f) + cue.weight
                    cues.getOrPut(signal) { mutableListOf() }.add(cue.token)
                }
            }
        }

        // Punctuation only nudges, it never decides alone.
        if (normalized.endsWith("!!") || normalized.count { it == '!' } >= 2) {
            scores[EmotionSignal.EXCITED] = (scores[EmotionSignal.EXCITED] ?: 0f) + 0.4f
        }
        if (normalized.count { it == '?' } >= 2) {
            scores[EmotionSignal.CONFUSED] = (scores[EmotionSignal.CONFUSED] ?: 0f) + 0.3f
        }

        val best = priority.firstOrNull { (scores[it] ?: 0f) > 0f }
            ?: return EmotionAssessment(EmotionSignal.NEUTRAL, 0f)
        val raw = scores.getValue(best)
        val confidence = (raw / 3f).coerceIn(0.2f, 0.95f)
        return EmotionAssessment(best, confidence, cues[best]?.distinct().orEmpty())
    }

    /**
     * Context-aware assessment: a single message is often ambiguous, so the
     * previous user turns decide between escalation, continuation and relief.
     * Still probabilistic - never a claim of certainty.
     */
    fun assessWithContext(text: String, priorTurns: List<String>): EmotionAssessment {
        val base = assess(text)
        val recent = priorTurns.takeLast(3).map { assess(it) }.filter { !it.isNeutral }
        if (recent.isEmpty()) return base

        val negative = setOf(
            EmotionSignal.SAD, EmotionSignal.FRUSTRATED, EmotionSignal.ANGRY,
            EmotionSignal.CONCERNED, EmotionSignal.URGENT
        )
        val priorNegative = recent.count { it.signal in negative }
        val currentPositive = base.signal == EmotionSignal.HAPPY ||
            base.signal == EmotionSignal.EXCITED ||
            base.signal == EmotionSignal.JOKING

        return when {
            // Relief: a positive turn right after negative context is happiness, not hype.
            currentPositive && priorNegative >= 1 ->
                base.copy(
                    signal = if (base.signal == EmotionSignal.EXCITED) EmotionSignal.HAPPY else base.signal,
                    confidence = (base.confidence + 0.1f).coerceAtMost(0.95f),
                    matchedCues = base.matchedCues + "after-negative-context"
                )
            // Escalation: repeated distress raises confidence of the same family.
            !base.isNeutral && base.signal in negative && priorNegative >= 2 ->
                base.copy(
                    confidence = (base.confidence + 0.1f).coerceAtMost(0.95f),
                    matchedCues = base.matchedCues + "repeated-distress"
                )
            // Continuation: a short neutral reply ("ok", "hmm", "তারপর?") keeps
            // the previous signal with deliberately low confidence.
            base.isNeutral && isContinuation(text) ->
                recent.last().copy(
                    confidence = 0.3f,
                    matchedCues = recent.last().matchedCues + "inherited-context"
                )
            else -> base
        }
    }

    /** Very short acknowledgements that only make sense as a continuation. */
    private fun isContinuation(text: String): Boolean {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > 4) return false
        val lower = text.lowercase().trim()
        val markers = listOf("ok", "okay", "hmm", "hm", "then", "and", "go on", "continue",
            "তারপর", "হুম", "আচ্ছা", "ঠিক আছে", "বলুন", "चलो", "हाँ", "आगे")
        return markers.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
    }

    /**
     * Per-utterance prosody plan using only what Android TTS genuinely
     * supports: speech rate and pitch for one utterance. Sentence mix (many
     * questions, exclamations, long pauses) shapes the multipliers; there is
     * no random jitter and no pretend SSML.
     */
    fun prosodyFor(text: String, signal: EmotionSignal): VoiceTone {
        val base = voiceTone(signal)
        val sentences = text.split(Regex("""(?<=[.!?।])\s+""")).filter { it.isNotBlank() }
        if (sentences.isEmpty()) return base
        val questionRatio = sentences.count { it.trimEnd().endsWith("?") }.toFloat() / sentences.size
        val exclaimRatio = sentences.count { it.trimEnd().endsWith("!") }.toFloat() / sentences.size
        val longTurn = text.length > 220

        var rate = base.rateFactor
        var pitch = base.pitchFactor
        // Rising intonation for questions, brighter for exclamations, slower for long text.
        pitch *= (1f + questionRatio * 0.03f)
        rate *= (1f + exclaimRatio * 0.02f)
        if (longTurn) rate *= 0.96f
        return VoiceTone(
            rateFactor = rate.coerceIn(0.85f, 1.15f),
            pitchFactor = pitch.coerceIn(0.85f, 1.15f)
        )
    }

    /** "not happy" must not read as HAPPY. Only a simple, local negation check. */
    private fun isNegated(text: String, token: String): Boolean {
        val index = text.indexOf(token)
        if (index <= 0) return false
        val window = text.substring((index - 5).coerceAtLeast(0), index)
        return window.contains("not ") || window.contains("no ") ||
            window.contains("নই") || window.contains("नहीं")
    }

    /**
     * Prompt guidance handed to AI providers. It asks for tone adaptation but
     * forbids claiming to know feelings.
     */
    fun toneInstruction(assessment: EmotionAssessment, languageCode: String): String? {
        if (assessment.isNeutral) return null
        val tone = when (assessment.signal) {
            EmotionSignal.SAD -> "The user may be feeling low. Respond with warmth and empathy, acknowledge briefly, and offer one concrete way to help. Never say you know exactly how they feel."
            EmotionSignal.FRUSTRATED -> "The user sounds frustrated. Stay calm, skip cheerfulness, and give a direct, practical answer first."
            EmotionSignal.ANGRY -> "The user may be upset. Stay respectful and calm, do not argue, and focus on resolving the actual problem."
            EmotionSignal.CONFUSED -> "The user seems confused. Explain simply, step by step, and ask one short clarifying question if needed."
            EmotionSignal.EXCITED -> "The user sounds excited. Match that energy lightly while staying useful."
            EmotionSignal.HAPPY -> "The user sounds positive. Keep a warm, friendly tone without overdoing it."
            EmotionSignal.CONCERNED -> "The user may be worried. Be reassuring, accurate and calm; do not minimize their concern."
            EmotionSignal.URGENT -> "The user indicates urgency. Be brief and act-oriented; put the most important step first."
            EmotionSignal.JOKING -> "The user is probably joking. Respond naturally with light humor, then stay helpful."
            EmotionSignal.NEUTRAL -> return null
        }
        val languageNote = if (languageCode.startsWith("bn", ignoreCase = true)) {
            " Reply in natural Bangladeshi Bengali."
        } else {
            ""
        }
        return "Emotional context (probable, confidence ${(assessment.confidence * 100).toInt()}%, not certain): $tone$languageNote"
    }

    /**
     * Real Android TTS rate/pitch nudges. Engines that ignore setSpeechRate or
     * setPitch simply keep their defaults; nothing is faked.
     */
    fun voiceTone(signal: EmotionSignal): VoiceTone = when (signal) {
        EmotionSignal.SAD -> VoiceTone(rateFactor = 0.92f, pitchFactor = 0.96f)
        EmotionSignal.FRUSTRATED -> VoiceTone(rateFactor = 0.97f, pitchFactor = 0.98f)
        EmotionSignal.ANGRY -> VoiceTone(rateFactor = 0.96f, pitchFactor = 0.97f)
        EmotionSignal.CONFUSED -> VoiceTone(rateFactor = 0.95f, pitchFactor = 1.0f)
        EmotionSignal.EXCITED -> VoiceTone(rateFactor = 1.06f, pitchFactor = 1.05f)
        EmotionSignal.HAPPY -> VoiceTone(rateFactor = 1.03f, pitchFactor = 1.03f)
        EmotionSignal.CONCERNED -> VoiceTone(rateFactor = 0.94f, pitchFactor = 0.97f)
        EmotionSignal.URGENT -> VoiceTone(rateFactor = 1.08f, pitchFactor = 1.02f)
        EmotionSignal.JOKING -> VoiceTone(rateFactor = 1.04f, pitchFactor = 1.06f)
        EmotionSignal.NEUTRAL -> VoiceTone()
    }
}
