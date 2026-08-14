package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ControlledFileOperationsTest {

    private val now = System.currentTimeMillis()

    private val testFile1 = FileEntity(
        id = 10,
        uri = "/storage/emulated/0/Documents/resume.pdf",
        displayName = "resume.pdf",
        mimeType = "application/pdf",
        size = 2048,
        lastModified = now,
        content = "Software Engineer Resume and Experience.",
        location = "/storage/emulated/0/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Resume document.",
        keywords = "resume,engineer,cv",
        category = "Documents",
        embedding = "0.5,0.5"
    )

    private val testFile2 = FileEntity(
        id = 11,
        uri = "/storage/emulated/0/Documents/project_notes.txt",
        displayName = "project_notes.txt",
        mimeType = "text/plain",
        size = 1024,
        lastModified = now,
        content = "College Project Architecture Notes.",
        location = "/storage/emulated/0/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Project notes.",
        keywords = "project,college,architecture",
        category = "Documents",
        embedding = "0.6,0.4"
    )

    private val testFile3 = FileEntity(
        id = 12,
        uri = "/storage/emulated/0/Documents/project_design.pdf",
        displayName = "project_design.pdf",
        mimeType = "application/pdf",
        size = 4096,
        lastModified = now,
        content = "College Project System Design.",
        location = "/storage/emulated/0/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Design document.",
        keywords = "design,college,system",
        category = "Documents",
        embedding = "0.65,0.35"
    )

    private val allFilesList = mutableListOf(testFile1, testFile2, testFile3)
    private val mockDao = MockFileDao(allFilesList)

    @Before
    fun setup() {
        ActionConfirmationManager.clearPendingAction()
    }

    @Test
    fun testRenameFileToolRequiresConfirmation() = runBlocking {
        val tool = RenameFileTool(mockDao)

        val result = tool.execute(
            mapOf(
                "uri" to "/storage/emulated/0/Documents/resume.pdf",
                "newName" to "resume_2026.pdf"
            )
        )

        assertTrue(result.success)
        assertEquals("USER_CONFIRMATION", result.data.getString("actionRequired"))
        assertEquals("STAGED_AWAITING_CONFIRMATION", result.data.getString("status"))

        // Verify action is staged in manager
        val pending = ActionConfirmationManager.pendingAction.value
        assertNotNull(pending)
        assertEquals(FileOperationType.RENAME, pending!!.type)
        assertEquals("resume_2026.pdf", pending.destination)

        // Execute confirmed action
        val execResult = ActionConfirmationManager.executeConfirmedAction(mockDao)
        assertTrue(execResult.success)
        assertNull(ActionConfirmationManager.pendingAction.value)
    }

    @Test
    fun testMoveFileToolRequiresConfirmation() = runBlocking {
        val tool = MoveFileTool(mockDao)

        val result = tool.execute(
            mapOf(
                "uri" to "/storage/emulated/0/Documents/resume.pdf",
                "destinationFolder" to "/storage/emulated/0/Documents/Archived"
            )
        )

        assertTrue(result.success)
        assertEquals("USER_CONFIRMATION", result.data.getString("actionRequired"))

        val pending = ActionConfirmationManager.pendingAction.value
        assertNotNull(pending)
        assertEquals(FileOperationType.MOVE, pending!!.type)
        assertEquals("/storage/emulated/0/Documents/Archived", pending.destination)

        // Execute confirmed action
        val execResult = ActionConfirmationManager.executeConfirmedAction(mockDao)
        assertTrue(execResult.success)
    }

    @Test
    fun testDeleteFileToolIsDestructiveAndRequiresConfirmation() = runBlocking {
        val tool = DeleteFileTool(mockDao)

        val result = tool.execute(mapOf("uri" to "/storage/emulated/0/Documents/resume.pdf"))
        assertTrue(result.success)
        assertTrue(result.data.getBoolean("isDestructive"))
        assertEquals("USER_CONFIRMATION", result.data.getString("actionRequired"))

        val pending = ActionConfirmationManager.pendingAction.value
        assertNotNull(pending)
        assertEquals(FileOperationType.DELETE, pending!!.type)
        assertTrue(pending.isDestructive)

        // Execute confirmed deletion
        val execResult = ActionConfirmationManager.executeConfirmedAction(mockDao)
        assertTrue(execResult.success)
        assertTrue(mockDao.deletedUris.contains("/storage/emulated/0/Documents/resume.pdf"))
    }

    @Test
    fun testOrganizeFilesToolRequiresConfirmation() = runBlocking {
        val tool = OrganizeFilesTool(mockDao)

        val uris = listOf(
            "/storage/emulated/0/Documents/project_notes.txt",
            "/storage/emulated/0/Documents/project_design.pdf"
        )

        val result = tool.execute(
            mapOf(
                "uris" to uris,
                "destinationFolder" to "/storage/emulated/0/Documents/College/Projects"
            )
        )

        assertTrue(result.success)
        assertEquals(2, result.data.getInt("fileCount"))
        assertEquals("USER_CONFIRMATION", result.data.getString("actionRequired"))

        val pending = ActionConfirmationManager.pendingAction.value
        assertNotNull(pending)
        assertEquals(FileOperationType.ORGANIZE, pending!!.type)
        assertEquals(2, pending.sourceUris.size)

        // Execute confirmed organize
        val execResult = ActionConfirmationManager.executeConfirmedAction(mockDao)
        assertTrue(execResult.success)
        assertEquals(2, execResult.affectedUris.size)
    }

    @Test
    fun testCancelPendingAction() = runBlocking {
        val tool = DeleteFileTool(mockDao)

        tool.execute(mapOf("uri" to "/storage/emulated/0/Documents/resume.pdf"))
        assertNotNull(ActionConfirmationManager.pendingAction.value)

        // Clear / Cancel
        ActionConfirmationManager.clearPendingAction()
        assertNull(ActionConfirmationManager.pendingAction.value)
    }

    // --- Mock Classes ---
    private class MockFileDao(val files: MutableList<FileEntity>) : FileDao {
        val deletedUris = mutableListOf<String>()

        override suspend fun insertFiles(files: List<FileEntity>) {}
        override suspend fun insertFile(file: FileEntity): Long = 0L
        override suspend fun deleteFileByUri(uri: String) {
            deletedUris.add(uri)
            files.removeIf { it.uri == uri }
        }
        override suspend fun deleteFilesByUris(uris: List<String>) {
            deletedUris.addAll(uris)
            files.removeIf { uris.contains(it.uri) }
        }
        override suspend fun updateFileUri(oldUri: String, newUri: String, newDisplayName: String) {
            val idx = files.indexOfFirst { it.uri == oldUri }
            if (idx != -1) {
                val f = files[idx]
                files[idx] = f.copy(uri = newUri, displayName = newDisplayName)
            }
        }
        override suspend fun updateFileLocation(oldUri: String, newUri: String, newLocation: String) {
            val idx = files.indexOfFirst { it.uri == oldUri }
            if (idx != -1) {
                val f = files[idx]
                files[idx] = f.copy(uri = newUri, location = newLocation)
            }
        }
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
