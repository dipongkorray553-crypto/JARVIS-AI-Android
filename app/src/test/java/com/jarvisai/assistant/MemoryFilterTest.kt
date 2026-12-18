package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.MemoryFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFilterTest {

    private val rows = listOf(
        MemoryFilter.Row("1", "Name", "Rahim", "manual", updatedAt = 100L, enabled = true),
        MemoryFilter.Row("2", "Location", "Dhaka", "conversation inference", updatedAt = 300L, enabled = true),
        MemoryFilter.Row("3", "Name", "Old name", "manual", updatedAt = 200L, enabled = false)
    )

    @Test
    fun emptyQueryReturnsEverythingNewestFirst() {
        val result = MemoryFilter.filter(rows, "  ")
        assertEquals(listOf("Dhaka", "Old name", "Rahim"), result.map { it.value })
    }

    @Test
    fun queryMatchesKeyOrValueCaseInsensitively() {
        // Newest first: "Old name" (updatedAt 200) before "Rahim" (100).
        assertEquals(listOf("Old name", "Rahim"), MemoryFilter.filter(rows, "name").map { it.value })
        assertEquals(listOf("Dhaka"), MemoryFilter.filter(rows, "dhaka").map { it.value })
        assertTrue(MemoryFilter.filter(rows, "nothing-matches").isEmpty())
    }

    @Test
    fun sourceFilterIsExact() {
        val manual = MemoryFilter.filter(rows, "", "manual")
        assertEquals(2, manual.size)
        val inferred = MemoryFilter.filter(rows, "", "conversation inference")
        assertEquals(listOf("Dhaka"), inferred.map { it.value })
    }

    @Test
    fun queryAndSourceCombine() {
        val result = MemoryFilter.filter(rows, "rahim", "manual")
        assertEquals(1, result.size)
        assertEquals("Rahim", result.first().value)
    }

    @Test
    fun sourcesAreDistinctAndSortedWithManualDefault() {
        val withBlank = rows + MemoryFilter.Row("4", "X", "Y", "", updatedAt = 1L, enabled = true)
        assertEquals(listOf("conversation inference", "manual"), MemoryFilter.sources(withBlank))
    }

    @Test
    fun duplicateKeyDetectionIgnoresCaseAndBlanks() {
        assertTrue(MemoryFilter.isDuplicateKey(rows, "name"))
        assertTrue(MemoryFilter.isDuplicateKey(rows, " NAME "))
        assertFalse(MemoryFilter.isDuplicateKey(rows, "Profession"))
        assertFalse(MemoryFilter.isDuplicateKey(rows, "   "))
    }
}
