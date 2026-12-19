package com.jarvisai.assistant.domain.skills

/** One file of a Skill package, as measured before installation. */
data class SkillFileEntry(
    val relativePath: String,
    val sizeBytes: Long
)

/** Hard limits applied to every import. */
data class SkillLimits(
    val maxManifestBytes: Long = 256L * 1024,
    val maxPackageBytes: Long = 10L * 1024 * 1024,
    val maxFiles: Int = 200
)

/**
 * Validates Skill metadata and packages. A Skill is untrusted input: it must
 * pass every rule here before anything is written to disk.
 */
object SkillValidator {

    val limits = SkillLimits()

    private val namePattern = Regex("^[a-z0-9][a-z0-9-]{1,63}$")
    private val idPattern = Regex("^[a-z0-9][a-z0-9-]{1,63}$")
    private val allowedLicenses = setOf(
        "apache-2.0", "mit", "bsd-2-clause", "bsd-3-clause", "gpl-2.0", "gpl-3.0",
        "lgpl-2.1", "lgpl-3.0", "mpl-2.0", "cc-by-4.0", "cc-by-sa-4.0", "cc0-1.0",
        "unlicense", "proprietary"
    )

    /**
     * Returns null when [relativePath] is safe, otherwise the rejection reason.
     * Blocks absolute paths, traversal, Windows separators, control characters
     * and empty segments.
     */
    fun pathProblem(relativePath: String): String? {
        val path = relativePath.trim()
        if (path.isEmpty()) return "Empty path"
        if (path.startsWith("/") || path.startsWith("\\")) return "Absolute path rejected: $path"
        if (path.contains('\\')) return "Backslash path rejected: $path"
        if (path.length > 240) return "Path too long: $path"
        if (path.any { it.code < 0x20 }) return "Control character in path: $path"
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
            return "Path traversal rejected: $path"
        }
        if (Regex("^[A-Za-z]:").containsMatchIn(path)) return "Drive path rejected: $path"
        return null
    }

    /** Metadata rules. Returns every problem, not just the first. */
    fun validateManifest(manifest: SkillManifest): List<String> {
        val errors = mutableListOf<String>()
        if (!namePattern.matches(manifest.id)) {
            errors += "name must be 2-64 chars of lowercase letters, digits or '-': '${manifest.name}'"
        }
        if (manifest.description.trim().length !in 8..500) {
            errors += "description must be 8-500 characters"
        }
        if (manifest.author.isBlank()) errors += "author is required"
        if (manifest.license.isBlank()) {
            errors += "license is required"
        } else if (manifest.license.lowercase() !in allowedLicenses) {
            errors += "license '${manifest.license}' is not in the allowed list"
        }
        val source = manifest.source.trim()
        if (!(source.startsWith("https://") || source.startsWith("local://"))) {
            errors += "source must be an https URL or local:// draft"
        }
        if (manifest.permissions.distinct().size != manifest.permissions.size) {
            errors += "duplicate permissions"
        }
        if (manifest.tools.distinct().size != manifest.tools.size) {
            errors += "duplicate tools"
        }
        manifest.tools.forEach { tool ->
            if (tool.permission !in manifest.permissions) {
                errors += "tool '${tool.id}' requires permission '${tool.permission.id}' which is not declared"
            }
        }
        manifest.dependencies.forEach { dependency ->
            if (!idPattern.matches(dependency)) errors += "invalid dependency id: '$dependency'"
            if (dependency == manifest.id) errors += "a Skill cannot depend on itself"
        }
        manifest.minAppVersion?.let { version ->
            if (SkillVersion.parse(version) == null) errors += "minAppVersion must be a version like 2.0.0"
        }
        if (manifest.instructions.isBlank()) errors += "instructions are required"
        if (manifest.instructions.length > 100_000) errors += "instructions exceed 100000 characters"
        return errors
    }

    /** Size/count/path rules for the whole package. */
    fun validatePackage(files: List<SkillFileEntry>, skillLimits: SkillLimits = limits): List<String> {
        val errors = mutableListOf<String>()
        if (files.isEmpty()) return listOf("Package is empty")
        if (files.size > skillLimits.maxFiles) {
            errors += "Too many files: ${files.size} > ${skillLimits.maxFiles}"
        }
        files.forEach { entry ->
            pathProblem(entry.relativePath)?.let { errors += it }
            if (entry.sizeBytes < 0) errors += "Negative size: ${entry.relativePath}"
        }
        val total = files.sumOf { it.sizeBytes }
        if (total > skillLimits.maxPackageBytes) {
            errors += "Package too large: $total > ${skillLimits.maxPackageBytes} bytes"
        }
        val manifest = files.firstOrNull { it.relativePath == "SKILL.md" }
            ?: return errors + "SKILL.md is missing at the package root"
        if (manifest.sizeBytes > skillLimits.maxManifestBytes) {
            errors += "SKILL.md too large: ${manifest.sizeBytes} > ${skillLimits.maxManifestBytes} bytes"
        }
        if (files.distinctBy { it.relativePath }.size != files.size) {
            errors += "Duplicate file paths in package"
        }
        return errors
    }
}
