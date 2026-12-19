package com.jarvisai.assistant.domain.skills

import kotlinx.coroutines.flow.Flow

/** An installed Skill as the app knows it. */
data class InstalledSkill(
    val id: String,
    val manifest: SkillManifest,
    val sourceCommit: String,
    val installPath: String,
    val manifestSha256: String,
    val enabled: Boolean,
    val installedAt: Long,
    val updatedAt: Long
)

/**
 * Registry contract. The Room implementation is the only writer of install
 * state; UI and adapters read through this interface.
 */
interface SkillRegistry {
    fun observeAll(): Flow<List<InstalledSkill>>
    suspend fun get(id: String): InstalledSkill?
    suspend fun recordInstall(
        manifest: SkillManifest,
        sourceCommit: String,
        installPath: String,
        manifestSha256: String
    ): Long
    suspend fun setEnabled(id: String, enabled: Boolean)
    suspend fun recordUpdate(
        id: String,
        manifest: SkillManifest,
        sourceCommit: String,
        installPath: String,
        manifestSha256: String
    )
    suspend fun uninstall(id: String)
    /** Audit trail: import/update/execution outcomes. */
    suspend fun recordExecution(skillId: String, outcome: String, detail: String)
}
