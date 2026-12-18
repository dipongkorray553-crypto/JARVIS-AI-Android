package com.jarvisai.assistant.domain.skills

/**
 * Validated metadata and instructions of one Skill. Instructions are
 * untrusted guidance text: they are never compiled or executed.
 */
data class SkillManifest(
    val name: String,
    val description: String,
    val version: SkillVersion,
    val author: String,
    val license: String,
    val source: String,
    val permissions: List<SkillPermission> = emptyList(),
    val tools: List<SkillTool> = emptyList(),
    val dependencies: List<String> = emptyList(),
    val minAppVersion: String? = null,
    val instructions: String = "",
    val references: List<String> = emptyList(),
    val assets: List<String> = emptyList(),
    val scripts: List<String> = emptyList()
) {
    /** Stable, filesystem-safe identifier derived from the name. */
    val id: String
        get() = name.lowercase().trim()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
}
