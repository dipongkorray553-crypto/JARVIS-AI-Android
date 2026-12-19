package com.jarvisai.assistant.data.skills

import com.jarvisai.assistant.domain.skills.SkillFileEntry
import com.jarvisai.assistant.domain.skills.SkillValidator
import java.io.File
import java.security.MessageDigest

/**
 * Owns the on-disk Skill tree.
 *
 * Every path is validated and resolved inside the root, installs are staged
 * then moved atomically, and the previous version is kept as a snapshot so a
 * failed update can always roll back.
 */
class SkillFileStore(val rootDir: File) {

    private val previousDir: File get() = File(rootDir, ".previous")

    fun skillDir(skillId: String): File {
        require(SkillValidator.pathProblem(skillId) == null) { "Invalid skill id: $skillId" }
        return File(rootDir, skillId)
    }

    fun newStagingDir(skillId: String): File {
        require(SkillValidator.pathProblem(skillId) == null) { "Invalid skill id: $skillId" }
        return File(rootDir, ".staging-$skillId-${System.nanoTime()}")
    }

    /** Canonical resolution that refuses anything escaping [base]. */
    fun resolveInside(base: File, relativePath: String): File? {
        if (SkillValidator.pathProblem(relativePath) != null) return null
        return runCatching {
            val root = base.canonicalFile
            val candidate = File(root, relativePath).canonicalFile
            if (candidate.path == root.path || candidate.path.startsWith(root.path + File.separator)) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    fun listFiles(dir: File): List<SkillFileEntry> =
        dir.walkTopDown()
            .filter { it.isFile }
            .map { file ->
                SkillFileEntry(
                    relativePath = file.relativeTo(dir).path.replace(File.separatorChar, '/'),
                    sizeBytes = file.length()
                )
            }
            .toList()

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

    /**
     * Moves [staging] to the final Skill directory. The current version (if any)
     * is snapshotted first; on any failure the snapshot is restored.
     */
    fun installAtomically(staging: File, skillId: String): Result<File> = runCatching {
        if (!staging.isDirectory) error("Staging directory missing for $skillId")
        rootDir.mkdirs()
        val target = skillDir(skillId)
        val snapshot = File(previousDir, skillId)
        if (target.exists()) {
            snapshot.deleteRecursively()
            snapshot.parentFile?.mkdirs()
            if (!target.copyRecursively(snapshot, overwrite = true)) {
                error("Could not snapshot the previous version of $skillId")
            }
            if (!target.deleteRecursively()) error("Could not replace $skillId")
        }
        val moved = staging.renameTo(target) ||
            runCatching {
                staging.copyRecursively(target, overwrite = true)
                staging.deleteRecursively()
                true
            }.getOrDefault(false)
        if (!moved || !target.exists()) {
            if (snapshot.exists()) snapshot.copyRecursively(target, overwrite = true)
            error("Install failed for $skillId; previous version restored")
        }
        target
    }

    /** Restores the snapshot taken before the last install/update. */
    fun rollback(skillId: String): Result<File> = runCatching {
        val snapshot = File(previousDir, skillId)
        if (!snapshot.exists()) error("No previous version to roll back to for $skillId")
        val target = skillDir(skillId)
        val failed = File(rootDir, ".failed-$skillId-${System.nanoTime()}")
        if (target.exists() && !target.renameTo(failed)) error("Could not move the current version aside")
        if (!snapshot.renameTo(target)) {
            if (failed.exists()) failed.renameTo(target)
            error("Rollback failed for $skillId")
        }
        failed.deleteRecursively()
        target
    }

    fun hasPreviousVersion(skillId: String): Boolean = File(previousDir, skillId).exists()

    fun delete(skillId: String): Boolean {
        val removed = skillDir(skillId).deleteRecursively()
        File(previousDir, skillId).deleteRecursively()
        return removed
    }

    /**
     * Moves a Skill's files aside instead of deleting them, so a coordinated
     * uninstall can restore them when the database step fails.
     * Returns null when there are no files to quarantine.
     */
    fun quarantine(skillId: String): File? {
        val target = skillDir(skillId)
        if (!target.exists()) return null
        val quarantine = File(File(rootDir, ".trash"), "$skillId-${System.nanoTime()}")
        quarantine.parentFile?.mkdirs()
        return if (target.renameTo(quarantine)) quarantine else null
    }

    /** Undoes [quarantine] after a failed uninstall. */
    fun restoreQuarantined(quarantine: File, skillId: String): Boolean {
        val target = skillDir(skillId)
        if (target.exists()) target.deleteRecursively()
        return quarantine.renameTo(target)
    }

    /** Final cleanup after a successful uninstall. */
    fun purgeQuarantined(quarantine: File) {
        quarantine.deleteRecursively()
    }

    fun readManifest(skillId: String): String? {
        val file = File(skillDir(skillId), "SKILL.md")
        if (!file.isFile || file.length() > SkillValidator.limits.maxManifestBytes) return null
        return runCatching { file.readText() }.getOrNull()
    }
}
