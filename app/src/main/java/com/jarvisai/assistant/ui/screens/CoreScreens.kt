package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.R
import com.jarvisai.assistant.data.preferences.AssistantAvatarMode
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.domain.AssistantAgent
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.permissions.PermissionDashboardHelper
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.ProductivityViewModel
import com.jarvisai.assistant.presentation.SettingsViewModel
import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.services.FloatingOrbService
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.services.VoiceWakeWordService
import com.jarvisai.assistant.services.WakeWordPhase
import com.jarvisai.assistant.services.WakeWordPolicy
import com.jarvisai.assistant.ui.components.*
import com.jarvisai.assistant.ui.theme.JarvisColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SplashScreen(
    onboardingCompleted: Boolean,
    onNavigateNext: (String) -> Unit
) {
    LaunchedEffect(onboardingCompleted) {
        delay(1200)
        onNavigateNext(if (onboardingCompleted) JarvisRoutes.HOME else JarvisRoutes.ONBOARDING)
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.jarvis_splash_logo),
                contentDescription = "JARVIS AI",
                modifier = Modifier.size(160.dp)
            )
            Spacer(Modifier.height(20.dp))
            Text("JARVIS AI", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(6.dp))
            Text("HOLOGRAPHIC PERSONAL ASSISTANT", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(28.dp))
            CircularProgressIndicator(color = JarvisColors.NeonCyan, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
fun OnboardingScreen(
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val steps = listOf(
        Triple(
            "Meet JARVIS AI",
            "A futuristic multi-provider AI assistant powered by Android Keystore encryption, streaming inference, and ElevenLabs voice synthesis.",
            R.drawable.jarvis_logo
        ),
        Triple(
            "Multilingual & Floating Orb",
            "Speak naturally in English, Bengali, or Hindi. Activate the floating holographic orb to summon JARVIS over any app.",
            R.drawable.jarvis_orb
        ),
        Triple(
            "Privacy & Explicit Consent",
            "Your API keys remain encrypted on this device. Calls, SMS, Accessibility, and Overlay features only operate with your explicit permission.",
            R.drawable.jarvis_splash_logo
        )
    )

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(16.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(steps[step].third),
                    contentDescription = null,
                    modifier = Modifier.size(190.dp)
                )
                Spacer(Modifier.height(28.dp))
                Text(
                    steps[step].first,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    steps[step].second,
                    style = MaterialTheme.typography.bodyLarge,
                    color = JarvisColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onFinish) {
                    Text("Skip", color = JarvisColors.TextSecondary)
                }
                Text("${step + 1} / ${steps.size}", style = MaterialTheme.typography.labelMedium)
                Button(
                    onClick = {
                        if (step < steps.lastIndex) step++ else onFinish()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.NeonCyan,
                        contentColor = JarvisColors.Obsidian
                    )
                ) {
                    Text(if (step < steps.lastIndex) "Next" else "Launch JARVIS")
                }
            }
        }
    }
}

/** -------------------------------------------------------------------------- */
/**  NEW AI COMMAND CENTER DASHBOARD                                           */
/** -------------------------------------------------------------------------- */

/** A transcript entry sourced from real conversation history. */
private data class TranscriptEntry(
    val role: String,
    val content: String,
    val providerName: String? = null
)

@Composable
fun HomeDashboardScreen(
    settings: JarvisSettings,
    providerModel: String,
    onAvatarModeSelected: (AssistantAvatarMode) -> Unit,
    chatViewModel: ChatViewModel,
    productivityViewModel: ProductivityViewModel,
    onNavigate: (String) -> Unit,
    onOpenModuleLauncher: () -> Unit
) {
    val context = LocalContext.current
    val uiState by chatViewModel.uiState.collectAsState()
    val messages by chatViewModel.activeMessages.collectAsState()
    val conversations by chatViewModel.conversations.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val isSpeaking by chatViewModel.isSpeaking.collectAsState()
    val rmsLevel by chatViewModel.rmsLevel.collectAsState()
    val partialTranscript by chatViewModel.partialTranscript.collectAsState()
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val voiceStatus by chatViewModel.voiceStatus.collectAsState()
    val voiceSession by chatViewModel.voiceSession.collectAsState()
    val wakeStatus by ServiceStatusBus.wake.collectAsState()
    val networkAvailability = remember(context) { NetworkAvailability(context) }
    val networkFlow = remember(networkAvailability) { networkAvailability.observeValidatedInternet() }
    val hasInternet by networkFlow.collectAsState(initial = networkAvailability.hasValidatedInternet())

    val notes by productivityViewModel.notes.collectAsState()
    val reminders by productivityViewModel.reminders.collectAsState()
    val termuxConnection by TermuxConnectionBus.state.collectAsState()

    // Real battery reading from the sticky battery broadcast; never simulated.
    val batteryLabel = remember(context) {
        runCatching {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0 && scale > 0) "${level * 100 / scale}%${if (charging) " ⚡" else ""}" else "Unknown"
        }.getOrDefault("Unknown")
    }

    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val dayFormat = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    // Camera permission is re-checked on resume so the VISION module status is honest.
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val appBrainState = OrbStateReducer.resolve(
        isListening = isListening,
        isSpeaking = isSpeaking,
        isGenerating = uiState.isGenerating,
        hasStreamedOutput = uiState.streamingBuffer.isNotEmpty(),
        status = uiState.statusBanner,
        hasError = uiState.errorBanner != null,
        useSpeakingState = true
    )
    val wakePhase = WakeWordPolicy.phaseFor(wakeStatus)
    val wakeOrb = WakeWordPolicy.orbStateFor(wakePhase)
    val brainState = when {
        appBrainState != OrbVisualState.IDLE &&
            !(appBrainState == OrbVisualState.OFFLINE && hasInternet) -> appBrainState
        wakeOrb != null -> wakeOrb
        !hasInternet -> OrbVisualState.OFFLINE
        else -> orbState
    }
    val coreAccent = coreAccentColor(brainState)

    // One detail string derived from the same state that drives the core pill,
    // so the core, voice deck and wake indicators can never disagree.
    val coreDetail = when {
        uiState.errorBanner != null -> uiState.errorBanner.orEmpty()
        brainState == OrbVisualState.ERROR -> "Attention needed — tap LOG for diagnostics."
        isListening -> partialTranscript.ifBlank { "Listening in ${settings.language.displayName}…" }
        isSpeaking -> "JARVIS is speaking — tap STOP AI to interrupt."
        uiState.isGenerating -> uiState.streamingBuffer.ifBlank { uiState.statusBanner }
        wakePhase == WakeWordPhase.FOLLOW_UP -> "Wake word heard — listening for your instruction."
        wakePhase == WakeWordPhase.LISTENING -> wakeStatus.detail
        wakePhase == WakeWordPhase.PERMISSION_REQUIRED -> "Microphone permission required for wake word."
        wakePhase == WakeWordPhase.ERROR -> wakeStatus.detail.ifBlank { "Wake-word service error." }
        brainState == OrbVisualState.OFFLINE -> "Offline — local commands ready, cloud AI unavailable."
        else -> uiState.statusBanner
    }

    // Real-state brain presentation for the dashboard hero. No simulated states:
    // HEARING needs a partial transcript, SPEAKING the actual TTS state, etc.
    val brainPresentationState = BrainStateMapper.map(
        BrainStateInput(
            orbVisualState = brainState,
            voicePhase = voiceSession.phase,
            wakeServiceState = wakeStatus.state,
            partialTranscript = partialTranscript,
            isGenerating = uiState.isGenerating,
            isSpeaking = isSpeaking,
            hasError = uiState.errorBanner != null,
            // No public sequence-execution signal exists yet; EXECUTING is never faked.
            isExecuting = false
        )
    )

    val modules = remember {
        val iconsById = mapOf(
            "MEMORY" to Icons.Default.Archive,
            "CHAT" to Icons.Default.Chat,
            "SOUL" to Icons.Default.Face,
            "SETTING" to Icons.Default.Settings
        )
        jarvisCoreModuleSpecs().map { spec ->
            DashboardModule(spec.id, spec.title, iconsById.getValue(spec.id), spec.route, spec.accent)
        }
    }
    var selectedModule by remember { mutableStateOf<String?>(null) }

    val moduleStatuses = remember(
        settings.memoryEnabled,
        hasInternet,
        cameraGranted,
        voiceStatus.delivery,
        settings.activeProvider
    ) {
        mapOf(
            "MEMORY" to if (settings.memoryEnabled) "Memory on" else "Memory off",
            "CHAT" to if (hasInternet) settings.activeProvider.displayName else "Offline · local only",
            "SOUL" to "Personality & preferences",
            "SETTING" to settings.activeProvider.displayName
        )
    }

    val onMicTap: () -> Unit = {
        if (isListening) {
            chatViewModel.stopVoiceCapture()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
        } else {
            onNavigate(JarvisRoutes.VOICE_ASSISTANT)
        }
    }

    val transcriptListState = rememberLazyListState()
    val transcriptItemCount = messages.size + if (uiState.isGenerating) 1 else 0
    LaunchedEffect(transcriptItemCount) {
        // Follow new messages only while the user is already at the bottom.
        if (transcriptItemCount > 0 && !transcriptListState.canScrollForward) {
            transcriptListState.animateScrollToItem(transcriptItemCount - 1)
        }
    }

    val openReminders = reminders.filter { !it.isCompleted }.take(3)
    val completedCount = reminders.count { it.isCompleted }

    data class ActivityItem(val title: String, val timeMillis: Long, val route: String, val conversationId: Long?)
    val activities = remember(notes, conversations) {
        val items = mutableListOf<ActivityItem>()
        notes.forEach { note ->
            items += ActivityItem(
                title = note.title.ifBlank { "Untitled note" },
                timeMillis = note.updatedAt,
                route = JarvisRoutes.NOTES_REMINDERS,
                conversationId = null
            )
        }
        conversations.firstOrNull()?.let { conversation ->
            items += ActivityItem(
                title = conversation.title.ifBlank { "Conversation" },
                timeMillis = conversation.updatedAt,
                route = JarvisRoutes.CHAT,
                conversationId = conversation.id
            )
        }
        items.sortedByDescending { it.timeMillis }.take(3)
    }

    val wakePillLabel = when (wakeStatus.state) {
        AssistantServiceState.RUNNING -> "WAKE ON"
        AssistantServiceState.PAUSED -> "WAKE PAUSED"
        AssistantServiceState.PERMISSION_REQUIRED -> "WAKE NEEDS MIC"
        AssistantServiceState.STOPPED -> "WAKE OFF"
    }

    JarvisHudBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val transcriptHeight = (maxHeight * 0.20f).coerceIn(132.dp, 178.dp)
            val coreHeight = (maxHeight * 0.40f).coerceIn(300.dp, 368.dp)
            val bottomHeight = (maxHeight * 0.20f).coerceIn(134.dp, 174.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // ---------- Header ----------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.jarvis_logo),
                        contentDescription = "JARVIS Logo",
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onNavigate(JarvisRoutes.PROVIDER_SETTINGS) }
                            .semantics { contentDescription = "Provider settings" }
                    ) {
                        Text(
                            text = "JARVIS AI",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = JarvisColors.TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = "${settings.activeProvider.displayName} • $providerModel",
                            style = MaterialTheme.typography.labelSmall,
                            color = JarvisColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) },
                        shape = RoundedCornerShape(50),
                        color = JarvisColors.SuccessGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, JarvisColors.SuccessGreen.copy(alpha = 0.55f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = "System log and diagnostics",
                                tint = JarvisColors.SuccessGreen,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "LOG",
                                color = JarvisColors.SuccessGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ConnectionStatusChip(hasInternet = hasInternet)
                    val wakeActive = wakeStatus.state == AssistantServiceState.RUNNING
                    val wakeColor = if (wakeActive) JarvisColors.NeonCyan else JarvisColors.TextSecondary
                    Surface(
                        onClick = { onNavigate(JarvisRoutes.HOLOGRAPHIC_ORB) },
                        shape = RoundedCornerShape(50),
                        color = wakeColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, wakeColor.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = wakePillLabel,
                            color = wakeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    ModuleLauncherButton(onClick = onOpenModuleLauncher)
                }

                Spacer(Modifier.height(10.dp))

                // ---------- Brain hero: animated, real state only ----------
                BrainHeroCard(
                    state = brainPresentationState,
                    detail = coreDetail,
                    waveform = rmsLevel,
                    lowPerformance = lowPower,
                    onOpenVoice = { onNavigate(JarvisRoutes.VOICE_ASSISTANT) },
                    modifier = Modifier.padding(horizontal = 14.dp)
                )

                Spacer(Modifier.height(10.dp))

                // ---------- Live Transcript ----------
                val transcriptActive = uiState.isGenerating || isListening || isSpeaking || uiState.errorBanner != null
                Surface(
                    onClick = { onNavigate(JarvisRoutes.CHAT) },
                    shape = RoundedCornerShape(16.dp),
                    color = JarvisColors.GlassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (transcriptActive) JarvisColors.GlassBorderActive else JarvisColors.GlassBorder
                    ),
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .fillMaxWidth()
                        .height(transcriptHeight)
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "LIVE TRANSCRIPT",
                                style = MaterialTheme.typography.labelMedium,
                                color = JarvisColors.NeonCyan
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "AI CHAT",
                                style = MaterialTheme.typography.labelSmall,
                                color = JarvisColors.TextSecondary
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = JarvisColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        uiState.errorBanner?.let { errorText ->
                            ErrorBanner(
                                message = errorText,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                        if (messages.isEmpty() && !uiState.isGenerating) {
                            Text(
                                text = "No conversation yet. Tap to open AI Chat and start speaking or typing in English, বাংলা, or हिन्दी.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = JarvisColors.TextSecondary
                            )
                        } else {
                            LazyColumn(
                                state = transcriptListState,
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(messages, key = { it.id }) { msg ->
                                    TranscriptMessage(
                                        sender = msg.role,
                                        text = msg.content,
                                        isUser = msg.role == "user",
                                        accent = if (msg.role == "user") JarvisColors.ModuleChat else JarvisColors.ModuleMemory
                                    )
                                }
                                if (uiState.isGenerating) {
                                    item {
                                        TranscriptMessage(
                                            sender = "JARVIS",
                                            text = uiState.streamingBuffer.ifBlank {
                                                "Connecting to ${settings.activeProvider.displayName}…"
                                            },
                                            isUser = false,
                                            accent = JarvisColors.ModuleMemory
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // ---------- Connected AI Core ----------
                AiCoreStage(
                    state = brainState,
                    rmsLevel = rmsLevel,
                    lowPower = lowPower,
                    avatarMode = settings.avatarMode,
                    onAvatarModeSelected = onAvatarModeSelected,
                    followUpActive = wakePhase == WakeWordPhase.FOLLOW_UP,
                    modules = modules,
                    moduleStatuses = moduleStatuses,
                    selectedModule = selectedModule,
                    onModuleClick = { moduleId ->
                        selectedModule = moduleId
                        val route = modules.firstOrNull { it.id == moduleId }?.route
                        if (route != null) onNavigate(route)
                    },
                    onCoreClick = onMicTap,
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .fillMaxWidth()
                        .height(coreHeight)
                )

                Spacer(Modifier.height(10.dp))

                // ---------- Voice control deck ----------
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = JarvisColors.GlassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isListening || isSpeaking) coreAccent.copy(alpha = 0.7f) else JarvisColors.GlassBorder
                    ),
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isListening) JarvisColors.DangerRed.copy(alpha = 0.18f)
                                    else JarvisColors.NeonCyan.copy(alpha = 0.12f)
                                )
                                .border(
                                    BorderStroke(
                                        1.5.dp,
                                        if (isListening) JarvisColors.DangerRed else JarvisColors.NeonCyan
                                    ),
                                    CircleShape
                                )
                                .clickable { onMicTap() }
                                .semantics {
                                    contentDescription =
                                        if (isListening) "Stop listening" else "Start listening"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = null,
                                tint = if (isListening) JarvisColors.DangerRed else JarvisColors.NeonCyan,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = coreStatusLabel(brainState),
                                style = MaterialTheme.typography.labelMedium,
                                color = coreAccent,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = coreDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = JarvisColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        StopAiButton(
                            onClick = { chatViewModel.stopSpeaking() },
                            isActive = isSpeaking,
                            modifier = Modifier.width(96.dp).height(46.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // ---------- QUICK ACTIONS ----------
                QuickActionsGrid(onAction = { route -> onNavigate(route) })

                Spacer(Modifier.height(8.dp))

                // ---------- SYSTEM STATUS ----------
                SystemStatusCards(
                    providerLabel = settings.activeProvider.displayName,
                    termuxLabel = termuxConnection.statusLabel,
                    memoryEnabled = settings.memoryEnabled,
                    wakeLabel = when (wakeStatus.state) {
                        AssistantServiceState.RUNNING -> "Running"
                        AssistantServiceState.PAUSED -> "Paused"
                        AssistantServiceState.PERMISSION_REQUIRED -> "Needs mic"
                        AssistantServiceState.STOPPED -> "Stopped"
                    },
                    networkLabel = if (hasInternet) "Online" else "Offline",
                    batteryLabel = batteryLabel,
                    onNavigate = { onNavigate(it) }
                )

                Spacer(Modifier.height(8.dp))

                // ---------- LIVE AI ACTIVITY ----------
                LiveAiActivityPanel(
                    listening = isListening,
                    partialTranscript = partialTranscript,
                    thinking = uiState.isGenerating,
                    awaitingConfirmation = uiState.pendingSensitiveAction != null,
                    speaking = isSpeaking,
                    recentActions = activities.map { it.title }
                )

                Spacer(Modifier.height(10.dp))

                // ---------- Today's Tasks | Recent Activity ----------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = JarvisColors.GlassSurface,
                        border = BorderStroke(1.dp, JarvisColors.GlassBorder),
                        modifier = Modifier.weight(1f).height(bottomHeight)
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "TODAY'S TASKS",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = JarvisColors.ModuleAutomation,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1
                                )
                                Surface(
                                    onClick = { onNavigate(JarvisRoutes.NOTES_REMINDERS) },
                                    shape = RoundedCornerShape(50),
                                    color = JarvisColors.ModuleAutomation.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, JarvisColors.ModuleAutomation.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "${reminders.count { !it.isCompleted }} open",
                                        color = JarvisColors.ModuleAutomation,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            if (openReminders.isEmpty()) {
                                EmptyState(
                                    title = if (reminders.isEmpty()) "No tasks yet" else "All tasks done",
                                    hint = if (reminders.isEmpty()) {
                                        "Tap to add one in Notes & Tasks."
                                    } else {
                                        "$completedCount completed."
                                    }
                                )
                            } else {
                                openReminders.forEach { reminder ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onNavigate(JarvisRoutes.NOTES_REMINDERS) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .border(
                                                    BorderStroke(1.5.dp, JarvisColors.ModuleAutomation),
                                                    CircleShape
                                                )
                                                .clickable { productivityViewModel.toggleReminder(reminder) }
                                                .semantics {
                                                    contentDescription = "Complete task ${reminder.title}"
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (reminder.isCompleted) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = JarvisColors.ModuleAutomation,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(9.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = reminder.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = JarvisColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = timeFormat.format(Date(reminder.triggerAtMillis)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = JarvisColors.TextSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = JarvisColors.GlassSurface,
                        border = BorderStroke(1.dp, JarvisColors.GlassBorder),
                        modifier = Modifier.weight(1f).height(bottomHeight)
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                            Text(
                                text = "RECENT ACTIVITY",
                                style = MaterialTheme.typography.labelMedium,
                                color = JarvisColors.ModuleVision,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(8.dp))
                            if (activities.isEmpty()) {
                                EmptyState(
                                    title = "No recent activity yet",
                                    hint = "Notes and conversations will appear here."
                                )
                            } else {
                                activities.forEach { activity ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                activity.conversationId?.let { chatViewModel.selectConversation(it) }
                                                onNavigate(activity.route)
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Canvas(Modifier.size(8.dp)) {
                                            drawCircle(
                                                color = JarvisColors.ModuleVision,
                                                radius = 4.dp.toPx()
                                            )
                                        }
                                        Spacer(Modifier.width(9.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = activity.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = JarvisColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = dayFormat.format(Date(activity.timeMillis)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = JarvisColors.TextSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** -------------------------------------------------------------------------- */
/**  MODULE LAUNCHER SCREEN – secondary navigation for remaining features      */
/** -------------------------------------------------------------------------- */

@Composable
fun ModuleLauncherScreen(
    settings: JarvisSettings,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val tiles = remember {
        val iconsByRoute = mapOf(
            JarvisRoutes.CHAT to Icons.Default.Chat,
            JarvisRoutes.VOICE_ASSISTANT to Icons.Default.Mic,
            JarvisRoutes.HOLOGRAPHIC_ORB to Icons.Default.BlurCircular,
            JarvisRoutes.PHONE_AUTOMATION to Icons.Default.Tune,
            JarvisRoutes.PROVIDER_SETTINGS to Icons.Default.Hub,
            JarvisRoutes.API_KEY_MANAGEMENT to Icons.Default.VpnKey,
            JarvisRoutes.ELEVENLABS_SETTINGS to Icons.Default.GraphicEq,
            JarvisRoutes.VOICE_PROFILE_MANAGER to Icons.Default.RecordVoiceOver,
            JarvisRoutes.LANGUAGE_SETTINGS to Icons.Default.Translate,
            JarvisRoutes.PERSONALIZATION to Icons.Default.Person,
            JarvisRoutes.VISION_CAMERA to Icons.Default.QrCodeScanner,
            JarvisRoutes.WEB_RESEARCH to Icons.Default.TravelExplore,
            JarvisRoutes.NOTES_REMINDERS to Icons.Default.EditNote,
            JarvisRoutes.CONVERSATION_HISTORY to Icons.Default.History,
            JarvisRoutes.USER_MEMORY to Icons.Default.Psychology,
            JarvisRoutes.PERMISSION_DASHBOARD to Icons.Default.Security,
            JarvisRoutes.SERVICE_DIAGNOSTICS to Icons.Default.Build,
            JarvisRoutes.ABOUT to Icons.Default.Info
        )
        jarvisLauncherTileSpecs().map { spec ->
            DashboardTile(
                title = spec.title,
                subtitle = spec.subtitle,
                icon = iconsByRoute.getValue(spec.route),
                route = spec.route,
                accent = spec.accent
            )
        }
    }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "Module Launcher",
                subtitle = "All JARVIS features",
                onBack = onBack
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(tiles, key = { it.route }) { tile ->
                    Surface(
                        onClick = { onNavigate(tile.route) },
                        shape = RoundedCornerShape(14.dp),
                        color = JarvisColors.GlassSurface,
                        border = BorderStroke(1.dp, tile.accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(tile.accent.copy(alpha = 0.14f))
                                    .border(BorderStroke(1.dp, tile.accent.copy(alpha = 0.6f)), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tile.icon,
                                    contentDescription = null,
                                    tint = tile.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tile.title,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = JarvisColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tile.subtitle,
                                    fontSize = 12.sp,
                                    color = JarvisColors.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = JarvisColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(
    settings: JarvisSettings,
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val uiState by chatViewModel.uiState.collectAsState()
    val messages by chatViewModel.activeMessages.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val isSpeaking by chatViewModel.isSpeaking.collectAsState()
    val pendingMemory by chatViewModel.pendingMemoryCandidates.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val itemCount = messages.size + if (uiState.isGenerating) 1 else 0
    // Follow new messages only while the user is already at the bottom.
    LaunchedEffect(itemCount) {
        if (itemCount > 0 && !listState.canScrollForward) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    DisposableEffect(chatViewModel) {
        onDispose { chatViewModel.stopVoiceCapture() }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
    }

    LaunchedEffect(uiState.navigationTrigger) {
        when (uiState.navigationTrigger) {
            "ocr", "qr" -> {
                chatViewModel.clearNavigationTrigger()
                onNavigate(JarvisRoutes.OCR_QR_TOOLS)
            }
        }
    }

    uiState.pendingSensitiveAction?.let { action ->
        SensitiveActionDialog(
            action = action,
            onConfirm = { chatViewModel.confirmSensitiveAction() },
            onDismiss = { chatViewModel.dismissSensitiveAction() }
        )
    }

    pendingMemory.firstOrNull()?.let { candidate ->
        AlertDialog(
            onDismissRequest = { chatViewModel.dismissMemoryCandidate(candidate) },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Save to long-term memory?", color = JarvisColors.NeonCyan) },
            text = {
                Text(
                    "Possible personal fact from your message:\n\n${candidate.key}: ${candidate.value}\n\nSource: ${candidate.source} (confidence ${(candidate.confidence * 100).toInt()}%).\n\nSave as user-approved memory? Remembered facts are shared with your AI provider when memory is enabled.",
                    color = JarvisColors.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = { chatViewModel.confirmMemoryCandidate(candidate) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.NeonCyan,
                        contentColor = JarvisColors.Obsidian
                    )
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { chatViewModel.dismissMemoryCandidate(candidate) }) {
                    Text("Dismiss", color = JarvisColors.TextSecondary)
                }
            }
        )
    }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "AI Chat Console",
                subtitle = "${settings.activeProvider.displayName} • ${if (settings.streamingEnabled) "SSE Streaming" else "Standard"}",
                onBack = onBack,
                trailing = {
                    Row {
                        IconButton(onClick = { chatViewModel.startNewConversation() }) {
                            Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = JarvisColors.NeonCyan)
                        }
                        if (isSpeaking) {
                            IconButton(onClick = { chatViewModel.stopSpeaking() }) {
                                Icon(Icons.Default.VolumeOff, contentDescription = "Stop Speech", tint = JarvisColors.DangerRed)
                            }
                        }
                    }
                }
            )

            uiState.errorBanner?.let { err ->
                GlassCard(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    borderColor = JarvisColors.DangerRed
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(err, color = JarvisColors.DangerRed, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { chatViewModel.clearError() }) { Text("Dismiss") }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 4.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(AssistantAgent.entries) { agent ->
                        FilterChip(
                            selected = uiState.activeAgent == agent,
                            onClick = { chatViewModel.selectAgent(agent) },
                            label = { Text(agent.title) },
                            leadingIcon = if (uiState.activeAgent == agent) ({ Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null
                        )
                    }
                }
                Text(uiState.activeAgent.description, color = JarvisColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (messages.isEmpty() && !uiState.isGenerating) {
                    item {
                        GlassCard {
                            Text("JARVIS ONLINE", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Ask anything, or try commands like:\n• \"Increase volume\" / \"Turn on flashlight\"\n• \"Search YouTube for space documentary\"\n• \"Research quantum computing\"\n• \"Take a note: Buy batteries\"",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    ChatBubble(
                        role = msg.role,
                        content = msg.content,
                        providerLabel = msg.providerName
                    )
                }

                if (uiState.isGenerating) {
                    item {
                        Column {
                            ChatBubble(
                                role = "assistant",
                                content = uiState.streamingBuffer.ifBlank {
                                    "Connecting to ${settings.activeProvider.displayName}…"
                                },
                                providerLabel = settings.activeProvider.displayName,
                                streaming = true
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = JarvisColors.NeonCyan
                            )
                        }
                    }
                }
            }

            if (listState.canScrollForward) {
                TextButton(
                    onClick = {
                        scope.launch { listState.animateScrollToItem((itemCount - 1).coerceAtLeast(0)) }
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("↓ Latest", color = JarvisColors.NeonCyan, fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JarvisColors.SurfaceDark)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isListening) {
                            chatViewModel.stopVoiceCapture()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Voice Input",
                        tint = if (isListening) JarvisColors.DangerRed else JarvisColors.NeonCyan
                    )
                }

                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message JARVIS...") },
                    maxLines = 4
                )

                Spacer(Modifier.width(6.dp))

                IconButton(
                    enabled = input.isNotBlank() && !uiState.isGenerating,
                    onClick = {
                        val toSend = input
                        input = ""
                        chatViewModel.sendUserMessage(toSend, speakReply = false)
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = JarvisColors.NeonCyan)
                }
            }
        }
    }
}

@Composable
fun VoiceAssistantScreen(
    settings: JarvisSettings,
    chatViewModel: ChatViewModel,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by chatViewModel.uiState.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val isSpeaking by chatViewModel.isSpeaking.collectAsState()
    val rmsLevel by chatViewModel.rmsLevel.collectAsState()
    val partial by chatViewModel.partialTranscript.collectAsState()
    val engineNote by chatViewModel.ttsEngineNote.collectAsState()
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val voiceStatus by chatViewModel.voiceStatus.collectAsState()
    val voiceSession by chatViewModel.voiceSession.collectAsState()
    val wakeStatus by ServiceStatusBus.wake.collectAsState()

    DisposableEffect(chatViewModel) {
        onDispose { chatViewModel.stopVoiceCapture() }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            JarvisTopBar(
                title = "Voice Console",
                subtitle = "STT: ${settings.language.nativeLabel} • TTS: $engineNote",
                onBack = onBack
            )

            Spacer(Modifier.weight(0.5f))

            // Unified brain surface driven by real session/wake state; tap keeps
            // the original microphone action.
            val voiceBrainState = BrainStateMapper.map(
                BrainStateInput(
                    orbVisualState = orbState,
                    voicePhase = voiceSession.phase,
                    wakeServiceState = wakeStatus.state,
                    partialTranscript = partial,
                    isGenerating = uiState.isGenerating,
                    isSpeaking = isSpeaking,
                    hasError = uiState.errorBanner != null
                )
            )
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .clip(CircleShape)
                    .clickable {
                        if (isListening) {
                            chatViewModel.stopVoiceCapture()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
            ) {
                BrainSurface(
                    state = voiceBrainState,
                    waveform = rmsLevel,
                    lowPerformance = lowPower,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(24.dp))

            GlassCard {
                Text(
                    text = if (isListening) "LISTENING..." else uiState.statusBanner.uppercase(),
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = partial.ifBlank { "Tap the holographic orb and speak in ${settings.language.displayName}." },
                    style = MaterialTheme.typography.bodyLarge
                )
                if (uiState.streamingBuffer.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(uiState.streamingBuffer, color = JarvisColors.NeonCyan, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Voice session: ${voiceSession.phase.name} · mic owner: ${voiceSession.owner.name}" +
                        if (voiceSession.interruptedByUser) " · interrupted by user" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisColors.TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Real indicators only: capture phase and actual playback state.
                    StatusDot(
                        active = voiceSession.phase == com.jarvisai.assistant.voice.VoiceSessionPhase.LISTENING,
                        label = "Microphone"
                    )
                    Spacer(Modifier.width(12.dp))
                    StatusDot(
                        active = isSpeaking,
                        activeColor = JarvisColors.NeonCyan,
                        label = "Speaking"
                    )
                }
                if (voiceStatus.sttSummary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = voiceStatus.sttSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisColors.TextSecondary
                    )
                }
                if (voiceStatus.ttsOfflineFallbackHint.isNotBlank()) {
                    Text(
                        text = voiceStatus.ttsOfflineFallbackHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---------- Persistent (always-on) voice mode ----------
            // This controls the real foreground microphone service, not just a visual toggle.
            GlassCard(
                borderColor = if (VoicePresentation.isPersistentMode(wakeStatus.state)) {
                    JarvisColors.NeonCyan.copy(alpha = 0.6f)
                } else {
                    JarvisColors.GlassBorder
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Persistent voice", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${VoicePresentation.wakeLabel(wakeStatus.state)} · ${wakeStatus.detail}",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.setWakeWordEnabled(enabled)
                            if (enabled) JarvisServiceController.startWake(context)
                            else JarvisServiceController.stopWake(context)
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(
                        active = VoicePresentation.isMicActive(voiceSession.phase),
                        activeColor = JarvisColors.DangerRed,
                        label = "Microphone"
                    )
                    Spacer(Modifier.width(12.dp))
                    StatusDot(
                        active = VoicePresentation.isPersistentMode(wakeStatus.state),
                        activeColor = JarvisColors.NeonCyan,
                        label = "Background service"
                    )
                    Spacer(Modifier.weight(1f))
                    StatusDot(active = !lowPower, activeColor = JarvisColors.SuccessGreen, label = if (lowPower) "Low power" else "Normal power")
                }
                if (VoicePresentation.isPersistentMode(wakeStatus.state)) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (wakeStatus.state == AssistantServiceState.PAUSED) {
                                    JarvisServiceController.resumeWake(context)
                                } else {
                                    JarvisServiceController.pauseWake(context)
                                }
                            }
                        ) {
                            Text(
                                if (wakeStatus.state == AssistantServiceState.PAUSED) "Resume" else "Pause",
                                color = JarvisColors.TextPrimary
                            )
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                JarvisServiceController.stopWake(context)
                                settingsViewModel.setWakeWordEnabled(false)
                            }
                        ) { Text("Stop", color = JarvisColors.DangerRed) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android may restrict microphone access while JARVIS is in the background or the screen is locked; battery saver slows listening. Voice cannot restart after Force Stop.",
                    fontSize = 10.sp,
                    color = JarvisColors.TextSecondary
                )
            }

            Spacer(Modifier.weight(0.7f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (isListening) chatViewModel.stopVoiceCapture()
                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) JarvisColors.DangerRed else JarvisColors.NeonCyan,
                        contentColor = JarvisColors.Obsidian
                    )
                ) {
                    Icon(if (isListening) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isListening) "Stop Mic" else "Speak")
                }

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { chatViewModel.stopSpeaking() }
                ) {
                    Icon(Icons.Default.VolumeOff, contentDescription = null, tint = JarvisColors.TextPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isSpeaking) "Interrupt Speech" else "Mute Speech", color = JarvisColors.TextPrimary)
                }
            }

            // One reliable action that ends every voice owner: the persistent
            // wake-word service, the in-app capture and any active speech.
            OutlinedButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                onClick = {
                    JarvisServiceController.stopWake(context)
                    settingsViewModel.setWakeWordEnabled(false)
                    chatViewModel.stopVoiceCapture()
                    chatViewModel.stopSpeaking()
                }
            ) {
                Icon(Icons.Default.Stop, contentDescription = null, tint = JarvisColors.DangerRed)
                Spacer(Modifier.width(8.dp))
                Text("Stop all voice", color = JarvisColors.DangerRed)
            }
        }
    }
}

@Composable
fun HolographicOrbScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val orbStatus by ServiceStatusBus.orb.collectAsState()
    val wakeStatus by ServiceStatusBus.wake.collectAsState()
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val voiceStatus by settingsViewModel.voiceStatus.collectAsState()
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var wakePhrase by remember(settings.wakeWordPhrase) { mutableStateOf(settings.wakeWordPhrase) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            JarvisServiceController.startWake(context)
        } else {
            settingsViewModel.setWakeWordEnabled(false)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) overlayGranted = Settings.canDrawOverlays(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            JarvisTopBar(title = "Holographic Orb & Wake-Word", onBack = onBack)

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                // Same BrainSurface as the dashboard, mapped from the real orb/wake state.
                val orbBrainState = BrainStateMapper.map(
                    BrainStateInput(
                        orbVisualState = if (
                            orbStatus.state == AssistantServiceState.STOPPED &&
                            orbState == OrbVisualState.IDLE
                        ) OrbVisualState.STOPPED else orbState,
                        voicePhase = com.jarvisai.assistant.voice.VoiceSessionPhase.IDLE,
                        wakeServiceState = wakeStatus.state,
                        isSpeaking = orbState == OrbVisualState.SPEAKING || orbState == OrbVisualState.RESPONDING
                    )
                )
                BrainSurface(
                    state = orbBrainState,
                    waveform = 0f,
                    lowPerformance = lowPower,
                    modifier = Modifier.size(160.dp)
                )
            }
            Text(
                text = "Voice: ${voiceStatus.delivery.label} · ${voiceStatus.note}",
                fontSize = 11.sp,
                color = JarvisColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (voiceStatus.sttSummary.isNotBlank()) {
                Text(
                    text = voiceStatus.sttSummary,
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Floating System Orb", style = MaterialTheme.typography.titleMedium)
                        Text("Draggable holographic HUD above other apps. Single tap opens quick actions.", style = MaterialTheme.typography.bodyMedium)
                    }
                    StatusPill(orbStatus.state.name.replace('_', ' '), orbStatus.state == AssistantServiceState.RUNNING)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!overlayGranted) {
                        Button(onClick = {
                            PermissionDashboardHelper.openOverlaySettings(context)
                            overlayGranted = Settings.canDrawOverlays(context)
                        }) { Text("Grant Overlay") }
                    } else {
                        Button(onClick = {
                            when (orbStatus.state) {
                                AssistantServiceState.RUNNING -> {
                                    settingsViewModel.setFloatingOrbEnabled(false)
                                    JarvisServiceController.pauseOrb(context)
                                }
                                AssistantServiceState.PAUSED -> {
                                    settingsViewModel.setFloatingOrbEnabled(true)
                                    JarvisServiceController.resumeOrb(context)
                                }
                                else -> {
                                    settingsViewModel.setFloatingOrbEnabled(true)
                                    JarvisServiceController.startOrb(context)
                                }
                            }
                        }) {
                            Text(when (orbStatus.state) {
                                AssistantServiceState.RUNNING -> "Pause Orb"
                                AssistantServiceState.PAUSED -> "Resume Orb"
                                else -> "Launch Orb"
                            })
                        }
                    }
                    OutlinedButton(onClick = {
                        overlayGranted = Settings.canDrawOverlays(context)
                        settingsViewModel.refreshVoiceDiagnostics()
                    }) { Text("Refresh") }
                }
            }

            GlassCard {
                Text("ORB INTERACTIONS", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Double-tap → Voice Console")
                        Text("Only active when enabled", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.orbDoubleTapEnabled,
                        onCheckedChange = { settingsViewModel.setOrbDoubleTapEnabled(it) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Long-press → Hide orb")
                        Text("Only active when enabled", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.orbLongPressEnabled,
                        onCheckedChange = { settingsViewModel.setOrbLongPressEnabled(it) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Low-power animation")
                        Text("Fewer particles, slower rotation", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.lowPowerMode,
                        onCheckedChange = { settingsViewModel.setLowPowerMode(it) }
                    )
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Background Wake-Word Service", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Foreground microphone service where Android permits. Background listening is best-effort: Android may restrict microphone access or stop services, and battery saver slows listening cycles and releases the wake lock.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    StatusPill(wakeStatus.state.name.replace('_', ' '), wakeStatus.state == AssistantServiceState.RUNNING)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "State: ${wakeStatus.detail}" +
                        (if (wakeStatus.wakeLockHeld) " · wake lock held" else " · wake lock released") +
                        (if (wakeStatus.foregroundActive) " · foreground active" else " · notification only"),
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enabled")
                        Text(if (wakeStatus.lastError != null) "Last error: ${wakeStatus.lastError}" else "No recent service errors", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.setWakeWordEnabled(enabled)
                            if (enabled) {
                                if (!JarvisServiceController.hasMicrophone(context)) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    JarvisServiceController.startWake(context)
                                }
                            } else {
                                JarvisServiceController.stopWake(context)
                            }
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Background command mode")
                        Text(
                            "After opening YouTube, Instagram or another app, JARVIS keeps listening for wake-word commands.",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.backgroundCommandMode,
                        onCheckedChange = { settingsViewModel.setBackgroundCommandMode(it) }
                    )
                }
                OutlinedTextField(
                    value = wakePhrase,
                    onValueChange = { wakePhrase = it },
                    label = { Text("Wake-Word Phrase") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { settingsViewModel.setWakeWordPhrase(wakePhrase) }) {
                    Text("Save Wake Phrase")
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Resume after device restart")
                        Text("Opt-in boot recovery; never bypasses Force Stop", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.resumeAfterBoot,
                        onCheckedChange = { settingsViewModel.setResumeAfterBoot(it) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) }) {
                    Text("Open Service Diagnostics")
                }
            }
        }
    }
}
