package com.jarvisai.assistant

import com.jarvisai.assistant.database.SkillEntity
import com.jarvisai.assistant.database.SkillExecutionEntity
import com.jarvisai.assistant.database.SkillSchema
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM migration-contract test. It verifies the migration is additive and
 * matches the entities. The full runtime check (fresh install, v1→v2→v3,
 * v2→v3 with real data) requires androidx.room:room-testing on a device and is
 * therefore NOT RUN in this CI.
 */
class SkillRegistryMigrationTest {

    @Test
    fun migrationIsPurelyAdditive() {
        val statements = SkillSchema.MIGRATION_2_3_STATEMENTS
        assertTrue(statements.isNotEmpty())
        statements.forEach { statement ->
            val upper = statement.uppercase()
            assertTrue(
                "unexpected statement: $statement",
                upper.startsWith("CREATE TABLE") || upper.startsWith("CREATE INDEX")
            )
            listOf("DROP ", "ALTER ", "DELETE ", "UPDATE ", "TRUNCATE ").forEach { forbidden ->
                assertFalse("forbidden '$forbidden' in: $statement", upper.contains(forbidden))
            }
        }
    }

    @Test
    fun existingTablesAreUntouched() {
        val known = listOf("conversations", "messages", "notes", "reminders", "memory_facts", "voice_profiles")
        known.forEach { table ->
            assertFalse(
                "migration must not reference existing table $table",
                SkillSchema.MIGRATION_2_3_STATEMENTS.any { it.contains("`$table`") }
            )
        }
    }

    @Test
    fun skillEntityColumnsMatchCreateStatement() {
        val create = SkillSchema.MIGRATION_2_3_STATEMENTS
            .first { it.contains("CREATE TABLE IF NOT EXISTS `skills`") }
        SkillEntity::class.java.declaredFields
            .filterNot { it.isSynthetic || it.name.startsWith("\$") }
            .forEach { field ->
                assertTrue("missing column ${field.name}", create.contains("`${field.name}`"))
            }
    }

    @Test
    fun executionEntityColumnsMatchCreateStatement() {
        val create = SkillSchema.MIGRATION_2_3_STATEMENTS
            .first { it.contains("CREATE TABLE IF NOT EXISTS `skill_executions`") }
        SkillExecutionEntity::class.java.declaredFields
            .filterNot { it.isSynthetic || it.name.startsWith("\$") }
            .forEach { field ->
                assertTrue("missing column ${field.name}", create.contains("`${field.name}`"))
            }
    }

    @Test
    fun migrationHistoryAndSafetyFlagsArePreservedInSource() {
        val source = File("src/main/java/com/jarvisai/assistant/database/JarvisDatabase.kt").readText()
        assertTrue(source.contains("MIGRATION_1_2"))
        assertTrue(source.contains("MIGRATION_2_3"))
        assertTrue(source.contains("version = 3"))
        assertTrue(source.contains("exportSchema = true"))
        assertFalse(source.contains("fallbackToDestructiveMigration"))
    }
}
