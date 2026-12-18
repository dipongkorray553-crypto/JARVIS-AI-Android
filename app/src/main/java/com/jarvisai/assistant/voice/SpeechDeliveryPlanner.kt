package com.jarvisai.assistant.voice

import com.jarvisai.assistant.domain.cognitive.EmotionEngine
import com.jarvisai.assistant.domain.cognitive.EmotionSignal

/** One speech segment plus the intended pause after it. */
data class SpeechSegment(
    val text: String,
    val pauseAfterMillis: Int
)

/** Model-independent delivery hint derived from the probable emotion. */
data class DeliveryStyle(
    val rateFactor: Float,
    val pitchFactor: Float,
    val sentencePauseMillis: Int,
    val commaPauseMillis: Int
)

/**
 * Plans how an answer is spoken: sentence segmentation, long-answer chunking
 * and pause timing informed by the existing emotion engine.
 *
 * Mithi (and Android TTS) expose no emotion conditioning, so this only plans
 * prosody through segmentation, punctuation and pauses - never by claiming a
 * pitch change creates genuine emotion.
 */
object SpeechDeliveryPlanner {

    fun styleFor(signal: EmotionSignal): DeliveryStyle {
        val tone = EmotionEngine.voiceTone(signal)
        val (sentencePause, commaPause) = when (signal) {
            EmotionSignal.URGENT -> 140 to 60
            EmotionSignal.ANGRY, EmotionSignal.FRUSTRATED -> 220 to 90
            EmotionSignal.SAD, EmotionSignal.CONCERNED -> 420 to 160
            EmotionSignal.CONFUSED -> 380 to 150
            EmotionSignal.EXCITED -> 180 to 70
            else -> 300 to 120
        }
        return DeliveryStyle(
            rateFactor = tone.rateFactor,
            pitchFactor = tone.pitchFactor,
            sentencePauseMillis = sentencePause,
            commaPauseMillis = commaPause
        )
    }

    /**
     * Splits text into speakable segments. Question sentences get a slightly
     * longer trailing pause so the listener can answer.
     */
    fun plan(
        text: String,
        signal: EmotionSignal,
        maxSegmentChars: Int = 220
    ): List<SpeechSegment> {
        val style = styleFor(signal)
        val chunks = SpeechOutputFormatter.chunk(text, maxSegmentChars)
        if (chunks.isEmpty()) return emptyList()
        return chunks.map { chunk ->
            val pause = if (chunk.trimEnd().endsWith("?") || chunk.contains("?")) {
                style.sentencePauseMillis + 120
            } else {
                style.sentencePauseMillis
            }
            SpeechSegment(text = chunk, pauseAfterMillis = pause)
        }
    }

    /**
     * Joins planned segments back into ONE utterance for engines that cannot
     * schedule per-segment silence. Pauses become punctuation only - the
     * actual millisecond pauses are used by multi-utterance playback when
     * available, not simulated here.
     */
    fun joinForSingleUtterance(segments: List<SpeechSegment>): String =
        segments.joinToString(" ") { it.text }
}
