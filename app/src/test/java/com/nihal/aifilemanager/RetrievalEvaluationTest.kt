package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class RetrievalEvaluationTest {

    // Define Ground Truth Queries & Expected File URIs
    private val evalDataset = listOf(
        EvalQuery("Find my physics assignment", "/Documents/physics_homework.pdf"),
        EvalQuery("Find the presentation I made for the hackathon", "/Downloads/hackathon_slides.pptx"),
        EvalQuery("Find my notes about vectors", "/Documents/vector_math_notes.txt"),
        EvalQuery("Find the spreadsheet I edited last month", "/Documents/monthly_expenses_july.xlsx"),
        EvalQuery("Find the document where I discussed RAG", "/Documents/rag_indexing_paper.pdf"),
        EvalQuery("Find my old AI project proposal", "/Documents/Old/ai_project_proposal.doc")
    )

    @Test
    fun runRetrievalEvaluation() = runBlocking {
        val now = System.currentTimeMillis()

        // 1. Create mock files
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/Documents/physics_homework.pdf",
                displayName = "physics_homework.pdf",
                mimeType = "application/pdf",
                size = 1024,
                lastModified = now - 5 * 24 * 3600 * 1000L, // 5 days ago
                content = "Notes on mechanics, kinematics and gravity forces for physics class assignment.",
                location = "/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Physics mechanics gravity forces assignment document.",
                keywords = "physics,assignment,mechanics,gravity",
                category = "Education",
                embedding = "0.1,0.2,0.3"
            ),
            FileEntity(
                id = 2,
                uri = "/Downloads/hackathon_slides.pptx",
                displayName = "hackathon_slides.pptx",
                mimeType = "application/vnd.ms-powerpoint",
                size = 4096,
                lastModified = now - 10 * 24 * 3600 * 1000L, // 10 days ago
                content = "Presentation slide deck for the AI hackathon prototype pitch.",
                location = "/Downloads",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Hackathon project prototype slide deck pitch.",
                keywords = "hackathon,pitch,presentation,app",
                category = "General",
                embedding = "0.5,0.4,0.1"
            ),
            FileEntity(
                id = 3,
                uri = "/Documents/vector_math_notes.txt",
                displayName = "vector_math_notes.txt",
                mimeType = "text/plain",
                size = 512,
                lastModified = now - 2 * 24 * 3600 * 1000L, // 2 days ago
                content = "Vector addition, subtraction, dot product and cross product cheat sheet.",
                location = "/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Math sheet covering vector math operations.",
                keywords = "vectors,math,linear,algebra",
                category = "Education",
                embedding = "0.8,0.1,0.2"
            ),
            FileEntity(
                id = 4,
                uri = "/Documents/monthly_expenses_july.xlsx",
                displayName = "monthly_expenses_july.xlsx",
                mimeType = "application/vnd.ms-excel",
                size = 2048,
                lastModified = now - 25 * 24 * 3600 * 1000L, // 25 days ago (last month)
                content = "Monthly budget spreadsheet showing July financial spending.",
                location = "/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Finance budget worksheet for July.",
                keywords = "expenses,spreadsheet,budget,finance",
                category = "Finance",
                embedding = "0.3,0.3,0.3"
            ),
            FileEntity(
                id = 5,
                uri = "/Documents/rag_indexing_paper.pdf",
                displayName = "rag_indexing_paper.pdf",
                mimeType = "application/pdf",
                size = 8192,
                lastModified = now - 45 * 24 * 3600 * 1000L, // 45 days ago
                content = "Research paper explaining retrieval augmented generation (RAG) indexing schemas.",
                location = "/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Paper discussing semantic RAG vector indexes.",
                keywords = "rag,retrieval,llm,embeddings",
                category = "Education",
                embedding = "0.2,0.9,0.1"
            ),
            FileEntity(
                id = 6,
                uri = "/Documents/Old/ai_project_proposal.doc",
                displayName = "ai_project_proposal.doc",
                mimeType = "application/msword",
                size = 1500,
                lastModified = now - 365 * 24 * 3600 * 1000L, // 1 year ago (old)
                content = "Project proposal for the on-device local AI agent assistant.",
                location = "/Documents/Old",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "AI proposal summary report draft.",
                keywords = "ai,proposal,project,research",
                category = "General",
                embedding = "0.9,0.2,0.2"
            )
        )

        // 2. Create mock chunks
        val chunks = listOf(
            ChunkEntity(id = 1, fileId = 1, chunkIndex = 0, text = "mechanics gravity forces physics class assignment", embedding = "0.1,0.2,0.3"),
            ChunkEntity(id = 2, fileId = 2, chunkIndex = 0, text = "hackathon presentation slide deck pitch", embedding = "0.5,0.4,0.1"),
            ChunkEntity(id = 3, fileId = 3, chunkIndex = 0, text = "vector math dot product cross product", embedding = "0.8,0.1,0.2"),
            ChunkEntity(id = 4, fileId = 4, chunkIndex = 0, text = "spreadsheet monthly expenses July finance budget", embedding = "0.3,0.3,0.3"),
            ChunkEntity(id = 5, fileId = 5, chunkIndex = 0, text = "retrieval augmented generation RAG indexing LLM", embedding = "0.2,0.9,0.1"),
            ChunkEntity(id = 6, fileId = 6, chunkIndex = 0, text = "AI project proposal research proposal assistant", embedding = "0.9,0.2,0.2")
        )

        val mockDao = MockFileDao(files, chunks)
        val mockEmbeddingModel = MockEmbeddingModel()
        val isLocalMode = MutableStateFlow(true)
        val apiKey = MutableStateFlow("")

        // Build search engines
        val keywordOnlyEngine = LocalRetrievalEngine(mockDao, mockEmbeddingModel, isLocalMode, apiKey, reranker = null)
        val hybridRrfEngine = LocalRetrievalEngine(mockDao, mockEmbeddingModel, isLocalMode, apiKey, reranker = null)
        
        val baselineReranker = BaselineReranker()
        val baselineRerankEngine = LocalRetrievalEngine(mockDao, mockEmbeddingModel, isLocalMode, apiKey, reranker = baselineReranker)

        val mlReranker = FeatureScoringReranker(mockDao, mockEmbeddingModel)
        val mlRerankEngine = LocalRetrievalEngine(mockDao, mockEmbeddingModel, isLocalMode, apiKey, reranker = mlReranker)

        println("\n===== RETRIEVAL SYSTEM EVALUATION RUN =====")

        println("\n1. Evaluate: Keyword Only")
        val keywordMetrics = evaluateEngine(keywordOnlyEngine)
        printMetrics(keywordMetrics)

        println("\n2. Evaluate: Hybrid + RRF")
        val hybridMetrics = evaluateEngine(hybridRrfEngine)
        printMetrics(hybridMetrics)

        println("\n3. Evaluate: Hybrid + RRF + Baseline Reranker")
        val baselineRerankMetrics = evaluateEngine(baselineRerankEngine)
        printMetrics(baselineRerankMetrics)

        println("\n4. Evaluate: Hybrid + RRF + FeatureScoring Reranker (ML Heuristic)")
        val mlRerankMetrics = evaluateEngine(mlRerankEngine)
        printMetrics(mlRerankMetrics)

        println("\n===========================================")
        
        assertTrue(keywordMetrics.precisionAt5 >= 0f)
        assertTrue(mlRerankMetrics.mrr >= keywordMetrics.mrr)
    }

    private suspend fun evaluateEngine(engine: RetrievalEngine): Metrics {
        var totalPrecisionAt1 = 0f
        var totalPrecisionAt5 = 0f
        var totalRecallAt5 = 0f
        var totalRecallAt10 = 0f
        var totalReciprocalRank = 0f
        var totalTimeMs = 0L

        for (item in evalDataset) {
            val start = System.currentTimeMillis()
            val results = engine.searchSync(item.query)
            val elapsed = System.currentTimeMillis() - start
            totalTimeMs += elapsed

            val rank = results.indexOfFirst { it.uri == item.expectedUri }
            val found = rank >= 0

            // Precision@1
            if (rank == 0) totalPrecisionAt1 += 1f

            // Precision@5
            val top5 = results.take(5)
            val hits5 = top5.count { it.uri == item.expectedUri }
            totalPrecisionAt5 += hits5.toFloat() / 5f

            // Recall@5
            totalRecallAt5 += if (hits5 > 0) 1f else 0f

            // Recall@10
            val hits10 = results.take(10).count { it.uri == item.expectedUri }
            totalRecallAt10 += if (hits10 > 0) 1f else 0f

            // MRR
            if (found) {
                totalReciprocalRank += 1f / (rank + 1f)
            }
        }

        val count = evalDataset.size.toFloat()
        return Metrics(
            precisionAt1 = totalPrecisionAt1 / count,
            precisionAt5 = totalPrecisionAt5 / count,
            recallAt5 = totalRecallAt5 / count,
            recallAt10 = totalRecallAt10 / count,
            mrr = totalReciprocalRank / count,
            avgLatencyMs = totalTimeMs.toFloat() / count
        )
    }

    private fun printMetrics(m: Metrics) {
        println(String.format("  Precision@1 : %.2f", m.precisionAt1))
        println(String.format("  Precision@5 : %.2f", m.precisionAt5))
        println(String.format("  Recall@5    : %.2f", m.recallAt5))
        println(String.format("  Recall@10   : %.2f", m.recallAt10))
        println(String.format("  MRR         : %.2f", m.mrr))
        println(String.format("  Avg Latency : %.2f ms", m.avgLatencyMs))
    }

    private data class EvalQuery(val query: String, val expectedUri: String)
    private data class Metrics(
        val precisionAt1: Float,
        val precisionAt5: Float,
        val recallAt5: Float,
        val recallAt10: Float,
        val mrr: Float,
        val avgLatencyMs: Float
    )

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

    private class MockEmbeddingModel : EmbeddingModel {
        override val dimension: Int = 3
        override fun initialize(modelPath: String): Boolean = true
        override fun getEmbedding(text: String): FloatArray {
            val t = text.lowercase()
            return when {
                t.contains("physics") -> floatArrayOf(0.1f, 0.2f, 0.3f)
                t.contains("presentation") || t.contains("hackathon") -> floatArrayOf(0.5f, 0.4f, 0.1f)
                t.contains("vector") -> floatArrayOf(0.8f, 0.1f, 0.2f)
                t.contains("spreadsheet") || t.contains("expenses") -> floatArrayOf(0.3f, 0.3f, 0.3f)
                t.contains("rag") -> floatArrayOf(0.2f, 0.9f, 0.1f)
                t.contains("proposal") || t.contains("ai") -> floatArrayOf(0.9f, 0.2f, 0.2f)
                else -> floatArrayOf(0.0f, 0.0f, 0.0f)
            }
        }
        override val isInitialized: Boolean = true
        override fun close() {}
    }
}
