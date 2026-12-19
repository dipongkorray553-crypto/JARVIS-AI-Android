package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.cognitive.SkillActionResult
import com.jarvisai.assistant.domain.cognitive.SkillExecutionAdapter
import com.jarvisai.assistant.domain.skills.SkillTool
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillExecutionAdapterTest {

    private data class Audit(val skillId: String, val action: String, val result: String, val detail: String)

    private fun adapter(
        cancelled: Boolean = false,
        handler: (AssistantIntent) -> String? = { "Done." },
        audits: MutableList<Audit> = mutableListOf()
    ) = SkillExecutionAdapter(
        executeIntent = handler,
        isCancelled = { cancelled },
        recordAudit = { skillId, _, action, result, detail ->
            audits += Audit(skillId, action, result, detail)
        }
    )

    @Test
    fun executesAllowlistedAction() = runTest {
        val result = adapter().execute("demo-skill", "1.0.0", SkillTool.OPEN_YOUTUBE)
        assertTrue(result is SkillActionResult.Executed)
        assertEquals(AssistantIntent.OpenYouTube, (result as SkillActionResult.Executed).intent)
    }

    @Test
    fun rejectsMissingRequiredArgument() = runTest {
        val result = adapter().execute("demo-skill", "1.0.0", SkillTool.SAVE_NOTE, "   ")
        assertTrue(result is SkillActionResult.Denied)
    }

    @Test
    fun rejectsOversizedArgument() = runTest {
        val result = adapter().execute(
            "demo-skill", "1.0.0", SkillTool.SEARCH_YOUTUBE, "x".repeat(SkillExecutionAdapter.MAX_ARGUMENT_CHARS + 1)
        )
        assertTrue(result is SkillActionResult.Denied)
    }

    @Test
    fun rejectsControlCharacters() = runTest {
        val result = adapter().execute("demo-skill", "1.0.0", SkillTool.SAVE_NOTE, "bad\u0007note")
        assertTrue(result is SkillActionResult.Denied)
    }

    @Test
    fun sensitiveActionIsDeferredToTheConfirmationDialog() = runTest {
        var called = false
        val result = adapter(handler = { called = true; "should not run" })
            .execute("demo-skill", "1.0.0", SkillTool.CALL_CONFIRMED, "Rahim")
        assertTrue(result is SkillActionResult.RequiresConfirmation)
        assertEquals(AssistantIntent.CallContactConfirm("Rahim"), (result as SkillActionResult.RequiresConfirmation).intent)
        assertFalse("the handler must not run before confirmation", called)
    }

    @Test
    fun unsupportedToolIsReportedNotSimulated() = runTest {
        val result = adapter().execute("demo-skill", "1.0.0", SkillTool.SET_ALARM)
        assertTrue(result is SkillActionResult.Unsupported)
    }

    @Test
    fun cancellationStopsBeforeExecution() = runTest {
        var called = false
        val audits = mutableListOf<Audit>()
        val result = adapter(cancelled = true, handler = { called = true; "Done." }, audits = audits)
            .execute("demo-skill", "1.0.0", SkillTool.OPEN_YOUTUBE)
        assertTrue(result is SkillActionResult.Cancelled)
        assertFalse(called)
        assertEquals("cancelled", audits.single().result)
    }

    @Test
    fun handlerFailureIsDeniedNotClaimed() = runTest {
        val result = adapter(handler = { null }).execute("demo-skill", "1.0.0", SkillTool.OPEN_YOUTUBE)
        assertTrue(result is SkillActionResult.Denied)
    }

    @Test
    fun handlerExceptionDoesNotCrash() = runTest {
        val result = adapter(handler = { error("boom") }).execute("demo-skill", "1.0.0", SkillTool.OPEN_YOUTUBE)
        assertTrue(result is SkillActionResult.Denied)
    }

    @Test
    fun auditRecordsRealOutcomeWithoutUserContent() = runTest {
        val audits = mutableListOf<Audit>()
        val secretContent = "my very private note text"
        adapter(audits = audits).execute("demo-skill", "1.0.0", SkillTool.SAVE_NOTE, secretContent)
        val audit = audits.single()
        assertEquals("demo-skill", audit.skillId)
        assertEquals("success", audit.result)
        assertFalse("audit must not contain note content", audit.detail.contains(secretContent))
        assertFalse(audit.detail.contains("private"))
    }
}
