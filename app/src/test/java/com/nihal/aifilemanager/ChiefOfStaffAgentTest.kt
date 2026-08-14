package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChiefOfStaffAgentTest {

    private val mockFiles = listOf(
        FileEntity(
            id = 10,
            uri = "/Documents/ai_agent.pdf",
            displayName = "ai_agent.pdf",
            mimeType = "application/pdf",
            size = 2048,
            lastModified = System.currentTimeMillis(),
            content = "Agent reasoning loop instructions.",
            location = "/Documents",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "AI agent system guidelines.",
            keywords = "agent,loop",
            category = "Education",
            embedding = "0.1,0.2"
        )
    )

    private val mockChunks = listOf(
        ChunkEntity(id = 1, fileId = 10, chunkIndex = 0, text = "Agent reasoning loop details.", embedding = "0.1,0.2")
    )

    private val mockDao = MockFileDao(mockFiles, mockChunks)
    private val mockRetrievalEngine = MockRetrievalEngine(mockFiles)
    private val mockEmbeddingModel = MockEmbeddingModel()
    private val mockFacade = ChiefOfStaffFacade(
        embeddingModel = mockEmbeddingModel,
        reasoningModel = MockReasoningModel(""),
        fileIndexer = MockFileIndexer(),
        retrievalEngine = mockRetrievalEngine,
        toolDispatcher = ToolDispatcher(listOf(SearchFilesTool(mockRetrievalEngine)))
    )

    @Test
    fun testAgentLoopCompletesSuccessfully() = runBlocking {
        // Program reasoning model to request search_files first, then answer final
        val responses = listOf(
            """{"tool_name": "search_files", "arguments": {"query": "agent"}}""",
            """{"answer": "Here is the AI agent document.", "referenced_file_ids": [10]}"""
        )
        val programmableModel = MockReasoningModel(responses)
        val facade = ChiefOfStaffFacade(
            embeddingModel = mockEmbeddingModel,
            reasoningModel = programmableModel,
            fileIndexer = MockFileIndexer(),
            retrievalEngine = mockRetrievalEngine,
            toolDispatcher = ToolDispatcher(listOf(SearchFilesTool(mockRetrievalEngine)))
        )

        val agent = ChiefOfStaffAgent(
            facade = facade,
            isLocalMode = MutableStateFlow(true),
            apiKey = MutableStateFlow(""),
            maxAgentSteps = 4
        )

        val result = agent.execute("Find agent presentation")

        assertEquals("Here is the AI agent document.", result.finalAnswer)
        assertEquals(1, result.steps.size)
        assertEquals("search_files", result.steps[0].action)
        assertEquals(1, result.referencedFileIds.size)
        assertEquals(10L, result.referencedFileIds[0])
    }

    @Test
    fun testAgentLoopMaxStepsLimit() = runBlocking {
        // Program model to keep requesting search_files infinitely
        val infiniteResponses = List(10) {
            """{"tool_name": "search_files", "arguments": {"query": "step_$it"}}"""
        }
        val programmableModel = MockReasoningModel(infiniteResponses)
        val facade = ChiefOfStaffFacade(
            embeddingModel = mockEmbeddingModel,
            reasoningModel = programmableModel,
            fileIndexer = MockFileIndexer(),
            retrievalEngine = mockRetrievalEngine,
            toolDispatcher = ToolDispatcher(listOf(SearchFilesTool(mockRetrievalEngine)))
        )

        val agent = ChiefOfStaffAgent(
            facade = facade,
            isLocalMode = MutableStateFlow(true),
            apiKey = MutableStateFlow(""),
            maxAgentSteps = 3
        )

        val result = agent.execute("Find agent presentation")

        // Must terminate after step 3
        assertEquals(3, result.steps.size)
        assertTrue(result.finalAnswer.contains("maximum step limit"))
    }

    @Test
    fun testAgentLoopDuplicateCallProtection() = runBlocking {
        // Program model to call the EXACT same search_files twice (infinite loop)
        val responses = listOf(
            """{"tool_name": "search_files", "arguments": {"query": "physics"}}""",
            """{"tool_name": "search_files", "arguments": {"query": "physics"}}"""
        )
        val programmableModel = MockReasoningModel(responses)
        val facade = ChiefOfStaffFacade(
            embeddingModel = mockEmbeddingModel,
            reasoningModel = programmableModel,
            fileIndexer = MockFileIndexer(),
            retrievalEngine = mockRetrievalEngine,
            toolDispatcher = ToolDispatcher(listOf(SearchFilesTool(mockRetrievalEngine)))
        )

        val agent = ChiefOfStaffAgent(
            facade = facade,
            isLocalMode = MutableStateFlow(true),
            apiKey = MutableStateFlow(""),
            maxAgentSteps = 4
        )

        val result = agent.execute("Find physics notes")

        // Must stop immediately when duplicate is detected
        assertEquals(1, result.steps.size)
        assertTrue(result.finalAnswer.contains("loop"))
    }

    // --- Mock Implementations ---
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
        override suspend fun getChunksForFile(fileId: Long): List<ChunkEntity> = chunks.filter { it.fileId == fileId }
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

    private class MockEmbeddingModel : EmbeddingModel {
        override val dimension = 3
        override fun initialize(modelPath: String) = true
        override fun getEmbedding(text: String) = floatArrayOf(0.1f, 0.2f, 0.3f)
        override val isInitialized = true
        override fun close() {}
    }

    private class MockReasoningModel(val replies: List<String>) : ReasoningModel {
        constructor(singleReply: String) : this(listOf(singleReply))

        private var index = 0
        override val isModelLoaded = true
        override fun loadModel(modelUri: android.net.Uri, callback: (Boolean) -> Unit) {}
        override fun predict(prompt: String, onTokenGenerated: (String) -> Unit, onComplete: () -> Unit) {
            val reply = if (index < replies.size) replies[index++] else ""
            onTokenGenerated(reply)
            onComplete()
        }
        override fun cancelPrediction() {}
    }

    private class MockFileIndexer : FileIndexer {
        override val isScanning = MutableStateFlow(false)
        override val scanProgress = MutableStateFlow("")
        override fun scanWholePhoneStorage() {}
    }
}
