package com.jarvisai.assistant.ui.screens

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerEvent
import com.jarvisai.assistant.domain.activity.LedgerFilter
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import com.jarvisai.assistant.presentation.ActivityTimelineViewModel
import com.jarvisai.assistant.ui.components.EmptyState
import com.jarvisai.assistant.ui.components.GlassCard
import com.jarvisai.assistant.ui.components.HudSectionHeader
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.MetricTile
import com.jarvisai.assistant.ui.components.StatusDot
import com.jarvisai.assistant.ui.theme.JarvisColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Activity Timeline: real local action ledger + existing Skill audit rows.
 * Every control performs its stated action; export never includes user secrets
 * or message content and clear removes only the local action ledger.
 */
@Composable
fun ActivityTimelineScreen(
    viewModel: ActivityTimelineViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val events by viewModel.events.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val summary by viewModel.summary.collectAsState()
    val message by viewModel.message.collectAsState()
    val confirmClear by viewModel.confirmClearVisible.collectAsState()
    val timeFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LaunchedEffect(viewModel) {
        viewModel.refreshSkillActivity()
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissClearHistory() },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Clear action history?", color = JarvisColors.DangerRed) },
            text = {
                Text(
                    "This permanently deletes only the local action ledger on this device. " +
                        "Skill audit history, conversations, notes, reminders, memory and " +
                        "installed Skills are kept.",
                    color = JarvisColors.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmClearHistory() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.DangerRed,
                        contentColor = JarvisColors.TextPrimary
                    )
                ) {
                    Text("Clear Ledger")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.dismissClearHistory() }) {
                    Text("Cancel", color = JarvisColors.TextSecondary)
                }
            }
        )
    }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "Activity Timeline",
                subtitle = "Local privacy-safe audit · on-device only",
                onBack = onBack
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                message?.let { text ->
                    GlassCard(borderColor = JarvisColors.NeonCyan.copy(alpha = 0.5f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = text,
                                modifier = Modifier.weight(1f),
                                color = JarvisColors.TextPrimary,
                                fontSize = 12.sp
                            )
                            TextButton(onClick = { viewModel.clearMessage() }) { Text("OK") }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("TOTAL", "${summary.total}", Modifier.weight(1f))
                    MetricTile(
                        "SUCCEEDED",
                        "${summary.succeeded}",
                        Modifier.weight(1f),
                        accent = JarvisColors.SuccessGreen
                    )
                    MetricTile(
                        "FAILED",
                        "${summary.failed}",
                        Modifier.weight(1f),
                        accent = JarvisColors.DangerRed
                    )
                }

                GlassCard {
                    HudSectionHeader("FILTERS")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TimelineFilterChip(
                            label = "All (${summary.total})",
                            selected = filter == LedgerFilter.ALL,
                            onClick = { viewModel.setFilter(LedgerFilter.ALL) }
                        )
                        TimelineFilterChip(
                            label = "Actions (${summary.actions})",
                            selected = filter == LedgerFilter.ACTIONS,
                            onClick = { viewModel.setFilter(LedgerFilter.ACTIONS) }
                        )
                        TimelineFilterChip(
                            label = "Confirmations (${summary.confirmations})",
                            selected = filter == LedgerFilter.CONFIRMATIONS,
                            onClick = { viewModel.setFilter(LedgerFilter.CONFIRMATIONS) }
                        )
                        TimelineFilterChip(
                            label = "Skills (${summary.skills})",
                            selected = filter == LedgerFilter.SKILLS,
                            onClick = { viewModel.setFilter(LedgerFilter.SKILLS) }
                        )
                        TimelineFilterChip(
                            label = "Provider (${summary.provider + summary.webResearch})",
                            selected = filter == LedgerFilter.PROVIDER,
                            onClick = { viewModel.setFilter(LedgerFilter.PROVIDER) }
                        )
                        TimelineFilterChip(
                            label = "Voice (${summary.voice})",
                            selected = filter == LedgerFilter.VOICE,
                            onClick = { viewModel.setFilter(LedgerFilter.VOICE) }
                        )
                        TimelineFilterChip(
                            label = "Privacy (${summary.privacy})",
                            selected = filter == LedgerFilter.PRIVACY,
                            onClick = { viewModel.setFilter(LedgerFilter.PRIVACY) }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Awaiting confirmation: ${summary.awaitingConfirmation} · " +
                            "Confirmed: ${summary.confirmed} · Cancelled: ${summary.cancelled}",
                        color = JarvisColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }

                GlassCard {
                    HudSectionHeader("PRIVACY & CONTROLS")
                    Text(
                        "Only allowlisted action labels, outcomes and timestamps are stored. " +
                            "Prompts, messages, phone numbers, contacts, notes, search queries " +
                            "and API keys are never written to the ledger or export.",
                        color = JarvisColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val json = viewModel.exportJson()
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "JARVIS AI Activity Timeline Export")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                context.startActivity(
                                    Intent.createChooser(share, "Export JARVIS activity timeline")
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.refreshSkillActivity()
                                viewModel.clearMessage()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Refresh")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.requestClearHistory() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear History", color = JarvisColors.DangerRed)
                    }
                }

                if (events.isEmpty()) {
                    GlassCard {
                        EmptyState(
                            title = if (filter == LedgerFilter.ALL) {
                                "No activity recorded yet"
                            } else {
                                "No matching activity"
                            },
                            hint = "Device actions, sensitive confirmations and Skill audit events appear here.",
                            icon = Icons.Default.History
                        )
                    }
                } else {
                    events.forEach { event ->
                        TimelineEventCard(event = event, timeFormat = timeFormat)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun TimelineFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 10.sp) }
    )
}

@Composable
private fun TimelineEventCard(
    event: LedgerEvent,
    timeFormat: SimpleDateFormat
) {
    val color = when (event.outcome) {
        LedgerOutcome.SUCCEEDED, LedgerOutcome.CONFIRMED -> JarvisColors.SuccessGreen
        LedgerOutcome.FAILED -> JarvisColors.DangerRed
        LedgerOutcome.AWAITING_CONFIRMATION -> JarvisColors.WarningAmber
        LedgerOutcome.CANCELLED -> JarvisColors.TextSecondary
    }
    GlassCard(borderColor = color.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(active = true, activeColor = color, inactiveColor = color)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.label,
                    color = JarvisColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${categoryLabel(event.category)} · ${outcomeLabel(event.outcome)}",
                    color = color,
                    fontSize = 10.sp,
                    maxLines = 1
                )
                event.skillId?.takeIf { it.isNotBlank() }?.let { skillId ->
                    Text(
                        text = "Skill: $skillId",
                        color = JarvisColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = timeFormat.format(Date(event.timestampMillis)),
                color = JarvisColors.TextSecondary,
                fontSize = 10.sp,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

private fun categoryLabel(category: LedgerCategory): String = when (category) {
    LedgerCategory.ACTION -> "Device action"
    LedgerCategory.CONFIRMATION -> "Confirmation"
    LedgerCategory.SKILL -> "Skill audit"
}

private fun outcomeLabel(outcome: LedgerOutcome): String = when (outcome) {
    LedgerOutcome.SUCCEEDED -> "Succeeded"
    LedgerOutcome.FAILED -> "Failed"
    LedgerOutcome.AWAITING_CONFIRMATION -> "Awaiting confirmation"
    LedgerOutcome.CONFIRMED -> "Confirmed"
    LedgerOutcome.CANCELLED -> "Cancelled"
}
