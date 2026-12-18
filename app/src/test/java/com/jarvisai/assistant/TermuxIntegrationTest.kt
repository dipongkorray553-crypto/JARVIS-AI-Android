package com.jarvisai.assistant

import com.google.gson.GsonBuilder
import com.jarvisai.assistant.domain.termux.TermuxFallbackPolicy
import com.jarvisai.assistant.domain.termux.TermuxModelFailure
import com.jarvisai.assistant.domain.termux.TermuxModelRouter
import com.jarvisai.assistant.domain.termux.TermuxTask
import com.jarvisai.assistant.network.EndpointSecurity
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.UnavailableLocalLlmRuntime
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TermuxIntegrationTest {

    // ---------- Endpoint security policy ----------

    @Test
    fun endpointPolicyAcceptsHttpsAndLoopbackHttp() {
        assertNull(EndpointSecurity.validateEndpoint("https://api.example.com/v1"))
        assertNull(EndpointSecurity.validateEndpoint("http://127.0.0.1:3001/v1"))
        assertNull(EndpointSecurity.validateEndpoint("http://localhost:3001/v1"))
    }

    @Test
    fun endpointPolicyRejectsRemoteHttpAndInvalidUrls() {
        assertFalse(EndpointSecurity.isValidEndpoint("http://example.com/v1"))
        assertFalse(EndpointSecurity.isValidEndpoint("http://192.168.1.5:3001/v1"))
        assertFalse(EndpointSecurity.isValidEndpoint("not a url"))
        assertFalse(EndpointSecurity.isValidEndpoint(""))
        assertFalse(EndpointSecurity.isValidEndpoint("ftp://example.com/v1"))
        assertTrue(EndpointSecurity.isValidEndpoint("https://example.com/v1"))
    }

    // ---------- Task classification ----------

    @Test
    fun taskClassificationDetectsSpecializedTasks() {
        assertEquals(TermuxTask.TRANSLATION, TermuxTask.fromText("Please translate this to Bengali"))
        assertEquals(TermuxTask.SUMMARIZATION, TermuxTask.fromText("Summarize the article for me"))
        assertEquals(TermuxTask.CODING, TermuxTask.fromText("Write a function that parses JSON"))
        assertEquals(TermuxTask.REASONING, TermuxTask.fromText("Why is the sky blue?"))
        assertEquals(TermuxTask.VISION, TermuxTask.fromText("What do you see in the image?"))
        assertEquals(TermuxTask.GENERAL, TermuxTask.fromText("hello there"))
    }

    // ---------- Model routing ----------

    @Test
    fun modelRouterPicksTaskMatchesFirstAndKeepsFallbackOrder() {
        val available = listOf("gpt-4o-mini", "qwen-code", "llama-3.3")
        val route = TermuxModelRouter.route(TermuxTask.CODING, available)
        assertEquals(listOf("qwen-code", "gpt-4o-mini", "llama-3.3"), route.orderedModels)
        assertEquals("qwen-code", TermuxModelRouter.select(TermuxTask.CODING, available))
        val availableReasoning = listOf("gpt-4o-mini", "llama-reasoning", "llama-3.3")
        assertEquals(listOf("llama-reasoning", "gpt-4o-mini", "llama-3.3"), TermuxModelRouter.route(TermuxTask.REASONING, availableReasoning).orderedModels)
        assertEquals(listOf("gpt-4o-mini", "qwen-code", "llama-3.3"), TermuxModelRouter.route(TermuxTask.GENERAL, available).orderedModels)
    }

    @Test
    fun modelRouterFallsBackToStoredModelWhenNoModelsDiscovered() {
        assertNull(TermuxModelRouter.select(TermuxTask.CODING, emptyList()))
    }

    // ---------- Fallback policy ----------

    @Test
    fun fallbackPolicyClassifiesKnownFailures() {
        assertEquals(TermuxModelFailure.UNAUTHORIZED, TermuxModelFailure.fromMessage("Authentication failed (HTTP 401): bad key"))
        assertEquals(TermuxModelFailure.INVALID_REQUEST, TermuxModelFailure.fromMessage("HTTP 400: invalid request body"))
        assertEquals(TermuxModelFailure.RATE_LIMIT, TermuxModelFailure.fromMessage("HTTP 429: rate limit exceeded"))
        assertEquals(TermuxModelFailure.SERVER_ERROR, TermuxModelFailure.fromMessage("HTTP 500: server error"))
        assertEquals(TermuxModelFailure.TIMEOUT, TermuxModelFailure.fromMessage("Request timed out"))
        assertEquals(TermuxModelFailure.UNAVAILABLE, TermuxModelFailure.fromMessage("Connection refused"))
        assertEquals(TermuxModelFailure.UNAVAILABLE, TermuxModelFailure.fromMessage("HTTP 404: model not found"))
        assertEquals(TermuxModelFailure.UNAVAILABLE, TermuxModelFailure.fromMessage("Failed to connect to /127.0.0.1:3001"))
        assertNull(TermuxModelFailure.fromMessage(null))
        assertNull(TermuxModelFailure.fromMessage("Something else went wrong"))
    }

    @Test
    fun fallbackPolicyOnlyRetriesTransientFailures() {
        assertFalse(TermuxFallbackPolicy.isRetryable(TermuxModelFailure.UNAUTHORIZED))
        assertFalse(TermuxFallbackPolicy.isRetryable(TermuxModelFailure.INVALID_REQUEST))
        assertTrue(TermuxFallbackPolicy.isRetryable(TermuxModelFailure.TIMEOUT))
        assertTrue(TermuxFallbackPolicy.isRetryable(TermuxModelFailure.RATE_LIMIT))
        assertTrue(TermuxFallbackPolicy.isRetryable(TermuxModelFailure.SERVER_ERROR))
        assertTrue(TermuxFallbackPolicy.isRetryable(TermuxModelFailure.UNAVAILABLE))
    }

    // ---------- Honest local runtime adapter ----------

    @Test
    fun unavailableLocalLlmRuntimeReportsUnavailable() = runTest {
        assertFalse(UnavailableLocalLlmRuntime.isAvailable())
        val result = UnavailableLocalLlmRuntime.complete("hello")
        assertTrue(result.isFailure)
        assertEquals("No local LLM runtime is installed (GGUF/llama.cpp).", result.exceptionOrNull()?.message ?: "")
    }

    // ---------- Gateway client without credentials ----------

    private lateinit var server: MockWebServer

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun termuxGatewayModelDiscoveryWorksWithoutApiKey() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"data\":[{\"id\":\"free-llm\"},{\"id\":\"llama-3.3\"}]}"))
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val config = ProviderRuntimeConfig(
            provider = AiProviderType.TERMUX_LOCAL,
            model = "",
            customEndpoint = server.url("/v1").toString(),
            hasApiKey = false
        )
        val result = client.fetchAvailableModels(config, apiKey = "")
        val models = result.getOrNull()
        assertEquals(listOf("free-llm", "llama-3.3"), models)
        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Authorization"))
    }

    @Test
    fun clientRejectsRemoteCleartextEndpoint() = runTest {
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val config = ProviderRuntimeConfig(
            provider = AiProviderType.TERMUX_LOCAL,
            model = "m",
            customEndpoint = "http://example.com/v1",
            hasApiKey = false
        )
        val result = client.fetchAvailableModels(config, apiKey = "")
        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()?.message ?: ""
        // Android NetworkSecurityConfig blocks remote cleartext but allows localhost
        assertTrue("Expected cleartext/localhost error, got: $msg",
            msg.contains("cleartext") || msg.contains("localhost") || msg.contains("HTTP"))
    }

    @Test
    fun loopbackAllowedForTermuxEndpoint() = runTest {
        // 127.0.0.1 should be allowed by EndpointSecurity
        val allowed = com.jarvisai.assistant.network.EndpointSecurity.isValidEndpoint("http://127.0.0.1:3001/v1")
        assertTrue("127.0.0.1:3001 should be valid loopback endpoint", allowed)
        // localhost should also be allowed
        val allowed2 = com.jarvisai.assistant.network.EndpointSecurity.isValidEndpoint("http://localhost:3001/v1")
        assertTrue("localhost:3001 should be valid loopback endpoint", allowed2)
    }

    @Test
    fun remoteHttpRejectedByEndpointSecurity() = runTest {
        // Remote HTTP should be rejected
        val rejected = !com.jarvisai.assistant.network.EndpointSecurity.isValidEndpoint("http://example.com/v1")
        assertTrue("example.com HTTP should be rejected", rejected)
        // HTTPS should be allowed
        val allowed = com.jarvisai.assistant.network.EndpointSecurity.isValidEndpoint("https://example.com/v1")
        assertTrue("example.com HTTPS should be allowed", allowed)
    }

    @Test
    fun offlineFallbackDecisionCoversServerUnavailable() {
        val failure = TermuxModelFailure.fromMessage("Connection refused")
        assertEquals(TermuxModelFailure.UNAVAILABLE, failure)
        assertTrue(TermuxFallbackPolicy.isRetryable(failure!!))
        // unavailable/timeout/server_error failures trigger local-intelligence fallback for Termux in ChatViewModel
        val timeout = TermuxModelFailure.fromMessage("Request timed out")
        assertTrue(timeout == TermuxModelFailure.TIMEOUT)
    }
}
