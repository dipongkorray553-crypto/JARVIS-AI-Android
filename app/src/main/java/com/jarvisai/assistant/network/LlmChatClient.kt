package com.jarvisai.assistant.network

import com.google.gson.Gson
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException

sealed interface StreamChunk {
    data class Token(val text: String) : StreamChunk
    data object Completed : StreamChunk
    data class Failure(val message: String) : StreamChunk
}

class LlmChatClient(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun streamChat(
        config: ProviderRuntimeConfig,
        apiKey: String,
        messages: List<ChatMessageDto>
    ): Flow<StreamChunk> = callbackFlow {
        val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
        if (endpointError != null) {
            trySend(StreamChunk.Failure(endpointError))
            close()
            return@callbackFlow
        }
        val url = "${config.effectiveBaseUrl}/chat/completions"
        val payload = gson.toJson(
            ChatCompletionRequest(
                model = config.model,
                messages = messages,
                stream = true
            )
        )

        val request = buildAuthorizedRequest(url, config.provider, apiKey)
            .post(payload.toRequestBody(jsonMediaType))
            .header("Accept", "text/event-stream")
            .build()

        val factory = EventSources.createFactory(okHttpClient)
        var completed = false

        val eventSource = factory.newEventSource(request, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (data == "[DONE]") {
                    if (!completed) {
                        completed = true
                        trySend(StreamChunk.Completed)
                        close()
                    }
                    return
                }
                val chunk = runCatching { gson.fromJson(data, ChatCompletionResponse::class.java) }.getOrNull()
                val delta = chunk?.choices?.firstOrNull()?.delta
                val tokenText = delta?.content ?: delta?.reasoningContent
                if (!tokenText.isNullOrEmpty()) {
                    trySend(StreamChunk.Token(tokenText))
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (!completed) {
                    completed = true
                    trySend(StreamChunk.Completed)
                }
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (completed) return
                completed = true
                val detail = parseHttpError(response, t)
                trySend(StreamChunk.Failure(detail))
                close()
            }
        })

        awaitClose { eventSource.cancel() }
    }

    suspend fun completeWithRetry(
        config: ProviderRuntimeConfig,
        apiKey: String,
        messages: List<ChatMessageDto>,
        maxAttempts: Int = 3
    ): Result<String> = withContext(Dispatchers.IO) {
        val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
        if (endpointError != null) {
            return@withContext Result.failure(IllegalStateException(endpointError))
        }
        var lastError: Throwable? = null
        repeat(maxAttempts) { attempt ->
            try {
                val url = "${config.effectiveBaseUrl}/chat/completions"
                val payload = gson.toJson(
                    ChatCompletionRequest(
                        model = config.model,
                        messages = messages,
                        stream = false
                    )
                )
                val request = buildAuthorizedRequest(url, config.provider, apiKey)
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = extractErrorMessage(response.code, bodyString)
                        if (response.code == 429 || response.code >= 500) {
                            lastError = IOException(msg)
                        } else {
                            return@withContext Result.failure(IllegalStateException(msg))
                        }
                    } else {
                        val parsed = gson.fromJson(bodyString, ChatCompletionResponse::class.java)
                        val msgContent = parsed.choices?.firstOrNull()?.message?.content
                            ?: parsed.choices?.firstOrNull()?.message?.reasoningContent
                        if (msgContent.isNullOrBlank()) {
                            return@withContext Result.failure(IllegalStateException("Provider returned an empty response."))
                        }
                        return@withContext Result.success(msgContent)
                    }
                }
            } catch (e: IOException) {
                lastError = e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
            if (attempt < maxAttempts - 1) {
                // Exponential backoff (750, 1500, 3000 … capped), never an infinite retry.
                delay(com.jarvisai.assistant.domain.termux.TermuxConnectionClassifier.retryDelayMillis(attempt))
            }
        }
        Result.failure(lastError ?: IOException("Failed to contact ${config.provider.displayName}"))
    }

    suspend fun fetchAvailableModels(
        config: ProviderRuntimeConfig,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
            if (endpointError != null) error(endpointError)
            val url = "${config.effectiveBaseUrl}/models"
            val request = buildAuthorizedRequest(url, config.provider, apiKey).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(extractErrorMessage(response.code, body))
                }
                val list = gson.fromJson(body, ModelsListResponse::class.java)
                list.data?.map { it.id }?.sorted().orEmpty()
            }
        }
    }

    private fun buildAuthorizedRequest(
        url: String,
        provider: AiProviderType,
        apiKey: String
    ): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }

        if (provider == AiProviderType.OPENROUTER) {
            builder.header("HTTP-Referer", "https://github.com/jarvis-ai-android")
            builder.header("X-Title", "JARVIS AI Android")
        }
        return builder
    }

    private fun parseHttpError(response: Response?, t: Throwable?): String {
        val code = response?.code
        val body = runCatching { response?.body?.string() }.getOrNull().orEmpty()
        return if (code != null) {
            extractErrorMessage(code, body)
        } else {
            t?.message ?: "Streaming connection interrupted"
        }
    }

    private fun extractErrorMessage(code: Int, body: String): String {
        val parsed = runCatching { gson.fromJson(body, ApiErrorResponse::class.java) }.getOrNull()
        val detail = parsed?.error?.message ?: parsed?.message ?: body.take(240)
        return when (code) {
            401 -> "Authentication failed (HTTP 401): Check your API key. $detail"
            429 -> "Rate limit exceeded (HTTP 429): Slow down or switch providers. $detail"
            else -> "HTTP $code: $detail"
        }.trim()
    }
}
