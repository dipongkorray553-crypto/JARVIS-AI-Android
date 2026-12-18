package com.jarvisai.assistant.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        NoteEntity::class,
        ReminderEntity::class,
        MemoryFactEntity::class,
        VoiceProfileEntity::class,
        SkillEntity::class,
        SkillExecutionEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun noteDao(): NoteDao
    abstract fun reminderDao(): ReminderDao
    abstract fun memoryDao(): MemoryDao
    abstract fun voiceProfileDao(): VoiceProfileDao
    abstract fun skillDao(): SkillDao

    companion object {
        /** Phase 3 typed memory columns; existing rows become approved manual facts. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memory_facts ADD COLUMN source TEXT NOT NULL DEFAULT 'manual'")
                db.execSQL("ALTER TABLE memory_facts ADD COLUMN confidence REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE memory_facts ADD COLUMN expiresAt INTEGER")
                db.execSQL("ALTER TABLE memory_facts ADD COLUMN project TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE memory_facts ADD COLUMN approved INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * S8 Skills foundation. Purely additive: two new tables plus one index.
         * The SQL lives in [SkillSchema] so a JVM test can verify the contract;
         * the instrumented MigrationTestHelper check still requires a device.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                SkillSchema.MIGRATION_2_3_STATEMENTS.forEach { statement -> db.execSQL(statement) }
            }
        }

        fun build(context: Context): JarvisDatabase {
            lateinit var instance: JarvisDatabase
            instance = Room.databaseBuilder(
                context.applicationContext,
                JarvisDatabase::class.java,
                "jarvis_assistant.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            instance.voiceProfileDao().insertAll(defaultVoiceProfiles())
                        }
                    }
                })
                .build()
            return instance
        }

        fun defaultVoiceProfiles(): List<VoiceProfileEntity> = listOf(
            VoiceProfileEntity(
                voiceId = "21m00Tcm4TlvDq8ikWAM",
                name = "Rachel (Warm Assistant)",
                description = "Balanced, clear conversational tone ideal for daily assistance.",
                stability = 0.55f,
                similarityBoost = 0.78f,
                style = 0.20f,
                isCustom = false
            ),
            VoiceProfileEntity(
                voiceId = "onwK4e9ZLuTAKqWW03F9",
                name = "Daniel (JARVIS Butler)",
                description = "Crisp British narrator timbre inspired by classic AI butlers.",
                stability = 0.62f,
                similarityBoost = 0.80f,
                style = 0.15f,
                isCustom = false
            ),
            VoiceProfileEntity(
                voiceId = "pNInz6obpgDQGcFmaJgB",
                name = "Adam (Deep Tactical)",
                description = "Authoritative, resonant voice suited for alerts and briefings.",
                stability = 0.58f,
                similarityBoost = 0.75f,
                style = 0.25f,
                isCustom = false
            ),
            VoiceProfileEntity(
                voiceId = "EXAVITQu4vr4xnSDxMaL",
                name = "Bella (Multilingual Soft)",
                description = "Expressive multilingual vocal profile using ElevenLabs Multilingual v2.",
                stability = 0.48f,
                similarityBoost = 0.76f,
                style = 0.35f,
                isCustom = false
            )
        )
    }
}
