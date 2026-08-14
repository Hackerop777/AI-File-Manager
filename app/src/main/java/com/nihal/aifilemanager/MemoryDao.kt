package com.nihal.aifilemanager

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemories(memories: List<MemoryEntity>)

    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Query("SELECT * FROM local_memories WHERE isArchived = 0 ORDER BY importanceScore DESC, lastAccessed DESC")
    fun getAllMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM local_memories WHERE isArchived = 0 ORDER BY importanceScore DESC, lastAccessed DESC")
    suspend fun getAllMemoriesSync(): List<MemoryEntity>

    @Query("SELECT * FROM local_memories WHERE category = :category AND isArchived = 0 ORDER BY lastAccessed DESC")
    suspend fun getMemoriesByCategory(category: String): List<MemoryEntity>

    @Query("SELECT * FROM local_memories WHERE memoryKey = :key AND isArchived = 0 LIMIT 1")
    suspend fun getMemoryByKey(key: String): MemoryEntity?

    @Query("SELECT * FROM local_memories WHERE (content LIKE '%' || :query || '%' OR memoryKey LIKE '%' || :query || '%') AND isArchived = 0 ORDER BY importanceScore DESC")
    suspend fun searchMemories(query: String): List<MemoryEntity>

    @Query("DELETE FROM local_memories WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM local_memories WHERE memoryKey = :key")
    suspend fun deleteMemoryByKey(key: String)

    @Query("DELETE FROM local_memories")
    suspend fun clearAllMemories()

    @Query("UPDATE local_memories SET isArchived = 1 WHERE lastAccessed < :cutoffTime AND importanceScore < 0.7")
    suspend fun archiveOldMemories(cutoffTime: Long)
}
