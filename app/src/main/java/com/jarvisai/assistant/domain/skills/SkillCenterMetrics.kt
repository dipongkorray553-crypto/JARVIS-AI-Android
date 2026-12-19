package com.jarvisai.assistant.domain.skills

/** Minimal audit view used by the Center (no private user content). */
data class SkillExecutionRecord(
    val skillId: String,
    val outcome: String,
    val createdAt: Long
)

data class SkillActivityCounts(
    val success: Int = 0,
    val failed: Int = 0,
    val denied: Int = 0,
    val confirmationRequired: Int = 0,
    val cancelled: Int = 0,
    val unsupported: Int = 0
) {
    val total: Int get() = success + failed + denied + confirmationRequired + cancelled + unsupported
}

/**
 * Dashboard numbers computed only from real installed Skills and real audit
 * records - there are no demo values anywhere.
 */
data class SkillCenterMetrics(
    val totalInstalled: Int,
    val enabled: Int,
    val disabled: Int,
    val availableActions: Int,
    val declaredPermissions: Int,
    /** Licenses are declared metadata; none is independently verified. */
    val unverifiedLicenses: Int,
    val recentlyUpdated: List<String>,
    val activity: SkillActivityCounts
) {
    companion object {
        private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

        fun from(
            skills: List<InstalledSkill>,
            executions: List<SkillExecutionRecord>,
            nowMillis: Long
        ): SkillCenterMetrics {
            val enabledSkills = skills.filter { it.enabled }
            val permissions = skills.flatMap { it.manifest.permissions }.map { it.id }.distinct()
            val actions = enabledSkills.flatMap { it.manifest.tools }.map { it.id }.distinct()
            val recent = skills
                .filter { nowMillis - it.updatedAt in 0..RECENT_WINDOW_MS }
                .sortedByDescending { it.updatedAt }
                .map { it.id }
            return SkillCenterMetrics(
                totalInstalled = skills.size,
                enabled = enabledSkills.size,
                disabled = skills.size - enabledSkills.size,
                availableActions = actions.size,
                declaredPermissions = permissions.size,
                // Every Skill license is declared-only by policy.
                unverifiedLicenses = skills.size,
                recentlyUpdated = recent,
                activity = activityOf(executions)
            )
        }

        fun activityOf(executions: List<SkillExecutionRecord>): SkillActivityCounts {
            var success = 0
            var failed = 0
            var denied = 0
            var confirmationRequired = 0
            var cancelled = 0
            var unsupported = 0
            executions.forEach { record ->
                val outcome = record.outcome.lowercase()
                when {
                    outcome.startsWith("success") || outcome.startsWith("update_success") ||
                        outcome == "uninstalled" || outcome == "update_noop" -> success++
                    outcome.startsWith("failed") || outcome.startsWith("update_failed") ||
                        outcome.endsWith("_failed") || outcome == "update_invalid" ||
                        outcome == "update_rejected" || outcome == "update_conflict" -> failed++
                    outcome == "denied" -> denied++
                    outcome == "confirmation_required" -> confirmationRequired++
                    outcome == "cancelled" -> cancelled++
                    outcome == "unsupported" -> unsupported++
                }
            }
            return SkillActivityCounts(success, failed, denied, confirmationRequired, cancelled, unsupported)
        }
    }
}
