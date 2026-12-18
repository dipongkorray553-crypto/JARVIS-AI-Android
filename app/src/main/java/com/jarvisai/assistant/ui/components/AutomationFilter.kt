package com.jarvisai.assistant.ui.components

/**
 * Pure search/filter/summary logic for the Automation Activity Center.
 * It only classifies real audit records - nothing is synthesized.
 */
object AutomationFilter {

    enum class Status {
        SUCCESS,
        FAILED,
        AWAITING_CONFIRMATION
    }

    /** Screen-level view of one real audit record. */
    data class Row(
        val actionId: String,
        val label: String,
        val message: String,
        val success: Boolean,
        val pendingConfirmation: Boolean,
        val timestampMillis: Long
    )

    data class Summary(
        val success: Int,
        val failed: Int,
        val awaitingConfirmation: Int
    )

    /**
     * A record that is waiting for the user's confirmation is classified as
     * AWAITING_CONFIRMATION even when the dispatcher reported success=true,
     * because the sensitive action has not run yet.
     */
    fun statusOf(row: Row): Status = when {
        row.pendingConfirmation -> Status.AWAITING_CONFIRMATION
        row.success -> Status.SUCCESS
        else -> Status.FAILED
    }

    /** Case-insensitive match on label or message, optional exact status, newest first. */
    fun filter(rows: List<Row>, query: String, status: Status? = null): List<Row> {
        val needle = query.trim().lowercase()
        return rows
            .filter { row ->
                (status == null || statusOf(row) == status) &&
                    (needle.isEmpty() ||
                        row.label.lowercase().contains(needle) ||
                        row.message.lowercase().contains(needle))
            }
            .sortedByDescending { it.timestampMillis }
    }

    fun summarize(rows: List<Row>): Summary = Summary(
        success = rows.count { statusOf(it) == Status.SUCCESS },
        failed = rows.count { statusOf(it) == Status.FAILED },
        awaitingConfirmation = rows.count { statusOf(it) == Status.AWAITING_CONFIRMATION }
    )

    fun statusLabel(status: Status): String = when (status) {
        Status.SUCCESS -> "Success"
        Status.FAILED -> "Failed"
        Status.AWAITING_CONFIRMATION -> "Awaiting confirmation"
    }
}
