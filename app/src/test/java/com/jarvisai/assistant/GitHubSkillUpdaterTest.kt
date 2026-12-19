package com.jarvisai.assistant

import com.google.gson.GsonBuilder
import com.jarvisai.assistant.data.skills.GitHubSkillImporter
import com.jarvisai.assistant.data.skills.GitHubSkillUpdater
import com.jarvisai.assistant.data.skills.SkillFileStore
import com.jarvisai.assistant.data.skills.SkillManifestParser
import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillImportResult
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GitHubSkillUpdaterTest {

    private lateinit var server: MockWebServer
    private lateinit var root: File
    private lateinit var store: SkillFileStore
    private lateinit var importer: GitHubSkillImporter
    private lateinit var registry: FakeSkillRegistry
    private lateinit var updater: GitHubSkillUpdater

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

    private class FakeSkillRegistry : SkillRegistry {
        val installed = mutableMapOf<String, InstalledSkill>()
        val audits = mutableListOf<String>()

        override fun observeAll(): Flow<List<InstalledSkill>> = flowOf(installed.values.toList())

        override suspend fun get(id: String): InstalledSkill? = installed[id]

        override suspend fun recordInstall(
            manifest: SkillManifest,
            sourceCommit: String,
            installPath: String,
            manifestSha256: String
        ): Long {
            installed[manifest.id] = InstalledSkill(
                manifest.id, manifest, sourceCommit, installPath, manifestSha256, true, 1L, 1L
            )
            return 1L
        }

        override suspend fun setEnabled(id: String, enabled: Boolean) {
            installed[id]?.let { installed[id] = it.copy(enabled = enabled) }
        }

        override suspend fun recordUpdate(
            id: String,
            manifest: SkillManifest,
            sourceCommit: String,
            installPath: String,
            manifestSha256: String
        ) {
            installed[id] = InstalledSkill(id, manifest, sourceCommit, installPath, manifestSha256, true, 1L, 2L)
        }

        override suspend fun uninstall(id: String) {
            installed.remove(id)
        }

        override suspend fun recordExecution(skillId: String, outcome: String, detail: String) {
            audits += "$skillId:$outcome"
        }
    }

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        root = Files.createTempDirectory("skill-updater-test").toFile()
        store = SkillFileStore(root)
        importer = GitHubSkillImporter(
            okHttpClient = OkHttpClient(),
            gson = GsonBuilder().create(),
            fileStore = store,
            apiBaseUrl = server.url("/").toString().trimEnd('/'),
            rawBaseUrl = server.url("/").toString().trimEnd('/')
        )
        registry = FakeSkillRegistry()
        updater = GitHubSkillUpdater(importer, registry, store, SkillManifestParser::parseManifest)
    }

    @After
    fun teardown() {
        runCatching { server.shutdown() }
        root.deleteRecursively()
    }

    private fun enqueueImport(sha: String, body: String = validMd) {
        server.enqueue(MockResponse().setBody("""[{"sha":"$sha"}]"""))
        server.enqueue(
            MockResponse().setBody(
                """{"tree":[{"path":"pack/SKILL.md","type":"blob","mode":"100644","size":${body.length}}],"truncated":false}"""
            )
        )
        server.enqueue(MockResponse().setBody(body))
    }

    private suspend fun seed() {
        val manifest = SkillManifestParser.parseManifest(validMd).getOrThrow()
        registry.recordInstall(manifest, "oldsha", File(root, "demo-skill").absolutePath, "oldhash")
    }

    @Test
    fun updateRecordsNewCommit() = runTest {
        seed()
        enqueueImport("newsha")
        val result = updater.update("demo-skill", "https://github.com/example/demo", "pack")
        assertTrue(result is SkillImportResult.Success)
        assertEquals("newsha", registry.get("demo-skill")?.sourceCommit)
        assertTrue(registry.audits.contains("demo-skill:update_success"))
    }

    @Test
    fun failedUpdateKeepsPreviousVersion() = runTest {
        seed()
        server.enqueue(MockResponse().setResponseCode(404))
        val result = updater.update("demo-skill", "https://github.com/example/demo", "pack")
        assertTrue(result is SkillImportResult.Failure)
        assertEquals("oldsha", registry.get("demo-skill")?.sourceCommit)
        assertTrue(registry.audits.contains("demo-skill:update_failed"))
    }

    @Test
    fun updateRejectsDifferentManifestId() = runTest {
        seed()
        enqueueImport("newsha", validMd.replace("name: demo-skill", "name: other-skill"))
        val result = updater.update("demo-skill", "https://github.com/example/demo", "pack")
        assertTrue(result is SkillImportResult.Failure)
        assertEquals("oldsha", registry.get("demo-skill")?.sourceCommit)
        assertTrue(registry.audits.contains("demo-skill:update_rejected"))
    }

    @Test
    fun updateOfUnknownSkillFails() = runTest {
        val result = updater.update("ghost", "https://github.com/example/demo", "pack")
        assertTrue(result is SkillImportResult.Failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun rollbackRestoresSnapshot() = runTest {
        seed()
        val v1 = File(root, "staging-v1").apply { mkdirs(); File(this, "SKILL.md").writeText(validMd) }
        store.installAtomically(v1, "demo-skill").getOrThrow()
        val v2 = File(root, "staging-v2").apply {
            mkdirs()
            File(this, "SKILL.md").writeText(validMd.replace("Follow the instructions.", "Version two."))
        }
        store.installAtomically(v2, "demo-skill").getOrThrow()
        assertTrue(File(root, "demo-skill/SKILL.md").readText().contains("Version two"))

        val result = updater.rollback("demo-skill")
        assertTrue(result.isSuccess)
        assertTrue(File(root, "demo-skill/SKILL.md").readText().contains("Follow the instructions."))
        assertTrue(registry.audits.contains("demo-skill:rollback_success"))
    }

    @Test
    fun rollbackWithoutSnapshotFailsHonestly() = runTest {
        seed()
        File(root, "demo-skill").mkdirs()
        File(root, "demo-skill/SKILL.md").writeText(validMd)
        val result = updater.rollback("demo-skill")
        assertTrue(result.isFailure)
        assertTrue(registry.audits.contains("demo-skill:rollback_failed"))
    }
}
