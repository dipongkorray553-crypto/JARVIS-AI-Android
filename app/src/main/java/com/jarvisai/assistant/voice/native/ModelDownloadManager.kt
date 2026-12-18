package com.jarvisai.assistant.voice.native

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** Outcome of installing one model file. */
data class ModelFileInstall(
    val path: String,
    val file: File,
    val fromCache: Boolean
)

/**
 * Downloads the on-device TTS model pack once (Wi-Fi), verifies every file
 * with SHA-256, and keeps it for fully offline use afterwards.
 *
 * Verification is mandatory: a file is never installed without an expected
 * hash. A mismatching or interrupted download is deleted, so a corrupted
 * model can never be loaded later.
 */
class ModelDownloadManager(
    private val okHttpClient: OkHttpClient,
    private val targetDir: File
) {
    suspend fun downloadAll(
        baseUrl: String,
        paths: List<String>,
        expectedSha256: Map<String, String>
    ): Result<List<ModelFileInstall>> = withContext(Dispatchers.IO) {
        runCatching {
            require(paths.isNotEmpty()) { "No model files configured." }
            targetDir.mkdirs()
            paths.map { path ->
                val expected = expectedSha256[path]?.trim()?.lowercase()
                require(!expected.isNullOrEmpty()) { "Missing SHA-256 for $path; refusing unverified download." }
                val target = File(targetDir, path)
                if (target.exists() && sha256Of(target).equals(expected, ignoreCase = true)) {
                    return@map ModelFileInstall(path, target, fromCache = true)
                }
                val partial = File(targetDir, "$path.part")
                partial.delete()
                val request = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/$path")
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code} while downloading $path")
                    val body = response.body ?: error("Empty body for $path")
                    partial.parentFile?.mkdirs()
                    partial.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                val actual = sha256Of(partial)
                if (!actual.equals(expected, ignoreCase = true)) {
                    partial.delete()
                    error("SHA-256 mismatch for $path: expected $expected, got $actual")
                }
                target.parentFile?.mkdirs()
                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
                ModelFileInstall(path, target, fromCache = false)
            }
        }
    }

    /** True when every file exists and still matches its pinned hash. */
    fun isInstalled(paths: List<String>, expectedSha256: Map<String, String>): Boolean =
        paths.all { path ->
            val expected = expectedSha256[path]?.lowercase() ?: return@all false
            val file = File(targetDir, path)
            file.exists() && sha256Of(file).equals(expected, ignoreCase = true)
        }

    /** Explicit user-controlled deletion of stored model files. */
    fun deleteAll(): Boolean = targetDir.deleteRecursively()

    fun storageBytes(): Long =
        targetDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    companion object {
        fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        }
    }
}
