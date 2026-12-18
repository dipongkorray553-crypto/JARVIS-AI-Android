package com.jarvisai.assistant

import com.jarvisai.assistant.domain.brain.BrainStateSnapshot
import com.jarvisai.assistant.domain.cognitive.ConversationEngine
import com.jarvisai.assistant.domain.cognitive.ConversationGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainStateSnapshotTest {

    @Test
    fun encodeDecodeRoundTripPreservesState() {
        val original = BrainStateSnapshot(
            goal = ConversationGoal.STUDY.name,
            facts = mapOf("subject" to "physics", "note" to "a=b\nsecond line"),
            turnCount = 4,
            updatedAt = 123456789L
        )
        val decoded = BrainStateSnapshot.decode(original.encode())
        assertEquals(original, decoded)
    }

    @Test
    fun malformedOrEmptyInputReturnsNull() {
        assertNull(BrainStateSnapshot.decode(null))
        assertNull(BrainStateSnapshot.decode(""))
        assertNull(BrainStateSnapshot.decode("not-a-brain-state"))
        // A valid header with unknown lines decodes permissively to empty state
        // (never invents facts), while a wrong header is rejected.
        val permissive = BrainStateSnapshot.decode("jarvis-brain-v1\ngarbage")
        assertTrue(permissive != null && permissive.facts.isEmpty() && permissive.goal == null)
    }

    @Test
    fun decodeIgnoresUnknownLinesAndKeepsFacts() {
        val raw = "jarvis-brain-v1\nturns:2\nunknown:x\ngoal:WORK_TASK\nfact:topic=build\n"
        val decoded = BrainStateSnapshot.decode(raw)
        assertEquals("WORK_TASK", decoded?.goal)
        assertEquals(mapOf("topic" to "build"), decoded?.facts)
        assertEquals(2, decoded?.turnCount)
    }

    @Test
    fun emptyGoalIsDecodedAsNull() {
        val decoded = BrainStateSnapshot.decode(BrainStateSnapshot().encode())
        assertNull(decoded?.goal)
        assertTrue(decoded?.facts?.isEmpty() == true)
    }

    @Test
    fun conversationEngineRestoresSavedContext() {
        val engine = ConversationEngine()
        engine.restore(
            goal = ConversationGoal.STUDY,
            facts = mapOf("subject" to "math", "level" to "beginner")
        )
        assertEquals(ConversationGoal.STUDY, engine.currentGoal())
        assertEquals("math", engine.fact("subject"))
        assertEquals(mapOf("subject" to "math", "level" to "beginner"), engine.snapshotFacts())
    }

    @Test
    fun conversationEngineIgnoresBlankRestoredSlots() {
        val engine = ConversationEngine()
        engine.restore(goal = null, facts = mapOf("" to "x", "key" to "  "))
        assertTrue(engine.snapshotFacts().isEmpty())
        assertNull(engine.currentGoal())
    }
}
