package com.jarvisai.assistant.domain.termux

/** Real connection states for the Termux FreeLLMAPI gateway. */
enum class TermuxConnectionStatus {
    UNKNOWN,
    CHECKING,
    CONNECTED,
    DISCONNECTED,
    UNAUTHORIZED,
    SERVER_ERROR
}

/**
 * Snapshot of the gateway connection. It is updated only from real request
 * outcomes (never from mock values) and is safe to show in the UI: it carries
 * no API key, only whether one is configured.
 */
data class TermuxConnectionState(
    val status: TermuxConnectionStatus = TermuxConnectionStatus.UNKNOWN,
    val endpoint: String = "http://127.0.0.1:3001/v1",
    val modelCount: Int = 0,
    /** Discovered model ids; capped so the snapshot stays light. */
    val models: List<String> = emptyList(),
    val activeModel: String = "",
    val authenticated: Boolean = false,
    val lastSuccessAt: Long? = null,
    val lastError: String? = null,
    val checkedAt: Long? = null,
    /** Measured round-trip of the last /models check in milliseconds (real timing, never estimated). */
    val lastLatencyMs: Long? = null
) {
    val statusLabel: String
        get() = when (status) {
            TermuxConnectionStatus.UNKNOWN -> "Not checked"
            TermuxConnectionStatus.CHECKING -> "Checking…"
            TermuxConnectionStatus.CONNECTED -> "Connected"
            TermuxConnectionStatus.DISCONNECTED -> "Disconnected"
            TermuxConnectionStatus.UNAUTHORIZED -> "Unauthorized"
            TermuxConnectionStatus.SERVER_ERROR -> "Server error"
        }

    val authLabel: String
        get() = when {
            status == TermuxConnectionStatus.UNAUTHORIZED -> "Rejected"
            authenticated -> "Token configured"
            else -> "No token (optional)"
        }

    fun checking(endpoint: String, now: Long): TermuxConnectionState = copy(
        status = TermuxConnectionStatus.CHECKING,
        endpoint = endpoint,
        checkedAt = now,
        lastError = null
    )

    fun connected(
        discovered: List<String>,
        authenticated: Boolean,
        activeModel: String,
        now: Long,
        latencyMs: Long? = null
    ): TermuxConnectionState = copy(
        status = TermuxConnectionStatus.CONNECTED,
        models = discovered.take(MAX_MODELS),
        modelCount = discovered.size,
        activeModel = activeModel,
        authenticated = authenticated,
        lastSuccessAt = now,
        checkedAt = now,
        lastError = null,
        lastLatencyMs = latencyMs
    )

    fun failed(message: String?, now: Long): TermuxConnectionState = copy(
        status = TermuxConnectionClassifier.classify(message),
        modelCount = 0,
        models = emptyList(),
        checkedAt = now,
        lastError = message?.take(240)
    )

    companion object {
        private const val MAX_MODELS = 100
        const val DEFAULT_ENDPOINT = "http://127.0.0.1:3001/v1"
    }
}

/**
 * Pure classification and retry policy for the Termux gateway. Every rule is
 * unit-tested; the ViewModel only applies the decisions.
 */
object TermuxConnectionClassifier {

    /** Maximum automatic reconnect attempts before giving up (no infinite loop). */
    const val MAX_RECONNECT_ATTEMPTS = 5
    const val BASE_RETRY_MILLIS = 750L
    const val MAX_RETRY_MILLIS = 8_000L

    /**
     * Maps a real failure message to a UI state. Rate limits and 5xx are
     * server-side problems; 401/403 are authentication; everything else
     * (refused, timeout, cleartext, unknown) means not connected.
     */
    fun classify(message: String?): TermuxConnectionStatus {
        if (message.isNullOrBlank()) return TermuxConnectionStatus.DISCONNECTED
        val m = message.lowercase()
        return when {
            m.contains("http 401") || m.contains("http 403") ||
                m.contains("unauthorized") || m.contains("authentication failed") ->
                TermuxConnectionStatus.UNAUTHORIZED
            m.contains("http 5") || m.contains("server error") ||
                m.contains("http 429") || m.contains("rate limit") ->
                TermuxConnectionStatus.SERVER_ERROR
            else -> TermuxConnectionStatus.DISCONNECTED
        }
    }

    /** Exponential backoff for retry [attempt] (0-based): 750, 1500, 3000, 6000, 8000 capped. */
    fun retryDelayMillis(attempt: Int, baseMillis: Long = BASE_RETRY_MILLIS, capMillis: Long = MAX_RETRY_MILLIS): Long {
        if (attempt < 0) return baseMillis
        val shift = attempt.coerceAtMost(10)
        val raw = baseMillis shl shift
        return raw.coerceAtMost(capMillis)
    }

    /**
     * Delay before the next automatic reconnect, or null when the attempt
     * budget is exhausted. Callers must also cancel on a new manual check.
     */
    fun nextReconnectDelay(attempt: Int, maxAttempts: Int = MAX_RECONNECT_ATTEMPTS): Long? =
        if (attempt >= maxAttempts) null else retryDelayMillis(attempt)

    /** True when a recheck makes sense for this state (server may come back). */
    fun shouldReconnect(status: TermuxConnectionStatus): Boolean =
        status == TermuxConnectionStatus.DISCONNECTED ||
            status == TermuxConnectionStatus.SERVER_ERROR
}
