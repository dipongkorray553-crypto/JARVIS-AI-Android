package com.jarvisai.assistant

import com.google.gson.GsonBuilder
import com.jarvisai.assistant.data.skills.GitHubSkillImporter
import com.jarvisai.assistant.data.skills.SkillFileStore
import com.jarvisai.assistant.domain.skills.SkillImportResult
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GitHubSkillImporterTest {

    private lateinit var server: MockWebServer
    private lateinit var root: File
    private lateinit var importer: GitHubSkillImporter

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
        server = MockWebServer()
        server.start()
        root = Files.createTempDirectory("skill-importer-test").toFile()
        importer = GitHubSkillImporter(
            okHttpClient = OkHttpClient(),
            gson = GsonBuilder().create(),
            fileStore = SkillFileStore(root),
            apiBaseUrl = server.url("/").toString().trimEnd('/'),
            rawBaseUrl = server.url("/").toString().trimEnd('/')
        )
    }

    @After
    fun teardown() {
        runCatching { server.shutdown() }
        root.deleteRecursively()
    }

    private fun blob(path: String, mode: String = "100644", size: Long = 100): String =
        """{"path":"$path","type":"blob","mode":"$mode","size":$size}"""

    private fun tree(vararg entries: String): String =
        """{"tree":[${entries.joinToString(",")}],"truncated":false}"""

    private fun enqueueCommit() =
        server.enqueue(MockResponse().setBody("""[{"sha":"abc123"}]"""))

    private fun enqueueTree(body: String) = server.enqueue(MockResponse().setBody(body))

    private fun enqueueRaw(body: String) = server.enqueue(MockResponse().setBody(body))

    private val repoUrl = "https://github.com/example/demo"

    @Test
    fun importInstallsPinnedCommit() = runTest {
        enqueueCommit()
        enqueueTree(tree(blob("pack/SKILL.md"), blob("pack/references/guide.md")))
        enqueueRaw(validMd)
        enqueueRaw("Guide body")
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Success)
        val success = result as SkillImportResult.Success
        assertEquals("abc123", success.sourceCommit)
        assertEquals(64, success.manifestSha256.length)
        assertTrue(File(success.installedPath, "SKILL.md").isFile)
        assertTrue(File(success.installedPath, "references/guide.md").isFile)
        assertTrue(success.totalBytes > 0)
    }

    @Test
    fun rejectsSymlinkEntries() = runTest {
        enqueueCommit()
        enqueueTree(tree(blob("pack/SKILL.md"), blob("pack/references/link", mode = "120000")))
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Failure)
        assertTrue((result as SkillImportResult.Failure).reason.contains("Symlink"))
    }

    @Test
    fun rejectsPathTraversal() = runTest {
        enqueueCommit()
        enqueueTree(tree(blob("pack/SKILL.md"), blob("pack/references/../../../evil")))
        enqueueRaw(validMd)
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Failure)
        assertTrue((result as SkillImportResult.Failure).reason.contains("Unsafe path"))
    }

    @Test
    fun rejectsOversizedManifest() = runTest {
        enqueueCommit()
        enqueueTree(tree(blob("pack/SKILL.md")))
        enqueueRaw("x".repeat(300_000))
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Failure)
    }

    @Test
    fun reportsInvalidManifest() = runTest {
        enqueueCommit()
        enqueueTree(tree(blob("pack/SKILL.md")))
        enqueueRaw(validMd.replace("license: Apache-2.0", "license: WTFPL"))
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Invalid)
        assertTrue((result as SkillImportResult.Invalid).errors.isNotEmpty())
    }

    @Test
    fun httpErrorBecomesFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Failure)
    }

    @Test
    fun invalidRepositoryUrlIsRejectedWithoutNetwork() = runTest {
        val result = importer.import("https://example.com/not-github", "")
        assertTrue(result is SkillImportResult.Failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingManifestIsReported() = runTest {
        enqueueCommit()
        enqueueTree(tree(blob("pack/references/guide.md")))
        val result = importer.import(repoUrl, "pack")
        assertTrue(result is SkillImportResult.Failure)
        assertTrue((result as SkillImportResult.Failure).reason.contains("No SKILL.md"))
    }

    @Test
    fun existingSkillIsNotSilentlyOverwritten() = runTest {
        enqueueCommit(); enqueueTree(tree(blob("pack/SKILL.md"))); enqueueRaw(validMd)
        assertTrue(importer.import(repoUrl, "pack") is SkillImportResult.Success)

        enqueueCommit(); enqueueTree(tree(blob("pack/SKILL.md"))); enqueueRaw(validMd)
        val second = importer.import(repoUrl, "pack")
        assertTrue(second is SkillImportResult.Duplicate)
        val duplicate = second as SkillImportResult.Duplicate
        assertTrue(duplicate.identicalContent)
        assertFalse(duplicate.canUpdate)
    }

    @Test
    fun changedContentIsReportedAsConflictingDuplicate() = runTest {
        enqueueCommit(); enqueueTree(tree(blob("pack/SKILL.md"))); enqueueRaw(validMd)
        importer.import(repoUrl, "pack")

        val changed = validMd.replace("Follow the instructions.", "Different instructions.")
        enqueueCommit(); enqueueTree(tree(blob("pack/SKILL.md"))); enqueueRaw(changed)
        val second = importer.import(repoUrl, "pack")
        assertTrue(second is SkillImportResult.Duplicate)
        val duplicate = second as SkillImportResult.Duplicate
        assertFalse(duplicate.identicalContent)
        assertTrue(duplicate.canUpdate)
    }

    @Test
    fun explicitReplaceAuthorizesUpdate() = runTest {
        enqueueCommit(); enqueueTree(tree(blob("pack/SKILL.md"))); enqueueRaw(validMd)
        importer.import(repoUrl, "pack")

        val changed = validMd.replace("Follow the instructions.", "Second version.")
        enqueueCommit(); enqueueTree(tree(blob("pack/SKILL.md"))); enqueueRaw(changed)
        val replaced = importer.import(repoUrl, "pack", replaceExisting = true)
        assertTrue(replaced is SkillImportResult.Success)
        val installed = File((replaced as SkillImportResult.Success).installedPath, "SKILL.md").readText()
        assertTrue(installed.contains("Second version."))
    }

    @Test
    fun repositoryUrlParserHandlesGitSuffixAndQuery() {
        assertEquals("owner" to "repo", importer.parseRepository("https://github.com/owner/repo.git"))
        assertEquals("owner" to "repo", importer.parseRepository("https://github.com/owner/repo/tree/main/skills"))
        assertNull(importer.parseRepository("https://gitlab.com/owner/repo"))
    }
}
