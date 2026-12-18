package com.jarvisai.assistant

import com.jarvisai.assistant.domain.cognitive.EmotionSignal
import com.jarvisai.assistant.voice.BengaliSpeechPreprocessor
import com.jarvisai.assistant.voice.SpeechDeliveryPlanner
import com.jarvisai.assistant.voice.SpeechOutputFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BengaliSpeechPipelineTest {

    // ---------- Number / date / time / currency expansion ----------

    @Test
    fun bengaliDigitsBecomeBengaliWords() {
        val spoken = BengaliSpeechPreprocessor.prepare("আজ ১২ তারিখ, ৩টি কাজ বাকি", "bn-BD")
        assertTrue(spoken.contains("বারো"))
        assertTrue(spoken.contains("তিন"))
        assertFalse(spoken.contains("১২"))
    }

    @Test
    fun englishContextKeepsEnglishNumberWords() {
        val spoken = BengaliSpeechPreprocessor.prepare("I have 123 apples", "en-US")
        assertTrue(spoken.contains("one hundred twenty three"))
        assertFalse(spoken.contains("123"))
    }

    @Test
    fun mixedTurnPreservesEnglishTechnicalTerms() {
        val spoken = BengaliSpeechPreprocessor.prepare("Termux server এ 12 মডেল আছে", "bn-BD")
        assertTrue("Termux must survive", spoken.contains("Termux"))
        assertTrue("server must survive", spoken.contains("server"))
        assertTrue(spoken.contains("বারো"))
    }

    @Test
    fun timeIsSpokenNaturally() {
        val bengali = BengaliSpeechPreprocessor.prepare("মিটিং 10:30 এ", "bn-BD")
        assertTrue(bengali.contains("দশটা"))
        assertTrue(bengali.contains("ত্রিশ"))
        val english = BengaliSpeechPreprocessor.prepare("Meeting at 10:30", "en-US")
        assertTrue(english.contains("ten"))
        assertTrue(english.contains("thirty"))
    }

    @Test
    fun datesAreExpandedWithMonthNames() {
        val spoken = BengaliSpeechPreprocessor.prepare("18/12/2026 তারিখে দেখা হবে", "bn-BD")
        assertTrue(spoken.contains("আঠারো"))
        assertTrue(spoken.contains("ডিসেম্বর"))
        assertTrue(spoken.contains("দুই হাজার ছাব্বিশ"))
    }

    @Test
    fun currencyIsSpoken() {
        val bengali = BengaliSpeechPreprocessor.prepare("দাম ৳500", "bn-BD")
        assertTrue(bengali.contains("পাঁচশত"))
        assertTrue(bengali.contains("টাকা"))
        val english = BengaliSpeechPreprocessor.prepare("It costs \$5", "en-US")
        assertTrue(english.contains("five"))
        assertTrue(english.contains("dollars"))
    }

    @Test
    fun abbreviationsAreExpanded() {
        val spoken = BengaliSpeechPreprocessor.prepare("Use a timer, e.g. 5 minutes", "en-US")
        assertTrue(spoken.contains("for example"))
        assertFalse(spoken.contains("e.g."))
    }

    @Test
    fun unicodeIsNfcNormalized() {
        val decomposed = "cafe\u0301" // e + combining acute
        val prepared = BengaliSpeechPreprocessor.prepare(decomposed, "en-US")
        assertEquals("café", prepared)
    }

    @Test
    fun sentenceSegmentationRespectsAbbreviations() {
        val sentences = BengaliSpeechPreprocessor.sentences("Dr. Roy is here. e.g. this works. Another one!")
        assertEquals(3, sentences.size)
        assertEquals("Dr. Roy is here.", sentences[0])
    }

    // ---------- Speech output formatter ----------

    @Test
    fun markdownIsRemovedButMeaningKept() {
        val formatted = SpeechOutputFormatter.format(
            "# Heading\n- **bold item**\n- [link text](https://example.com)\n> quote"
        )
        assertFalse(formatted.contains("#"))
        assertFalse(formatted.contains("**"))
        assertTrue(formatted.contains("bold item"))
        assertTrue(formatted.contains("link text"))
        assertTrue(formatted.contains("quote"))
    }

    @Test
    fun codeBlocksAreAnnouncedNotRead() {
        val formatted = SpeechOutputFormatter.format("Here is code:\n```kotlin\nval x = 1\n```\nDone.")
        assertTrue(formatted.contains("Code omitted"))
        assertFalse(formatted.contains("val x"))
        assertTrue(formatted.contains("Done"))
    }

    @Test
    fun urlsAreSpokenAsWords() {
        val formatted = SpeechOutputFormatter.format("See https://example.com/v1 for details")
        assertTrue(formatted.contains("example dot com"))
        assertTrue(formatted.contains("slash v1"))
        assertFalse(formatted.contains("https://"))
    }

    @Test
    fun chunkingKeepsEveryWordAndRespectsLimit() {
        val text = "প্রথম বাক্য এখানে। দ্বিতীয় বাক্যটি একটু বড়। তৃতীয় বাক্য শেষ।"
        val chunks = SpeechOutputFormatter.chunk(text, maxChars = 40)
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.all { it.length <= 40 || !it.contains(' ') })
        assertEquals(text.replace(" ", ""), chunks.joinToString("").replace(" ", ""))
    }

    // ---------- Delivery planning / emotion mapping ----------

    @Test
    fun emotionStylesStayWithinSupportedTtsBounds() {
        EmotionSignal.values().forEach { signal ->
            val style = SpeechDeliveryPlanner.styleFor(signal)
            assertTrue(style.rateFactor in 0.85f..1.15f)
            assertTrue(style.pitchFactor in 0.85f..1.15f)
            assertTrue(style.sentencePauseMillis > 0)
        }
    }

    @Test
    fun sadDeliveryIsSlowerAndMorePausedThanUrgent() {
        val sad = SpeechDeliveryPlanner.styleFor(EmotionSignal.SAD)
        val urgent = SpeechDeliveryPlanner.styleFor(EmotionSignal.URGENT)
        assertTrue(sad.sentencePauseMillis > urgent.sentencePauseMillis)
        assertTrue(sad.rateFactor < urgent.rateFactor)
    }

    @Test
    fun questionsGetExtraTrailingPause() {
        val plan = SpeechDeliveryPlanner.plan("তুমি কেমন আছো?", EmotionSignal.NEUTRAL)
        assertTrue(plan.isNotEmpty())
        val statement = SpeechDeliveryPlanner.plan("সব ঠিক আছে।", EmotionSignal.NEUTRAL)
        assertTrue(plan.first().pauseAfterMillis > statement.first().pauseAfterMillis)
    }

    @Test
    fun planPreservesAllContentWhenJoined() {
        val text = "প্রথম বাক্য। দ্বিতীয় বাক্য? তৃতীয় বাক্য!"
        val joined = SpeechDeliveryPlanner.joinForSingleUtterance(
            SpeechDeliveryPlanner.plan(text, EmotionSignal.NEUTRAL)
        )
        assertEquals(text.replace(" ", ""), joined.replace(" ", ""))
    }
}
