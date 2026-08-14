package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallingTest {

    private val now = System.currentTimeMillis()

    private val mockFiles = listOf(
        FileEntity(
            id = 1,
            uri = "/Documents/physics_homework.pdf",
            displayName = "physics_homework.pdf",
            mimeType = "application/pdf",
            size = 1024,
            lastModified = now,
            content = "Mechanics and forces cheat sheet.",
            location = "/Documents",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "Physics mechanics homework.",
            keywords = "physics,homework",
            category = "Education",
            embedding = "0.1,0.2"
        )
    )

    private val mockChunks = listOf(
        ChunkEntity(
            id = 1,
            fileId = 1,
            chunkIndex = 0,
            text = "Mechanics and forces class assignment.",
            embedding = "0.1,0.2"
        )
    )

    private val mockDao = MockFileDao(mockFiles, mockChunks)
    private val mockRetrievalEngine = MockRetrievalEngine(mockFiles)

    @Test
    fun testSearchFilesTool() = runBlocking {
        val tool = SearchFilesTool(mockRetrievalEngine)
        
        // Assert validations
        assertFalse(tool.validate(emptyMap()))
        assertFalse(tool.validate(mapOf("query" to "")))
        assertTrue(tool.validate(mapOf("query" to "physics")))

        // Assert execution
        val result = tool.execute(mapOf("query" to "physics"))
        assertTrue(result.success)
        val filesArray = result.data.getJSONArray("files")
        assertEquals(1, filesArray.length())
        assertEquals("physics_homework.pdf", filesArray.getJSONObject(0).getString("displayName"))
    }

    @Test
    fun testSearchContentTool() = runBlocking {
        val tool = SearchContentTool(mockDao)

        // Assert execution
        val result = tool.execute(mapOf("query" to "forces"))
        assertTrue(result.success)
        val matchesArray = result.data.getJSONArray("matches")
        assertEquals(1, matchesArray.length())
        assertTrue(matchesArray.getJSONObject(0).getString("text").contains("forces"))
    }

    @Test
    fun testReadFileToolSecurity() = runBlocking {
        val tool = ReadFileTool(mockDao)

        // Reading an indexed file should succeed
        val successResult = tool.execute(mapOf("uri" to "/Documents/physics_homework.pdf"))
        assertTrue(successResult.success)
        assertEquals("Mechanics and forces cheat sheet.", successResult.data.getString("content"))

        // Reading an unindexed file should trigger security error
        val failResult = tool.execute(mapOf("uri" to "/Secret/private_data.db"))
        assertFalse(failResult.success)
        assertNotNull(failResult.error)
        assertTrue(failResult.error!!.contains("Security Error"))
    }

    @Test
    fun testGetFileMetadataTool() = runBlocking {
        val tool = GetFileMetadataTool(mockDao)

        val result = tool.execute(mapOf("uri" to "/Documents/physics_homework.pdf"))
        assertTrue(result.success)
        assertEquals("physics_homework.pdf", result.data.getString("displayName"))
        assertEquals("Education", result.data.getString("category"))
    }

    @Test
    fun testToolDispatcher() = runBlocking {
        val tools = listOf(
            SearchFilesTool(mockRetrievalEngine),
            ReadFileTool(mockDao)
        )
        val dispatcher = ToolDispatcher(tools)

        assertEquals(2, dispatcher.registeredTools.size)
        assertNotNull(dispatcher.getTool("read_file"))

        // Dispatching a registered tool
        val result = dispatcher.dispatch("read_file", mapOf("uri" to "/Documents/physics_homework.pdf"))
        assertTrue(result.success)

        // Dispatching an unregistered tool should fail safely
        val unregisteredResult = dispatcher.dispatch("delete_file", mapOf("uri" to "/some/path"))
        assertFalse(unregisteredResult.success)
        assertTrue(unregisteredResult.error!!.contains("Security Error"))
    }

    // --- Mock Classes ---
    private class MockFileDao(
        val files: List<FileEntity>,
        val chunks: List<ChunkEntity>
    ) : FileDao {
        override suspend fun insertFiles(files: List<FileEntity>) {}
        override suspend fun insertFile(file: FileEntity): Long = 0L
        override suspend fun deleteFileByUri(uri: String) {}
        override suspend fun deleteFilesByUris(uris: List<String>) {}
        override suspend fun updateFileUri(oldUri: String, newUri: String, newDisplayName: String) {}
        override suspend fun updateFileLocation(oldUri: String, newUri: String, newLocation: String) {}
        override suspend fun insertChunks(chunks: List<ChunkEntity>) {}
        override suspend fun deleteChunksForFile(fileId: Long) {}
        override suspend fun getChunksForFile(fileId: Long): List<ChunkEntity> {
            return chunks.filter { it.fileId == fileId }
        }
        override suspend fun getAllChunksSync(): List<ChunkEntity> = chunks
        override suspend fun getAllFilesSync(): List<FileEntity> = files
        override fun getAllFiles(): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun clearAllFiles() {}
        override fun searchFiles(query: String): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun insertChatMessage(message: DbChatMessage) {}
        override suspend fun getChatMessagesSync(): List<DbChatMessage> = emptyList()
        override suspend fun clearChatMessages() {}
    }

    private class MockRetrievalEngine(val files: List<FileEntity>) : RetrievalEngine {
        override fun search(query: String): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun searchSync(query: String): List<FileEntity> = files
    }
}
