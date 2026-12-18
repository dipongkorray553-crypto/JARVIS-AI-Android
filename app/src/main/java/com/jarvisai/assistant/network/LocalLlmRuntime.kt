package com.jarvisai.assistant.network

/**
 * Separate runtime adapter for future GGUF/llama.cpp local model integration.
 * Nothing is claimed here: the bundled build currently has no local runtime,
 * so the default runtime reports itself unavailable.
 */
interface LocalLlmRuntime {
    fun isAvailable(): Boolean
    suspend fun complete(prompt: String): Result<String>
}

object UnavailableLocalLlmRuntime : LocalLlmRuntime {
    override fun isAvailable(): Boolean = false

    override suspend fun complete(prompt: String): Result<String> =
        Result.failure(IllegalStateException("No local LLM runtime is installed (GGUF/llama.cpp)."))
}

class LocalLlmRuntimeAdapter(private val runtime: LocalLlmRuntime) {
    fun isAvailable(): Boolean = runtime.isAvailable()

    suspend fun complete(prompt: String): Result<String> = runtime.complete(prompt)
}
