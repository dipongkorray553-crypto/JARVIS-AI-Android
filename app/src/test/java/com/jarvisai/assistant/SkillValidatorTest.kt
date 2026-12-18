package com.jarvisai.assistant

import com.jarvisai.assistant.domain.skills.SkillFileEntry
import com.jarvisai.assistant.domain.skills.SkillLimits
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillValidator
import com.jarvisai.assistant.domain.skills.SkillVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillValidatorTest {

    private fun manifest(
        name: String = "demo-skill",
        description: String = "A useful demo skill",
        author: String = "Author",
        license: String = "Apache-2.0",
        source: String = "https://github.com/example/demo",
        permissions: List<SkillPermission> = listOf(SkillPermission.LAUNCH_APPS),
        tools: List<SkillTool> = listOf(SkillTool.OPEN_YOUTUBE),
        dependencies: List<String> = emptyList(),
        minAppVersion: String? = null,
        instructions: String = "Do the thing."
    ) = SkillManifest(
        name = name,
        description = description,
        version = SkillVersion(1, 0, 0),
        author = author,
        license = license,
        source = source,
        permissions = permissions,
        tools = tools,
        dependencies = dependencies,
        minAppVersion = minAppVersion,
        instructions = instructions
    )

    @Test
    fun pathValidationBlocksTraversalAndAbsolutePaths() {
        assertNull(SkillValidator.pathProblem("references/doc.md"))
        assertNull(SkillValidator.pathProblem("SKILL.md"))
        listOf("/etc/passwd", "../secret", "a/../b", "a\\b", "C:/x", "", "a//b").forEach { bad ->
            assertNotNull("expected rejection: '$bad'", SkillValidator.pathProblem(bad))
        }
    }

    @Test
    fun validManifestHasNoErrors() {
        assertEquals(emptyList<String>(), SkillValidator.validateManifest(manifest()))
    }

    @Test
    fun manifestErrorsAreAllReported() {
        val errors = SkillValidator.validateManifest(
            manifest(
                name = "x",
                description = "short",
                author = "",
                license = "WTFPL",
                source = "ftp://example.com",
                permissions = emptyList(),
                tools = listOf(SkillTool.OPEN_YOUTUBE),
                dependencies = listOf("x"),
                minAppVersion = "banana",
                instructions = ""
            )
        )
        assertTrue(errors.size >= 6)
        assertTrue(errors.any { it.contains("name") })
        assertTrue(errors.any { it.contains("description") })
        assertTrue(errors.any { it.contains("author") })
        assertTrue(errors.any { it.contains("license") })
        assertTrue(errors.any { it.contains("source") })
        assertTrue(errors.any { it.contains("requires permission") })
        assertTrue(errors.any { it.contains("itself") })
        assertTrue(errors.any { it.contains("minAppVersion") })
        assertTrue(errors.any { it.contains("instructions") })
    }

    @Test
    fun packageValidationEnforcesCaps() {
        val limits = SkillLimits()
        val ok = listOf(
            SkillFileEntry("SKILL.md", 100),
            SkillFileEntry("references/a.md", 200)
        )
        assertEquals(emptyList<String>(), SkillValidator.validatePackage(ok, limits))

        assertTrue(SkillValidator.validatePackage(emptyList(), limits).isNotEmpty())
        assertTrue(
            SkillValidator.validatePackage(listOf(SkillFileEntry("references/a.md", 10)), limits)
                .any { it.contains("SKILL.md") }
        )
        val tooMany = (1..limits.maxFiles + 1).map { SkillFileEntry("references/f$it.md", 1) } +
            SkillFileEntry("SKILL.md", 10)
        assertTrue(SkillValidator.validatePackage(tooMany, limits).any { it.contains("Too many files") })
        val tooBig = listOf(
            SkillFileEntry("SKILL.md", 10),
            SkillFileEntry("assets/big.bin", limits.maxPackageBytes + 1)
        )
        assertTrue(SkillValidator.validatePackage(tooBig, limits).any { it.contains("too large") })
        val bigManifest = listOf(SkillFileEntry("SKILL.md", limits.maxManifestBytes + 1))
        assertTrue(SkillValidator.validatePackage(bigManifest, limits).any { it.contains("SKILL.md too large") })
        val duplicate = listOf(SkillFileEntry("SKILL.md", 10), SkillFileEntry("SKILL.md", 10))
        assertTrue(SkillValidator.validatePackage(duplicate, limits).any { it.contains("Duplicate") })
    }
}
