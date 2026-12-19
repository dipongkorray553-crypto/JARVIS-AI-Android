package com.jarvisai.assistant.domain.skills

import java.io.File

/**
 * Loads an installed Skill's SKILL.md from local storage and validates it.
 * Loading is fully offline; no network call is ever made here.
 */
class SkillLoader(
    private val skillsRoot: File,
    private val parseManifest: (String) -> Result<SkillManifest>
) {
    fun skillDir(skillId: String): File = File(skillsRoot, skillId)

    fun isInstalled(skillId: String): Boolean =
        File(skillDir(skillId), MANIFEST_NAME).isFile

    fun installedSkillIds(): List<String> =
        (skillsRoot.listFiles() ?: emptyArray())
            .filter { it.isDirectory && File(it, MANIFEST_NAME).isFile }
            .map { it.name }
            .sorted()

    /** Reads and validates one Skill. Returns a descriptive failure otherwise. */
    fun load(skillId: String): Result<SkillManifest> {
        if (SkillValidator.pathProblem(skillId) != null) {
            return Result.failure(IllegalArgumentException("Invalid skill id: $skillId"))
        }
        val manifestFile = File(skillDir(skillId), MANIFEST_NAME)
        if (!manifestFile.isFile) {
            return Result.failure(IllegalStateException("SKILL.md is missing for '$skillId'"))
        }
        if (manifestFile.length() > SkillValidator.limits.maxManifestBytes) {
            return Result.failure(IllegalStateException("SKILL.md is too large for '$skillId'"))
        }
        val text = runCatching { manifestFile.readText() }.getOrElse { error ->
            return Result.failure(IllegalStateException("Could not read SKILL.md for '$skillId': ${error.message}"))
        }
        return parseManifest(text).fold(
            onSuccess = { manifest ->
                val errors = SkillValidator.validateManifest(manifest)
                if (errors.isEmpty()) {
                    Result.success(manifest)
                } else {
                    Result.failure(IllegalArgumentException(errors.joinToString("; ")))
                }
            },
            onFailure = { error -> Result.failure(error) }
        )
    }

    companion object {
        const val MANIFEST_NAME = "SKILL.md"
    }
}
