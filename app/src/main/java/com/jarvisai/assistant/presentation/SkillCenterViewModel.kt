package com.jarvisai.assistant.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvisai.assistant.data.skills.GitHubSkillImporter
import com.jarvisai.assistant.data.skills.GitHubSkillUpdater
import com.jarvisai.assistant.data.skills.RoomSkillRegistry
import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillCenterMetrics
import com.jarvisai.assistant.domain.skills.SkillCreator
import com.jarvisai.assistant.domain.skills.SkillDraft
import com.jarvisai.assistant.domain.skills.SkillExecutionRecord
import com.jarvisai.assistant.domain.skills.SkillImportResult
import com.jarvisai.assistant.domain.skills.SkillRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Skills Center state and real actions. Every action goes through the existing
 * registry/importer/creator APIs; nothing is simulated.
 */
class SkillCenterViewModel(
    private val registry: SkillRegistry,
    private val roomRegistry: RoomSkillRegistry,
    private val creator: SkillCreator,
    private val importer: GitHubSkillImporter,
    private val updater: GitHubSkillUpdater,
    private val skillDao: SkillDao
) : ViewModel() {

    enum class Pane { DASHBOARD, INSTALLED, DETAILS, IMPORT, CREATE, ACTIVITY }

    private val _pane = MutableStateFlow(Pane.DASHBOARD)
    val pane: StateFlow<Pane> = _pane.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _activity = MutableStateFlow<List<SkillExecutionRecord>>(emptyList())
    val activity: StateFlow<List<SkillExecutionRecord>> = _activity.asStateFlow()

    /** Skill id awaiting explicit uninstall confirmation; null when no dialog. */
    private val _pendingUninstall = MutableStateFlow<String?>(null)
    val pendingUninstall: StateFlow<String?> = _pendingUninstall.asStateFlow()

    val installed: StateFlow<List<InstalledSkill>> = registry.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val metrics: StateFlow<SkillCenterMetrics> =
        combine(installed, _activity) { skills, executions ->
            SkillCenterMetrics.from(skills, executions, System.currentTimeMillis())
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            SkillCenterMetrics.from(emptyList(), emptyList(), 0L)
        )

    private var actionInFlight = false

    init {
        refreshActivity()
    }

    fun open(pane: Pane) {
        if (pane != Pane.DETAILS) _selectedId.value = null
        _pendingUninstall.value = null
        _pane.value = pane
    }

    fun select(skillId: String) {
        _selectedId.value = skillId
        _pendingUninstall.value = null
        _pane.value = Pane.DETAILS
    }

    /** Returns false at the root so the screen can pop the navigation stack. */
    fun back(): Boolean {
        if (_pane.value == Pane.DASHBOARD) return false
        _pane.value = Pane.DASHBOARD
        _selectedId.value = null
        _pendingUninstall.value = null
        return true
    }

    fun clearMessage() {
        _message.value = null
    }

    fun refreshActivity() {
        viewModelScope.launch {
            _activity.value = runCatching {
                skillDao.recentExecutions(100).map {
                    SkillExecutionRecord(it.skillId, it.outcome, it.createdAt)
                }
            }.getOrDefault(emptyList())
        }
    }

    fun setEnabled(skillId: String, enabled: Boolean) = runAction {
        registry.setEnabled(skillId, enabled)
        _message.value = "Skill ${if (enabled) "enabled" else "disabled"}: $skillId"
    }

    /** Step 1 of uninstall: never deletes anything, only asks for confirmation. */
    fun requestUninstall(skillId: String) {
        _pendingUninstall.value = skillId
    }

    fun cancelUninstall() {
        _pendingUninstall.value = null
    }

    /** Step 2: only an explicit confirmation reaches the destructive action. */
    fun confirmUninstall() {
        val skillId = _pendingUninstall.value ?: return
        _pendingUninstall.value = null
        uninstall(skillId)
    }

    private fun uninstall(skillId: String) = runAction {
        roomRegistry.uninstallCompletely(skillId).getOrThrow()
        _message.value = "Uninstalled $skillId"
    }

    fun updateSkill(skillId: String) = runAction {
        val current = registry.get(skillId) ?: error("Skill is not installed")
        when (val result = updater.update(skillId, current.manifest.source)) {
            is SkillImportResult.Success ->
                _message.value = "Updated ${result.manifest.name} to ${result.sourceCommit.take(7)}"
            is SkillImportResult.Duplicate -> _message.value = "Already up to date."
            is SkillImportResult.Invalid ->
                _message.value = "Update rejected: ${result.errors.joinToString("; ").take(140)}"
            is SkillImportResult.Failure -> _message.value = "Update failed: ${result.reason}"
        }
    }

    fun importSkill(repoUrl: String, skillPath: String, replaceExisting: Boolean) = runAction {
        when (val result = importer.import(repoUrl, skillPath, replaceExisting)) {
            is SkillImportResult.Success -> {
                registry.recordInstall(
                    result.manifest,
                    result.sourceCommit,
                    result.installedPath,
                    result.manifestSha256
                )
                _message.value =
                    "Imported ${result.manifest.name} ${result.manifest.version} @ ${result.sourceCommit.take(7)}"
            }
            is SkillImportResult.Duplicate -> _message.value = if (result.identicalContent) {
                "Already installed with identical content."
            } else {
                "A different version is installed. Enable replace to update it."
            }
            is SkillImportResult.Invalid ->
                _message.value = "Invalid Skill: ${result.errors.joinToString("; ").take(160)}"
            is SkillImportResult.Failure -> _message.value = "Import failed: ${result.reason}"
        }
    }

    fun createSkill(draft: SkillDraft) = runAction {
        creator.save(draft).getOrThrow()
        // Report the Skill id, not the saved file name (always "SKILL.md").
        _message.value = "Draft saved: ${draft.toManifest().id}"
    }

    fun previewDraft(draft: SkillDraft): String = creator.preview(draft)

    fun validateDraft(draft: SkillDraft): List<String> = creator.validate(draft)

    /** One action at a time: rapid taps cannot run the same operation twice. */
    private fun runAction(block: suspend () -> Unit) {
        if (actionInFlight) return
        actionInFlight = true
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (err: Exception) {
                _message.value = "Action failed: ${err.message?.take(120)}"
            } finally {
                actionInFlight = false
                _busy.value = false
                refreshActivity()
            }
        }
    }
}
