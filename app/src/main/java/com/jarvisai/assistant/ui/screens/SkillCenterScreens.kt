package com.jarvisai.assistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillCenterMetrics
import com.jarvisai.assistant.domain.skills.SkillDraft
import com.jarvisai.assistant.domain.skills.SkillExecutionRecord
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.presentation.SkillCenterViewModel
import com.jarvisai.assistant.ui.components.*
import com.jarvisai.assistant.ui.theme.JarvisColors

/**
 * Skills Center. One navigation destination with internal panes so every
 * control is reachable without widening the NavHost. All values are real
 * registry/audit data.
 */
@Composable
fun SkillCenterScreen(
    viewModel: SkillCenterViewModel,
    onBack: () -> Unit
) {
    val pane by viewModel.pane.collectAsState()
    val skills by viewModel.installed.collectAsState()
    val metrics by viewModel.metrics.collectAsState()
    val activity by viewModel.activity.collectAsState()
    val message by viewModel.message.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val selectedId by viewModel.selectedId.collectAsState()
    val selected = skills.firstOrNull { it.id == selectedId }
    val pendingUninstallId by viewModel.pendingUninstall.collectAsState()
    val pendingUninstall = skills.firstOrNull { it.id == pendingUninstallId }

    JarvisHudBackground {
        Column(Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = when (pane) {
                    SkillCenterViewModel.Pane.DASHBOARD -> "Skills Center"
                    SkillCenterViewModel.Pane.INSTALLED -> "Installed Skills"
                    SkillCenterViewModel.Pane.DETAILS -> selected?.manifest?.name ?: "Skill Details"
                    SkillCenterViewModel.Pane.IMPORT -> "Import Skill"
                    SkillCenterViewModel.Pane.CREATE -> "Create Skill"
                    SkillCenterViewModel.Pane.ACTIVITY -> "Skill Activity"
                },
                subtitle = "On-device · untrusted instructions · no script execution",
                onBack = { if (!viewModel.back()) onBack() }
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                message?.let { text ->
                    GlassCard(borderColor = JarvisColors.NeonCyan.copy(alpha = 0.5f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text, Modifier.weight(1f), color = JarvisColors.TextPrimary, fontSize = 12.sp)
                            TextButton(onClick = { viewModel.clearMessage() }) { Text("OK") }
                        }
                    }
                }
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = JarvisColors.NeonCyan)
                }
                when (pane) {
                    SkillCenterViewModel.Pane.DASHBOARD ->
                        SkillsDashboardPane(metrics, onOpen = { viewModel.open(it) })
                    SkillCenterViewModel.Pane.INSTALLED ->
                        InstalledSkillsPane(
                            skills = skills,
                            onSelect = { viewModel.select(it) },
                            onToggle = { id, enabled -> viewModel.setEnabled(id, enabled) },
                            onUninstall = { viewModel.requestUninstall(it.id) }
                        )
                    SkillCenterViewModel.Pane.DETAILS ->
                        selected?.let { skill ->
                            SkillDetailsPane(
                                skill = skill,
                                onUpdate = { viewModel.updateSkill(skill.id) },
                                onUninstall = { viewModel.requestUninstall(skill.id) }
                            )
                        }
                    SkillCenterViewModel.Pane.IMPORT ->
                        ImportSkillPane(onImport = { url, path, replace -> viewModel.importSkill(url, path, replace) })
                    SkillCenterViewModel.Pane.CREATE ->
                        CreateSkillPane(
                            validate = { viewModel.validateDraft(it) },
                            preview = { viewModel.previewDraft(it) },
                            onSave = { viewModel.createSkill(it) }
                        )
                    SkillCenterViewModel.Pane.ACTIVITY -> SkillActivityPane(activity)
                }
            }
        }
    }

    pendingUninstall?.let { skill ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelUninstall() },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Uninstall ${skill.manifest.name}?", color = JarvisColors.DangerRed) },
            text = {
                Text(
                    "Its files and registry entry are removed. Execution history stays for the audit trail.",
                    color = JarvisColors.TextPrimary
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmUninstall() }) {
                    Text("Uninstall", color = JarvisColors.DangerRed)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.cancelUninstall() }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SkillsDashboardPane(
    metrics: SkillCenterMetrics,
    onOpen: (SkillCenterViewModel.Pane) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile("INSTALLED", "${metrics.totalInstalled}", Modifier.weight(1f))
        MetricTile("ENABLED", "${metrics.enabled}", Modifier.weight(1f))
        MetricTile("DISABLED", "${metrics.disabled}", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile("ACTIONS", "${metrics.availableActions}", Modifier.weight(1f))
        MetricTile("PERMISSIONS", "${metrics.declaredPermissions}", Modifier.weight(1f))
        MetricTile("LICENSES", "Declared", Modifier.weight(1f), accent = JarvisColors.WarningAmber)
    }

    GlassCard {
        HudSectionHeader("SECURITY OVERVIEW")
        SecurityLine(true, "Instructions are untrusted and never run as code")
        SecurityLine(true, "Sensitive actions require confirmation")
        SecurityLine(
            metrics.unverifiedLicenses == 0,
            "${metrics.unverifiedLicenses} declared license(s) - not independently verified"
        )
    }

    GlassCard {
        HudSectionHeader("ACTIVITY SUMMARY")
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(true, activeColor = JarvisColors.SuccessGreen, inactiveColor = JarvisColors.SuccessGreen, label = "${metrics.activity.success} ok")
            Spacer(Modifier.width(10.dp))
            StatusDot(true, activeColor = JarvisColors.DangerRed, inactiveColor = JarvisColors.DangerRed, label = "${metrics.activity.failed} failed")
            Spacer(Modifier.width(10.dp))
            StatusDot(true, activeColor = JarvisColors.WarningAmber, inactiveColor = JarvisColors.WarningAmber, label = "${metrics.activity.confirmationRequired} confirm")
        }
    }

    if (metrics.recentlyUpdated.isNotEmpty()) {
        GlassCard {
            HudSectionHeader("RECENTLY UPDATED")
            metrics.recentlyUpdated.take(5).forEach { id -> Text("• $id", color = JarvisColors.TextSecondary, fontSize = 12.sp) }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onOpen(SkillCenterViewModel.Pane.INSTALLED) }, modifier = Modifier.weight(1f)) { Text("Manage") }
        OutlinedButton(onClick = { onOpen(SkillCenterViewModel.Pane.IMPORT) }, modifier = Modifier.weight(1f)) { Text("Import") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onOpen(SkillCenterViewModel.Pane.CREATE) }, modifier = Modifier.weight(1f)) { Text("Create") }
        OutlinedButton(onClick = { onOpen(SkillCenterViewModel.Pane.ACTIVITY) }, modifier = Modifier.weight(1f)) { Text("Activity") }
    }
}

@Composable
private fun SecurityLine(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        StatusDot(
            active = ok,
            activeColor = JarvisColors.SuccessGreen,
            inactiveColor = JarvisColors.WarningAmber
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = JarvisColors.TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun InstalledSkillsPane(
    skills: List<InstalledSkill>,
    onSelect: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onUninstall: (InstalledSkill) -> Unit
) {
    if (skills.isEmpty()) {
        EmptyState(
            title = "No Skills installed",
            hint = "Import a Skill from GitHub or create a draft.",
            icon = Icons.Default.Extension
        )
        return
    }
    skills.forEach { skill ->
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onSelect(skill.id) }
                ) {
                    Text(skill.manifest.name, fontWeight = FontWeight.Bold, color = JarvisColors.NeonCyan)
                    Text(
                        skill.manifest.description,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "v${skill.manifest.version} · ${skill.manifest.author} · ${skill.sourceCommit.take(7)}",
                        fontSize = 10.sp,
                        color = JarvisColors.TextSecondary
                    )
                }
                Switch(checked = skill.enabled, onCheckedChange = { onToggle(skill.id, it) })
                IconButton(onClick = { onUninstall(skill) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Uninstall ${skill.manifest.name}", tint = JarvisColors.DangerRed)
                }
            }
        }
    }
}

@Composable
private fun SkillDetailsPane(
    skill: InstalledSkill,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit
) {
    GlassCard {
        HudSectionHeader("MANIFEST")
        InfoLine("Version", skill.manifest.version.toString())
        InfoLine("Author", skill.manifest.author)
        InfoLine("Source", skill.manifest.source)
        InfoLine("Pinned commit", skill.sourceCommit.ifBlank { "unknown" })
        InfoLine("Content hash", skill.manifestSha256.take(16) + "…")
        InfoLine("License (declared)", skill.manifest.license)
        InfoLine("License verification", "Not independently verified")
        InfoLine("Status", if (skill.enabled) "Enabled" else "Disabled")
        InfoLine("Updated", android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", skill.updatedAt).toString())
    }
    GlassCard {
        HudSectionHeader("TOOLS & PERMISSIONS")
        if (skill.manifest.tools.isEmpty()) {
            Text("No tools declared.", color = JarvisColors.TextSecondary, fontSize = 11.sp)
        }
        skill.manifest.tools.forEach { tool ->
            Text("• ${tool.id} (${tool.permission.id})", color = JarvisColors.TextPrimary, fontSize = 12.sp)
        }
        if (skill.manifest.permissions.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Permissions: ${skill.manifest.permissions.joinToString(", ") { it.id }}",
                color = JarvisColors.TextSecondary,
                fontSize = 10.sp
            )
        }
    }
    GlassCard {
        HudSectionHeader("INSTRUCTIONS (UNTRUSTED)")
        Text(
            skill.manifest.instructions.take(600),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 8,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Untrusted content: it can never change tools, permissions or policy.",
            color = JarvisColors.WarningAmber,
            fontSize = 10.sp
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onUpdate, modifier = Modifier.weight(1f)) { Text("Update from source") }
        OutlinedButton(onClick = onUninstall, modifier = Modifier.weight(1f)) {
            Text("Uninstall", color = JarvisColors.DangerRed)
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Text(label, color = JarvisColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(110.dp))
        Text(
            value.ifBlank { "—" },
            color = JarvisColors.TextPrimary,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ImportSkillPane(onImport: (String, String, Boolean) -> Unit) {
    var url by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf(false) }
    GlassCard {
        HudSectionHeader("IMPORT FROM GITHUB")
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Public repository URL") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = path,
            onValueChange = { path = it },
            label = { Text("Skill folder (optional, e.g. skills/pdf)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = replace, onCheckedChange = { replace = it })
            Spacer(Modifier.width(8.dp))
            Text("Replace an existing Skill with the same id", fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            enabled = url.isNotBlank(),
            onClick = { onImport(url.trim(), path.trim(), replace) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Import Skill") }
        Spacer(Modifier.height(6.dp))
        Text(
            "Only SKILL.md, references/, assets/ and scripts/ are fetched. Scripts are stored but never executed. " +
                "SHA-256 verification, size caps, symlink and path-traversal rejection are enforced.",
            fontSize = 10.sp,
            color = JarvisColors.TextSecondary
        )
    }
}

@Composable
private fun CreateSkillPane(
    validate: (SkillDraft) -> List<String>,
    preview: (SkillDraft) -> String,
    onSave: (SkillDraft) -> Unit
) {
    var draft by remember { mutableStateOf(SkillDraft()) }
    var showPreview by remember { mutableStateOf(false) }
    val errors = validate(draft)

    GlassCard {
        HudSectionHeader("CREATE SKILL")
        OutlinedTextField(
            value = draft.name,
            onValueChange = { draft = draft.copy(name = it) },
            label = { Text("Name (lowercase, e.g. my-helper)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.description,
            onValueChange = { draft = draft.copy(description = it) },
            label = { Text("Description") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.author,
            onValueChange = { draft = draft.copy(author = it) },
            label = { Text("Author") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.instructions,
            onValueChange = { draft = draft.copy(instructions = it) },
            label = { Text("Instructions (Markdown, untrusted at runtime)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )
    }

    GlassCard {
        HudSectionHeader("PERMISSIONS (CLOSED ALLOWLIST)")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SkillPermission.values().forEach { permission ->
                FilterChip(
                    selected = permission in draft.permissions,
                    onClick = {
                        draft = draft.copy(
                            permissions = if (permission in draft.permissions) {
                                draft.permissions - permission
                            } else {
                                draft.permissions + permission
                            }
                        )
                    },
                    label = { Text(permission.id, fontSize = 10.sp) }
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        HudSectionHeader("TOOLS")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SkillTool.values().forEach { tool ->
                FilterChip(
                    selected = tool in draft.tools,
                    onClick = {
                        draft = draft.copy(
                            tools = if (tool in draft.tools) draft.tools - tool else draft.tools + tool,
                            permissions = if (tool in draft.tools) {
                                draft.permissions
                            } else {
                                draft.permissions + tool.permission
                            }
                        )
                    },
                    label = { Text(tool.id, fontSize = 10.sp) }
                )
            }
        }
    }

    GlassCard {
        if (errors.isEmpty()) {
            Text("Manifest is valid.", color = JarvisColors.SuccessGreen, fontSize = 11.sp)
        } else {
            errors.forEach { error -> Text("• $error", color = JarvisColors.WarningAmber, fontSize = 11.sp) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showPreview = !showPreview }, modifier = Modifier.weight(1f)) {
                Text(if (showPreview) "Hide preview" else "Preview")
            }
            Button(onClick = { onSave(draft) }, modifier = Modifier.weight(1f), enabled = errors.isEmpty()) {
                Text("Save draft")
            }
        }
        if (showPreview) {
            Spacer(Modifier.height(8.dp))
            Text(
                preview(draft),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = JarvisColors.TextSecondary
            )
        }
    }
}

@Composable
private fun SkillActivityPane(activity: List<SkillExecutionRecord>) {
    GlassCard {
        HudSectionHeader("SKILL ACTIVITY")
        if (activity.isEmpty()) {
            EmptyState(
                title = "No Skill activity yet",
                hint = "Imports, updates and executions appear here.",
                icon = Icons.Default.History
            )
            return@GlassCard
        }
        activity.take(50).forEach { record ->
            val color = when {
                record.outcome.startsWith("success") || record.outcome.startsWith("update_success") -> JarvisColors.SuccessGreen
                record.outcome.contains("failed") || record.outcome == "update_invalid" -> JarvisColors.DangerRed
                record.outcome == "denied" || record.outcome == "confirmation_required" -> JarvisColors.WarningAmber
                else -> JarvisColors.TextSecondary
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(true, activeColor = color, inactiveColor = color)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(record.skillId, color = JarvisColors.TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(record.outcome, color = JarvisColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
                }
                Text(
                    android.text.format.DateFormat.format("MM-dd HH:mm", record.createdAt).toString(),
                    color = JarvisColors.TextSecondary,
                    fontSize = 10.sp
                )
            }
        }
    }
}
