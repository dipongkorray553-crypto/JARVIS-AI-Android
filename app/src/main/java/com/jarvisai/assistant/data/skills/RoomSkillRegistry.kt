package com.jarvisai.assistant.data.skills

import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.database.SkillEntity
import com.jarvisai.assistant.database.SkillExecutionEntity
import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillRegistry
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed registry. It stores install metadata; the SKILL.md itself stays
 * on disk (single source of truth for instructions).
 */
class RoomSkillRegistry(
    private val dao: SkillDao,
    private val parseManifest: (String) -> Result<SkillManifest>,
    private val fileStore: SkillFileStore? = null
) : SkillRegistry {

    override fun observeAll(): Flow<List<InstalledSkill>> =
        dao.observeAll().map { rows -> rows.mapNotNull(::toInstalled) }

    override suspend fun get(id: String): InstalledSkill? =
        dao.getById(id)?.let(::toInstalled)

    override suspend fun recordInstall(
        manifest: SkillManifest,
        sourceCommit: String,
        installPath: String,
        manifestSha256: String
    ): Long {
        dao.upsert(toEntity(manifest, sourceCommit, installPath, manifestSha256))
        return 1L
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) {
        dao.setEnabled(id, enabled, System.currentTimeMillis())
    }

    override suspend fun recordUpdate(
        id: String,
        manifest: SkillManifest,
        sourceCommit: String,
        installPath: String,
        manifestSha256: String
    ) {
        val existing = dao.getById(id)
        val entity = toEntity(manifest, sourceCommit, installPath, manifestSha256)
            .copy(
                enabled = existing?.enabled ?: true,
                installedAt = existing?.installedAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        dao.upsert(entity)
    }

    override suspend fun uninstall(id: String) {
        // Execution history is kept for the audit trail.
        dao.delete(id)
    }

    /**
     * Coordinated uninstall: files are quarantined first, then the registry row
     * is removed. If the database delete fails, the files are restored so no
     * partial state is left behind. Audit records are preserved.
     */
    suspend fun uninstallCompletely(id: String): Result<Unit> {
        val existing = dao.getById(id)
            ?: return Result.failure(IllegalStateException("Skill '$id' is not installed"))
        val quarantine = fileStore?.quarantine(id)
        return try {
            dao.delete(id)
            quarantine?.let { fileStore?.purgeQuarantined(it) }
            dao.insertExecution(
                SkillExecutionEntity(
                    skillId = id,
                    outcome = "uninstalled",
                    detail = "files ${if (quarantine == null) "absent" else "removed"}"
                )
            )
            Result.success(Unit)
        } catch (err: Exception) {
            // Restore the files so the installed Skill stays consistent.
            if (quarantine != null) fileStore?.restoreQuarantined(quarantine, id)
            runCatching {
                dao.insertExecution(
                    SkillExecutionEntity(
                        skillId = id,
                        outcome = "uninstall_failed",
                        detail = (err.message ?: err.javaClass.simpleName).take(200)
                    )
                )
            }
            Result.failure(err)
        }
    }

    override suspend fun recordExecution(skillId: String, outcome: String, detail: String) {
        dao.insertExecution(
            SkillExecutionEntity(
                skillId = skillId,
                outcome = outcome.take(40),
                detail = detail.take(500)
            )
        )
    }

    private fun toEntity(
        manifest: SkillManifest,
        sourceCommit: String,
        installPath: String,
        manifestSha256: String
    ): SkillEntity = SkillEntity(
        id = manifest.id,
        name = manifest.name,
        description = manifest.description.take(500),
        version = manifest.version.toString(),
        author = manifest.author.take(120),
        license = manifest.license.take(60),
        sourceUrl = manifest.source.take(300),
        sourceCommit = sourceCommit.take(64),
        permissions = manifest.permissions.joinToString(",") { it.id },
        tools = manifest.tools.joinToString(",") { it.id },
        dependencies = manifest.dependencies.joinToString(","),
        minAppVersion = manifest.minAppVersion,
        installPath = installPath,
        manifestSha256 = manifestSha256
    )

    /** Rebuilds the manifest from the stored SKILL.md; skipped when unreadable. */
    private fun toInstalled(entity: SkillEntity): InstalledSkill? {
        val manifest = parseManifest(entity.instructions())
            .getOrElse {
                SkillManifest(
                    name = entity.name,
                    description = entity.description,
                    version = SkillVersion.parse(entity.version) ?: SkillVersion(0, 0, 0),
                    author = entity.author,
                    license = entity.license,
                    source = entity.sourceUrl,
                    permissions = entity.permissions.split(',').mapNotNull { SkillPermission.fromId(it) },
                    tools = entity.tools.split(',').mapNotNull { SkillTool.fromId(it) },
                    dependencies = entity.dependencies.split(',').filter { it.isNotBlank() },
                    minAppVersion = entity.minAppVersion
                )
            }
        return InstalledSkill(
            id = entity.id,
            manifest = manifest,
            sourceCommit = entity.sourceCommit,
            installPath = entity.installPath,
            manifestSha256 = entity.manifestSha256,
            enabled = entity.enabled,
            installedAt = entity.installedAt,
            updatedAt = entity.updatedAt
        )
    }
}

/** Reads SKILL.md from the stored install path. */
private fun SkillEntity.instructions(): String {
    val file = java.io.File(installPath, "SKILL.md")
    return if (file.isFile) runCatching { file.readText() }.getOrDefault("") else ""
}
