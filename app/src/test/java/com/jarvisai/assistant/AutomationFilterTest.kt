package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.AutomationFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationFilterTest {

    private fun row(
        id: String,
        label: String = "Flashlight on",
        message: String = "Torch enabled",
        success: Boolean = true,
        pending: Boolean = false,
        at: Long = 0L
    ) = AutomationFilter.Row(id, label, message, success, pending, at)

    private val rows = listOf(
        row("1", label = "Torch on", at = 100L),
        row("2", label = "Call Rahim", message = "Awaiting your confirmation", success = true, pending = true, at = 200L),
        row("3", label = "Open YouTube", success = false, message = "App not found", at = 300L)
    )

    @Test
    fun pendingConfirmationIsNotASuccess() {
        val pending = row("x", success = true, pending = true)
        assertEquals(AutomationFilter.Status.AWAITING_CONFIRMATION, AutomationFilter.statusOf(pending))
        assertEquals(AutomationFilter.Status.SUCCESS, AutomationFilter.statusOf(row("y")))
        assertEquals(AutomationFilter.Status.FAILED, AutomationFilter.statusOf(row("z", success = false)))
    }

    @Test
    fun filterReturnsNewestFirst() {
        assertEquals(listOf("3", "2", "1"), AutomationFilter.filter(rows, "").map { it.actionId })
    }

    @Test
    fun queryMatchesLabelOrMessage() {
        assertEquals(listOf("1"), AutomationFilter.filter(rows, "torch").map { it.actionId })
        assertEquals(listOf("3"), AutomationFilter.filter(rows, "not found").map { it.actionId })
        assertTrue(AutomationFilter.filter(rows, "nothing").isEmpty())
    }

    @Test
    fun statusFilterIsExact() {
        assertEquals(listOf("3"), AutomationFilter.filter(rows, "", AutomationFilter.Status.FAILED).map { it.actionId })
        assertEquals(listOf("2"), AutomationFilter.filter(rows, "", AutomationFilter.Status.AWAITING_CONFIRMATION).map { it.actionId })
        assertEquals(listOf("1"), AutomationFilter.filter(rows, "", AutomationFilter.Status.SUCCESS).map { it.actionId })
    }

    @Test
    fun summaryCountsEachOutcomeOnce() {
        val summary = AutomationFilter.summarize(rows)
        assertEquals(1, summary.success)
        assertEquals(1, summary.failed)
        assertEquals(1, summary.awaitingConfirmation)
        assertEquals(AutomationFilter.Summary(0, 0, 0), AutomationFilter.summarize(emptyList()))
    }

    @Test
    fun everyStatusHasALabel() {
        AutomationFilter.Status.values().forEach { status ->
            assertTrue(AutomationFilter.statusLabel(status).isNotBlank())
        }
    }
}
