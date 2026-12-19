package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.data.skills.GitHubSkillImporter
import com.jarvisai.assistant.data.skills.GitHubSkillUpdater
import com.jarvisai.assistant.data.skills.RoomSkillRegistry
import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.di.appModule
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.cognitive.SkillExecutionAdapter
import com.jarvisai.assistant.domain.skills.SkillCreator
import com.jarvisai.assistant.domain.skills.SkillRegistry
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.network.WebResearchClient
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.SkillCenterViewModel
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real Koin container resolution against the production [appModule], on a
 * Robolectric Android context. No static source parsing and no hand-built
 * duplicate module: every instance below comes from the real graph.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KoinRuntimeTest : KoinComponent {

    @Before
    fun setUp() {
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext<Context>())
            modules(appModule)
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun skillRegistryResolvesAsRoomSingleton() {
        val first = get<SkillRegistry>()
        val second = get<SkillRegistry>()
        assertTrue("SkillRegistry must be backed by Room", first is RoomSkillRegistry)
        assertSame("SkillRegistry must be a singleton", first, second)
    }

    @Test
    fun concreteRegistryAliasResolvesToTheSameSingleton() {
        val byInterface = get<SkillRegistry>()
        val byConcrete = get<RoomSkillRegistry>()
        assertSame(
            "The concrete alias must not create a second registry instance",
            byInterface,
            byConcrete
        )
    }

    @Test
    fun skillExecutionAdapterResolvesAsSingleton() {
        val first = get<SkillExecutionAdapter>()
        val second = get<SkillExecutionAdapter>()
        assertNotNull(first)
        assertSame(first, second)
    }

    @Test
    fun skillCenterViewModelResolvesWithRealDependencies() {
        val viewModel = SkillCenterViewModel(
            get<SkillRegistry>(),
            get<RoomSkillRegistry>(),
            get<SkillCreator>(),
            get<GitHubSkillImporter>(),
            get<GitHubSkillUpdater>(),
            get<SkillDao>()
        )
        assertNotNull(viewModel)
        assertSame(get<SkillRegistry>(), get<RoomSkillRegistry>())
    }

    @Test
    fun chatViewModelResolvesWithRealDependencies() {
        val viewModel = ChatViewModel(
            chatRepository = get<ChatRepository>(),
            productivityRepository = get<ProductivityRepository>(),
            settingsStore = get<AppSettingsStore>(),
            automationManager = get(),
            voiceRecognizer = get<VoiceRecognizerManager>(),
            voiceOutput = get<VoiceOutputEngine>(),
            webResearchClient = get<WebResearchClient>(),
            personalizationStore = get<PersonalizationStore>(),
            cognitiveBrain = get<CognitiveBrain>(),
            networkAvailability = get<NetworkAvailability>(),
            skillRegistry = get<SkillRegistry>(),
            skillExecution = get<SkillExecutionAdapter>()
        )
        assertNotNull(viewModel)
    }
}
