package com.jarvisai.assistant.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.services.FloatingOrbService
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.services.VoiceWakeWordService
import com.jarvisai.assistant.ui.screens.*
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.ui.theme.JarvisTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.koin.androidx.compose.koinViewModel

class MainActivity : ComponentActivity() {

    private val externalNavigation = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        externalNavigation.value = routeForIntent(intent)

        setContent {
            JarvisTheme {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                    color = JarvisColors.Obsidian
                ) {
                    val navController = rememberNavController()
                    val chatVm: ChatViewModel = koinViewModel()
                    val settingsVm: SettingsViewModel = koinViewModel()
                    val productivityVm: ProductivityViewModel = koinViewModel()
                    val automationVm: AutomationViewModel = koinViewModel()
                    val activityVm: ActivityTimelineViewModel = koinViewModel()

                    val settings by settingsVm.settings.collectAsState()
                    val providerConfigs by settingsVm.providerConfigs.collectAsState()
                    val activeProviderModel = providerConfigs
                        .firstOrNull { it.type == settings.activeProvider }?.model
                        ?.ifBlank { settings.activeProvider.defaultModel }
                        ?: settings.activeProvider.defaultModel

                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner, chatVm) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_STOP) {
                                chatVm.handleAppBackground()
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    val externalRoute by externalNavigation.collectAsState()
                    LaunchedEffect(externalRoute) {
                        externalRoute?.let { route ->
                            val launchIntent = intent
                            // Sensitive-action extras are accepted only with a process-local one-time token.
                            // This prevents arbitrary external apps from pre-filling trusted confirmation flows.
                            val trustedSensitiveRequest = com.jarvisai.assistant.automation.InternalActionRequestGate.consume(launchIntent)
                            val whatsAppTarget = com.jarvisai.assistant.automation.InternalActionRequestGate.sanitizeTarget(
                                launchIntent.getStringExtra(EXTRA_WHATSAPP_TARGET)
                            )
                            val whatsAppBody = com.jarvisai.assistant.automation.InternalActionRequestGate.sanitizeBody(
                                launchIntent.getStringExtra(EXTRA_WHATSAPP_BODY)
                            )
                            val actionKind = launchIntent.getStringExtra(EXTRA_PENDING_ACTION_KIND)?.trim().orEmpty()
                            val actionTarget = com.jarvisai.assistant.automation.InternalActionRequestGate.sanitizeTarget(
                                launchIntent.getStringExtra(EXTRA_PENDING_ACTION_TARGET)
                            )
                            val actionBody = com.jarvisai.assistant.automation.InternalActionRequestGate.sanitizeBody(
                                launchIntent.getStringExtra(EXTRA_PENDING_ACTION_BODY)
                            )
                            if (route == JarvisRoutes.CHAT && trustedSensitiveRequest && !whatsAppTarget.isNullOrBlank() && whatsAppBody.isNotBlank()) {
                                chatVm.requestWhatsAppMessageConfirmation(whatsAppTarget, whatsAppBody)
                            } else if (route == JarvisRoutes.CHAT && trustedSensitiveRequest &&
                                com.jarvisai.assistant.automation.InternalActionRequestGate.isAllowedKind(actionKind) &&
                                !actionTarget.isNullOrBlank()
                            ) {
                                chatVm.requestSensitiveActionConfirmation(actionKind, actionTarget, actionBody)
                            }
                            // Always clear sensitive extras after handling (valid or not).
                            launchIntent.removeExtra(EXTRA_WHATSAPP_TARGET)
                            launchIntent.removeExtra(EXTRA_WHATSAPP_BODY)
                            launchIntent.removeExtra(EXTRA_PENDING_ACTION_KIND)
                            launchIntent.removeExtra(EXTRA_PENDING_ACTION_TARGET)
                            launchIntent.removeExtra(EXTRA_PENDING_ACTION_BODY)
                            navController.navigate(route)
                            externalNavigation.value = null
                        }
                    }

                    // A legal, user-initiated recovery point. Boot alone cannot start a
                    // microphone FGS on Android 14+, so BootRecoveryReceiver only records intent.
                    LaunchedEffect(Unit) {
                        val current = settingsVm.settings.first()
                        if (current.bootRecoveryPending) {
                            if (current.wakeWordEnabled && JarvisServiceController.hasMicrophone(this@MainActivity)) {
                                JarvisServiceController.startWake(this@MainActivity)
                            }
                            if (current.floatingOrbEnabled && JarvisServiceController.hasOverlay(this@MainActivity)) {
                                JarvisServiceController.startOrb(this@MainActivity)
                            }
                            settingsVm.clearBootRecoveryPending()
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = JarvisRoutes.SPLASH
                    ) {
                        composable(JarvisRoutes.SPLASH) {
                            SplashScreen(
                                onboardingCompleted = settings.onboardingCompleted,
                                onNavigateNext = { target ->
                                    navController.navigate(target) {
                                        popUpTo(JarvisRoutes.SPLASH) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(JarvisRoutes.ONBOARDING) {
                            OnboardingScreen(
                                onFinish = {
                                    settingsVm.completeOnboarding()
                                    navController.navigate(JarvisRoutes.HOME) {
                                        popUpTo(JarvisRoutes.ONBOARDING) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(JarvisRoutes.HOME) {
                            HomeDashboardScreen(
                                settings = settings,
                                providerModel = activeProviderModel,
                                chatViewModel = chatVm,
                                productivityViewModel = productivityVm,
                                activityViewModel = activityVm,
                                onNavigate = { navController.navigate(it) },
                                onOpenModuleLauncher = { navController.navigate(JarvisRoutes.MODULE_LAUNCHER) },
                                onAvatarModeSelected = { mode -> settingsVm.setAvatarMode(mode) }
                            )
                        }

                        composable(JarvisRoutes.MODULE_LAUNCHER) {
                            ModuleLauncherScreen(
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.CHAT) {
                            ChatScreen(
                                settings = settings,
                                chatViewModel = chatVm,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.VOICE_ASSISTANT) {
                            VoiceAssistantScreen(
                                settings = settings,
                                chatViewModel = chatVm,
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.HOLOGRAPHIC_ORB) {
                            HolographicOrbScreen(
                                settings = settings,
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.SKILLS_CENTER) {
                            SkillCenterScreen(
                                viewModel = koinViewModel(),
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.ACTIVITY_TIMELINE) {
                            ActivityTimelineScreen(
                                viewModel = activityVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.PRIVACY_CENTER) {
                            PrivacyCenterScreen(
                                viewModel = koinViewModel(),
                                onBack = { navController.popBackStack() },
                                onOpenProviderSettings = { navController.navigate(JarvisRoutes.PROVIDER_SETTINGS) },
                                onOpenVoiceSettings = { navController.navigate(JarvisRoutes.ELEVENLABS_SETTINGS) },
                                onOpenPermissionSettings = { navController.navigate(JarvisRoutes.PERMISSION_DASHBOARD) },
                                onOpenActivityTimeline = { navController.navigate(JarvisRoutes.ACTIVITY_TIMELINE) }
                            )
                        }

                        composable(JarvisRoutes.PROVIDER_SETTINGS) {
                            AiProviderSettingsScreen(
                                settings = settings,
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.API_KEY_MANAGEMENT) {
                            ApiKeyManagementScreen(
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.ELEVENLABS_SETTINGS) {
                            ElevenLabsSettingsScreen(
                                settings = settings,
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.VOICE_PROFILE_MANAGER) {
                            VoiceProfileManagerScreen(
                                settings = settings,
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.LANGUAGE_SETTINGS) {
                            LanguageSettingsScreen(
                                settings = settings,
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.PERSONALIZATION) {
                            PersonalizationSettingsScreen(
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.PHONE_AUTOMATION) {
                            PhoneAutomationDashboardScreen(
                                automationViewModel = automationVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.PERMISSION_DASHBOARD) {
                            PermissionDashboardScreen(
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.SERVICE_DIAGNOSTICS) {
                            ServiceDiagnosticsScreen(
                                settingsViewModel = settingsVm,
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.QUICK_ACTIONS) {
                            QuickActionsScreen(
                                onBack = { navController.popBackStack() },
                                onNavigate = { navController.navigate(it) }
                            )
                        }

                        composable(JarvisRoutes.NOTES_REMINDERS) {
                            NotesRemindersScreen(
                                productivityViewModel = productivityVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.CONVERSATION_HISTORY) {
                            ConversationHistoryScreen(
                                chatViewModel = chatVm,
                                onOpenConversation = { navController.navigate(JarvisRoutes.CHAT) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.USER_MEMORY) {
                            UserMemorySettingsScreen(
                                settings = settings,
                                settingsViewModel = settingsVm,
                                productivityViewModel = productivityVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.OCR_QR_TOOLS) {
                            OcrQrToolsScreen(onBack = { navController.popBackStack() })
                        }

                        composable(JarvisRoutes.VISION_CAMERA) {
                            VisionCameraScreen(onBack = { navController.popBackStack() })
                        }

                        composable(JarvisRoutes.WEB_RESEARCH) {
                            WebResearchScreen(
                                productivityViewModel = productivityVm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(JarvisRoutes.ABOUT) {
                            AboutJarvisScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        externalNavigation.value = routeForIntent(intent)
    }

    private fun routeForIntent(intent: Intent?): String? = when {
        intent?.let { it.hasExtra(EXTRA_WHATSAPP_TARGET) && it.hasExtra(EXTRA_WHATSAPP_BODY) } == true ->
            JarvisRoutes.CHAT
        intent?.hasExtra(EXTRA_PENDING_ACTION_KIND) == true -> JarvisRoutes.CHAT
        intent?.getBooleanExtra(FloatingOrbService.EXTRA_OPEN_QUICK_ACTIONS, false) == true ->
            JarvisRoutes.QUICK_ACTIONS
        intent?.getBooleanExtra(FloatingOrbService.EXTRA_OPEN_VOICE, false) == true ||
            intent?.getBooleanExtra(VoiceWakeWordService.EXTRA_WAKE_TRIGGERED, false) == true ->
            JarvisRoutes.VOICE_ASSISTANT
        else -> null
    }

    companion object {
        const val EXTRA_WHATSAPP_TARGET = "com.jarvisai.assistant.extra.WHATSAPP_TARGET"
        const val EXTRA_WHATSAPP_BODY = "com.jarvisai.assistant.extra.WHATSAPP_BODY"
        const val EXTRA_PENDING_ACTION_KIND = "com.jarvisai.assistant.extra.PENDING_ACTION_KIND"
        const val EXTRA_PENDING_ACTION_TARGET = "com.jarvisai.assistant.extra.PENDING_ACTION_TARGET"
        const val EXTRA_PENDING_ACTION_BODY = "com.jarvisai.assistant.extra.PENDING_ACTION_BODY"
        const val PENDING_ACTION_CALL = "call"
        const val PENDING_ACTION_SMS = "sms"
        const val PENDING_ACTION_WHATSAPP_CALL = "whatsapp_call"
        const val PENDING_ACTION_WHATSAPP_MESSAGE = "whatsapp_message"
    }
}
