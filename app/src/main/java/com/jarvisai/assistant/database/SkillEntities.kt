package com.jarvisai.assistant.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Installed Skill metadata. The SKILL.md instructions stay on disk; this row
 * records provenance (pinned commit, manifest hash) and user state.
 */
@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val version: String,
    val author: String,
    val license: String,
    val sourceUrl: String,
    val sourceCommit: String,
    val permissions: String,
    val tools: String,
    val dependencies: String,
    val minAppVersion: String? = null,
    val installPath: String,
    val manifestSha256: String,
    val enabled: Boolean = true,
    val installedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Audit trail for import/update/rollback/execution outcomes. Deliberately has
 * no foreign key: history must survive uninstalling a Skill.
 */
@Entity(tableName = "skill_executions", indices = [Index("skillId")])
data class SkillExecutionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val skillId: String,
    val outcome: String,
    val detail: String,
    val createdAt: Long = System.currentTimeMillis()
)
