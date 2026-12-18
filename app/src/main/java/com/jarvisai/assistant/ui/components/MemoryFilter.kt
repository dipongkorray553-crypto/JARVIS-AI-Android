package com.jarvisai.assistant.ui.components

/**
 * Pure search/filter logic for the Memory Center. Kept out of the screen so
 * every rule is unit-testable without Android.
 */
object MemoryFilter {

    /** Screen-level view of one persistent memory fact. */
    data class Row(
        val id: String,
        val key: String,
        val value: String,
        val source: String,
        val updatedAt: Long,
        val enabled: Boolean
    )

    /**
     * Case-insensitive match on key or value, optional exact source filter,
     * newest first. Empty query returns everything for the chosen source.
     */
    fun filter(rows: List<Row>, query: String, source: String? = null): List<Row> {
        val needle = query.trim().lowercase()
        return rows
            .filter { row ->
                (source == null || row.source.equals(source, ignoreCase = true)) &&
                    (needle.isEmpty() ||
                        row.key.lowercase().contains(needle) ||
                        row.value.lowercase().contains(needle))
            }
            .sortedByDescending { it.updatedAt }
    }

    /** Distinct sources for the filter chips (blank source shown as "manual"). */
    fun sources(rows: List<Row>): List<String> =
        rows.map { it.source.ifBlank { "manual" } }.distinct().sorted()

    /** Warns before storing a fact whose key already exists (would be an update). */
    fun isDuplicateKey(rows: List<Row>, key: String): Boolean {
        val candidate = key.trim()
        return candidate.isNotEmpty() && rows.any { it.key.equals(candidate, ignoreCase = true) }
    }
}
