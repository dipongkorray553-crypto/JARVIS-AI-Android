package com.jarvisai.assistant.network

import java.net.URI
import java.net.URISyntaxException

/**
 * Endpoint policy: HTTPS is always allowed; cleartext HTTP is only allowed for
 * loopback hosts (localhost / 127.0.0.1 / ::1). Remote HTTP endpoints are rejected.
 */
object EndpointSecurity {

    fun validateEndpoint(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return "Endpoint is required."
        val uri = try {
            URI(trimmed)
        } catch (e: URISyntaxException) {
            return "Endpoint is not a valid URL."
        }
        if (!uri.isAbsolute) return "Endpoint must be an absolute URL (for example https://host/v1)."
        val scheme = uri.scheme?.lowercase() ?: return "Endpoint must specify a scheme (https or http)."
        if (scheme != "https" && scheme != "http") return "Endpoint scheme must be https or http."
        if (scheme == "https") return null
        val host = uri.host ?: return "Endpoint is missing a host."
        return if (isLoopbackHost(host)) null else "Cleartext HTTP is only allowed for localhost (127.0.0.1)."
    }

    fun isValidEndpoint(url: String): Boolean = validateEndpoint(url) == null

    private fun isLoopbackHost(host: String): Boolean {
        val normalized = host.removePrefix("[").removeSuffix("]")
        return normalized == "localhost" || normalized == "127.0.0.1" || normalized == "::1" || normalized.startsWith("127.")
    }
}
