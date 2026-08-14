package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SecurityAndToolSafetyTest {

    private val safeFile = FileEntity(
        id = 1,
        uri = "/storage/emulated/0/Documents/notes.txt",
        displayName = "notes.txt",
        mimeType = "text/plain",
        size = 100,
        lastModified = System.currentTimeMillis(),
        content = "Safe user notes.",
        location = "/storage/emulated/0/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Notes",
        keywords = "notes",
        category = "Documents",
        embedding = "0.5,0.5"
    )

    private val mockDao = MockFileDao(listOf(safeFile))

    @Before
    fun setup() {
        ActionConfirmationManager.clearPendingAction()
    }

    @Test
    fun testReadFileBlocksUnindexedAndTraversalPaths() = runBlocking {
        val tool = ReadFileTool(mockDao)

        // Path Traversal Attempt
        val traversalResult = tool.execute(mapOf("uri" to "../../../../etc/passwd"))
        assertFalse(traversalResult.success)
        assertTrue(traversalResult.error!!.contains("Security Error") || traversalResult.error!!.contains("restricted"))

        // Unindexed file attempt
        val unindexedResult = tool.execute(mapOf("uri" to "/storage/emulated/0/Downloads/private_key.pem"))
        assertFalse(unindexedResult.success)
        assertTrue(unindexedResult.error!!.contains("Security Error") || unindexedResult.error!!.contains("restricted"))

        // Valid indexed file
        val validResult = tool.execute(mapOf("uri" to "/storage/emulated/0/Documents/notes.txt"))
        assertTrue(validResult.success)
        assertEquals("Safe user notes.", validResult.data.getString("content"))
    }

    @Test
    fun testDestructiveDeletionRequiresConfirmation() = runBlocking {
        val deleteTool = DeleteFileTool(mockDao)

        val result = deleteTool.execute(mapOf("uri" to "/storage/emulated/0/Documents/notes.txt"))
        assertTrue(result.success)
        assertTrue(result.data.getBoolean("isDestructive"))
        assertEquals("USER_CONFIRMATION", result.data.getString("actionRequired"))

        // Verify action is staged and NOT executed yet
        val staged = ActionConfirmationManager.pendingAction.value
        assertNotNull(staged)
        assertTrue(staged!!.isDestructive)

        // Cancel the action
        ActionConfirmationManager.clearPendingAction()
        assertNull(ActionConfirmationManager.pendingAction.value)
    }

    @Test
    fun testDispatcherRejectsUnregisteredOrInvalidTools() = runBlocking {
        val dispatcher = ToolDispatcher(listOf(ReadFileTool(mockDao)))

        val badToolResult = dispatcher.dispatch("format_system_drive", mapOf("drive" to "C:"))
        assertFalse(badToolResult.success)
        assertTrue(badToolResult.error!!.contains("Security Error") || badToolResult.error!!.contains("Unregistered"))
    }

    private class MockFileDao(val files: List<FileEntity>) : FileDao {
        override suspend fun insertFiles(files: List<FileEntity>) {}
        override suspend fun insertFile(file: FileEntity): Long = 0L
        override suspend fun deleteFileByUri(uri: String) {}
        override suspend fun deleteFilesByUris(uris: List<String>) {}
        override suspend fun updateFileUri(oldUri: String, newUri: String, newDisplayName: String) {}
        override suspend fun updateFileLocation(oldUri: String, newUri: String, newLocation: String) {}
        override suspend fun insertChunks(chunks: List<ChunkEntity>) {}
        override suspend fun deleteChunksForFile(fileId: Long) {}
        override suspend fun getChunksForFile(fileId: Long): List<ChunkEntity> = emptyList()
        override suspend fun getAllChunksSync(): List<ChunkEntity> = emptyList()
        override suspend fun getAllFilesSync(): List<FileEntity> = files
        override fun getAllFiles(): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun clearAllFiles() {}
        override fun searchFiles(query: String): Flow<List<FileEntity>> = flow { emit(files) }
        override suspend fun insertChatMessage(message: DbChatMessage) {}
        override suspend fun getChatMessagesSync(): List<DbChatMessage> = emptyList()
        override suspend fun clearChatMessages() {}
    }
}
