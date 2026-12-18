package com.jarvisai.assistant

import com.google.gson.GsonBuilder
import com.jarvisai.assistant.domain.termux.TermuxConnectionClassifier
import com.jarvisai.assistant.domain.termux.TermuxConnectionState
import com.jarvisai.assistant.domain.termux.TermuxConnectionStatus
import com.jarvisai.assistant.network.ChatMessageDto
import com.jarvisai.assistant.network.LlmChatClient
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

class TermuxConnectionTest {

    // ---------- Pure classification ----------

    @Test
    fun failuresAreClassifiedIntoRealStates() {
        assertEquals(TermuxConnectionStatus.UNAUTHORIZED, TermuxConnectionClassifier.classify("Authentication failed (HTTP 401): bad key"))
        assertEquals(TermuxConnectionStatus.UNAUTHORIZED, TermuxConnectionClassifier.classify("HTTP 403: forbidden"))
        assertEquals(TermuxConnectionStatus.SERVER_ERROR, TermuxConnectionClassifier.classify("HTTP 500: server error"))
        assertEquals(TermuxConnectionStatus.SERVER_ERROR, TermuxConnectionClassifier.classify("HTTP 429: rate limit exceeded"))
        assertEquals(TermuxConnectionStatus.DISCONNECTED, TermuxConnectionClassifier.classify("Connection refused"))
        assertEquals(TermuxConnectionStatus.DISCONNECTED, TermuxConnectionClassifier.classify("Request timed out"))
        assertEquals(TermuxConnectionStatus.DISCONNECTED, TermuxConnectionClassifier.classify(null))
        assertEquals(TermuxConnectionStatus.DISCONNECTED, TermuxConnectionClassifier.classify(" "))
    }

    @Test
    fun backoffIsExponentialAndCapped() {
        assertEquals(750L, TermuxConnectionClassifier.retryDelayMillis(0))
        assertEquals(1500L, TermuxConnectionClassifier.retryDelayMillis(1))
        assertEquals(3000L, TermuxConnectionClassifier.retryDelayMillis(2))
        assertEquals(6000L, TermuxConnectionClassifier.retryDelayMillis(3))
        assertEquals(8000L, TermuxConnectionClassifier.retryDelayMillis(4))
        assertEquals(8000L, TermuxConnectionClassifier.retryDelayMillis(20))
    }

    @Test
    fun reconnectBudgetIsBounded() {
        assertEquals(750L, TermuxConnectionClassifier.nextReconnectDelay(0))
        assertEquals(8000L, TermuxConnectionClassifier.nextReconnectDelay(4))
        assertNull(TermuxConnectionClassifier.nextReconnectDelay(TermuxConnectionClassifier.MAX_RECONNECT_ATTEMPTS))
        assertNull(TermuxConnectionClassifier.nextReconnectDelay(99))
    }

    @Test
    fun onlyTransientStatesScheduleReconnect() {
        assertTrue(TermuxConnectionClassifier.shouldReconnect(TermuxConnectionStatus.DISCONNECTED))
        assertTrue(TermuxConnectionClassifier.shouldReconnect(TermuxConnectionStatus.SERVER_ERROR))
        assertFalse(TermuxConnectionClassifier.shouldReconnect(TermuxConnectionStatus.UNAUTHORIZED))
        assertFalse(TermuxConnectionClassifier.shouldReconnect(TermuxConnectionStatus.CONNECTED))
        assertFalse(TermuxConnectionClassifier.shouldReconnect(TermuxConnectionStatus.UNKNOWN))
    }

    // ---------- State transitions ----------

    @Test
    fun connectionStateTransitionsAreHonest() {
        val initial = TermuxConnectionState()
        assertEquals(TermuxConnectionStatus.UNKNOWN, initial.status)
        assertEquals("Not checked", initial.statusLabel)

        val checking = initial.checking(TermuxConnectionState.DEFAULT_ENDPOINT, now = 10L)
        assertEquals(TermuxConnectionStatus.CHECKING, checking.status)
        assertEquals(10L, checking.checkedAt)

        val connected = checking.connected(
            discovered = listOf("free-llm", "llama-3.3"),
            authenticated = true,
            activeModel = "free-llm",
            now = 20L
        )
        assertEquals(TermuxConnectionStatus.CONNECTED, connected.status)
        assertEquals(2, connected.modelCount)
        assertEquals(listOf("free-llm", "llama-3.3"), connected.models)
        assertEquals(20L, connected.lastSuccessAt)
        assertNull(connected.lastError)
        assertTrue(connected.authLabel.contains("configured"))

        val unauthorized = connected.failed("Authentication failed (HTTP 401)", now = 30L)
        assertEquals(TermuxConnectionStatus.UNAUTHORIZED, unauthorized.status)
        assertEquals(0, unauthorized.modelCount)
        assertTrue(unauthorized.models.isEmpty())
        assertEquals("Rejected", unauthorized.authLabel)
        assertTrue(unauthorized.lastError!!.contains("401"))
        // Last success is historical truth and must not be erased by a failure.
        assertEquals(20L, unauthorized.lastSuccessAt)
    }

    @Test
    fun measuredLatencyIsStoredOnlyFromRealTiming() {
        val connected = TermuxConnectionState().connected(
            discovered = listOf("m1"),
            authenticated = false,
            activeModel = "m1",
            now = 5L,
            latencyMs = 42L
        )
        assertEquals(42L, connected.lastLatencyMs)
        // Without a measurement the field stays null instead of being estimated.
        val unmeasured = TermuxConnectionState().connected(
            discovered = listOf("m1"), authenticated = false, activeModel = "m1", now = 6L
        )
        assertNull(unmeasured.lastLatencyMs)
    }

    @Test
    fun statusLabelsCoverEveryState() {
        TermuxConnectionStatus.values().forEach { status ->
            val label = TermuxConnectionState(status = status).statusLabel
            assertTrue("label for $status", label.isNotBlank())
        }
    }

    // ---------- Real HTTP behavior against MockWebServer ----------

    private lateinit var server: MockWebServer

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun teardown() {
        runCatching { server.shutdown() }
    }

    private fun config(endpoint: String = server.url("/v1").toString()) = ProviderRuntimeConfig(
        provider = AiProviderType.TERMUX_LOCAL,
        model = "m",
        customEndpoint = endpoint,
        hasApiKey = false
    )

    @Test
    fun modelsEndpointSendsBearerOnlyWhenKeyConfigured() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"data\":[{\"id\":\"a\"}]}"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"data\":[{\"id\":\"a\"}]}"))
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())

        client.fetchAvailableModels(config(), apiKey = "secret-token")
        assertEquals("Bearer secret-token", server.takeRequest().getHeader("Authorization"))

        client.fetchAvailableModels(config(), apiKey = "")
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun unauthorizedModelsResponseIsReportedAsFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{\"error\":{\"message\":\"bad token\"}}"))
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val result = client.fetchAvailableModels(config(), apiKey = "wrong")
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("expected 401 detail, got: $message", message.contains("401"))
        assertEquals(
            TermuxConnectionStatus.UNAUTHORIZED,
            TermuxConnectionClassifier.classify(message)
        )
    }

    @Test
    fun malformedModelsResponseFailsInsteadOfCrashing() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("not-valid-json"))
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val result = client.fetchAvailableModels(config(), apiKey = "")
        assertTrue(result.isFailure)
    }

    @Test
    fun connectionRefusedIsReportedAsDisconnected() = runTest {
        val endpoint = server.url("/v1").toString()
        server.shutdown()
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val result = client.fetchAvailableModels(config(endpoint), apiKey = "")
        assertTrue(result.isFailure)
        assertEquals(
            TermuxConnectionStatus.DISCONNECTED,
            TermuxConnectionClassifier.classify(result.exceptionOrNull()?.message)
        )
    }

    @Test
    fun completeWithRetrySucceedsAfterTransientServerError() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"hybrid asha\"}}]}")
        )
        val client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val result = client.completeWithRetry(
            config = config(),
            apiKey = "",
            messages = listOf(ChatMessageDto("user", "hello")),
            maxAttempts = 2
        )
        assertTrue(result.isSuccess)
        assertEquals("hybrid asha", result.getOrNull())
        assertEquals(2, server.requestCount)
    }
}
