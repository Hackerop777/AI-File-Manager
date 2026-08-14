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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: FileEntity): Long

    @Query("DELETE FROM indexed_files WHERE uri = :uri")
    suspend fun deleteFileByUri(uri: String)

    @Query("DELETE FROM indexed_files WHERE uri IN (:uris)")
    suspend fun deleteFilesByUris(uris: List<String>)

    @Query("UPDATE indexed_files SET uri = :newUri, displayName = :newDisplayName WHERE uri = :oldUri")
    suspend fun updateFileUri(oldUri: String, newUri: String, newDisplayName: String)

    @Query("UPDATE indexed_files SET uri = :newUri, location = :newLocation WHERE uri = :oldUri")
    suspend fun updateFileLocation(oldUri: String, newUri: String, newLocation: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<ChunkEntity>)

    @Query("DELETE FROM file_chunks WHERE fileId = :fileId")
    suspend fun deleteChunksForFile(fileId: Long)

    @Query("SELECT * FROM file_chunks WHERE fileId = :fileId ORDER BY chunkIndex ASC")
    suspend fun getChunksForFile(fileId: Long): List<ChunkEntity>

    @Query("SELECT * FROM file_chunks")
    suspend fun getAllChunksSync(): List<ChunkEntity>

    @Query("SELECT * FROM indexed_files ORDER BY lastModified DESC")
    fun getAllFiles(): Flow<List<FileEntity>>

    @Query("DELETE FROM indexed_files")
    suspend fun clearAllFiles()

    @Query("SELECT * FROM indexed_files WHERE content LIKE '%' || :query || '%' OR displayName LIKE '%' || :query || '%' ORDER BY lastModified DESC")
    fun searchFiles(query: String): Flow<List<FileEntity>>

    // Get all files synchronously for vector math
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
