package com.jarvisai.assistant.database

/**
 * Exact SQL of MIGRATION_2_3 (Skills foundation).
 *
 * Kept in a pure Kotlin file without Android imports so the JVM
 * migration-contract test can verify it. The statements are strictly
 * additive: two new tables and one index; no existing table is altered.
 */
object SkillSchema {

    const val SKILLS_TABLE = "skills"
    const val EXECUTIONS_TABLE = "skill_executions"

    val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `skills` (" +
            "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, " +
            "`version` TEXT NOT NULL, `author` TEXT NOT NULL, `license` TEXT NOT NULL, " +
            "`sourceUrl` TEXT NOT NULL, `sourceCommit` TEXT NOT NULL, " +
            "`permissions` TEXT NOT NULL, `tools` TEXT NOT NULL, `dependencies` TEXT NOT NULL, " +
            "`minAppVersion` TEXT, `installPath` TEXT NOT NULL, `manifestSha256` TEXT NOT NULL, " +
            "`enabled` INTEGER NOT NULL, `installedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
            "PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS `skill_executions` (" +
            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `skillId` TEXT NOT NULL, " +
            "`outcome` TEXT NOT NULL, `detail` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_skill_executions_skillId` ON `skill_executions` (`skillId`)"
    )
}
