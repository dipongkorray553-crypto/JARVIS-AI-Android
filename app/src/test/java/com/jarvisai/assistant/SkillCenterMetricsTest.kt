package com.jarvisai.assistant

import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillCenterMetrics
import com.jarvisai.assistant.domain.skills.SkillExecutionRecord
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import org.junit.Assert.assertEquals
import org.junit.Test

class SkillCenterMetricsTest {

    private fun installed(
        id: String,
        enabled: Boolean = true,
        updatedAt: Long = 0L,
        tools: List<SkillTool> = listOf(SkillTool.OPEN_YOUTUBE)
    ): InstalledSkill = InstalledSkill(
        id = id,
        manifest = SkillManifest(
            name = id,
            description = "A test skill",
            version = SkillVersion(1, 0, 0),
            author = "Author",
            license = "Apache-2.0",
            source = "https://github.com/example/demo",
            permissions = tools.map { it.permission }.distinct(),
            tools = tools,
            instructions = "Do the thing."
        ),
        sourceCommit = "abc123",
        installPath = "/tmp/$id",
        manifestSha256 = "hash",
        enabled = enabled,
        installedAt = 1L,
        updatedAt = updatedAt
    )

    @Test
    fun emptyStateIsAllZero() {
        val metrics = SkillCenterMetrics.from(emptyList(), emptyList(), nowMillis = 1_000L)
        assertEquals(0, metrics.totalInstalled)
        assertEquals(0, metrics.enabled)
        assertEquals(0, metrics.availableActions)
        assertEquals(0, metrics.activity.total)
    }

    @Test
    fun countsComeFromRealSkills() {
        val skills = listOf(
            installed("a"),
            installed("b", enabled = false),
            installed("c", tools = listOf(SkillTool.OPEN_YOUTUBE, SkillTool.FLASHLIGHT))
        )
        val metrics = SkillCenterMetrics.from(skills, emptyList(), nowMillis = 1_000L)
        assertEquals(3, metrics.totalInstalled)
        assertEquals(2, metrics.enabled)
        assertEquals(1, metrics.disabled)
        // enabled skills: a (youtube), c (youtube+flashlight) -> 2 distinct actions
        assertEquals(2, metrics.availableActions)
        // permissions: launch_apps (youtube) + device_settings (flashlight)
        assertEquals(2, metrics.declaredPermissions)
        // Declared-only licenses for every skill.
        assertEquals(3, metrics.unverifiedLicenses)
    }

    @Test
    fun recentlyUpdatedUsesARealTimeWindow() {
        val now = 10_000_000_000L
        val week = 7L * 24 * 60 * 60 * 1000
        val skills = listOf(
            installed("fresh", updatedAt = now - 1000),
            installed("week-old", updatedAt = now - week + 1),
            installed("stale", updatedAt = now - week - 1)
        )
        val metrics = SkillCenterMetrics.from(skills, emptyList(), nowMillis = now)
        assertEquals(listOf("fresh", "week-old"), metrics.recentlyUpdated)
    }

    @Test
    fun activityClassifiesRealAuditOutcomes() {
        val executions = listOf(
            SkillExecutionRecord("s", "success", 1),
            SkillExecutionRecord("s", "update_success", 2),
            SkillExecutionRecord("s", "failed", 3),
            SkillExecutionRecord("s", "uninstall_failed", 4),
            SkillExecutionRecord("s", "denied", 5),
            SkillExecutionRecord("s", "confirmation_required", 6),
            SkillExecutionRecord("s", "cancelled", 7),
            SkillExecutionRecord("s", "unsupported", 8),
            SkillExecutionRecord("s", "uninstalled", 9),
            SkillExecutionRecord("s", "something-unrelated", 10)
        )
        val activity = SkillCenterMetrics.activityOf(executions)
        assertEquals(3, activity.success) // success, update_success, uninstalled
        assertEquals(2, activity.failed)  // failed, uninstall_failed
        assertEquals(1, activity.denied)
        assertEquals(1, activity.confirmationRequired)
        assertEquals(1, activity.cancelled)
        assertEquals(1, activity.unsupported)
        assertEquals(9, activity.total) // unrelated outcome ignored
    }
}
