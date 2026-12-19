package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.data.skills.RoomSkillRegistry
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.data.skills.SkillManifestParser
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Real Room runtime checks on the current (v3) schema under Robolectric:
 * table creation, skill persistence, enable/disable, audit survival and data
 * across close/reopen.
 *
 * Historical migration testing (MigrationTestHelper, v1/v2 -> v3) is NOT here:
 * the repository has no exported schema JSON in any commit, so a real "before"
 * database cannot be created without fabricating history. See the S10.1 report.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SkillRoomRuntimeTest {

    private lateinit var context: Context
    private val databases = mutableListOf<JarvisDatabase>()
    private val names = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        names.forEach { runCatching { context.deleteDatabase(it) } }
    }

    private fun open(name: String): JarvisDatabase {
        val database = Room.databaseBuilder(context, JarvisDatabase::class.java, name)
            .addMigrations(JarvisDatabase.MIGRATION_1_2, JarvisDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        databases += database
        names += name
        return database
    }

    private fun newName() = "jarvis-runtime-${System.nanoTime()}.db"

    private fun writeSkillDir(id: String): File {
        val dir = File(context.cacheDir, "install-$id-${System.nanoTime()}").apply { mkdirs() }
        File(dir, "SKILL.md").writeText(
            """
            ---
            name: $id
            description: A skill used by the Room runtime tests
            version: 1.2.3
            author: Tester
            license: Apache-2.0
            source: https://github.com/example/$id
            permissions: [launch_apps, device_settings]
            tools: [open_youtube, flashlight]
            dependencies: []
            ---
            Do the thing.
            """.trimIndent()
        )
        return dir
    }

    private fun readManifest(dir: File): SkillManifest =
        SkillManifestParser.parseManifest(File(dir, "SKILL.md").readText()).getOrThrow()

    @Test
    fun currentSchemaStoresAndReadsSkillRows() = runTest {
        val database = open(newName())
        val registry = RoomSkillRegistry(database.skillDao(), SkillManifestParser::parseManifest)
        val dir = writeSkillDir("alpha-skill")
        val manifest = readManifest(dir)

        registry.recordInstall(manifest, "deadbeef", dir.absolutePath, "hash-a")

        val row = database.skillDao().getById("alpha-skill")
        assertNotNull(row)
        assertEquals("deadbeef", row!!.sourceCommit)
        assertEquals("hash-a", row.manifestSha256)
        assertTrue(row.enabled)

        val installed = registry.get("alpha-skill")
        assertNotNull(installed)
        assertEquals(
            manifest.tools.map { it.id }.sorted(),
            installed!!.manifest.tools.map { it.id }.sorted()
        )
    }

    @Test
    fun enableAndDisablePersistToRoom() = runTest {
        val database = open(newName())
        val registry = RoomSkillRegistry(database.skillDao(), SkillManifestParser::parseManifest)
        val dir = writeSkillDir("beta-skill")
        registry.recordInstall(readManifest(dir), "cafebabe", dir.absolutePath, "hash-b")

        registry.setEnabled("beta-skill", false)
        assertEquals(false, database.skillDao().getById("beta-skill")!!.enabled)

        registry.setEnabled("beta-skill", true)
        assertEquals(true, database.skillDao().getById("beta-skill")!!.enabled)
    }

    @Test
    fun auditRowsSurviveSkillDeletion() = runTest {
        val database = open(newName())
        val registry = RoomSkillRegistry(database.skillDao(), SkillManifestParser::parseManifest)
        val dir = writeSkillDir("gamma-skill")
        registry.recordInstall(readManifest(dir), "1234abcd", dir.absolutePath, "hash-g")
        registry.recordExecution("gamma-skill", "success", "ran once")

        registry.uninstall("gamma-skill")

        assertNull(database.skillDao().getById("gamma-skill"))
        assertTrue(
            "Audit history must outlive the Skill row",
            database.skillDao().recentExecutions(10).any {
                it.skillId == "gamma-skill" && it.outcome == "success"
            }
        )
    }

    @Test
    fun skillRowsSurviveCloseAndReopen() = runTest {
        val name = newName()
        val first = open(name)
        val dir = writeSkillDir("delta-skill")
        RoomSkillRegistry(first.skillDao(), SkillManifestParser::parseManifest)
            .recordInstall(readManifest(dir), "feedface", dir.absolutePath, "hash-d")
        first.close()

        val second = open(name)
        val row = second.skillDao().getById("delta-skill")
        assertNotNull(row)
        assertEquals("feedface", row!!.sourceCommit)
        assertEquals("hash-d", row.manifestSha256)
    }

    @Test
    fun schemaVersionAndSkillTablesAreReal() = runTest {
        val database = open(newName())

        database.query("PRAGMA user_version", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(3, cursor.getInt(0))
        }

        val tables = mutableListOf<String>()
        database.query("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
            while (cursor.moveToNext()) tables += cursor.getString(0)
        }
        assertTrue("skills table missing", tables.contains("skills"))
        assertTrue("skill_executions table missing", tables.contains("skill_executions"))
        assertTrue("memory_facts table missing", tables.contains("memory_facts"))
        assertTrue("conversations table missing", tables.contains("conversations"))
    }
}
