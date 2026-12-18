package com.jarvisai.assistant.ui.screens

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.R
import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.database.MemoryFactEntity
import com.jarvisai.assistant.domain.brain.PersonalityEngine
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.presentation.ProductivityViewModel
import com.jarvisai.assistant.presentation.SettingsViewModel
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.ui.components.*
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.voice.VoiceEnginePreference

@Composable
fun AiProviderSettingsScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val providerConfigs by settingsViewModel.providerConfigs.collectAsState()
    val remoteModels by settingsViewModel.remoteModels.collectAsState()
    val feedback by settingsViewModel.feedbackMessage.collectAsState()

    val activeConfig = providerConfigs.firstOrNull { it.type == settings.activeProvider }
    val termuxConnection by com.jarvisai.assistant.ui.components.TermuxConnectionBus.state.collectAsState()
    var modelInput by remember(settings.activeProvider, activeConfig?.model) {
        mutableStateOf(activeConfig?.model ?: settings.activeProvider.defaultModel)
    }
    var endpointInput by remember(settings.activeProvider, activeConfig?.customEndpoint) {
        mutableStateOf(activeConfig?.customEndpoint ?: "")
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
                title = "AI Provider Settings",
                subtitle = "8 OpenAI-Compatible & Dedicated Providers",
                onBack = onBack
            )

            feedback?.let { msg ->
                GlassCard(borderColor = JarvisColors.NeonCyan) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, Modifier.weight(1f), color = JarvisColors.NeonCyan, fontSize = 12.sp)
                        TextButton(onClick = { settingsViewModel.clearFeedback() }) { Text("OK") }
                    }
                }

            // Real loopback gateway state; "Connected" only after an actual check.
            GlassCard(borderColor = JarvisColors.NeonCyan.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Termux local gateway", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${termuxConnection.statusLabel} · ${termuxConnection.endpoint}",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                        Text(
                            "Auth: ${termuxConnection.authLabel} · Models: ${termuxConnection.modelCount}" +
                                (termuxConnection.lastLatencyMs?.let { " · Last check: $it ms" } ?: ""),
                            fontSize = 10.sp,
                            color = JarvisColors.TextSecondary
                        )
                    }
                    com.jarvisai.assistant.ui.components.StatusDot(
                        active = termuxConnection.status ==
                            com.jarvisai.assistant.domain.termux.TermuxConnectionStatus.CONNECTED,
                        activeColor = JarvisColors.SuccessGreen
                    )
                }
            }
            }

            GlassCard {
                Text("SELECT ACTIVE PROVIDER", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(10.dp))
                AiProviderType.entries.forEach { provider ->
                    val cfg = providerConfigs.firstOrNull { it.type == provider }
                    val selected = settings.activeProvider == provider
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { settingsViewModel.selectProvider(provider) }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(provider.displayName, fontWeight = FontWeight.SemiBold)
                            Text(provider.description, fontSize = 11.sp, color = JarvisColors.TextSecondary)
                        }
                        StatusPill(
                            label = if (cfg?.hasApiKey == true) "Key Set" else "No Key",
                            active = cfg?.hasApiKey == true
                        )
                    }
                }
            }

            GlassCard {
                Text("MODEL & ENDPOINT (${settings.activeProvider.displayName})", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it },
                    label = { Text("Active Model ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { settingsViewModel.updateProviderModel(settings.activeProvider, modelInput) }) {
                        Text("Save Model")
                    }
                    OutlinedButton(onClick = { settingsViewModel.discoverModelsFor(settings.activeProvider) }) {
                        Text("Fetch Live Models")
                    }
                }

                val modelChoices = (remoteModels + settings.activeProvider.suggestedModels).distinct()
                if (modelChoices.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Quick Select Model:", fontSize = 12.sp, color = JarvisColors.TextSecondary)
                    modelChoices.take(8).forEach { m ->
                        TextButton(onClick = {
                            modelInput = m
                            settingsViewModel.updateProviderModel(settings.activeProvider, m)
                        }) {
                            Text(m, color = if (m == modelInput) JarvisColors.NeonCyan else JarvisColors.TextPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = endpointInput,
                    onValueChange = { endpointInput = it },
                    label = { Text("Custom Base URL (Optional)") },
                    placeholder = { Text(settings.activeProvider.defaultBaseUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { settingsViewModel.updateProviderEndpoint(settings.activeProvider, endpointInput) }) {
                    Text("Save Custom Endpoint")
                }

                if (settings.activeProvider == AiProviderType.TERMUX_LOCAL) {
                    Spacer(Modifier.height(10.dp))
                    Text("Termux Local Server (same device via Termux)", fontSize = 12.sp, color = JarvisColors.TextSecondary)
                    OutlinedButton(onClick = { settingsViewModel.testConnectionFor(settings.activeProvider) }) {
                        Text("Test Connection")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("SSE Token Streaming", style = MaterialTheme.typography.titleMedium)
                        Text("Stream tokens incrementally via Server-Sent Events.", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(
                        checked = settings.streamingEnabled,
                        onCheckedChange = { settingsViewModel.setStreamingEnabled(it) }
                    )
                }
            }

            Button(
                onClick = { onNavigate(JarvisRoutes.API_KEY_MANAGEMENT) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.VpnKey, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open Independent API Key Vault")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun ApiKeyManagementScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val providerConfigs by settingsViewModel.providerConfigs.collectAsState()
    val feedback by settingsViewModel.feedbackMessage.collectAsState()

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "API Key Management",
                subtitle = "Isolated Android Keystore AES-256-GCM Slots",
                onBack = onBack
            )

            feedback?.let { msg ->
                GlassCard(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    borderColor = JarvisColors.SuccessGreen
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, Modifier.weight(1f), color = JarvisColors.SuccessGreen, fontSize = 12.sp)
                        TextButton(onClick = { settingsViewModel.clearFeedback() }) { Text("OK") }
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(providerConfigs, key = { it.type.id }) { cfg ->
                    var keyText by remember(cfg.type.id) {
                        mutableStateOf(settingsViewModel.readProviderKeyMasked(cfg.type))
                    }
                    var visible by remember { mutableStateOf(false) }

                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(cfg.type.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusPill(if (cfg.hasApiKey) "Encrypted" else "Empty", cfg.hasApiKey)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = keyText,
                            onValueChange = { keyText = it },
                            label = { Text(if (cfg.type == AiProviderType.TERMUX_LOCAL) "Gateway API Token (optional)" else "${cfg.type.displayName} API Key") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(onClick = { visible = !visible }) {
                                    Icon(
                                        if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Toggle visibility"
                                    )
                                }
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { settingsViewModel.saveProviderApiKey(cfg.type, keyText) }) {
                                Text("Save")
                            }
                            OutlinedButton(onClick = {
                                keyText = ""
                                settingsViewModel.saveProviderApiKey(cfg.type, "")
                            }) {
                                Text("Clear")
                            }
                        }
                    }
                }

                item {
                    var elKey by remember { mutableStateOf("") }
                    val hasEl = settingsViewModel.hasElevenLabsKey()
                    GlassCard(borderColor = JarvisColors.ElectricPurple.copy(alpha = 0.6f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ElevenLabs Neural TTS", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusPill(if (hasEl) "Encrypted" else "Not Set", hasEl)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = elKey,
                            onValueChange = { elKey = it },
                            label = { Text("Enter new ElevenLabs API Key") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { settingsViewModel.saveElevenLabsKey(elKey) }) {
                                Text("Save ElevenLabs Key")
                            }
                            OutlinedButton(onClick = {
                                elKey = ""
                                settingsViewModel.saveElevenLabsKey("")
                            }) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ElevenLabsSettingsScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val feedback by settingsViewModel.feedbackMessage.collectAsState()
    val hasKey = settingsViewModel.hasElevenLabsKey()
    val context = LocalContext.current
    val voiceStatus by settingsViewModel.voiceStatus.collectAsState()
    val installedVoices by settingsViewModel.availableVoices.collectAsState()
    var endpointDraft by remember(settings.onlineTtsEndpoint) { mutableStateOf(settings.onlineTtsEndpoint) }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(
                title = "Voice Engine & ElevenLabs",
                subtitle = "Hybrid Bengali · Offline-first with cloud fallback",
                onBack = onBack
            )

            feedback?.let { msg ->
                GlassCard(borderColor = JarvisColors.NeonCyan) {
                    Text(msg, color = JarvisColors.NeonCyan, fontSize = 12.sp)
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("VOICE CAPABILITY", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Bengali voice: ${if (voiceStatus.bengaliVoiceInstalled) "installed" else "missing"}" +
                                (if (voiceStatus.bengaliOfflineVoiceInstalled) " · offline capable" else ""),
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                        Text(
                            "Delivery: ${voiceStatus.delivery.label} · " +
                                if (voiceStatus.networkAvailable) "network available" else "offline",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                    }
                    com.jarvisai.assistant.ui.components.StatusDot(
                        active = voiceStatus.bengaliVoiceInstalled,
                        activeColor = JarvisColors.ModuleVoice
                    )
                }
                if (voiceStatus.ttsOfflineFallbackHint.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        voiceStatus.ttsOfflineFallbackHint,
                        fontSize = 10.sp,
                        color = JarvisColors.TextSecondary
                    )
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable ElevenLabs Synthesis", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (hasKey) "Encrypted ElevenLabs key detected. Automatic fallback to Android TTS on network error."
                            else "Add an ElevenLabs key in API Vault first. Android TTS will handle speech meanwhile.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = settings.elevenLabsEnabled,
                        onCheckedChange = { settingsViewModel.setElevenLabsEnabled(it) }
                    )
                }
            }

            GlassCard {
                Text("VOICE ENGINE", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                VoiceEnginePreference.entries.forEach { engine ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { settingsViewModel.setVoiceEngine(engine) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.voiceEngine == engine,
                            onClick = { settingsViewModel.setVoiceEngine(engine) }
                        )
                        Column {
                            Text(engine.label, fontSize = 13.sp)
                            Text(
                                when (engine) {
                                    VoiceEnginePreference.SYSTEM_TTS -> "Uses an on-device voice when installed; no network required"
                                    VoiceEnginePreference.ONLINE_TTS -> "Cloud TTS with Android fallback when offline"
                                    VoiceEnginePreference.ELEVENLABS_PREMIUM -> "Premium neural voices; falls back automatically"
                                },
                                fontSize = 11.sp,
                                color = JarvisColors.TextSecondary
                            )
                        }
                    }
                }
            }

            GlassCard(borderColor = JarvisColors.ElectricPurple.copy(alpha = 0.5f)) {
                Text("CURRENT VOICE STATUS", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text("Mode: ${voiceStatus.delivery.label}", color = JarvisColors.NeonCyan, fontSize = 13.sp)
                Text("Locale: ${voiceStatus.languageCode} · Voice: ${voiceStatus.voiceName.ifBlank { "system default" }}", fontSize = 12.sp)
                Text(voiceStatus.note, fontSize = 11.sp, color = JarvisColors.TextSecondary)
                if (!voiceStatus.bengaliOfflineVoiceInstalled) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (install.resolveActivity(context.packageManager) != null) context.startActivity(install)
                        else settingsViewModel.refreshVoiceDiagnostics()
                    }) { Text("Install Bengali (bn-BD) voice") }
                    Text(
                        "Offline speech is claimed only after a non-network Bengali voice is detected.",
                        fontSize = 11.sp,
                        color = JarvisColors.WarningAmber
                    )
                }
            }

            GlassCard {
                Text("SPEECH SPEED: ${"%.2f".format(settings.speechRate)}x", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.speechRate,
                    onValueChange = { settingsViewModel.setSpeechRate(it) },
                    valueRange = 0.6f..1.5f
                )
                Text("VOICE PITCH: ${"%.2f".format(settings.speechPitch)}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { settingsViewModel.setSpeechPitch(it) },
                    valueRange = 0.5f..2.0f
                )
            }

            if (installedVoices.isNotEmpty()) {
                GlassCard {
                    Text("INSTALLED SYSTEM VOICES (${settings.language.code})", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    installedVoices.take(8).forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { settingsViewModel.setSystemVoiceName(option.name) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.systemVoiceName == option.name || (settings.systemVoiceName.isBlank() && voiceStatus.voiceName == option.name),
                                onClick = { settingsViewModel.setSystemVoiceName(option.name) }
                            )
                            Text(
                                "${option.name} (${option.localeTag}) · ${if (option.offline) "offline" else "network"}",
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (settings.voiceEngine == VoiceEnginePreference.ONLINE_TTS) {
                GlassCard {
                    Text("ONLINE TTS ENDPOINT", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Blank uses the default public endpoint. Use {lang} and {text} placeholders for your own provider.",
                        fontSize = 11.sp,
                        color = JarvisColors.TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = endpointDraft,
                        onValueChange = { endpointDraft = it },
                        label = { Text("Endpoint template") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { settingsViewModel.setOnlineTtsEndpoint(endpointDraft) }) {
                        Text("Save Endpoint")
                    }
                }
            }

            GlassCard {
                Text("LANGUAGE & MODEL COMPATIBILITY", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Uses ElevenLabs `eleven_multilingual_v2` for English, Hindi, and supported multilingual synthesis. For regional Bengali dialects where neural coverage varies, Android's installed TTS engine provides reliable fallback.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(JarvisRoutes.VOICE_PROFILE_MANAGER) }
                ) {
                    Text("Voice Profiles")
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { settingsViewModel.syncAccountVoices() }
                ) {
                    Text("Sync Account Voices")
                }
            }
        }
    }
}

@Composable
fun VoiceProfileManagerScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val profiles by settingsViewModel.voiceProfiles.collectAsState()
    var customId by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "Voice Profile Manager",
                subtitle = "Select or Register Custom ElevenLabs Voice IDs",
                onBack = onBack
            )

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                item {
                    GlassCard(borderColor = JarvisColors.ElectricPurple.copy(alpha = 0.5f)) {
                        Text("ADD CUSTOM ELEVENLABS VOICE ID", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            label = { Text("Profile Name (e.g. Jarvis Prime)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = customId,
                            onValueChange = { customId = it },
                            label = { Text("ElevenLabs Voice ID") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            settingsViewModel.addCustomVoiceProfile(customId, customName, "Custom ElevenLabs Voice")
                            customId = ""
                            customName = ""
                        }) {
                            Text("Add Voice Profile")
                        }
                    }
                }

                items(profiles, key = { it.voiceId }) { profile ->
                    val selected = profile.voiceId == settings.activeVoiceProfileId
                    GlassCard(
                        borderColor = if (selected) JarvisColors.NeonCyan else JarvisColors.CardBorder,
                        onClick = { settingsViewModel.selectVoiceProfile(profile.voiceId) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selected,
                                onClick = { settingsViewModel.selectVoiceProfile(profile.voiceId) }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(profile.name, fontWeight = FontWeight.Bold)
                                Text("ID: ${profile.voiceId}", fontSize = 11.sp, color = JarvisColors.NeonCyan)
                                Text(profile.description, fontSize = 12.sp, color = JarvisColors.TextSecondary)
                            }
                            IconButton(onClick = { settingsViewModel.previewVoiceProfile(profile.voiceId) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Preview", tint = JarvisColors.NeonCyan)
                            }
                            if (profile.isCustom) {
                                IconButton(onClick = { settingsViewModel.deleteVoiceProfile(profile) }) {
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
fun LanguageSettingsScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val voiceStatus by settingsViewModel.voiceStatus.collectAsState()
    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(
                title = "Language Settings",
                subtitle = "Speech Recognition & Assistant Locale",
                onBack = onBack
            )

            AssistantLanguage.entries.forEach { lang ->
                val selected = settings.language == lang
                GlassCard(
                    borderColor = if (selected) JarvisColors.NeonCyan else JarvisColors.CardBorder,
                    onClick = { settingsViewModel.setLanguage(lang) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = { settingsViewModel.setLanguage(lang) })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(lang.displayName, style = MaterialTheme.typography.titleMedium)
                            Text("${lang.nativeLabel} • Locale tag: ${lang.code}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("পেশাদার বাংলা ভয়েস", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "শুদ্ধ, ভদ্র ও সংক্ষিপ্ত বাংলা উত্তর; কৃত্রিম পুনরাবৃত্তি বা অপ্রয়োজনীয় ইংরেজি মিশ্রণ নয়। বাংলা ভাষা নির্বাচন থাকলে কণ্ঠস্বরও একটু ধীর ও স্থির হয়।",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = settings.professionalBengaliVoice,
                        onCheckedChange = { settingsViewModel.setProfessionalBengaliVoice(it) }
                    )
                }
            }

            GlassCard {
                Text("DEVICE SPEECH SERVICE NOTE", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Bengali (bn-BD), English (en-US), and Hindi (hi-IN) recognition rely on your device's installed speech recognition service (such as Google Speech Services).",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "bn-BD has priority for Bengali synthesis; bn-IN and bare bn voices are accepted as fallbacks.",
                    fontSize = 12.sp,
                    color = JarvisColors.TextSecondary
                )
            }

            GlassCard {
                Text("CURRENT TTS CAPABILITY", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text("Mode: ${voiceStatus.delivery.label}", color = JarvisColors.NeonCyan, fontSize = 13.sp)
                Text(voiceStatus.note, fontSize = 12.sp, color = JarvisColors.TextSecondary)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onNavigate(JarvisRoutes.ELEVENLABS_SETTINGS) }) {
                    Text("Voice engine & voice controls")
                }
            }
        }
    }
}

@Composable
fun PersonalizationSettingsScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val personalization by settingsViewModel.personalization.collectAsState()
    val personality by settingsViewModel.personality.collectAsState()
    val feedback by settingsViewModel.feedbackMessage.collectAsState()
    var nameDraft by remember(personalization.preferredName) {
        mutableStateOf(personalization.preferredName)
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
                title = "Personalization",
                subtitle = "Preferred Name & Personalized Addressing",
                onBack = onBack
            )

            feedback?.let { msg ->
                GlassCard(borderColor = JarvisColors.NeonCyan) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, Modifier.weight(1f), color = JarvisColors.NeonCyan, fontSize = 12.sp)
                        TextButton(onClick = { settingsViewModel.clearFeedback() }) { Text("OK") }
                    }
                }
            }

            GlassCard(borderColor = JarvisColors.NeonCyan.copy(alpha = 0.5f)) {
                Text("PERSONALIZATION", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Preferred Name") },
                    placeholder = { Text("Dipongkor") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { settingsViewModel.savePreferredName(nameDraft) }) {
                        Text("Save Name")
                    }
                    OutlinedButton(onClick = {
                        nameDraft = ""
                        settingsViewModel.savePreferredName("")
                    }) {
                        Text("Clear")
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Always address me by my preferred name",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Uses your name naturally in chat and voice replies when it fits.",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = personalization.alwaysAddress,
                        onCheckedChange = { settingsViewModel.setAlwaysAddress(it) }
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "Default name is Dipongkor. Clear the field to reply normally without a name.",
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary
                )
                Text(
                    "Stored encrypted in the Android Keystore vault. JARVIS uses the name at most once per reply in English, Bengali, and Hindi.",
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary
                )
            }

            GlassCard(borderColor = JarvisColors.ElectricPurple.copy(alpha = 0.5f)) {
                Text("PERSONALITY PROFILE", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Explicit style preferences only. JARVIS changes these only when you choose them and never claims emotions or consciousness.",
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary
                )
                Spacer(Modifier.height(10.dp))

                Text("Response length", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PersonalityEngine.LENGTH_POLICIES.forEach { policy ->
                        FilterChip(
                            selected = personality.responseLengthPolicy == policy,
                            onClick = { settingsViewModel.setResponseLengthPolicy(policy) },
                            label = { Text(policy.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Tone", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PersonalityEngine.TONES.forEach { tone ->
                        FilterChip(
                            selected = personality.tone == tone,
                            onClick = { settingsViewModel.setTone(tone) },
                            label = { Text(tone.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Emotion/tone style preference", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PersonalityEngine.EMOTION_TONE_PREFERENCES.forEach { preference ->
                        FilterChip(
                            selected = personality.emotionTonePreference == preference,
                            onClick = { settingsViewModel.setEmotionTonePreference(preference) },
                            label = { Text(preference.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UserMemorySettingsScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    productivityViewModel: ProductivityViewModel,
    onBack: () -> Unit
) {
    val facts by productivityViewModel.memoryFacts.collectAsState()
    val context = LocalContext.current
    var keyInput by remember { mutableStateOf("") }
    var valInput by remember { mutableStateOf("") }
    var projectInput by remember { mutableStateOf("") }
    var sysPrompt by remember(settings.customSystemPrompt) { mutableStateOf(settings.customSystemPrompt) }
    var editingFact by remember { mutableStateOf<MemoryFactEntity?>(null) }
    var editKey by remember { mutableStateOf("") }
    var editValue by remember { mutableStateOf("") }
    var editProject by remember { mutableStateOf("") }
    var showForgetAll by remember { mutableStateOf(false) }
    var memoryQuery by remember { mutableStateOf("") }
    var memorySource by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<MemoryFactEntity?>(null) }
    val memoryRows = facts.map {
        MemoryFilter.Row(
            id = it.id.toString(),
            key = it.factKey,
            value = it.factValue,
            source = it.source,
            updatedAt = it.updatedAt,
            enabled = it.enabled
        )
    }
    val filteredFacts = MemoryFilter.filter(memoryRows, memoryQuery, memorySource)
        .mapNotNull { row -> facts.firstOrNull { it.id.toString() == row.id } }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "User Memory Settings",
                subtitle = "Typed, User-Approved Context",
                onBack = onBack
            )

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                item {
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Inject User Memory", style = MaterialTheme.typography.titleMedium)
                                Text("Include enabled facts in AI system prompts.", style = MaterialTheme.typography.bodyMedium)
                            }
                            Switch(
                                checked = settings.memoryEnabled,
                                onCheckedChange = { settingsViewModel.setMemoryEnabled(it) }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = sysPrompt,
                            onValueChange = { sysPrompt = it },
                            label = { Text("Custom Persona System Prompt") },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { settingsViewModel.setCustomSystemPrompt(sysPrompt) }) {
                            Text("Save Persona Prompt")
                        }
                    }
                }

                item {
                    GlassCard {
                        Text("RETENTION & CONTROLS", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "New facts expire after the selected period. Expired facts are excluded from prompts and purged when this screen opens.",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0 to "Keep forever", 7 to "7 days", 30 to "30 days", 90 to "90 days").forEach { (days, label) ->
                                FilterChip(
                                    selected = settings.memoryRetentionDays == days,
                                    onClick = { settingsViewModel.setMemoryRetentionDays(days) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                productivityViewModel.exportMemoryFacts { json ->
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "JARVIS AI Memory Export")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Export JARVIS memory"))
                                }
                            }) {
                                Text("Export JSON")
                            }
                            OutlinedButton(onClick = { showForgetAll = true }) {
                                Text("Forget All", color = JarvisColors.DangerRed)
                            }
                        }
                    }
                }

                item {
                    GlassCard {
                        Text("ADD MEMORY FACT", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            label = { Text("Label (e.g. Preferred Name, Profession)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = valInput,
                            onValueChange = { valInput = it },
                            label = { Text("Fact Value") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = projectInput,
                            onValueChange = { projectInput = it },
                            label = { Text("Project (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (MemoryFilter.isDuplicateKey(memoryRows, keyInput)) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "A memory with this key exists; storing will update it.",
                                fontSize = 11.sp,
                                color = JarvisColors.WarningAmber
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            productivityViewModel.addMemoryFact(keyInput, valInput, projectInput)
                            keyInput = ""
                            valInput = ""
                            projectInput = ""
                        }) {
                            Text("Store Memory")
                        }
                    }
                }

                item {
                    GlassCard {
                        Text("PERSISTENT MEMORY", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "These are durable, user-approved facts - separate from conversation history. Only enabled facts are shared with the AI while memory is on.",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = memoryQuery,
                            onValueChange = { memoryQuery = it },
                            label = { Text("Search memories") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = memorySource == null,
                                onClick = { memorySource = null },
                                label = { Text("All") }
                            )
                            MemoryFilter.sources(memoryRows).forEach { source ->
                                FilterChip(
                                    selected = memorySource == source,
                                    onClick = {
                                        memorySource = if (memorySource == source) null else source
                                    },
                                    label = { Text(source) }
                                )
                            }
                        }
                    }
                }

                if (filteredFacts.isEmpty()) {
                    item {
                        EmptyState(
                            title = if (facts.isEmpty()) "No memories yet" else "No memories match",
                            hint = if (facts.isEmpty()) {
                                "Facts you approve will appear here."
                            } else {
                                "Try another word or clear the filter."
                            }
                        )
                    }
                }

                items(filteredFacts, key = { it.id }) { fact ->
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = fact.enabled,
                                onCheckedChange = { productivityViewModel.toggleMemoryFact(fact) }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(fact.factKey, fontWeight = FontWeight.Bold, color = JarvisColors.NeonCyan)
                                Text(fact.factValue, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Source: ${fact.source} • Confidence: ${(fact.confidence.coerceIn(0.0, 1.0) * 100).toInt()}%",
                                    fontSize = 10.sp,
                                    color = JarvisColors.TextSecondary
                                )
                                Text(
                                    "Updated: ${android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", fact.updatedAt)}",
                                    fontSize = 10.sp,
                                    color = JarvisColors.TextSecondary
                                )
                                if (fact.project.isNotBlank()) {
                                    Text(
                                        "Project: ${fact.project}",
                                        fontSize = 10.sp,
                                        color = JarvisColors.TextSecondary
                                    )
                                }
                                fact.expiresAt?.let { expiresAt ->
                                    Text(
                                        "Expires: ${android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", expiresAt)}",
                                        fontSize = 10.sp,
                                        color = JarvisColors.TextSecondary
                                    )
                                }
                            }
                            IconButton(onClick = {
                                editKey = fact.factKey
                                editValue = fact.factValue
                                editProject = fact.project
                                editingFact = fact
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = JarvisColors.NeonCyan)
                            }
                            IconButton(onClick = { pendingDelete = fact }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { fact ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Delete this memory?", color = JarvisColors.DangerRed) },
            text = {
                Text(
                    "${fact.factKey}: ${fact.factValue}\n\nThis permanently removes it from persistent memory.",
                    color = JarvisColors.TextPrimary
                )
            },
            confirmButton = {
                Button(onClick = {
                    productivityViewModel.deleteMemoryFact(fact)
                    pendingDelete = null
                }) { Text("Delete", color = JarvisColors.DangerRed) }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    editingFact?.let { fact ->
        AlertDialog(
            onDismissRequest = { editingFact = null },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Edit Memory Fact", color = JarvisColors.NeonCyan) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editKey,
                        onValueChange = { editKey = it },
                        label = { Text("Label") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editValue,
                        onValueChange = { editValue = it },
                        label = { Text("Fact Value") }
                    )
                    OutlinedTextField(
                        value = editProject,
                        onValueChange = { editProject = it },
                        label = { Text("Project (optional)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    productivityViewModel.updateMemoryFact(fact, editKey, editValue, editProject)
                    editingFact = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingFact = null }) {
                    Text("Cancel", color = JarvisColors.TextSecondary)
                }
            }
        )
    }

    if (showForgetAll) {
        AlertDialog(
            onDismissRequest = { showForgetAll = false },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Forget all memory?", color = JarvisColors.DangerRed) },
            text = {
                Text(
                    "This permanently deletes every stored memory fact (enabled and disabled). This cannot be undone.",
                    color = JarvisColors.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        productivityViewModel.forgetAllMemoryFacts()
                        showForgetAll = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.DangerRed,
                        contentColor = JarvisColors.TextPrimary
                    )
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showForgetAll = false }) {
                    Text("Cancel", color = JarvisColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
fun AboutJarvisScreen(onBack: () -> Unit) {
    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            JarvisTopBar(title = "About JARVIS AI", onBack = onBack)

            Image(
                painter = painterResource(R.drawable.jarvis_logo),
                contentDescription = "JARVIS Logo",
                modifier = Modifier.size(120.dp)
            )
            Text("JARVIS AI v2.0.0", style = MaterialTheme.typography.headlineMedium)
            Text("com.jarvisai.assistant", style = MaterialTheme.typography.labelMedium)

            GlassCard {
                Text("ARCHITECTURE & SECURITY", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Built with Kotlin, Jetpack Compose, Material 3, MVVM + Clean Architecture, Room Database, Koin DI, OkHttp SSE Streaming, ML Kit Vision, and Android Keystore AES-256-GCM encryption.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            GlassCard {
                Text("EXTERNAL DATA TRANSMISSION NOTICE", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• Chat prompts and enabled memory facts are transmitted via TLS directly to your chosen AI provider endpoint.\n• Voice synthesis requests are sent to ElevenLabs only when enabled and configured with your key.\n• Web research queries are sent to DuckDuckGo / Wikipedia.\n• Your API keys never leave your device except as Authorization headers to your selected endpoints.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = JarvisColors.TextPrimary, fontSize = 13.sp)
            Text(subtitle, color = JarvisColors.TextSecondary, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingsLinkRow(title: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Text(title, color = JarvisColors.NeonCyan, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = JarvisColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Settings hub. Every row navigates to an existing screen and every switch
 * writes an existing persisted setting - no decorative controls.
 */
@Composable
fun SettingsCenterScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    JarvisHudBackground {
        Column(Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "Settings Center",
                subtitle = "Assistant · Voice · Providers · Privacy · System",
                onBack = onBack
            )
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                item {
                    GlassCard {
                        Text("ASSISTANT", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        SettingsToggleRow(
                            "Inject user memory",
                            "Include approved facts in AI prompts",
                            settings.memoryEnabled
                        ) { settingsViewModel.setMemoryEnabled(it) }
                        SettingsToggleRow(
                            "Stream replies",
                            "Show partial AI output while generating",
                            settings.streamingEnabled
                        ) { settingsViewModel.setStreamingEnabled(it) }
                        SettingsToggleRow(
                            "Low power mode",
                            "Slower, cheaper animations",
                            settings.lowPowerMode
                        ) { settingsViewModel.setLowPowerMode(it) }
                        Spacer(Modifier.height(6.dp))
                        SettingsLinkRow("Personalization & persona") { onNavigate(JarvisRoutes.PERSONALIZATION) }
                        SettingsLinkRow("Language (EN / বাংলা / हिन्दी)") { onNavigate(JarvisRoutes.LANGUAGE_SETTINGS) }
                        SettingsLinkRow("Persistent memory") { onNavigate(JarvisRoutes.USER_MEMORY) }
                    }
                }
                item {
                    GlassCard {
                        Text("VOICE", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        SettingsLinkRow("Voice Studio & engines") { onNavigate(JarvisRoutes.ELEVENLABS_SETTINGS) }
                        SettingsLinkRow("Voice profiles") { onNavigate(JarvisRoutes.VOICE_PROFILE_MANAGER) }
                    }
                }
                item {
                    GlassCard {
                        Text("AI PROVIDERS & PRIVACY", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        SettingsLinkRow("AI providers") { onNavigate(JarvisRoutes.PROVIDER_SETTINGS) }
                        SettingsLinkRow("API key vault") { onNavigate(JarvisRoutes.API_KEY_MANAGEMENT) }
                        SettingsLinkRow("Permissions") { onNavigate(JarvisRoutes.PERMISSION_DASHBOARD) }
                    }
                }
                item {
                    GlassCard {
                        Text("SYSTEM", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        SettingsToggleRow(
                            "Resume voice after reboot",
                            "Requires the Android boot permission",
                            settings.resumeAfterBoot
                        ) { settingsViewModel.setResumeAfterBoot(it) }
                        SettingsLinkRow("Diagnostics") { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) }
                        SettingsLinkRow("About JARVIS") { onNavigate(JarvisRoutes.ABOUT) }
                    }
                }
            }
        }
    }
}
