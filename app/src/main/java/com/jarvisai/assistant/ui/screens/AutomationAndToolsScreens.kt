package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.permissions.PermissionDashboardHelper
import com.jarvisai.assistant.presentation.AutomationViewModel
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.ProductivityViewModel
import com.jarvisai.assistant.ui.components.*
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.utils.VisionScannerHelper
import kotlinx.coroutines.launch

@Composable
fun PhoneAutomationDashboardScreen(
    automationViewModel: AutomationViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val flashlightOn by automationViewModel.flashlightOn.collectAsState()
    val outcome by automationViewModel.lastOutcome.collectAsState()
    val auditLog by automationViewModel.auditLog.collectAsState()
    var auditQuery by remember { mutableStateOf("") }
    var auditStatusFilter by remember { mutableStateOf<AutomationFilter.Status?>(null) }
    val auditRows = auditLog.map {
        AutomationFilter.Row(
            actionId = it.actionId,
            label = it.intentLabel,
            message = it.message,
            success = it.success,
            pendingConfirmation = it.pendingConfirmation,
            timestampMillis = it.timestampMillis
        )
    }
    var volumePct by remember { mutableFloatStateOf(automationViewModel.getVolumePercent().toFloat()) }
    var brightnessPct by remember { mutableFloatStateOf(automationViewModel.getBrightnessPercent().toFloat()) }
    var ytQuery by remember { mutableStateOf("") }
    var callTarget by remember { mutableStateOf("") }
    var smsRecipient by remember { mutableStateOf("") }
    var smsBody by remember { mutableStateOf("") }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) automationViewModel.toggleFlashlight()
    }

    outcome?.pendingConfirmation?.let { pending ->
        SensitiveActionDialog(
            action = pending,
            onConfirm = { automationViewModel.confirmAction(pending) },
            onDismiss = { automationViewModel.dismissPending() }
        )
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(
                title = "Phone Automation",
                subtitle = "Android-Compliant System & Media Controls",
                onBack = onBack
            )

            outcome?.let { res ->
                GlassCard(borderColor = if (res.success) JarvisColors.NeonCyan else JarvisColors.WarningAmber) {
                    Text(res.message, color = if (res.success) JarvisColors.NeonCyan else JarvisColors.WarningAmber, fontSize = 13.sp)
                }
            }

            // ---------- Activity Center: real execution history only ----------
            GlassCard {
                Text("ACTIVITY CENTER", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                val summary = AutomationFilter.summarize(auditRows)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(active = true, activeColor = JarvisColors.SuccessGreen, inactiveColor = JarvisColors.SuccessGreen, label = "${summary.success} ok")
                    Spacer(Modifier.width(10.dp))
                    StatusDot(active = true, activeColor = JarvisColors.DangerRed, inactiveColor = JarvisColors.DangerRed, label = "${summary.failed} failed")
                    Spacer(Modifier.width(10.dp))
                    StatusDot(active = true, activeColor = JarvisColors.WarningAmber, inactiveColor = JarvisColors.WarningAmber, label = "${summary.awaitingConfirmation} pending")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = auditQuery,
                    onValueChange = { auditQuery = it },
                    label = { Text("Search activity") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = auditStatusFilter == null,
                        onClick = { auditStatusFilter = null },
                        label = { Text("All") }
                    )
                    AutomationFilter.Status.values().forEach { status ->
                        FilterChip(
                            selected = auditStatusFilter == status,
                            onClick = {
                                auditStatusFilter = if (auditStatusFilter == status) null else status
                            },
                            label = { Text(AutomationFilter.statusLabel(status)) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                val visible = AutomationFilter.filter(auditRows, auditQuery, auditStatusFilter)
                if (visible.isEmpty()) {
                    EmptyState(
                        title = if (auditRows.isEmpty()) "No automation activity yet" else "No activity matches",
                        hint = if (auditRows.isEmpty()) {
                            "Executed device actions will appear here."
                        } else {
                            "Try another word or clear the filter."
                        }
                    )
                } else {
                    visible.take(20).forEach { entry ->
                        val status = AutomationFilter.statusOf(entry)
                        val color = when (status) {
                            AutomationFilter.Status.SUCCESS -> JarvisColors.SuccessGreen
                            AutomationFilter.Status.FAILED -> JarvisColors.DangerRed
                            AutomationFilter.Status.AWAITING_CONFIRMATION -> JarvisColors.WarningAmber
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusDot(active = true, activeColor = color, inactiveColor = color)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.label,
                                    color = JarvisColors.TextPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    entry.message,
                                    color = JarvisColors.TextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                android.text.format.DateFormat.format("HH:mm:ss", entry.timestampMillis).toString(),
                                color = JarvisColors.TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "History is kept in memory for this app session (last 50 actions) and cannot be cleared separately.",
                    fontSize = 10.sp,
                    color = JarvisColors.TextSecondary
                )
            }

            GlassCard {
                Text("MEDIA VOLUME: ${volumePct.toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = volumePct,
                    onValueChange = {
                        volumePct = it
                        automationViewModel.setVolumePercent(it.toInt())
                    },
                    valueRange = 0f..100f
                )
                Spacer(Modifier.height(8.dp))
                Text("SCREEN BRIGHTNESS: ${brightnessPct.toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = brightnessPct,
                    onValueChange = {
                        brightnessPct = it
                        automationViewModel.setBrightnessPercent(it.toInt())
                    },
                    valueRange = 5f..100f
                )
            }

            GlassCard {
                Text("HARDWARE & SYSTEM PANELS", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                automationViewModel.toggleFlashlight()
                            } else {
                                cameraLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                    ) {
                        Text(if (flashlightOn) "Torch OFF" else "Torch ON")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.checkBattery() }
                    ) {
                        Text("Battery Info")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenWifiSettings) }
                    ) {
                        Text("Wi-Fi Panel")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenBluetoothSettings) }
                    ) {
                        Text("Bluetooth")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.TakeScreenshot) }
                    ) {
                        Text("Screenshot")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenPowerMenu) }
                    ) {
                        Text("Power Dialog")
                    }
                }
            }

            GlassCard {
                Text("YOUTUBE & INSTAGRAM", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = ytQuery,
                    onValueChange = { ytQuery = it },
                    label = { Text("YouTube Search Query") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (ytQuery.isNotBlank()) automationViewModel.runIntent(AssistantIntent.SearchYouTube(ytQuery))
                            else automationViewModel.runIntent(AssistantIntent.OpenYouTube)
                        }
                    ) {
                        Text("YouTube")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.MediaPlayPause) }
                    ) {
                        Text("Play/Pause")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenInstagram) }
                    ) {
                        Text("Reels")
                    }
                }
            }

            GlassCard {
                Text("CONFIRMED CALLS & SMS", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = callTarget,
                    onValueChange = { callTarget = it },
                    label = { Text("Phone Number") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    enabled = callTarget.isNotBlank(),
                    onClick = { automationViewModel.runIntent(AssistantIntent.CallContactConfirm(callTarget)) }
                ) {
                    Text("Place Confirmed Call")
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = smsRecipient,
                    onValueChange = { smsRecipient = it },
                    label = { Text("SMS Recipient") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = smsBody,
                    onValueChange = { smsBody = it },
                    label = { Text("SMS Body") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    enabled = smsRecipient.isNotBlank(),
                    onClick = { automationViewModel.runIntent(AssistantIntent.SendSmsConfirm(smsRecipient, smsBody)) }
                ) {
                    Text("Compose Confirmed SMS")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun PermissionDashboardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var snap by remember { mutableStateOf(PermissionDashboardHelper.snapshot(context)) }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        snap = PermissionDashboardHelper.snapshot(context)
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JarvisTopBar(
                title = "Permission Dashboard",
                subtitle = "Runtime & Special Android Consent Status",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { snap = PermissionDashboardHelper.snapshot(context) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = JarvisColors.NeonCyan)
                    }
                }
            )

            PermissionRowCard("Microphone (RECORD_AUDIO)", "Speech recognition & wake-word service", snap.microphoneGranted) {
                runtimePermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
            PermissionRowCard("Camera (CAMERA)", "Flashlight torch, OCR, and QR scanner", snap.cameraGranted) {
                runtimePermLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            }
            PermissionRowCard("Notifications (POST_NOTIFICATIONS)", "Foreground voice & orb notifications", snap.notificationsGranted) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runtimePermLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }
            PermissionRowCard("Phone Calls (CALL_PHONE)", "Direct dialing after confirmation dialog", snap.callPhoneGranted) {
                runtimePermLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE))
            }
            PermissionRowCard("Floating Overlay (SYSTEM_ALERT_WINDOW)", "Floating holographic orb above apps", snap.overlayGranted) {
                PermissionDashboardHelper.openOverlaySettings(context)
            }
            PermissionRowCard("Modify System Settings (WRITE_SETTINGS)", "Screen brightness control", snap.writeSettingsGranted) {
                PermissionDashboardHelper.openWriteSettings(context)
            }
            PermissionRowCard("Accessibility Service (User Consent)", "Screenshot & power dialog global actions", snap.accessibilityEnabled) {
                PermissionDashboardHelper.openAccessibilitySettings(context)
            }
            PermissionRowCard("Notification Listener (Optional)", "Read recent notifications on demand", snap.notificationListenerEnabled) {
                PermissionDashboardHelper.openNotificationListenerSettings(context)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionRowCard(
    title: String,
    desc: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(desc, fontSize = 12.sp, color = JarvisColors.TextSecondary)
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(if (granted) "Granted" else "Needed", granted)
        }
        if (!granted) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onAction) { Text("Grant / Configure") }
        }
    }
}

@Composable
fun NotesRemindersScreen(
    productivityViewModel: ProductivityViewModel,
    onBack: () -> Unit
) {
    val notes by productivityViewModel.notes.collectAsState()
    val reminders by productivityViewModel.reminders.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var remTitle by remember { mutableStateOf("") }
    var remMins by remember { mutableStateOf("15") }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(title = "Notes & Reminders", onBack = onBack)

            TabRow(selectedTabIndex = tab, containerColor = JarvisColors.SurfaceDark) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Notes (${notes.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Reminders (${reminders.size})") })
            }

            if (tab == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item {
                        GlassCard {
                            OutlinedTextField(noteTitle, { noteTitle = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(noteBody, { noteBody = it }, label = { Text("Note Content") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                if (noteBody.isNotBlank()) {
                                    productivityViewModel.addNote(noteTitle, noteBody)
                                    noteTitle = ""; noteBody = ""
                                }
                            }) { Text("Save Note") }
                        }
                    }
                    items(notes, key = { it.id }) { note ->
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(note.title, fontWeight = FontWeight.Bold, color = JarvisColors.NeonCyan)
                                    Text(note.content, style = MaterialTheme.typography.bodyMedium)
                                }
                                IconButton(onClick = { productivityViewModel.deleteNote(note) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item {
                        GlassCard {
                            OutlinedTextField(remTitle, { remTitle = it }, label = { Text("Reminder") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(remMins, { remMins = it }, label = { Text("In Minutes") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                if (remTitle.isNotBlank()) {
                                    productivityViewModel.addReminder(remTitle, remMins.toLongOrNull() ?: 15L)
                                    remTitle = ""
                                }
                            }) { Text("Add Reminder") }
                        }
                    }
                    items(reminders, key = { it.id }) { rem ->
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = rem.isCompleted, onCheckedChange = { productivityViewModel.toggleReminder(rem) })
                                Column(Modifier.weight(1f)) {
                                    Text(rem.title, fontWeight = FontWeight.SemiBold)
                                    Text("Due: ${VisionScannerHelper.formatTimestamp(rem.triggerAtMillis)}", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                                }
                                IconButton(onClick = { productivityViewModel.deleteReminder(rem) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConversationHistoryScreen(
    chatViewModel: ChatViewModel,
    onOpenConversation: (Long) -> Unit,
    onBack: () -> Unit
) {
    val conversations by chatViewModel.conversations.collectAsState()

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(title = "Conversation History", subtitle = "${conversations.size} Stored Sessions", onBack = onBack)

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (conversations.isEmpty()) {
                    item {
                        GlassCard {
                            Text("No saved conversations yet. Start chatting in AI Chat Console!", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(conversations, key = { it.id }) { conv ->
                    GlassCard(onClick = {
                        chatViewModel.selectConversation(conv.id)
                        onOpenConversation(conv.id)
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(conv.title, fontWeight = FontWeight.Bold, color = JarvisColors.NeonCyan)
                                Text("${conv.providerId.uppercase()} • ${conv.modelName} • ${VisionScannerHelper.formatTimestamp(conv.updatedAt)}", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                            }
                            IconButton(onClick = { chatViewModel.deleteConversation(conv.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OcrQrToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ocrResult by remember { mutableStateOf("Pick an image to extract text via on-device Google ML Kit OCR.") }
    var qrResults by remember { mutableStateOf<List<String>>(emptyList()) }

    val ocrPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                ocrResult = "Processing image..."
                VisionScannerHelper.recognizeTextFromUri(context, uri).fold(
                    onSuccess = { ocrResult = it },
                    onFailure = { ocrResult = "OCR failed: ${it.message}" }
                )
            }
        }
    }

    val qrPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                VisionScannerHelper.scanQrFromUri(context, uri).fold(
                    onSuccess = { qrResults = it.ifEmpty { listOf("No QR or barcode found in image.") } },
                    onFailure = { qrResults = listOf("QR scan failed: ${it.message}") }
                )
            }
        }
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(title = "OCR & QR Vision Scanner", subtitle = "On-Device ML Kit", onBack = onBack)

            GlassCard {
                Text("TEXT RECOGNITION (OCR)", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { ocrPicker.launch("image/*") }) {
                    Text("Select Image for OCR")
                }
                Spacer(Modifier.height(10.dp))
                Text(ocrResult, style = MaterialTheme.typography.bodyMedium)
            }

            GlassCard {
                Text("QR & BARCODE SCANNER", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { qrPicker.launch("image/*") }) {
                    Text("Select Image with QR Code")
                }
                Spacer(Modifier.height(10.dp))
                qrResults.forEach { code ->
                    Text("• $code", color = JarvisColors.NeonCyan, modifier = Modifier.padding(vertical = 2.dp))
                    if (code.startsWith("http://") || code.startsWith("https://")) {
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) {
                            Text("Open URL")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WebResearchScreen(
    productivityViewModel: ProductivityViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val result by productivityViewModel.researchResult.collectAsState()
    val loading by productivityViewModel.researchLoading.collectAsState()
    var query by remember { mutableStateOf("") }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(title = "Web Research Engine", subtitle = "DuckDuckGo & Wikipedia Instant Lookup", onBack = onBack)

            GlassCard {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Enter Research Topic") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = query.isNotBlank() && !loading,
                    onClick = { productivityViewModel.runWebResearch(query) }
                ) {
                    Text(if (loading) "Researching..." else "Search Live Web")
                }
            }

            result?.let { res ->
                GlassCard(borderColor = JarvisColors.NeonCyan) {
                    Text(res.sourceTitle, style = MaterialTheme.typography.titleMedium, color = JarvisColors.NeonCyan)
                    Spacer(Modifier.height(6.dp))
                    Text(res.summary, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.sourceUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) {
                        Text("Open Source Page")
                    }
                }
            }
        }
    }
}
