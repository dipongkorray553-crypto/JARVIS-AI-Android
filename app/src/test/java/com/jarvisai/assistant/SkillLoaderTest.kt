package com.jarvisai.assistant

import com.jarvisai.assistant.data.skills.SkillManifestParser
import com.jarvisai.assistant.domain.skills.SkillLoader
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SkillLoaderTest {

    private lateinit var root: File
    private lateinit var loader: SkillLoader

    private val validMd = """
        ---
        name: demo-skill
        description: A useful demo skill
        version: 1.0.0
        author: Author
        license: Apache-2.0
        source: https://github.com/example/demo
        permissions: [launch_apps]
        tools: [open_youtube]
        ---
        Follow the instructions.
    """.trimIndent()

    @Before
    fun setup() {
        root = Files.createTempDirectory("skill-loader-test").toFile()
        loader = SkillLoader(root, SkillManifestParser::parseManifest)
    }

    @After
    fun teardown() {
        root.deleteRecursively()
    }

    @Test
    fun loadsValidSkill() {
        File(root, "demo-skill").mkdirs()
        File(File(root, "demo-skill"), "SKILL.md").writeText(validMd)
        val manifest = loader.load("demo-skill").getOrThrow()
        assertEquals("demo-skill", manifest.id)
        assertTrue(loader.isInstalled("demo-skill"))
        assertEquals(listOf("demo-skill"), loader.installedSkillIds())
    }

    @Test
    fun missingManifestFailsHonestly() {
        val result = loader.load("ghost-skill")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("missing"))
    }

    @Test
    fun invalidIdFailsBeforeTouchingDisk() {
        assertTrue(loader.load("../escape").isFailure)
        assertTrue(loader.load("a/b").isFailure)
    }

    @Test
    fun oversizedManifestIsRejected() {
        val dir = File(root, "huge-skill")
        dir.mkdirs()
        File(dir, "SKILL.md").writeText("x".repeat(300_000))
        val result = loader.load("huge-skill")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("too large"))
    }

    @Test
    fun invalidContentIsRejected() {
        val dir = File(root, "bad-skill")
        dir.mkdirs()
        File(dir, "SKILL.md").writeText("no frontmatter here")
        assertTrue(loader.load("bad-skill").isFailure)
        assertFalse(loader.load("bad-skill").isSuccess)
    }
}
