package com.jarvisai.assistant

import com.jarvisai.assistant.data.skills.SkillManifestParser
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillManifestParserTest {

    private fun validMd(
        name: String = "demo-skill",
        license: String = "Apache-2.0",
        permissions: String = "[launch_apps, device_settings]",
        tools: String = "[open_youtube, flashlight]"
    ): String = """
        ---
        name: $name
        description: A demo skill used by tests
        version: 1.2.0
        author: Test Author
        license: $license
        source: https://github.com/example/demo
        permissions: $permissions
        tools: $tools
        dependencies: [other-skill]
        minAppVersion: 2.0.0
        ---

        # Demo

        Follow these steps.
    """.trimIndent()

    @Test
    fun parsesValidManifest() {
        val manifest = SkillManifestParser.parseManifest(validMd()).getOrThrow()
        assertEquals("demo-skill", manifest.name)
        assertEquals("demo-skill", manifest.id)
        assertEquals(1, manifest.version.major)
        assertEquals(2, manifest.version.minor)
        assertTrue(manifest.permissions.contains(SkillPermission.LAUNCH_APPS))
        assertTrue(manifest.tools.contains(SkillTool.OPEN_YOUTUBE))
        assertEquals(listOf("other-skill"), manifest.dependencies)
        assertEquals("2.0.0", manifest.minAppVersion)
        assertTrue(manifest.instructions.contains("Follow these steps."))
    }

    @Test
    fun rejectsMissingFrontmatter() {
        assertTrue(SkillManifestParser.parseManifest("just plain text").isFailure)
    }

    @Test
    fun rejectsUnclosedFrontmatter() {
        assertTrue(SkillManifestParser.parseManifest("---\nname: x\n").isFailure)
    }

    @Test
    fun rejectsUnknownPermission() {
        val result = SkillManifestParser.parseManifest(validMd(permissions = "[launch_apps, root_shell]"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("unknown permission"))
    }

    @Test
    fun rejectsUnknownTool() {
        val result = SkillManifestParser.parseManifest(validMd(tools = "[format_disk]"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("unknown tool"))
    }

    @Test
    fun rejectsToolWithoutItsPermission() {
        val result = SkillManifestParser.parseManifest(
            validMd(permissions = "[device_settings]", tools = "[open_youtube]")
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("requires permission"))
    }

    @Test
    fun rejectsDisallowedLicense() {
        val result = SkillManifestParser.parseManifest(validMd(license = "WTFPL"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("license"))
    }

    @Test
    fun supportsDashListsAndQuotedValues() {
        val markdown = """
            ---
            name: demo-skill
            description: "Quoted: description here"
            version: 1.0
            author: Someone
            license: MIT
            source: https://example.com/skill
            permissions:
              - launch_apps
            tools:
              - open_youtube
            ---
            Body here.
        """.trimIndent()
        val manifest = SkillManifestParser.parseManifest(markdown).getOrThrow()
        assertTrue(manifest.description.contains(":"))
        assertEquals(0, manifest.version.patch)
        assertEquals(listOf(SkillTool.OPEN_YOUTUBE), manifest.tools)
        assertEquals("Body here.", manifest.instructions)
    }
}
