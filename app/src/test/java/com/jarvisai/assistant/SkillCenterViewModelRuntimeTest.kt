package com.jarvisai.assistant

import com.jarvisai.assistant.data.skills.GitHubSkillImporter
import com.jarvisai.assistant.data.skills.GitHubSkillUpdater
import com.jarvisai.assistant.data.skills.RoomSkillRegistry
import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.database.SkillEntity
import com.jarvisai.assistant.database.SkillExecutionEntity
import com.jarvisai.assistant.domain.skills.SkillCreator
import com.jarvisai.assistant.domain.skills.SkillDraft
import com.jarvisai.assistant.domain.skills.SkillImportResult
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.data.skills.SkillManifestParser
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import com.jarvisai.assistant.presentation.SkillCenterViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

/**
 * Runtime behaviour of the real [SkillCenterViewModel] over the real
 * [RoomSkillRegistry] implementation. Persistence is an in-memory [SkillDao];
 * the real Room implementation is exercised separately in SkillRoomRuntimeTest.
 *
 * This covers dashboard state, installed loading, enable/disable, import
 * success/duplicate/invalid/failure, creator validation/save, confirmed
 * uninstall, activity history, navigation and lifecycle cancellation, plus the
 * duplicate-action guard.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SkillCenterViewModelRuntimeTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var dao: FakeSkillDao
    private lateinit var registry: RoomSkillRegistry
    private lateinit var creator: SkillCreator
    private lateinit var importer: GitHubSkillImporter
    private lateinit var updater: GitHubSkillUpdater
    private lateinit var viewModel: SkillCenterViewModel
    private lateinit var store: ViewModelStore
    private lateinit var draftsRoot: File

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        dao = FakeSkillDao()
        registry = RoomSkillRegistry(dao, SkillManifestParser::parseManifest)
        draftsRoot = Files.createTempDirectory("jarvis-skill-drafts").toFile()
        creator = SkillCreator(draftsRoot, SkillManifestParser::parseManifest)
        importer = mockk()
        updater = mockk(relaxed = true)
        store = ViewModelStore()
        viewModel = retain(newViewModel(), store)
    }

    @After
    fun tearDown() {
        store.clear() // cancels viewModelScope so no coroutine leaks between tests
        Dispatchers.resetMain()
        draftsRoot.deleteRecursively()
    }

    private fun newViewModel() =
        SkillCenterViewModel(registry, registry, creator, importer, updater, dao)

    /** Retains [instance] in [into] so clearing the store clears the ViewModel. */
    private fun retain(instance: SkillCenterViewModel, into: ViewModelStore): SkillCenterViewModel {
        @Suppress("UNCHECKED_CAST")
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T = instance as T
        }
        return ViewModelProvider(into, factory)[SkillCenterViewModel::class.java]
    }

    private fun manifest(
        name: String,
        tools: List<SkillTool> = listOf(SkillTool.OPEN_YOUTUBE)
    ): SkillManifest = SkillManifest(
        name = name,
        description = "A skill used by the runtime tests",
        version = SkillVersion(1, 2, 3),
        author = "Tester",
        license = "Apache-2.0",
        source = "https://github.com/example/$name",
        permissions = tools.map { it.permission }.distinct(),
        tools = tools,
        instructions = "Do the thing."
    )

    private suspend fun install(name: String, tools: List<SkillTool> = listOf(SkillTool.OPEN_YOUTUBE)) {
        registry.recordInstall(manifest(name, tools), "abc1234", "/tmp/$name", "hash-$name")
    }

    @Test
    fun installedSkillsLoadFromTheRealRegistry() = runTest(dispatcher) {
        install("alpha-skill")
        backgroundScope.launch { viewModel.installed.collect { } }
        advanceUntilIdle()

        assertEquals(listOf("alpha-skill"), viewModel.installed.value.map { it.id })
        assertTrue(viewModel.installed.value.single().enabled)
    }

    @Test
    fun dashboardMetricsUseRealRegistryAndAuditData() = runTest(dispatcher) {
        install("alpha-skill", listOf(SkillTool.OPEN_YOUTUBE))
        install("beta-skill", listOf(SkillTool.FLASHLIGHT))
        registry.setEnabled("beta-skill", false)
        registry.recordExecution("alpha-skill", "success", "ok")
        registry.recordExecution("beta-skill", "failed", "boom")
        viewModel.refreshActivity()
        backgroundScope.launch { viewModel.metrics.collect { } }
        advanceUntilIdle()

        val metrics = viewModel.metrics.value
        assertEquals(2, metrics.totalInstalled)
        assertEquals(1, metrics.enabled)
        assertEquals(1, metrics.disabled)
        assertEquals(1, metrics.availableActions) // only the enabled skill's tool
        assertEquals(2, metrics.declaredPermissions) // launch_apps + device_settings
        assertEquals(2, metrics.unverifiedLicenses)
        assertEquals(1, metrics.activity.success)
        assertEquals(1, metrics.activity.failed)
    }

    @Test
    fun enableAndDisableReachTheRealRegistry() = runTest(dispatcher) {
        install("alpha-skill")

        viewModel.setEnabled("alpha-skill", false)
        advanceUntilIdle()
        assertFalse(registry.get("alpha-skill")!!.enabled)
        assertEquals("Skill disabled: alpha-skill", viewModel.message.value)

        viewModel.setEnabled("alpha-skill", true)
        advanceUntilIdle()
        assertTrue(registry.get("alpha-skill")!!.enabled)
    }

    @Test
    fun importSuccessRecordsTheInstall() = runTest(dispatcher) {
        val imported = manifest("imported-skill")
        coEvery { importer.import("https://github.com/o/r", "", false) } returns
            SkillImportResult.Success(
                manifest = imported,
                sourceCommit = "abcdef1234567890",
                installedPath = "/tmp/imported-skill",
                manifestSha256 = "hash-imported",
                totalBytes = 123L,
                sourceUrl = "https://github.com/o/r",
                declaredLicense = "Apache-2.0",
                licenseVerified = false
            )

        viewModel.importSkill("https://github.com/o/r", "", false)
        advanceUntilIdle()

        assertNotNull(registry.get("imported-skill"))
        assertTrue(viewModel.message.value!!.contains("Imported imported-skill"))
        assertTrue(viewModel.message.value!!.contains("abcdef1"))
    }

    @Test
    fun importErrorsAreReportedWithoutInstallingAnything() = runTest(dispatcher) {
        coEvery { importer.import("https://github.com/bad/invalid", "", false) } returns
            SkillImportResult.Invalid(listOf("license is not allowed"))
        coEvery { importer.import("https://github.com/bad/failure", "", false) } returns
            SkillImportResult.Failure("HTTP 404")
        coEvery { importer.import("https://github.com/bad/same", "", false) } returns
            SkillImportResult.Duplicate("x", "h", "h", identicalContent = true, canUpdate = false)
        coEvery { importer.import("https://github.com/bad/diff", "", false) } returns
            SkillImportResult.Duplicate("x", "h1", "h2", identicalContent = false, canUpdate = true)

        viewModel.importSkill("https://github.com/bad/invalid", "", false)
        advanceUntilIdle()
        assertTrue(viewModel.message.value!!.startsWith("Invalid Skill:"))

        viewModel.importSkill("https://github.com/bad/failure", "", false)
        advanceUntilIdle()
        assertEquals("Import failed: HTTP 404", viewModel.message.value)

        viewModel.importSkill("https://github.com/bad/same", "", false)
        advanceUntilIdle()
        assertTrue(viewModel.message.value!!.contains("identical content"))

        viewModel.importSkill("https://github.com/bad/diff", "", false)
        advanceUntilIdle()
        assertTrue(viewModel.message.value!!.contains("replace"))

        assertTrue("No error outcome may write a registry row", registry.observeAll().first().isEmpty())
    }

    @Test
    fun duplicateActionIsPreventedWhileInFlight() = runTest(dispatcher) {
        val gate = CompletableDeferred<SkillImportResult>()
        coEvery { importer.import(any(), any(), any()) } coAnswers { gate.await() }

        viewModel.importSkill("https://github.com/o/r", "", false)
        assertTrue(viewModel.busy.value)
        viewModel.importSkill("https://github.com/o/r", "", false) // must be ignored

        coVerify(exactly = 1) { importer.import(any(), any(), any()) }

        gate.complete(SkillImportResult.Failure("done"))
        advanceUntilIdle()
        assertFalse(viewModel.busy.value)
        assertEquals("Import failed: done", viewModel.message.value)
    }

    @Test
    fun creatorValidatesAndSavesDrafts() = runTest(dispatcher) {
        assertTrue(viewModel.validateDraft(SkillDraft()).isNotEmpty())

        val valid = SkillDraft(
            name = "my-helper",
            description = "A helpful test skill",
            author = "Tester",
            instructions = "Do helpful things.",
            permissions = setOf(SkillPermission.LAUNCH_APPS),
            tools = setOf(SkillTool.OPEN_YOUTUBE)
        )
        assertTrue(viewModel.validateDraft(valid).isEmpty())
        assertTrue(viewModel.previewDraft(valid).contains("name: my-helper"))

        viewModel.createSkill(valid)
        advanceUntilIdle()

        assertTrue(creator.savedDrafts().contains("my-helper"))
        assertEquals("Draft saved: my-helper", viewModel.message.value)
    }

    @Test
    fun uninstallRequiresExplicitConfirmation() = runTest(dispatcher) {
        install("alpha-skill")

        viewModel.requestUninstall("alpha-skill")
        assertEquals("alpha-skill", viewModel.pendingUninstall.value)
        viewModel.cancelUninstall()
        assertNull(viewModel.pendingUninstall.value)
        assertNotNull("Cancel must not delete anything", registry.get("alpha-skill"))

        viewModel.requestUninstall("alpha-skill")
        viewModel.confirmUninstall()
        advanceUntilIdle()

        assertNull(viewModel.pendingUninstall.value)
        assertNull(registry.get("alpha-skill"))
        assertEquals("Uninstalled alpha-skill", viewModel.message.value)
        assertTrue(
            dao.recentExecutions(10).any { it.skillId == "alpha-skill" && it.outcome == "uninstalled" }
        )
    }

    @Test
    fun activityHistoryLoadsFromTheAuditTable() = runTest(dispatcher) {
        registry.recordExecution("alpha-skill", "success", "ok")
        registry.recordExecution("alpha-skill", "confirmation_required", "ask")
        viewModel.refreshActivity()
        backgroundScope.launch { viewModel.metrics.collect { } }
        advanceUntilIdle()

        assertEquals(2, viewModel.activity.value.size)
        assertTrue(viewModel.activity.value.any { it.outcome == "success" })
        assertTrue(viewModel.activity.value.any { it.outcome == "confirmation_required" })
        assertEquals(1, viewModel.metrics.value.activity.success)
        assertEquals(1, viewModel.metrics.value.activity.confirmationRequired)
    }

    @Test
    fun backNavigatesPanesAndClearsSelection() = runTest(dispatcher) {
        viewModel.select("alpha-skill")
        assertEquals(SkillCenterViewModel.Pane.DETAILS, viewModel.pane.value)
        assertEquals("alpha-skill", viewModel.selectedId.value)

        assertTrue(viewModel.back())
        assertEquals(SkillCenterViewModel.Pane.DASHBOARD, viewModel.pane.value)
        assertNull(viewModel.selectedId.value)
        assertFalse("Root back must let the screen pop navigation", viewModel.back())
    }

    @Test
    fun lifecycleCancellationStopsInFlightActions() = runTest(dispatcher) {
        val gate = CompletableDeferred<SkillImportResult>()
        coEvery { importer.import(any(), any(), any()) } coAnswers { gate.await() }

        val scopedStore = ViewModelStore()
        val scoped = retain(newViewModel(), scopedStore)

        scoped.importSkill("https://github.com/o/r", "", false)
        assertTrue(scoped.busy.value)

        scopedStore.clear() // cancels viewModelScope
        gate.complete(SkillImportResult.Failure("late"))
        advanceUntilIdle()

        assertNull("A cleared ViewModel must not write state", scoped.message.value)
    }

    /** In-memory SkillDao; the registry/ViewModel logic under test is real. */
    private class FakeSkillDao : SkillDao {
        private val skills = MutableStateFlow<Map<String, SkillEntity>>(emptyMap())
        private val executions = MutableStateFlow<List<SkillExecutionEntity>>(emptyList())
        private var nextExecutionId = 1L

        override fun observeAll(): Flow<List<SkillEntity>> =
            skills.map { rows -> rows.values.sortedBy { it.name } }

        override suspend fun getById(id: String): SkillEntity? = skills.value[id]

        override suspend fun upsert(skill: SkillEntity) {
            skills.update { it + (skill.id to skill) }
        }

        override suspend fun setEnabled(id: String, enabled: Boolean, now: Long) {
            skills.update { rows ->
                val row = rows[id] ?: return@update rows
                rows + (id to row.copy(enabled = enabled, updatedAt = now))
            }
        }

        override suspend fun delete(id: String) {
            skills.update { it - id }
        }

        override suspend fun insertExecution(execution: SkillExecutionEntity): Long {
            val id = nextExecutionId++
            executions.update { listOf(execution.copy(id = id)) + it }
            return id
        }

        override suspend fun recentExecutions(limit: Int): List<SkillExecutionEntity> =
            executions.value.sortedByDescending { it.createdAt }.take(limit)
    }
}
