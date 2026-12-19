package com.jarvisai.assistant

import com.jarvisai.assistant.data.skills.SkillManifestParser
import com.jarvisai.assistant.domain.skills.SkillCreator
import com.jarvisai.assistant.domain.skills.SkillDraft
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SkillCreatorTest {

    private lateinit var root: File
    private lateinit var creator: SkillCreator

    private val draft = SkillDraft(
        name = "demo-skill",
        description = "A useful demo skill",
        version = SkillVersion(1, 0, 0),
        author = "Author",
        license = "Apache-2.0",
        permissions = setOf(SkillPermission.LAUNCH_APPS),
        tools = setOf(SkillTool.OPEN_YOUTUBE),
        instructions = "Open YouTube when asked."
    )

    @Before
    fun setup() {
        root = Files.createTempDirectory("skill-creator-test").toFile()
        creator = SkillCreator(root, SkillManifestParser::parseManifest)
    }

    @After
    fun teardown() {
        root.deleteRecursively()
    }

    @Test
    fun validationReportsMissingFields() {
        val errors = creator.validate(SkillDraft())
        assertTrue(errors.any { it.contains("name") })
        assertTrue(errors.any { it.contains("description") })
        assertTrue(errors.any { it.contains("instructions") })
        assertEquals(emptyList<String>(), creator.validate(draft))
    }

    @Test
    fun previewIsTheExactSkillMarkdown() {
        val preview = creator.preview(draft)
        assertTrue(preview.startsWith("---"))
        assertTrue(preview.contains("name: demo-skill"))
        assertTrue(preview.contains("permissions: [launch_apps]"))
        assertTrue(preview.contains("tools: [open_youtube]"))
        assertTrue(preview.trimEnd().endsWith("Open YouTube when asked."))
    }

    @Test
    fun saveThenReopenRoundTrips() {
        val saved = creator.save(draft).getOrThrow()
        assertTrue(saved.exists())
        assertEquals(listOf("demo-skill"), creator.savedDrafts())
        val reopened = creator.reopen("demo-skill").getOrThrow()
        assertEquals(draft.name, reopened.name)
        assertEquals(draft.version, reopened.version)
        assertEquals(draft.permissions, reopened.permissions)
        assertEquals(draft.tools, reopened.tools)
        assertEquals(draft.instructions, reopened.instructions)
    }

    @Test
    fun invalidDraftIsNotSaved() {
        assertTrue(creator.save(SkillDraft()).isFailure)
        assertTrue(creator.savedDrafts().isEmpty())
    }

    @Test
    fun reopenMissingDraftFails() {
        assertTrue(creator.reopen("ghost").isFailure)
        assertTrue(creator.reopen("../escape").isFailure)
    }

    @Test
    fun deleteRemovesOnlyThatDraft() {
        creator.save(draft).getOrThrow()
        assertTrue(creator.deleteDraft("demo-skill"))
        assertTrue(creator.savedDrafts().isEmpty())
        assertTrue(!creator.deleteDraft("../escape"))
    }
}
