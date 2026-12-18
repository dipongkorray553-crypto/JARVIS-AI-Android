package com.jarvisai.assistant.data.skills

import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillValidator
import com.jarvisai.assistant.domain.skills.SkillVersion

/**
 * Parses the portable SKILL.md format: a `---` delimited frontmatter block
 * followed by Markdown instructions.
 *
 * Only a deliberately small YAML subset is supported (scalars, inline lists and
 * dash lists) so no YAML library or its parser surface is added to the app.
 */
object SkillManifestParser {

    data class ParsedDocument(
        val metadata: Map<String, List<String>>,
        val instructions: String
    )

    fun parseDocument(markdown: String): Result<ParsedDocument> {
        val text = markdown.replace("\r\n", "\n")
        if (!text.startsWith("---")) {
            return Result.failure(IllegalArgumentException("SKILL.md must start with '---' frontmatter"))
        }
        val lines = text.split('\n')
        val closing = lines.drop(1).indexOfFirst { it.trim() == "---" }
        if (closing < 0) {
            return Result.failure(IllegalArgumentException("SKILL.md frontmatter is not closed with '---'"))
        }
        val metadata = LinkedHashMap<String, MutableList<String>>()
        var currentKey: String? = null
        lines.subList(1, closing + 1).forEach { rawLine ->
            val line = rawLine.trimEnd()
            if (line.isBlank() || line.trimStart().startsWith("#")) return@forEach
            val trimmed = line.trimStart()
            if (trimmed.startsWith("- ") && currentKey != null) {
                metadata.getValue(currentKey!!).add(unquote(trimmed.removePrefix("- ").trim()))
                return@forEach
            }
            val colon = trimmed.indexOf(':')
            if (colon <= 0) return@forEach
            val key = trimmed.substring(0, colon).trim().lowercase()
            val rawValue = trimmed.substring(colon + 1).trim()
            currentKey = key
            val values = metadata.getOrPut(key) { mutableListOf() }
            when {
                rawValue.startsWith("[") && rawValue.endsWith("]") -> {
                    rawValue.substring(1, rawValue.length - 1)
                        .split(',')
                        .map { unquote(it.trim()) }
                        .filter { it.isNotEmpty() }
                        .forEach { values.add(it) }
                }
                rawValue.isNotEmpty() -> values.add(unquote(rawValue))
                else -> Unit // dash list follows
            }
        }
        val instructions = lines.drop(closing + 2).joinToString("\n").trim()
        return Result.success(ParsedDocument(metadata, instructions))
    }

    fun parseManifest(markdown: String): Result<SkillManifest> =
        parseDocument(markdown).fold(
            onSuccess = { document -> toManifest(document) },
            onFailure = { error -> Result.failure(error) }
        )

    private fun toManifest(document: ParsedDocument): Result<SkillManifest> {
        val meta = document.metadata
        val errors = mutableListOf<String>()

        fun single(key: String): String = meta[key]?.firstOrNull()?.trim().orEmpty()

        val name = single("name")
        val description = single("description")
        val version = SkillVersion.parse(single("version"))
        if (version == null) errors += "version is missing or invalid (expected e.g. 1.0.0)"
        val author = single("author")
        val license = single("license")
        val source = single("source")

        val permissions = mutableListOf<SkillPermission>()
        meta["permissions"].orEmpty().forEach { id ->
            val permission = SkillPermission.fromId(id)
            if (permission == null) errors += "unknown permission: '$id'"
            else permissions += permission
        }
        val tools = mutableListOf<SkillTool>()
        meta["tools"].orEmpty().forEach { id ->
            val tool = SkillTool.fromId(id)
            if (tool == null) errors += "unknown tool: '$id'"
            else tools += tool
        }
        val dependencies = meta["dependencies"].orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        // Frontmatter keys are normalized to lowercase while parsing.
        val minAppVersion = single("minappversion").ifBlank { null }

        if (errors.isNotEmpty()) return Result.failure(IllegalArgumentException(errors.joinToString("; ")))

        val manifest = SkillManifest(
            name = name,
            description = description,
            version = version ?: SkillVersion(0, 0, 0),
            author = author,
            license = license,
            source = source,
            permissions = permissions,
            tools = tools,
            dependencies = dependencies,
            minAppVersion = minAppVersion,
            instructions = document.instructions
        )
        val validation = SkillValidator.validateManifest(manifest)
        return if (validation.isEmpty()) {
            Result.success(manifest)
        } else {
            Result.failure(IllegalArgumentException(validation.joinToString("; ")))
        }
    }

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.length >= 2 && ((trimmed.startsWith('"') && trimmed.endsWith('"')) ||
                (trimmed.startsWith('\'') && trimmed.endsWith('\''))) -> trimmed.substring(1, trimmed.length - 1)
            else -> trimmed
        }
    }
}
