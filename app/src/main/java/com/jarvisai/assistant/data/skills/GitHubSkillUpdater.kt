package com.jarvisai.assistant.data.skills

import com.jarvisai.assistant.domain.skills.SkillImportResult
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillRegistry
import java.io.File

/**
 * Updates an installed Skill from its source repository and can roll back.
 *
 * The importer stages and installs atomically, so a failed update keeps the
 * previous files. The registry row is only rewritten after a successful
 * install; a rollback restores the snapshot and the previous metadata.
 */
class GitHubSkillUpdater(
    private val importer: GitHubSkillImporter,
    private val registry: SkillRegistry,
    private val fileStore: SkillFileStore,
    private val parseManifest: (String) -> Result<SkillManifest>
) {

    suspend fun update(skillId: String, repoUrl: String, skillPath: String = ""): SkillImportResult {
        val current = registry.get(skillId)
            ?: return SkillImportResult.Failure("Skill is not installed", skillId)
        // An update is the explicit authorization to replace the installed copy.
        val result = importer.import(repoUrl, skillPath, replaceExisting = true)
        return when (result) {
            is SkillImportResult.Success -> {
                if (result.manifest.id != skillId) {
                    registry.recordExecution(
                        skillId,
                        "update_rejected",
                        "Source manifest id '${result.manifest.id}' differs from '$skillId'"
                    )
                    return SkillImportResult.Failure(
                        "The source now declares a different Skill id",
                        result.manifest.id
                    )
                }
                if (result.sourceCommit == current.sourceCommit) {
                    registry.recordExecution(skillId, "update_noop", "Already at ${result.sourceCommit}")
                } else {
                    registry.recordUpdate(
                        id = skillId,
                        manifest = result.manifest,
                        sourceCommit = result.sourceCommit,
                        installPath = result.installedPath,
                        manifestSha256 = result.manifestSha256
                    )
                    registry.recordExecution(
                        skillId,
                        "update_success",
                        "${current.sourceCommit.ifBlank { "unknown" }} -> ${result.sourceCommit}"
                    )
                }
                result
            }
            is SkillImportResult.Duplicate -> {
                // Cannot happen with replaceExisting = true, but the contract
                // must stay exhaustive and honest if that ever changes.
                registry.recordExecution(skillId, "update_conflict", "Duplicate content for ${result.skillId}")
                result
            }
            is SkillImportResult.Invalid -> {
                registry.recordExecution(skillId, "update_invalid", result.errors.joinToString("; "))
                result
            }
            is SkillImportResult.Failure -> {
                registry.recordExecution(skillId, "update_failed", "${result.reason}: ${result.detail}".take(400))
                result
            }
        }
    }

    /** Restores the snapshot kept before the last install/update. */
    suspend fun rollback(skillId: String): Result<File> {
        val current = registry.get(skillId)
        val restored = fileStore.rollback(skillId)
        return restored.fold(
            onSuccess = { dir ->
                val manifest = parseManifest(File(dir, "SKILL.md").readText())
                manifest.fold(
                    onSuccess = { parsed ->
                        if (current != null) {
                            registry.recordUpdate(
                                id = skillId,
                                manifest = parsed,
                                sourceCommit = current.sourceCommit,
                                installPath = dir.absolutePath,
                                manifestSha256 = fileStore.sha256Of(File(dir, "SKILL.md"))
                            )
                        }
                        registry.recordExecution(skillId, "rollback_success", dir.absolutePath)
                        Result.success(dir)
                    },
                    onFailure = { error ->
                        registry.recordExecution(skillId, "rollback_invalid", error.message.orEmpty())
                        Result.failure(error)
                    }
                )
            },
            onFailure = { error ->
                registry.recordExecution(skillId, "rollback_failed", error.message.orEmpty())
                Result.failure(error)
            }
        )
    }
}
