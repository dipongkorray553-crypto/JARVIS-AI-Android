package com.jarvisai.assistant

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Static DI contract. Since S10.1 the real graph is also resolved at runtime in
 * KoinRuntimeTest (koin-test + Robolectric); this fast guard still fails if any
 * Skills dependency silently disappears from the module or the database.
 */
class DiWiringTest {

    private val appModule: String by lazy {
        File("src/main/java/com/jarvisai/assistant/di/AppModule.kt").readText()
    }

    @Test
    fun skillsDependenciesAreProvided() {
        listOf(
            "SkillFileStore",
            "RoomSkillRegistry",
            "SkillLoader",
            "SkillCreator",
            "GitHubSkillImporter",
            "GitHubSkillUpdater",
            "skillDao()"
        ).forEach { symbol ->
            assertTrue("$symbol is not registered in AppModule", appModule.contains(symbol))
        }
    }

    @Test
    fun registryIsWiredWithFileStoreForCoordinatedUninstall() {
        // The registry constructor call must pass three dependencies; the third
        // is the SkillFileStore used by uninstallCompletely().
        assertTrue(appModule.contains("RoomSkillRegistry("))
        assertTrue(
            appModule.contains("SkillManifestParser::parseManifest,\n            get()")
        )
    }

    @Test
    fun databaseExposesSkillDaoAtVersionThree() {
        val database = File("src/main/java/com/jarvisai/assistant/database/JarvisDatabase.kt").readText()
        assertTrue(database.contains("fun skillDao(): SkillDao"))
        assertTrue(database.contains("version = 3"))
        assertTrue(database.contains("exportSchema = true"))
        assertTrue(database.contains("MIGRATION_2_3"))
    }
}
