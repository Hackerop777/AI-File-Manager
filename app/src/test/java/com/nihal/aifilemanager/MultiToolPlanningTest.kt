package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MultiToolPlanningTest {

    private val file1 = FileEntity(
        id = 1,
        uri = "/storage/emulated/0/Documents/campus_os_v1.pdf",
        displayName = "campus_os_v1.pdf",
        mimeType = "application/pdf",
        size = 1000,
        lastModified = System.currentTimeMillis() - 100000,
        content = "Campus OS version 1. Core architecture overview.",
        location = "/storage/emulated/0/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Campus OS v1 summary.",
        keywords = "campus,os,v1",
        category = "Documents",
        embedding = "0.7,0.7"
    )

    private val file2 = FileEntity(
        id = 2,
        uri = "/storage/emulated/0/Documents/campus_os_v2.pdf",
        displayName = "campus_os_v2.pdf",
        mimeType = "application/pdf",
        size = 1200,
        lastModified = System.currentTimeMillis(),
        content = "Campus OS version 2. Core architecture overview with new security models.",
        location = "/storage/emulated/0/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Campus OS v2 summary.",
        keywords = "campus,os,v2",
        category = "Documents",
        embedding = "0.75,0.75"
    )

    private val mockDao = MockFileDao(listOf(file1, file2))
    private val mockEmbedding = MockEmbeddingModel()
    private val retrievalEngine = LocalRetrievalEngine(
        dao = mockDao,
        embeddingModel = mockEmbedding,
        isLocalModeEnabled = kotlinx.coroutines.flow.MutableStateFlow(true),
        apiKey = kotlinx.coroutines.flow.MutableStateFlow("")
    )
    private val dispatcher = ToolDispatcher(
        listOf(
            SearchFilesTool(retrievalEngine),
            CompareFilesTool(mockDao),
            SummarizeDocumentTool(mockDao),
            ExtractTablesTool(mockDao),
            FindDuplicatesTool(mockDao),
            DeleteFileTool(mockDao)
        )
    )

    @Before
    fun setup() {
        ActionConfirmationManager.clearPendingAction()
    }

    @Test
    fun testCompareMultiStepExecutionWithDependencyResolution() = runBlocking {
        val plan = QueryPlanner.createMultiStepPlan("Compare old and new Campus OS files")
        val executor = MultiStepPlanExecutor(dispatcher)

        val result = executor.executePlan(plan)
        assertTrue(result.success)
        assertEquals(2, result.stepOutputs.size)
        assertEquals("search_files", result.stepOutputs[0].toolName)
        assertEquals("compare_files", result.stepOutputs[1].toolName)
        assertTrue(result.finalSynthesis.contains("compare_files") || result.finalSynthesis.contains("Goal Completed"))
    }

    @Test
    fun testSummarizationMultiStepExecution() = runBlocking {
        val plan = QueryPlanner.createMultiStepPlan("Summarize campus os v2")
        val executor = MultiStepPlanExecutor(dispatcher)

        val result = executor.executePlan(plan)
        assertTrue(result.success)
        assertEquals(2, result.stepOutputs.size)
        assertEquals("search_files", result.stepOutputs[0].toolName)
        assertEquals("summarize_document", result.stepOutputs[1].toolName)
        assertTrue(result.stepOutputs[1].success)
    }

    @Test
    fun testTimeoutGuardrail() = runBlocking {
        // MultiStepPlan with impossible 0ms timeout
        val timeoutPlan = MultiStepPlan(
            goal = "Test timeout",
            steps = listOf(
                StepDefinition(0, "search_files", "Search files", mapOf("query" to "campus"))
            ),
            maxExecutionTimeMs = 0L // immediate timeout
        )
        val executor = MultiStepPlanExecutor(dispatcher)
        val result = executor.executePlan(timeoutPlan)
        assertFalse(result.success)
        assertEquals("TIMEOUT", result.failureReason)
    }

    @Test
    fun testFailureRecoveryWhenMissingTool() = runBlocking {
        val brokenPlan = MultiStepPlan(
            goal = "Test invalid tool",
            steps = listOf(
                StepDefinition(0, "nonexistent_custom_tool", "Execute unmapped tool")
            )
        )
        val executor = MultiStepPlanExecutor(dispatcher)
        val result = executor.executePlan(brokenPlan)
        assertFalse(result.success)
        assertNotNull(result.failureReason)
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

    private class MockEmbeddingModel : EmbeddingModel {
        override val dimension = 2
        override fun initialize(modelPath: String) = true
        override fun getEmbedding(text: String): FloatArray = floatArrayOf(0.7f, 0.7f)
        override val isInitialized = true
        override fun close() {}
    }
}
