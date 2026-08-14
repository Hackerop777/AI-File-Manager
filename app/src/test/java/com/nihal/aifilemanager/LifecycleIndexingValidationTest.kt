package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LifecycleIndexingValidationTest {

    private val now = System.currentTimeMillis()

    @Test
    fun testLifecycleOperationsAndStaleChunkCleanup() = runBlocking {
        val memoryDb = InMemoryMockFileDao()

        // 1. Index a new document
        val file1 = FileEntity(
            id = 10,
            uri = "/Documents/design_v1.pdf",
            displayName = "design_v1.pdf",
            mimeType = "application/pdf",
            size = 1024,
            lastModified = now,
            content = "Original system design notes.",
            location = "/Documents",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "Design summary.",
            keywords = "design,v1",
            category = "Documents",
            embedding = "0.5,0.5"
        )
        memoryDb.insertFile(file1)

        val initialChunks = TextChunker.chunkText(file1.content).map {
            ChunkEntity(fileId = 10, chunkIndex = it.chunkIndex, text = it.text, embedding = "0.5,0.5")
        }
        memoryDb.insertChunks(initialChunks)

        assertEquals(1, memoryDb.getAllFilesSync().size)
        assertEquals(1, memoryDb.getChunksForFile(10).size)

        // 2. Modify document -> stale chunks must be deleted and replaced
        memoryDb.deleteChunksForFile(10)
        val updatedContent = "Updated system design with microservice architecture details. Added fault tolerance and redundancy sections."
        val updatedChunks = TextChunker.chunkText(updatedContent).map {
            ChunkEntity(fileId = 10, chunkIndex = it.chunkIndex, text = it.text, embedding = "0.5,0.5")
        }
        memoryDb.insertChunks(updatedChunks)

        val currentChunks = memoryDb.getChunksForFile(10)
        assertTrue(currentChunks.isNotEmpty())
        assertTrue(currentChunks.any { it.text.contains("microservice") })
        assertFalse(currentChunks.any { it.text == "Original system design notes." })

        // 3. Rename document -> DB index must update display name and URI
        memoryDb.updateFileUri("/Documents/design_v1.pdf", "/Documents/design_v2_final.pdf", "design_v2_final.pdf")
        val renamed = memoryDb.getAllFilesSync().find { it.id == 10L }
        assertEquals("design_v2_final.pdf", renamed?.displayName)
        assertEquals("/Documents/design_v2_final.pdf", renamed?.uri)

        // 4. Move document -> DB index must update location
        memoryDb.updateFileLocation("/Documents/design_v2_final.pdf", "/Documents/Archived/design_v2_final.pdf", "/Documents/Archived")
        val moved = memoryDb.getAllFilesSync().find { it.id == 10L }
        assertEquals("/Documents/Archived", moved?.location)
        assertEquals("/Documents/Archived/design_v2_final.pdf", moved?.uri)

        // 5. Delete document -> file and all chunks must be completely purged
        memoryDb.deleteFileByUri("/Documents/Archived/design_v2_final.pdf")
        memoryDb.deleteChunksForFile(10)

        assertEquals(0, memoryDb.getAllFilesSync().size)
        assertEquals(0, memoryDb.getChunksForFile(10).size)
    }

    private class InMemoryMockFileDao : FileDao {
        val files = mutableListOf<FileEntity>()
        val chunks = mutableListOf<ChunkEntity>()

        override suspend fun insertFiles(newFiles: List<FileEntity>) {
            files.addAll(newFiles)
        }
        override suspend fun insertFile(file: FileEntity): Long {
            files.removeIf { it.id == file.id }
            files.add(file)
            return file.id
        }
        override suspend fun deleteFileByUri(uri: String) {
            files.removeIf { it.uri == uri }
        }
        override suspend fun deleteFilesByUris(uris: List<String>) {
            files.removeIf { uris.contains(it.uri) }
        }
        override suspend fun updateFileUri(oldUri: String, newUri: String, newDisplayName: String) {
            val idx = files.indexOfFirst { it.uri == oldUri }
            if (idx != -1) {
                files[idx] = files[idx].copy(uri = newUri, displayName = newDisplayName)
            }
        }
        override suspend fun updateFileLocation(oldUri: String, newUri: String, newLocation: String) {
            val idx = files.indexOfFirst { it.uri == oldUri }
            if (idx != -1) {
                files[idx] = files[idx].copy(uri = newUri, location = newLocation)
            }
        }
        override suspend fun insertChunks(newChunks: List<ChunkEntity>) {
            chunks.addAll(newChunks)
        }
        override suspend fun deleteChunksForFile(fileId: Long) {
            chunks.removeIf { it.fileId == fileId }
        }
        override suspend fun getChunksForFile(fileId: Long): List<ChunkEntity> = chunks.filter { it.fileId == fileId }
        override suspend fun getAllChunksSync(): List<ChunkEntity> = chunks
        override suspend fun getAllFilesSync(): List<FileEntity> = files
        override fun getAllFiles(): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun clearAllFiles() { files.clear(); chunks.clear() }
        override fun searchFiles(query: String): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun insertChatMessage(message: DbChatMessage) {}
        override suspend fun getChatMessagesSync(): List<DbChatMessage> = emptyList()
        override suspend fun clearChatMessages() {}
    }
}
