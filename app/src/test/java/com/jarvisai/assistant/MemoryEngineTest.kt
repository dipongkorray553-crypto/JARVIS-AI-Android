package com.jarvisai.assistant

import com.jarvisai.assistant.domain.brain.MemoryCandidate
import com.jarvisai.assistant.domain.brain.MemoryConflict
import com.jarvisai.assistant.domain.brain.MemoryEngine
import com.jarvisai.assistant.domain.brain.MemoryFact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryEngineTest {

    // ---------- Conflict handling ----------

    @Test
    fun newFactHasNoConflict() {
        val resolution = MemoryEngine.resolve(existingValue = null, incomingKey = "Name", incomingValue = "Rahim")
        assertEquals(MemoryConflict.NEW, resolution.conflict)
        assertTrue(resolution.shouldPersist)
        assertNull(resolution.replacedValue)
    }

    @Test
    fun identicalFactIsDuplicateAndNotPersisted() {
        val resolution = MemoryEngine.resolve(existingValue = "Rahim", incomingKey = "Name", incomingValue = " rahim ")
        assertEquals(MemoryConflict.DUPLICATE, resolution.conflict)
        assertFalse(resolution.shouldPersist)
    }

    @Test
    fun changedFactUpdatesAndReportsOldValue() {
        val resolution = MemoryEngine.resolve(existingValue = "Dhaka", incomingKey = "Location", incomingValue = "Chattogram")
        assertEquals(MemoryConflict.UPDATED, resolution.conflict)
        assertEquals("Dhaka", resolution.replacedValue)
        assertTrue(resolution.shouldPersist)
    }

    @Test
    fun blankKeyOrValueIsNeverPersisted() {
        assertFalse(MemoryEngine.resolve(null, "", "x").shouldPersist)
        assertFalse(MemoryEngine.resolve(null, "k", "  ").shouldPersist)
    }

    // ---------- Sensitive-data screening ----------

    @Test
    fun secretsAreDetected() {
        assertTrue(MemoryEngine.isSensitive("my otp is 482913"))
        assertTrue(MemoryEngine.isSensitive("password: hunter2"))
        assertTrue(MemoryEngine.isSensitive("api key sk-abc123"))
        assertTrue(MemoryEngine.isSensitive("card 4111 1111 1111 1111"))
        assertTrue(MemoryEngine.isSensitive("the PIN is 1234"))
    }

    @Test
    fun ordinaryStatementsAreNotSensitive() {
        assertFalse(MemoryEngine.isSensitive("I live in Dhaka"))
        assertFalse(MemoryEngine.isSensitive("আমার নাম রহিম"))
        assertFalse(MemoryEngine.isSensitive("remind me at 10 pm"))
    }

    @Test
    fun sensitiveSourceDropsInferredCandidates() {
        val candidate = MemoryCandidate(
            key = "Preference",
            value = "secret",
            confidence = 0.7,
            inferredAt = 1L
        )
        assertTrue(
            MemoryEngine.screenCandidates("my password is abc", listOf(candidate)).isEmpty()
        )
        assertEquals(
            listOf(candidate),
            MemoryEngine.screenCandidates("I prefer tea", listOf(candidate))
        )
    }

    // ---------- Conversation summary ----------

    @Test
    fun summaryIsExtractiveAndBounded() {
        val turns = listOf(
            "I need to fix the build. It fails on lint.",
            "The lint error is in the XML.",
            "Now the tests pass!"
        )
        val summary = MemoryEngine.summarize(turns, maxSentences = 3)
        assertTrue(summary.contains("I need to fix the build."))
        assertTrue(summary.contains("Now the tests pass!"))
        assertTrue(summary.split(".").filter { it.isNotBlank() }.size <= 4)
    }

    @Test
    fun summaryOfEmptyTurnsIsEmpty() {
        assertEquals("", MemoryEngine.summarize(emptyList()))
        assertEquals("", MemoryEngine.summarize(listOf("  ")))
    }

    // ---------- Forget requests ----------

    @Test
    fun forgetRequestsAreDetectedInThreeLanguages() {
        assertEquals("phone number", MemoryEngine.forgetRequest("please forget my phone number"))
        assertEquals("ফোন নম্বর", MemoryEngine.forgetRequest("ফোন নম্বর ভুলে যাও"))
        assertEquals("मेरा पता", MemoryEngine.forgetRequest("मेरा पता भूल जाओ"))
        assertNull(MemoryEngine.forgetRequest("what is my phone number"))
        assertNull(MemoryEngine.forgetRequest(""))
    }

    @Test
    fun forgetTopicMatchesStoredFacts() {
        val facts = listOf(
            MemoryFact(id = "1", text = "Phone: 01700000000", source = "manual", timestamp = 1L),
            MemoryFact(id = "2", text = "Name: Rahim", source = "manual", timestamp = 2L)
        )
        val matched = MemoryEngine.matchingForgetTopic("phone", facts)
        assertEquals(1, matched.size)
        assertEquals("1", matched.first().id)
        assertTrue(MemoryEngine.matchingForgetTopic("", facts).isEmpty())
    }
}
