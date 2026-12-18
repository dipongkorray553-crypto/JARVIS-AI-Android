package com.jarvisai.assistant.domain.skills

/** Outcome of importing or updating a Skill from a source repository. */
sealed interface SkillImportResult {
    data class Success(
        val manifest: SkillManifest,
        val sourceCommit: String,
        val installedPath: String,
        val manifestSha256: String,
        val totalBytes: Long
    ) : SkillImportResult

    /** Manifest found but invalid (schema, license, tools, paths…). */
    data class Invalid(val errors: List<String>) : SkillImportResult

    /** Network/storage failure or a rejected source. */
    data class Failure(val reason: String, val detail: String = "") : SkillImportResult
}
