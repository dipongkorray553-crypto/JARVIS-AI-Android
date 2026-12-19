package com.jarvisai.assistant

import com.jarvisai.assistant.data.skills.RoomSkillRegistry
import com.jarvisai.assistant.data.skills.SkillFileStore
import com.jarvisai.assistant.data.skills.SkillManifestParser
import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.database.SkillEntity
import com.jarvisai.assistant.database.SkillExecutionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RoomSkillRegistryTest {

    private class FakeSkillDao : SkillDao {
        val rows = linkedMapOf<String, SkillEntity>()
        val executions = mutableListOf<SkillExecutionEntity>()

        override fun observeAll(): Flow<List<SkillEntity>> = flowOf(rows.values.toList())

        override suspend fun getById(id: String): SkillEntity? = rows[id]

        override suspend fun upsert(skill: SkillEntity) {
            rows[skill.id] = skill
        }

        override suspend fun setEnabled(id: String, enabled: Boolean, now: Long) {
            rows[id]?.let { rows[id] = it.copy(enabled = enabled, updatedAt = now) }
        }

        var failDelete = false

        override suspend fun delete(id: String) {
            if (failDelete) error("simulated database failure")
            rows.remove(id)
        }

        override suspend fun insertExecution(execution: SkillExecutionEntity): Long {
            executions += execution
            return executions.size.toLong()
        }

        override suspend fun recentExecutions(limit: Int): List<SkillExecutionEntity> =
            executions.takeLast(limit)
    }

    private lateinit var dir: File
    private lateinit var dao: FakeSkillDao
    private lateinit var registry: RoomSkillRegistry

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
        dir = Files.createTempDirectory("registry-test").toFile()
        File(dir, "demo-skill").mkdirs()
        File(File(dir, "demo-skill"), "SKILL.md").writeText(validMd)
        dao = FakeSkillDao()
        registry = RoomSkillRegistry(dao, SkillManifestParser::parseManifest, SkillFileStore(dir))
    }

    @After
    fun teardown() {
        dir.deleteRecursively()
    }

    private suspend fun manifest() = SkillManifestParser.parseManifest(validMd).getOrThrow()

    @Test
    fun installAndReadBack() = runTest {
        val manifest = manifest()
        registry.recordInstall(manifest, "abc123", File(dir, "demo-skill").absolutePath, "hash1")
        val installed = registry.get("demo-skill")
        assertNotNull(installed)
        assertEquals("demo-skill", installed!!.id)
        assertEquals("abc123", installed.sourceCommit)
        assertEquals("1.0.0", installed.manifest.version.toString())
        assertTrue(installed.enabled)
        assertEquals(manifest.tools, installed.manifest.tools)
    }

    @Test
    fun duplicateInstallKeepsOneRow() = runTest {
        val manifest = manifest()
        registry.recordInstall(manifest, "abc123", File(dir, "demo-skill").absolutePath, "hash1")
        registry.recordInstall(manifest, "def456", File(dir, "demo-skill").absolutePath, "hash2")
        assertEquals(1, dao.rows.size)
        assertEquals("def456", registry.get("demo-skill")?.sourceCommit)
    }

    @Test
    fun enableDisableAndUninstall() = runTest {
        registry.recordInstall(manifest(), "abc123", File(dir, "demo-skill").absolutePath, "hash1")
        registry.setEnabled("demo-skill", false)
        assertFalse(registry.get("demo-skill")!!.enabled)
        registry.setEnabled("demo-skill", true)
        assertTrue(registry.get("demo-skill")!!.enabled)
        registry.uninstall("demo-skill")
        assertNull(registry.get("demo-skill"))
        assertEquals(0, dao.rows.size)
    }

    @Test
    fun updatePreservesUserState() = runTest {
        registry.recordInstall(manifest(), "oldsha", File(dir, "demo-skill").absolutePath, "hash1")
        registry.setEnabled("demo-skill", false)
        val before = registry.get("demo-skill")!!
        registry.recordUpdate(
            id = "demo-skill",
            manifest = manifest(),
            sourceCommit = "newsha",
            installPath = File(dir, "demo-skill").absolutePath,
            manifestSha256 = "hash2"
        )
        val after = registry.get("demo-skill")!!
        assertEquals("newsha", after.sourceCommit)
        assertEquals("hash2", after.manifestSha256)
        assertFalse("user enable state must survive updates", after.enabled)
        assertEquals(before.installedAt, after.installedAt)
    }

    @Test
    fun coordinatedUninstallRemovesFilesRowAndKeepsAudit() = runTest {
        registry.recordInstall(manifest(), "abc123", File(dir, "demo-skill").absolutePath, "hash1")
        val result = registry.uninstallCompletely("demo-skill")
        assertTrue(result.isSuccess)
        assertNull(registry.get("demo-skill"))
        assertFalse(File(dir, "demo-skill").exists())
        assertTrue(dao.executions.any { it.outcome == "uninstalled" })
    }

    @Test
    fun failedDatabaseDeleteRestoresFiles() = runTest {
        registry.recordInstall(manifest(), "abc123", File(dir, "demo-skill").absolutePath, "hash1")
        dao.failDelete = true
        val result = registry.uninstallCompletely("demo-skill")
        assertTrue(result.isFailure)
        assertTrue("files must be restored", File(File(dir, "demo-skill"), "SKILL.md").isFile)
        assertNotNull(registry.get("demo-skill"))
        assertTrue(dao.executions.any { it.outcome == "uninstall_failed" })
    }

    @Test
    fun uninstallOfUnknownSkillFailsWithoutTouchingDisk() = runTest {
        assertTrue(registry.uninstallCompletely("ghost").isFailure)
    }

    @Test
    fun executionAuditSurvivesUninstall() = runTest {
        registry.recordInstall(manifest(), "abc123", File(dir, "demo-skill").absolutePath, "hash1")
        registry.recordExecution("demo-skill", "imported", "from abc123")
        registry.uninstall("demo-skill")
        assertEquals(1, dao.executions.size)
        assertEquals("imported", dao.executions.first().outcome)
    }
}
