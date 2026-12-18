package com.jarvisai.assistant.domain.cognitive

/** Which intelligence source a reply came from. Local is never faked. */
enum class IntelligenceMode {
    LOCAL_MODEL,
    CLOUD_PROVIDER,
    OFFLINE_RULES
}

/** Honest availability of an on-device generative model in this build. */
data class LocalModelAvailability(
    val available: Boolean,
    val reason: String,
    val recommendedTier: String
)

/** Provider-independent local inference contract (llama.cpp/GGUF-ready). */
interface LocalModelProvider {
    fun availability(): LocalModelAvailability
}

/**
 * This build does not bundle a GGUF model or a llama.cpp runtime, and it never
 * downloads large models automatically. The provider therefore reports
 * unavailable with the exact reason instead of pretending to run offline AI.
 */
object UnavailableLocalModelProvider : LocalModelProvider {
    override fun availability(): LocalModelAvailability = LocalModelAvailability(
        available = false,
        reason = "No local GGUF model or llama.cpp runtime is bundled in this build. " +
            "Models are never downloaded without explicit user consent.",
        recommendedTier = ProviderSelectionPolicy.recommendedTier(ramMb = 0, cores = 0)
    )
}

/** Capability-aware selection policy. Pure and unit-testable. */
object ProviderSelectionPolicy {

    fun select(
        local: LocalModelAvailability,
        cloudConfigured: Boolean,
        hasInternet: Boolean
    ): IntelligenceMode = when {
        local.available -> IntelligenceMode.LOCAL_MODEL
        cloudConfigured && hasInternet -> IntelligenceMode.CLOUD_PROVIDER
        else -> IntelligenceMode.OFFLINE_RULES
    }

    /**
     * Device-capability tier recommendation only. A recommendation never means
     * a model is bundled, downloaded, or guaranteed to fit — selection always
     * requires an explicit user-consented model/runtime installation.
     */
    fun recommendedTier(ramMb: Int, cores: Int): String = when {
        ramMb >= 8192 && cores >= 6 -> "HIGH device capability"
        ramMb >= 4096 -> "MEDIUM device capability"
        ramMb >= 2048 -> "LOW device capability (small quantized model only)"
        else -> "NONE — insufficient memory for local inference"
    }
}
