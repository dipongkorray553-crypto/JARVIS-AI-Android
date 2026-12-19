package com.jarvisai.assistant.data.skills

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.jarvisai.assistant.domain.skills.SkillFileEntry
import com.jarvisai.assistant.domain.skills.SkillImportResult
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

internal data class GhCommitDto(val sha: String? = null)
internal data class GhTreeDto(val tree: List<GhTreeEntryDto>? = null, val truncated: Boolean? = null)
internal data class GhTreeEntryDto(
    val path: String? = null,
    val type: String? = null,
    val mode: String? = null,
    val size: Long? = null
)

/**
 * Imports a Skill directory from a PUBLIC GitHub repository.
 *
 * Security rules (all enforced here):
 *  - the exact commit SHA is resolved and pinned,
 *  - only blobs are accepted; symlinks and submodules are rejected,
 *  - every path must stay inside the Skill root,
 *  - manifest <= 256 KB, package <= 10 MB, <= 200 files,
 *  - bounded downloads with timeouts,
 *  - install is staged and atomic, so a failure keeps the previous version.
 *
 * Base URLs are injectable so the whole flow is testable with MockWebServer.
 */
class GitHubSkillImporter(
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    private val fileStore: SkillFileStore,
    private val parseManifest: (String) -> Result<SkillManifest> = SkillManifestParser::parseManifest,
    private val apiBaseUrl: String = "https://api.github.com",
    private val rawBaseUrl: String = "https://raw.githubusercontent.com"
) {
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun import(
        repoUrl: String,
        skillPath: String = "",
        /** Only an explicitly authorized update may replace an installed Skill. */
        replaceExisting: Boolean = false
    ): SkillImportResult =
        withContext(Dispatchers.IO) {
            val repository = parseRepository(repoUrl)
                ?: return@withContext SkillImportResult.Failure("Invalid GitHub repository URL", repoUrl)
            val (owner, repo) = repository
            val prefix = skillPath.trim().trim('/')

            var staging: File? = null
            try {
                val commit = resolveCommit(owner, repo)
                    ?: return@withContext SkillImportResult.Failure("Could not resolve the latest commit")
                val tree = fetchTree(owner, repo, commit)
                    ?: return@withContext SkillImportResult.Failure("Could not list the repository files")
                if (tree.truncated == true) {
                    return@withContext SkillImportResult.Failure("Repository tree is truncated; use a smaller repository")
                }
                val entries = tree.tree.orEmpty().filter { entry ->
                    val path = entry.path ?: return@filter false
                    entry.type == "blob" && (prefix.isEmpty() || path.startsWith("$prefix/"))
                }.filter { entry ->
                    // Keep the manifest and companion folders (references/assets/scripts) only.
                    val relative = relativePath(entry.path.orEmpty(), prefix)
                    relative == "SKILL.md" || relative.startsWith("references/") ||
                        relative.startsWith("assets/") || relative.startsWith("scripts/")
                }
                if (entries.none { relativePath(it.path.orEmpty(), prefix) == "SKILL.md" }) {
                    return@withContext SkillImportResult.Failure("No SKILL.md found", "path: '${prefix.ifEmpty { "/" }}'")
                }
                entries.firstOrNull { it.mode == SYMLINK_MODE }?.let { link ->
                    return@withContext SkillImportResult.Failure("Symlink entries are not allowed", link.path.orEmpty())
                }
                if (entries.size > SkillValidator.limits.maxFiles) {
                    return@withContext SkillImportResult.Failure(
                        "Too many files",
                        "${entries.size} > ${SkillValidator.limits.maxFiles}"
                    )
                }
                val declaredBytes = entries.sumOf { it.size ?: 0L }
                if (declaredBytes > SkillValidator.limits.maxPackageBytes) {
                    return@withContext SkillImportResult.Failure(
                        "Package too large",
                        "$declaredBytes > ${SkillValidator.limits.maxPackageBytes} bytes"
                    )
                }

                staging = fileStore.newStagingDir(sanitize(prefix.ifEmpty { repo }))
                staging.mkdirs()
                var totalBytes = 0L
                entries.forEach { entry ->
                    val path = entry.path.orEmpty()
                    val relative = relativePath(path, prefix)
                    if (SkillValidator.pathProblem(relative) != null) {
                        return@withContext SkillImportResult.Failure("Unsafe path in package", relative)
                    }
                    val target = fileStore.resolveInside(staging!!, relative)
                        ?: return@withContext SkillImportResult.Failure("Path escapes the Skill root", relative)
                    val maxForFile = if (relative == "SKILL.md") {
                        SkillValidator.limits.maxManifestBytes
                    } else {
                        SkillValidator.limits.maxPackageBytes
                    }
                    val bytes = download("$rawBaseUrl/$owner/$repo/$commit/$path", maxForFile)
                    totalBytes += bytes.size
                    if (totalBytes > SkillValidator.limits.maxPackageBytes) {
                        return@withContext SkillImportResult.Failure("Package too large after download")
                    }
                    target.parentFile?.mkdirs()
                    target.writeBytes(bytes)
                }

                val manifestText = File(staging, "SKILL.md").readText()
                val manifest = parseManifest(manifestText).getOrElse { error ->
                    return@withContext SkillImportResult.Invalid(listOf(error.message ?: "Invalid SKILL.md"))
                }
                val packageErrors = SkillValidator.validatePackage(fileStore.listFiles(staging))
                if (packageErrors.isNotEmpty()) {
                    return@withContext SkillImportResult.Invalid(packageErrors)
                }
                val manifestHash = fileStore.sha256Of(File(staging, "SKILL.md"))

                // Duplicate protection: never silently overwrite an installed Skill.
                val existingManifest = File(fileStore.skillDir(manifest.id), "SKILL.md")
                if (existingManifest.isFile && !replaceExisting) {
                    val existingHash = fileStore.sha256Of(existingManifest)
                    return@withContext SkillImportResult.Duplicate(
                        skillId = manifest.id,
                        installedManifestSha256 = existingHash,
                        incomingManifestSha256 = manifestHash,
                        identicalContent = existingHash == manifestHash,
                        canUpdate = existingHash != manifestHash
                    )
                }

                val installed = fileStore.installAtomically(staging, manifest.id).getOrElse { error ->
                    return@withContext SkillImportResult.Failure("Install failed", error.message.orEmpty())
                }
                staging = null
                SkillImportResult.Success(
                    manifest = manifest,
                    sourceCommit = commit,
                    installedPath = installed.absolutePath,
                    manifestSha256 = manifestHash,
                    totalBytes = totalBytes,
                    sourceUrl = repoUrl.trim(),
                    declaredLicense = manifest.license,
                    // Declared in the manifest and allowlist-checked only.
                    licenseVerified = false
                )
            } catch (err: Exception) {
                SkillImportResult.Failure(
                    reason = "Import failed: ${err.javaClass.simpleName}",
                    detail = err.message?.take(240).orEmpty()
                )
            } finally {
                staging?.deleteRecursively()
            }
        }

    /** owner/repo from a public GitHub URL, or null. */
    fun parseRepository(url: String): Pair<String, String>? {
        val match = Regex("github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)").find(url.trim())
            ?: return null
        val owner = match.groupValues[1]
        val repo = match.groupValues[2].removeSuffix(".git")
        if (owner.isBlank() || repo.isBlank()) return null
        return owner to repo
    }

    private fun relativePath(path: String, prefix: String): String =
        if (prefix.isEmpty()) path else path.removePrefix("$prefix/")

    private fun sanitize(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').ifBlank { "skill" }

    private fun resolveCommit(owner: String, repo: String): String? {
        val body = get("$apiBaseUrl/repos/$owner/$repo/commits?per_page=1")
        val listType = object : TypeToken<List<GhCommitDto>>() {}.type
        val commits: List<GhCommitDto>? = gson.fromJson(body, listType)
        return commits?.firstOrNull()?.sha?.takeIf { it.isNotBlank() }
    }

    private fun fetchTree(owner: String, repo: String, commit: String): GhTreeDto? {
        val body = get("$apiBaseUrl/repos/$owner/$repo/git/trees/$commit?recursive=1")
        return gson.fromJson(body, GhTreeDto::class.java)
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} for $url")
            response.body?.string() ?: error("Empty response for $url")
        }
    }

    private fun download(url: String, maxBytes: Long): ByteArray {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} downloading ${url.take(120)}")
            val stream = response.body?.byteStream() ?: error("Empty download for ${url.take(120)}")
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) error("Download exceeds $maxBytes bytes")
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    private companion object {
        const val USER_AGENT = "JARVIS-AI-Android"
        const val SYMLINK_MODE = "120000"
    }
}
