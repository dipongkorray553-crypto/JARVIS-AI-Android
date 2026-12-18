package com.jarvisai.assistant.providers

enum class AiProviderType(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val supportsStreaming: Boolean = true,
    val description: String
) {
    OPENAI(
        id = "openai",
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "o4-mini"),
        supportsStreaming = true,
        description = "Official OpenAI Chat Completions API with SSE streaming."
    ),
    GROQ(
        id = "groq",
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf(
            "llama-3.3-70b-versatile",
            "llama-3.1-8b-instant",
            "mixtral-8x7b-32768",
            "gemma2-9b-it"
        ),
        supportsStreaming = true,
        description = "Ultra-low latency LPU inference ideal for real-time voice replies."
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4o-mini",
        suggestedModels = listOf(
            "openai/gpt-4o-mini",
            "anthropic/claude-3.5-sonnet",
            "google/gemini-2.0-flash-001",
            "meta-llama/llama-3.3-70b-instruct"
        ),
        supportsStreaming = true,
        description = "Unified gateway routing to 100+ frontier models with Referer headers."
    ),
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        suggestedModels = listOf("deepseek-chat", "deepseek-reasoner"),
        supportsStreaming = true,
        description = "DeepSeek V3 / R1 API supporting standard and reasoning completions."
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest",
        suggestedModels = listOf(
            "mistral-small-latest",
            "mistral-large-latest",
            "open-mistral-nemo"
        ),
        supportsStreaming = true,
        description = "Mistral AI endpoint with multilingual European and English strength."
    ),
    TOGETHER_AI(
        id = "together",
        displayName = "Together AI",
        defaultBaseUrl = "https://api.together.xyz/v1",
        defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
        suggestedModels = listOf(
            "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "Qwen/Qwen2.5-72B-Instruct-Turbo",
            "deepseek-ai/DeepSeek-V3"
        ),
        supportsStreaming = true,
        description = "High-throughput open-weights cluster for Llama, Qwen, and DeepSeek."
    ),
    CEREBRAS(
        id = "cerebras",
        displayName = "Cerebras",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        defaultModel = "llama-3.3-70b",
        suggestedModels = listOf("llama-3.3-70b", "llama3.1-8b"),
        supportsStreaming = true,
        description = "Wafer-scale inference engine delivering instant voice-assistant responses."
    ),
    TERMUX_LOCAL(
        id = "termux_local",
        displayName = "Termux Local Server",
        defaultBaseUrl = "http://127.0.0.1:3001/v1",
        defaultModel = "",
        suggestedModels = emptyList(),
        supportsStreaming = true,
        description = "OpenAI-compatible server (e.g. FreeLLMAPI) running on the same device via Termux. No API key required; an optional gateway token can be stored."
    );

    companion object {
        fun fromId(id: String?): AiProviderType =
            entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

data class ProviderRuntimeConfig(
    val provider: AiProviderType,
    val model: String,
    val customEndpoint: String,
    val hasApiKey: Boolean
) {
    val effectiveBaseUrl: String
        get() = customEndpoint.trim().ifBlank { provider.defaultBaseUrl }.trimEnd('/')
}
