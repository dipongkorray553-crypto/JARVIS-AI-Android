package com.jarvisai.assistant.di

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.jarvisai.assistant.automation.BackgroundCommandDispatcher
import com.jarvisai.assistant.automation.PhoneAutomationManager
import com.jarvisai.assistant.data.activity.FileActionLedger
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.domain.provider.ProviderHealthMonitor
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.network.ElevenLabsClient
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.network.WebResearchClient
import com.jarvisai.assistant.presentation.ActivityTimelineViewModel
import com.jarvisai.assistant.presentation.AutomationViewModel
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.ProductivityViewModel
import com.jarvisai.assistant.presentation.SettingsViewModel
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.security.SecretStore
import com.jarvisai.assistant.voice.OnlineTtsClient
import com.jarvisai.assistant.voice.TtsVoiceInspector
import com.jarvisai.assistant.voice.VoiceSessionCoordinator
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.util.concurrent.TimeUnit

val appModule = module {
    single { SecretStore(androidContext()) }
    single { PersonalizationStore(get()) }
    single { AppSettingsStore(androidContext()) }
    single { JarvisDatabase.build(androidContext()) }
    single { get<JarvisDatabase>().conversationDao() }
    single { get<JarvisDatabase>().noteDao() }
    single { get<JarvisDatabase>().reminderDao() }
    single { get<JarvisDatabase>().memoryDao() }
    single { get<JarvisDatabase>().voiceProfileDao() }
    single { get<JarvisDatabase>().skillDao() }

    // S8 Skills foundation: local storage, registry, importer/updater.
    single { com.jarvisai.assistant.data.skills.SkillFileStore(java.io.File(androidContext().filesDir, "skills")) }
    single<com.jarvisai.assistant.domain.skills.SkillRegistry> {
        com.jarvisai.assistant.data.skills.RoomSkillRegistry(
            get(),
            com.jarvisai.assistant.data.skills.SkillManifestParser::parseManifest,
            get()
        )
    }
    single {
        com.jarvisai.assistant.domain.skills.SkillLoader(
            get<com.jarvisai.assistant.data.skills.SkillFileStore>().rootDir,
            com.jarvisai.assistant.data.skills.SkillManifestParser::parseManifest
        )
    }
    single {
        com.jarvisai.assistant.domain.skills.SkillCreator(
            java.io.File(androidContext().filesDir, "skill_drafts"),
            com.jarvisai.assistant.data.skills.SkillManifestParser::parseManifest
        )
    }
    // Concrete alias so coordinated uninstall (RoomSkillRegistry.uninstallCompletely) stays reachable.
    single { get<com.jarvisai.assistant.domain.skills.SkillRegistry>() as com.jarvisai.assistant.data.skills.RoomSkillRegistry }
    single { com.jarvisai.assistant.data.skills.GitHubSkillImporter(get(), get(), get()) }
    single {
        com.jarvisai.assistant.data.skills.GitHubSkillUpdater(
            get(),
            get(),
            get(),
            com.jarvisai.assistant.data.skills.SkillManifestParser::parseManifest
        )
    }
    // S9: declarative Skill action adapter. Sensitive intents are returned for
    // the existing confirmation dialog; it never executes them itself.
    single {
        com.jarvisai.assistant.domain.cognitive.SkillExecutionAdapter(
            executeIntent = { intent ->
                get<PhoneAutomationManager>().execute(intent).let { outcome ->
                    if (outcome.success) outcome.message else null
                }
            },
            recordAudit = { skillId, version, action, result, detail ->
                get<com.jarvisai.assistant.domain.skills.SkillRegistry>()
                    .recordExecution(skillId, result, "$action v$version: $detail")
            }
        )
    }

    single<Gson> { GsonBuilder().setLenient().create() }

    single {
        val logger = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
            redactHeader("xi-api-key")
        }
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(logger)
            .build()
    }

    single { LlmChatClient(get(), get()) }
    single { ElevenLabsClient(androidContext(), get(), get()) }
    single { WebResearchClient(get(), get()) }
    single { NetworkAvailability(androidContext()) }
    single { CognitiveBrain() }
    single { com.jarvisai.assistant.domain.cognitive.CognitiveOrchestrator(get()) }
    single { ProviderHealthMonitor() }

    // S11: local, bounded, privacy-safe action ledger (app-private JSONL).
    single {
        FileActionLedger(
            java.io.File(androidContext().filesDir, "activity/action_ledger.jsonl")
        )
    }
    single<ActionLedger> { get<FileActionLedger>() }

    single { ChatRepository(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { ProductivityRepository(get(), get(), get(), get()) }
    single { PhoneAutomationManager(androidContext(), get(), get()) }
    single { BackgroundCommandDispatcher(androidContext(), get(), get(), get(), get(), get()) }
    single { VoiceSessionCoordinator() }
    single { VoiceRecognizerManager(androidContext(), get()) }
    single { TtsVoiceInspector(androidContext()) }
    single { OnlineTtsClient(androidContext(), get()) }
    single {
        com.jarvisai.assistant.voice.TermuxNeuralTtsClient(
            okHttpClient = get(),
            gson = get(),
            cacheDir = java.io.File(androidContext().cacheDir, "neural_tts")
        )
    }
    single { VoiceOutputEngine(androidContext(), get(), get(), get(), get(), get(), get(), get(), get()) }

    viewModel {
        com.jarvisai.assistant.presentation.SkillCenterViewModel(
            get(), get(), get(), get(), get(), get()
        )
    }
    viewModel { ActivityTimelineViewModel(get(), get()) }
    viewModel { PrivacyCenterViewModel(androidContext(), get(), get(), get(), get(), get(), get()) }
    viewModel { ChatViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get(), get(), get(), get()) }
    viewModel { ProductivityViewModel(get(), get(), get()) }
    viewModel { AutomationViewModel(get()) }
}
