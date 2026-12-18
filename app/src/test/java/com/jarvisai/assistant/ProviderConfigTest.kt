package com.jarvisai.assistant

import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import com.jarvisai.assistant.security.SecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProviderConfigTest {

    @Test
    fun allEightProvidersAreConfiguredWithDistinctSlots() {
        assertEquals(8, AiProviderType.entries.size)
        val slots = AiProviderType.entries.map { SecretStore.providerSlot(it.id) }.toSet()
        assertEquals(8, slots.size)
        assertNotEquals(SecretStore.SLOT_ELEVENLABS, slots.first())
    }

    @Test
    fun termuxLocalProviderDefaultsToLoopbackGateway() {
        val provider = AiProviderType.TERMUX_LOCAL
        assertEquals("termux_local", provider.id)
        assertEquals("http://127.0.0.1:3001/v1", provider.defaultBaseUrl)
        assertEquals("", provider.defaultModel)
        assertEquals("http://127.0.0.1:3001/v1", AiProviderType.fromId("termux_local").defaultBaseUrl)
    }

    @Test
    fun customEndpointOverridesDefaultAndTrimsTrailingSlash() {
        val cfg = ProviderRuntimeConfig(
            provider = AiProviderType.OPENAI,
            model = "gpt-4o",
            customEndpoint = "https://proxy.example.com/v1/",
            hasApiKey = true
        )
        assertEquals("https://proxy.example.com/v1", cfg.effectiveBaseUrl)

        val fallback = cfg.copy(customEndpoint = "  ")
        assertEquals("https://api.openai.com/v1", fallback.effectiveBaseUrl)
    }

    @Test
    fun supportsEnglishBengaliAndHindiLocales() {
        assertEquals(AssistantLanguage.ENGLISH, AssistantLanguage.fromCode("en-US"))
        assertEquals(AssistantLanguage.BENGALI, AssistantLanguage.fromCode("bn-BD"))
        assertEquals(AssistantLanguage.HINDI, AssistantLanguage.fromCode("hi-IN"))
    }
}
