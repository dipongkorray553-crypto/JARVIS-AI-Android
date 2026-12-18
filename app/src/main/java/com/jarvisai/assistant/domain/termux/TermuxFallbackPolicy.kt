package com.jarvisai.assistant.domain.termux

/**
 * Classifies failure messages produced by the gateway client so the router can
 * decide which models are worth retrying.
 */
enum class TermuxModelFailure {
    TIMEOUT,
    RATE_LIMIT,
    SERVER_ERROR,
    UNAVAILABLE,
    UNAUTHORIZED,
    INVALID_REQUEST,
    NETWORK;

    companion object {
        fun fromMessage(message: String?): TermuxModelFailure? {
            if (message == null) return null
            val m = message.lowercase()
            return when {
                m.contains("http 401") || m.contains("authentication failed") -> UNAUTHORIZED
                m.contains("http 429") || m.contains("rate limit") -> RATE_LIMIT
                m.contains("http 5") || m.contains("server error") || m.contains("internal server error") -> SERVER_ERROR
                m.contains("timeout") || m.contains("timed out") -> TIMEOUT
                m.contains("model not found") || m.contains("no such model") || m.contains("does not exist") -> UNAVAILABLE
                m.contains("http 404") -> UNAVAILABLE
                m.contains("unavailable") || m.contains("connection refused") || m.contains("connection reset") || m.contains("failed to connect") -> UNAVAILABLE
                m.contains("http 400") || m.contains("invalid request") || m.contains("bad request") -> INVALID_REQUEST
                else -> null
            }
        }
    }
}

object TermuxFallbackPolicy {

    fun isRetryable(failure: TermuxModelFailure): Boolean =
        failure in setOf(TermuxModelFailure.TIMEOUT, TermuxModelFailure.RATE_LIMIT, TermuxModelFailure.SERVER_ERROR, TermuxModelFailure.UNAVAILABLE)
}
