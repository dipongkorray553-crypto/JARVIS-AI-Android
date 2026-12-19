package com.jarvisai.assistant.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SkillDao {
    @Query("SELECT * FROM skills ORDER BY name")
    fun observeAll(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM skills WHERE id = :id")
    suspend fun getById(id: String): SkillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(skill: SkillEntity)

    @Query("UPDATE skills SET enabled = :enabled, updatedAt = :now WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, now: Long)

    @Query("DELETE FROM skills WHERE id = :id")
    suspend fun delete(id: String)

    @Insert
    suspend fun insertExecution(execution: SkillExecutionEntity): Long

    @Query("SELECT * FROM skill_executions ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recentExecutions(limit: Int): List<SkillExecutionEntity>
}
