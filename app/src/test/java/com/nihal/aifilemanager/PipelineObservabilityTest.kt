package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PipelineObservabilityTest {

    private val now = System.currentTimeMillis()

    private val mockFiles = listOf(
        FileEntity(
            id = 101,
            uri = "/Documents/physics_assignment.pdf",
            displayName = "physics_assignment.pdf",
            mimeType = "application/pdf",
            size = 2048,
            lastModified = now - 1000L,
            content = "Newtonian physics and kinematics assignment.",
            location = "/Documents",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "Physics mechanics and kinematics assignment document.",
            keywords = "physics,kinematics,assignment",
            category = "Education",
            embedding = "0.8,0.6"
        ),
        FileEntity(
            id = 102,
            uri = "/Documents/unrelated_receipt.pdf",
            displayName = "grocery_receipt.pdf",
            mimeType = "application/pdf",
            size = 512,
            lastModified = now - 100000L,
            content = "Apples, bananas, and milk receipt.",
            location = "/Documents",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "Supermarket grocery bill.",
            keywords = "receipt,grocery",
            category = "Finance",
            embedding = "0.0,0.1"
        )
    )

    private val mockChunks = listOf(
        ChunkEntity(id = 1, fileId = 101, chunkIndex = 0, text = "Kinematics and velocity calculations.", embedding = "0.8,0.6"),
        ChunkEntity(id = 2, fileId = 102, chunkIndex = 0, text = "Grocery receipt total $25.50.", embedding = "0.0,0.1")
    )

    private val mockDao = MockFileDao(mockFiles, mockChunks)
    private val mockEmbeddingModel = MockEmbeddingModel()
    private val reranker = FeatureScoringReranker(mockDao, mockEmbeddingModel)

    @Before
    fun setup() {
        PipelineTelemetryHub.clearTraces()
    }

    @Test
    fun testRetrievalEngineSearchWithTrace() = runBlocking {
        val engine = LocalRetrievalEngine(
            dao = mockDao,
            embeddingModel = mockEmbeddingModel,
            isLocalModeEnabled = MutableStateFlow(true),
            apiKey = MutableStateFlow(""),
            reranker = reranker
        )

        val (results, trace) = engine.searchWithTrace("Find my physics assignment")

        assertNotNull(results)
        assertTrue(results.isNotEmpty())
        assertEquals(101L, results[0].id)

        // Validate telemetry metrics
        assertEquals("Find my physics assignment", trace.query)
        assertTrue(trace.normalizedTokens.contains("physics"))
        assertTrue(trace.candidates.isNotEmpty())

        val topCandidate = trace.candidates[0]
        assertEquals(101L, topCandidate.fileId)
        assertEquals("physics_assignment.pdf", topCandidate.displayName)
        assertEquals(1, topCandidate.finalRank)
        assertTrue(topCandidate.keywordScore > 0f)
        assertTrue(topCandidate.semanticScore > 0.5f)
        assertTrue(topCandidate.rerankScore > 0f)

        // Validate ML feature breakdown
        assertTrue(topCandidate.features.filenameOverlap > 0f)
        assertTrue(topCandidate.features.semanticSimilarity > 0.5f)
        assertTrue(topCandidate.features.keywordDensity > 0f)
        assertTrue(topCandidate.features.recencyScore > 0f)
    }

    @Test
    fun testDecisionEvidenceReportGeneration() = runBlocking {
        val engine = LocalRetrievalEngine(
            dao = mockDao,
            embeddingModel = mockEmbeddingModel,
            isLocalModeEnabled = MutableStateFlow(true),
            apiKey = MutableStateFlow(""),
            reranker = reranker
        )

        val (_, trace) = engine.searchWithTrace("physics assignment")

        val executionTrace = PipelineExecutionTrace(
            userQuery = "physics assignment",
            isLocalMode = true,
            retrievalTrace = trace,
            agentSteps = listOf(
                AgentStepTrace(
                    stepNumber = 1,
                    decision = "Model requested tool search_files",
                    toolName = "search_files",
                    toolArguments = mapOf("query" to "physics"),
                    toolSuccess = true,
                    toolLatencyMs = trace.totalRetrievalLatencyMs,
                    observationSummary = "Found physics_assignment.pdf"
                )
            ),
            lfmInferenceTimeMs = 120L,
            totalPipelineLatencyMs = trace.totalRetrievalLatencyMs + 120L,
            finalAnswerSnippet = "I found your physics assignment.",
            referencedFileIds = listOf(101L),
            success = true
        )

        PipelineTelemetryHub.recordTrace(executionTrace)

        // Generate evidence report: "Why did Chief of Staff select this file?"
        val report = PipelineTelemetryHub.generateEvidenceReport(executionTrace, 101L)

        println(report)

        assertTrue(report.contains("CHIEF OF STAFF DECISION EVIDENCE REPORT"))
        assertTrue(report.contains("physics_assignment.pdf"))
        assertTrue(report.contains("Filename Token Overlap"))
        assertTrue(report.contains("Semantic Chunk Match"))
        assertTrue(report.contains("RRF Fusion Score"))
        assertTrue(report.contains("LATENCY WATERFALL"))
    }

    @Test
    fun testBenchmarkStatsAggregation() {
        // Record multiple mock traces
        for (i in 1..5) {
            val trace = PipelineExecutionTrace(
                userQuery = "Query $i",
                isLocalMode = true,
                retrievalTrace = RetrievalTrace(
                    query = "Query $i",
                    normalizedTokens = listOf("query"),
                    keywordLatencyMs = 2L,
                    semanticLatencyMs = 3L,
                    rrfLatencyMs = 1L,
                    rerankLatencyMs = 2L,
                    totalRetrievalLatencyMs = 8L,
                    candidates = emptyList(),
                    totalPoolCount = 2
                ),
                agentSteps = listOf(
                    AgentStepTrace(
                        stepNumber = 1,
                        decision = "Tool run",
                        toolName = "search_files",
                        toolArguments = emptyMap(),
                        toolSuccess = true,
                        toolLatencyMs = 8L,
                        observationSummary = "ok"
                    )
                ),
                lfmInferenceTimeMs = 50L,
                totalPipelineLatencyMs = 58L,
                finalAnswerSnippet = "Answer $i",
                referencedFileIds = listOf(101L),
                success = true
            )
            PipelineTelemetryHub.recordTrace(trace)
        }

        val stats = PipelineTelemetryHub.getBenchmarkStats()
        assertEquals(5, stats.totalQueries)
        assertEquals(8.0, stats.avgRetrievalLatencyMs, 0.01)
        assertEquals(58.0, stats.avgAgentLatencyMs, 0.01)
        assertEquals(1.0, stats.toolSuccessRate, 0.01)
        assertEquals(1.0, stats.agentSuccessRate, 0.01)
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

    private class MockEmbeddingModel : EmbeddingModel {
        override val dimension = 2
        override fun initialize(modelPath: String) = true
        override fun getEmbedding(text: String): FloatArray {
            return if (text.contains("physics") || text.contains("kinematics") || text.contains("Newtonian")) {
                floatArrayOf(0.8f, 0.6f)
            } else {
                floatArrayOf(0.0f, 0.1f)
            }
        }
        override val isInitialized = true
        override fun close() {}
    }
}
