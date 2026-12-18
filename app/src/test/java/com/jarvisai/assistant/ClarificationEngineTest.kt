package com.jarvisai.assistant

import com.jarvisai.assistant.domain.cognitive.ClarificationEngine
import com.jarvisai.assistant.domain.cognitive.ClarificationResult
import com.jarvisai.assistant.domain.cognitive.CommandSlot
import com.jarvisai.assistant.domain.cognitive.PendingCommandKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClarificationEngineTest {

    private fun needsSlot(result: ClarificationResult): CommandSlot =
        (result as ClarificationResult.NeedsSlot).slot

    @Test
    fun smsAsksRecipientThenBodyThenConfirmation() {
        val engine = ClarificationEngine()
        val first = engine.start(PendingCommandKind.SMS, "en-US", nowMillis = 1_000)
        assertEquals(CommandSlot.RECIPIENT, needsSlot(first))

        val second = engine.onAnswer("Rahim", nowMillis = 2_000)
        assertEquals(CommandSlot.MESSAGE_BODY, needsSlot(second))

        val third = engine.onAnswer("I will be late", nowMillis = 3_000)
        assertTrue(third is ClarificationResult.ReadyForConfirmation)
        val ready = third as ClarificationResult.ReadyForConfirmation
        assertEquals("Rahim", ready.pending.recipient)
        assertEquals("I will be late", ready.pending.body)
        assertTrue(ready.summary.contains("Rahim"))
        assertTrue(ready.summary.contains("I will be late"))
    }

    @Test
    fun bengaliQuestionsAreNatural() {
        val engine = ClarificationEngine()
        val first = engine.start(PendingCommandKind.SMS, "bn-BD", nowMillis = 1_000)
        assertEquals("কাকে পাঠাব?", (first as ClarificationResult.NeedsSlot).question)
        val second = engine.onAnswer("রহিম", nowMillis = 2_000)
        assertEquals("কী মেসেজ পাঠাতে চাও?", (second as ClarificationResult.NeedsSlot).question)
        val third = engine.onAnswer("আমি দেরিতে আসব", nowMillis = 3_000)
        val ready = third as ClarificationResult.ReadyForConfirmation
        assertTrue(ready.summary.contains("এখনো কিছু পাঠানো হয়নি"))
    }

    @Test
    fun hindiQuestionsAreNatural() {
        val engine = ClarificationEngine()
        val first = engine.start(PendingCommandKind.WHATSAPP_MESSAGE, "hi-IN", nowMillis = 1_000)
        assertEquals("किसे भेजना है?", (first as ClarificationResult.NeedsSlot).question)
        val second = engine.onAnswer("राहुल", nowMillis = 2_000)
        assertEquals("क्या संदेश भेजना है?", (second as ClarificationResult.NeedsSlot).question)
    }

    @Test
    fun seededRecipientSkipsRecipientQuestion() {
        val engine = ClarificationEngine()
        val result = engine.start(
            PendingCommandKind.SMS, "en-US", seedRecipient = "Rahim", nowMillis = 1_000
        )
        assertEquals(CommandSlot.MESSAGE_BODY, needsSlot(result))
    }

    @Test
    fun seededRecipientAndBodyGoStraightToConfirmation() {
        val engine = ClarificationEngine()
        val result = engine.start(
            PendingCommandKind.WHATSAPP_MESSAGE, "en-US",
            seedRecipient = "Rahim", seedBody = "hello", nowMillis = 1_000
        )
        assertTrue(result is ClarificationResult.ReadyForConfirmation)
    }

    @Test
    fun ambiguousRecipientAsksAgainWithoutInventingOne() {
        val engine = ClarificationEngine()
        engine.start(PendingCommandKind.SMS, "en-US", nowMillis = 1_000)
        val vague = engine.onAnswer("someone", nowMillis = 2_000)
        assertEquals(CommandSlot.RECIPIENT, needsSlot(vague))
        assertNull(engine.current(nowMillis = 2_000)?.recipient)

        val question = engine.onAnswer("who is my friend?", nowMillis = 3_000)
        assertEquals(CommandSlot.RECIPIENT, needsSlot(question))
        assertNull(engine.current(nowMillis = 3_000)?.recipient)
    }

    @Test
    fun cancelClearsPendingCommand() {
        val engine = ClarificationEngine()
        engine.start(PendingCommandKind.SMS, "en-US", nowMillis = 1_000)
        val cancelled = engine.onAnswer("cancel", nowMillis = 2_000)
        assertTrue(cancelled is ClarificationResult.Cancelled)
        assertNull(engine.current(nowMillis = 2_000))
    }

    @Test
    fun timeoutExpiresAndClearsPendingCommand() {
        val engine = ClarificationEngine(timeoutMillis = 60_000)
        engine.start(PendingCommandKind.SMS, "en-US", nowMillis = 1_000)
        // 61 s later the command is stale
        val expired = engine.onAnswer("Rahim", nowMillis = 62_000)
        assertTrue(expired is ClarificationResult.Expired)
        assertNull(engine.current(nowMillis = 62_000))
    }

    @Test
    fun blankAnswerKeepsAskingTheSameSlot() {
        val engine = ClarificationEngine()
        engine.start(PendingCommandKind.SMS, "en-US", nowMillis = 1_000)
        val blank = engine.onAnswer("   ", nowMillis = 2_000)
        assertEquals(CommandSlot.RECIPIENT, needsSlot(blank))
        assertNull(engine.current(nowMillis = 2_000)?.recipient)
    }

    @Test
    fun callFlowAsksForContact() {
        val engine = ClarificationEngine()
        val result = engine.start(PendingCommandKind.CALL, "en-US", nowMillis = 1_000)
        assertEquals(CommandSlot.CONTACT, needsSlot(result))
        val ready = engine.onAnswer("Rahim", nowMillis = 2_000)
        val confirmation = ready as ClarificationResult.ReadyForConfirmation
        assertTrue(confirmation.summary.contains("Call → Rahim"))
    }

    @Test
    fun openAppFlowAsksForAppName() {
        val engine = ClarificationEngine()
        val result = engine.start(PendingCommandKind.OPEN_APP, "bn-BD", nowMillis = 1_000)
        assertEquals(CommandSlot.APP_NAME, needsSlot(result))
        val ready = engine.onAnswer("YouTube", nowMillis = 2_000) as ClarificationResult.ReadyForConfirmation
        assertTrue(ready.summary.contains("YouTube"))
    }

    @Test
    fun answerWithoutPendingCommandIsRejected() {
        val engine = ClarificationEngine()
        val result = engine.onAnswer("Rahim", nowMillis = 1_000)
        assertTrue(result is ClarificationResult.Rejected)
    }

    @Test
    fun detectsOnlyIncompleteSensitiveCommands() {
        assertEquals(PendingCommandKind.SMS, ClarificationEngine.detectIncompleteCommand("send a message"))
        assertEquals(
            PendingCommandKind.WHATSAPP_MESSAGE,
            ClarificationEngine.detectIncompleteCommand("send a whatsapp message")
        )
        assertEquals(PendingCommandKind.SMS, ClarificationEngine.detectIncompleteCommand("মেসেজ পাঠাও"))
        assertEquals(PendingCommandKind.CALL, ClarificationEngine.detectIncompleteCommand("call"))
        assertNull(ClarificationEngine.detectIncompleteCommand("what is the weather"))
        assertNull(ClarificationEngine.detectIncompleteCommand("tell me a story"))
        assertNull(ClarificationEngine.detectIncompleteCommand("send me a joke"))
        assertNull(ClarificationEngine.detectIncompleteCommand(""))
    }

    @Test
    fun resetClearsPendingAfterHandoff() {
        val engine = ClarificationEngine()
        engine.start(PendingCommandKind.CALL, "en-US", seedRecipient = "Rahim", nowMillis = 1_000)
        val handedOff = engine.reset()
        assertEquals("Rahim", handedOff?.recipient)
        assertNull(engine.current(nowMillis = 1_000))
    }

    @Test
    fun confirmationSummaryNeverClaimsTheActionRan() {
        val engine = ClarificationEngine()
        engine.start(PendingCommandKind.CALL, "en-US", seedRecipient = "Rahim", nowMillis = 1_000)
        val ready = engine.current(nowMillis = 1_000)!!
        assertTrue(ready.isComplete())
        // The engine holds a draft only; no execution API exists on it.
        val methods = ClarificationEngine::class.java.methods.map { it.name }
        assertTrue(methods.none { it.contains("execute", ignoreCase = true) || it.contains("send", ignoreCase = true) })
    }
}
