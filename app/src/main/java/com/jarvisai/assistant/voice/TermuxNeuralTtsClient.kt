package com.jarvisai.assistant.voice

import com.google.gson.Gson
import com.jarvisai.assistant.network.EndpointSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Health of the local Termux neural TTS server. */
data class NeuralTtsHealth(
    val ok: Boolean,
    val model: String,
    val loaded: Boolean
)

/** A synthesized WAV file, either fresh or served from the disk cache. */
data class NeuralTtsResult(
    val file: File,
    val fromCache: Boolean
)

/** Request/response DTOs of the documented local server API. */
internal data class NeuralTtsRequest(val text: String, val voice: String, val lang: String = "bn")
internal data class NeuralTtsHealthResponse(val ok: Boolean? = null, val model: String? = null, val loaded: Boolean? = null)

/**
 * Client for the loopback-only Mithi TTS server running in Termux
 * (`tools/termux/mithi_tts_server.py`).
 *
 * Only loopback endpoints are accepted (same policy as the LLM gateway), the
 * response must be a real WAV file, and repeated sentences are cached on disk.
 * Every failure is returned as [Result.failure] so the caller can fall back to
 * the device voice without crashing.
 */
class TermuxNeuralTtsClient(
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    private val cacheDir: File
) {
    // Localhost connects instantly; synthesis can take seconds per sentence.
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun isEndpointAllowed(baseUrl: String): Boolean = EndpointSecurity.isValidEndpoint(baseUrl)

    /** Stable cache key: the same text and voice always maps to the same file. */
    fun cacheKey(text: String, voice: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$text\u0000$voice".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    suspend fun health(baseUrl: String): Result<NeuralTtsHealth> = withContext(Dispatchers.IO) {
        runCatching {
            val endpointError = EndpointSecurity.validateEndpoint(baseUrl)
            if (endpointError != null) error(endpointError)
            val request = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("HTTP ${response.code}: ${body.take(120)}")
                val parsed = gson.fromJson(body, NeuralTtsHealthResponse::class.java)
                    ?: error("Empty health response")
                NeuralTtsHealth(
                    ok = parsed.ok == true,
                    model = parsed.model.orEmpty(),
                    loaded = parsed.loaded == true
                )
            }
        }
    }

    suspend fun synthesize(
        baseUrl: String,
        text: String,
        voice: String,
        token: String = ""
    ): Result<NeuralTtsResult> = withContext(Dispatchers.IO) {
        runCatching {
            val endpointError = EndpointSecurity.validateEndpoint(baseUrl)
            if (endpointError != null) error(endpointError)
            val cleanText = text.trim()
            if (cleanText.isEmpty()) error("Nothing to speak.")
            val voiceId = voice.trim().ifBlank { DEFAULT_VOICE }
            val key = cacheKey(cleanText, voiceId)
            val cached = File(cacheDir, "$key.wav")
            if (cached.exists() && cached.length() > WAV_HEADER_BYTES) {
                return@runCatching NeuralTtsResult(cached, fromCache = true)
            }

            val payload = gson.toJson(NeuralTtsRequest(text = cleanText, voice = voiceId))
            val builder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/tts")
                .post(payload.toRequestBody(jsonMedia))
            if (token.isNotBlank()) builder.header("Authorization", "Bearer $token")
            client.newCall(builder.build()).execute().use { response ->
                val bytes = response.body?.bytes() ?: ByteArray(0)
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${String(bytes, Charsets.UTF_8).take(120)}")
                }
                if (!isWav(bytes)) error("Server did not return WAV audio.")
                cacheDir.mkdirs()
                val partial = File(cacheDir, "$key.part")
                partial.writeBytes(bytes)
                val target = File(cacheDir, "$key.wav")
                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
                NeuralTtsResult(target, fromCache = false)
            }
        }
    }

    /** Copies a cached file for playback so the player's cleanup cannot delete the cache. */
    fun playbackCopy(source: File): File {
        cacheDir.mkdirs()
        val target = File(cacheDir, "playback_${System.nanoTime()}.wav")
        source.copyTo(target, overwrite = true)
        return target
    }

    private fun isWav(bytes: ByteArray): Boolean {
        if (bytes.size <= WAV_HEADER_BYTES) return false
        val header = String(bytes, 0, 12, Charsets.US_ASCII)
        return header.startsWith("RIFF") && header.substring(8, 12) == "WAVE"
    }

    companion object {
        const val DEFAULT_VOICE = "charvi"
        val FEMALE_VOICES = listOf("charvi", "ahana", "vaidehi", "malini", "jahnavi")
        private const val WAV_HEADER_BYTES = 44
    }
}
