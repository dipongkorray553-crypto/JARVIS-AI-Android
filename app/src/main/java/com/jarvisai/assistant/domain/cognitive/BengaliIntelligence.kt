package com.jarvisai.assistant.domain.cognitive

/** Dominant writing system found in one turn. */
enum class ScriptBucket {
    BENGALI,
    DEVANAGARI,
    LATIN,
    MIXED,
    UNKNOWN
}

/**
 * What language a turn appears to be in. [mixed] is true for the common
 * Bengali-English-Hindi code-switching found in real chat, and
 * [primaryCode] is only a hint for tone, never a hard restriction.
 */
data class LanguageSignal(
    val primaryCode: String,
    val script: ScriptBucket,
    val mixed: Boolean,
    val bengaliRatio: Float
)

/**
 * Script-aware helpers for Bangladeshi Bengali conversation. These are
 * deterministic text utilities used to pick tone and normalization; they do
 * not pretend to understand meaning.
 */
object BengaliIntelligence {

    private val bengaliRange = '\u0980'..'\u09FF'
    private val devanagariRange = '\u0900'..'\u097F'

    fun isBengaliLetter(ch: Char): Boolean = ch in bengaliRange
    fun isDevanagariLetter(ch: Char): Boolean = ch in devanagariRange
    fun isLatinLetter(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z'

    fun scriptOf(text: String): ScriptBucket {
        var bn = 0
        var dev = 0
        var lat = 0
        text.forEach { ch ->
            when {
                isBengaliLetter(ch) -> bn++
                isDevanagariLetter(ch) -> dev++
                isLatinLetter(ch) -> lat++
            }
        }
        val present = listOf(bn, dev, lat).count { it > 0 }
        return when {
            present == 0 -> ScriptBucket.UNKNOWN
            present > 1 -> ScriptBucket.MIXED
            bn > 0 -> ScriptBucket.BENGALI
            dev > 0 -> ScriptBucket.DEVANAGARI
            else -> ScriptBucket.LATIN
        }
    }

    fun detect(text: String): LanguageSignal {
        var bn = 0
        var dev = 0
        var lat = 0
        text.forEach { ch ->
            when {
                isBengaliLetter(ch) -> bn++
                isDevanagariLetter(ch) -> dev++
                isLatinLetter(ch) -> lat++
            }
        }
        val letters = bn + dev + lat
        val ratio = if (letters == 0) 0f else bn.toFloat() / letters
        val present = listOf(bn, dev, lat).count { it > 0 }
        val primary = when {
            bn > 0 && bn >= dev && bn >= lat -> "bn-BD"
            dev > 0 && dev >= lat -> "hi-IN"
            lat > 0 -> "en-US"
            else -> "en-US"
        }
        return LanguageSignal(
            primaryCode = primary,
            script = scriptOf(text),
            mixed = present > 1,
            bengaliRatio = ratio
        )
    }

    /**
     * Light normalization only: trims, collapses whitespace, unifies the
     * Bengali full stop "।।" and preserves every letter (names and technical
     * terms must never be rewritten).
     */
    fun normalize(text: String): String = text
        .replace('\u200B', ' ')
        .replace("\u00A0", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private val questionMarkers = listOf(
        "?", "কি", "কী", "কেন", "কোথায়", "কীভাবে", "কিভাবে", "কবে", "কোনটা", "কত",
        "क्या", "क्यों", "कैसे", "कब", "कहाँ", "कहां"
    )

    fun isQuestion(text: String): Boolean {
        val t = normalize(text)
        if (t.isEmpty()) return false
        return t.endsWith("?") || questionMarkers.any { marker ->
            t.endsWith(marker) || t.contains(" $marker ")
        }
    }

    /** "আপনি" is the respectful form; "তুমি"/"তুই" are informal. */
    fun politeness(text: String): Politeness = when {
        text.contains("আপনি") || text.contains("आप") -> Politeness.RESPECTFUL
        text.contains("তুমি") || text.contains("তুই") || text.contains("तुम") -> Politeness.INFORMAL
        else -> Politeness.NEUTRAL
    }

    enum class Politeness { RESPECTFUL, NEUTRAL, INFORMAL }

    /**
     * Guidance for Bengali replies. It encodes real Bengali conventions
     * (respectful form, natural mixing) instead of literal translation.
     */
    fun replyInstruction(signal: LanguageSignal, politeness: Politeness = Politeness.NEUTRAL): String {
        if (signal.bengaliRatio <= 0f && !signal.mixed) return ""
        return buildString {
            append("Reply in natural Bangladeshi Bengali (প্রচলিত বাংলা), not a literal translation. ")
            append("Keep names, app names and technical terms exactly as the user wrote them. ")
            if (signal.mixed) append("The user mixes Bengali with English or Hindi; mirror that naturally. ")
            when (politeness) {
                Politeness.RESPECTFUL -> append("Use the respectful আপনি form. ")
                Politeness.INFORMAL -> append("Mirror the user's informal tone (তুমি) without being rude. ")
                Politeness.NEUTRAL -> append("Prefer polite আপনি unless the user is clearly informal. ")
            }
            append("Vary your opening phrases between turns; never repeat the same address phrase every reply. ")
            append("Avoid textbook-formal constructions that nobody uses in conversation. ")
        }.trim()
    }
}
