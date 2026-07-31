package com.nihal.aifilemanager

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFiles(files: List<FileEntity>)

    @Query("SELECT * FROM indexed_files ORDER BY lastModified DESC")
    fun getAllFiles(): Flow<List<FileEntity>>

    @Query("DELETE FROM indexed_files")
    suspend fun clearAllFiles()

    @Query("SELECT * FROM indexed_files WHERE content LIKE '%' || :query || '%' OR displayName LIKE '%' || :query || '%' ORDER BY lastModified DESC")
    fun searchFiles(query: String): Flow<List<FileEntity>>

    // NEW: Get all files synchronously for vector math
    @Query("SELECT * FROM indexed_files")
    suspend fun getAllFilesSync(): List<FileEntity>

    // Chat history storage operations
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: DbChatMessage)

    @Query("SELECT * FROM chat_messages ORDER BY id ASC")
    suspend fun getChatMessagesSync(): List<DbChatMessage>

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()
}
