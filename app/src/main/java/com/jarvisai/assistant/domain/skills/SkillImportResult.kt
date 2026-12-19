package com.jarvisai.assistant.domain.skills

/** Outcome of importing or updating a Skill from a source repository. */
sealed interface SkillImportResult {
    data class Success(
        val manifest: SkillManifest,
        val sourceCommit: String,
        val installedPath: String,
        val manifestSha256: String,
        val totalBytes: Long,
        val sourceUrl: String = "",
        val declaredLicense: String = "",
        /**
         * Always false: a license is only checked against the allowlist.
         * It is declared metadata, not an independently verified fact.
         */
        val licenseVerified: Boolean = false
    ) : SkillImportResult

    /**
     * A Skill with the same id is already installed. Nothing was overwritten.
     * [identicalContent] means the incoming manifest hash equals the installed
     * one (same version); otherwise the caller may offer an explicit update.
     */
    data class Duplicate(
        val skillId: String,
        val installedManifestSha256: String,
        val incomingManifestSha256: String,
        val identicalContent: Boolean,
        val canUpdate: Boolean = true
    ) : SkillImportResult

    /** Manifest found but invalid (schema, license, tools, paths…). */
    data class Invalid(val errors: List<String>) : SkillImportResult

    /** Network/storage failure or a rejected source. */
    data class Failure(val reason: String, val detail: String = "") : SkillImportResult
}
