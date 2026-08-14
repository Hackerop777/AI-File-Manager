package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetrievalRobustnessTest {

    private val now = System.currentTimeMillis()
    private val oneDay = 24 * 3600 * 1000L

    @Test
    fun testTypoTolerantCandidateExpansion() {
        val q1 = FuzzyQueryExpander.expand("Find my maching lerning notes")
        assertTrue(q1.expandedTokens.contains("machine"))
        assertTrue(q1.expandedTokens.contains("learning"))
        assertEquals("machine", q1.corrections["maching"])
        assertEquals("learning", q1.corrections["lerning"])

        val q2 = FuzzyQueryExpander.expand("Find my presenation and assigment")
        assertTrue(q2.expandedTokens.contains("presentation"))
        assertTrue(q2.expandedTokens.contains("assignment"))

        // Exact match should not expand unnecessarily
        val q3 = FuzzyQueryExpander.expand("Find my physics assignment")
        assertTrue(q3.originalTokens.contains("physics"))
        assertTrue(q3.originalTokens.contains("assignment"))
        assertTrue(q3.corrections.isEmpty())
    }

    @Test
    fun testStructureAwareChunking() {
        // 1. CSV Chunker with Header Retention
        val csvData = """
            id,student_name,course,grade,status
            101,Alice Smith,Physics 101,A,Passed
            102,Bob Jones,Linear Algebra,B+,Passed
            103,Charlie Brown,Machine Learning,A+,Passed
            104,Diana Prince,Chemistry,A,Passed
            105,Evan Wright,Data Structures,B,Passed
            106,Fiona Gallagher,Statistics,A-,Passed
        """.trimIndent()

        val csvChunks = TextChunker.chunkDocument(csvData, filename = "grades.csv", targetSize = 120)
        assertTrue(csvChunks.isNotEmpty())
        for (chunk in csvChunks) {
            assertTrue("CSV chunk must retain table schema/header", chunk.text.contains("student_name"))
        }

        // 2. Markdown Chunker
        val markdownData = """
            # Project Overview
            This document outlines the architecture and goals of the AI assistant.
            
            ## Retrieval Subsystem
            The retrieval subsystem uses hybrid keyword and vector dot product search.
            
            ## Agent Reasoning Loop
            The agent runs a controlled step loop with max steps set to 4.
        """.trimIndent()

        val mdChunks = TextChunker.chunkDocument(markdownData, filename = "architecture.md")
        assertTrue(mdChunks.size >= 3)
        assertTrue(mdChunks.any { it.text.contains("Project Overview") })
        assertTrue(mdChunks.any { it.text.contains("Retrieval Subsystem") })
        assertTrue(mdChunks.any { it.text.contains("Agent Reasoning Loop") })

        // 3. Page-Aware PDF Chunker
        val pdfData = """
            [Page 1]
            Campus OS Introduction and System Vision.
            
            [Page 2]
            Mobile File Architecture, SQLite Room Schema, and Security Models.
        """.trimIndent()

        val pdfChunks = TextChunker.chunkDocument(pdfData, filename = "campus_os.pdf")
        assertEquals(2, pdfChunks.size)
        assertEquals(1, pdfChunks[0].pageNumber)
        assertEquals(2, pdfChunks[1].pageNumber)
    }

    @Test
    fun testConditionalTemporalIntent() {
        // Query with explicit temporal intent
        val t1 = TemporalIntentDetector.analyze("Find financial report edited last month")
        assertTrue(t1.hasTemporalIntent)
        assertTrue(t1.preferNewest)
        assertTrue(t1.minTimestamp > 0L)

        val t2 = TemporalIntentDetector.analyze("Find my old archived presentation")
        assertTrue(t2.hasTemporalIntent)
        assertTrue(t2.preferOldest)

        // General query without temporal intent
        val t3 = TemporalIntentDetector.analyze("Find linear algebra notes")
        assertFalse(t3.hasTemporalIntent)
        assertEquals(0L, t3.minTimestamp)
        assertEquals(Long.MAX_VALUE, t3.maxTimestamp)
    }

    @Test
    fun testPhase11vsPhase12RetrievalBenchmark() = runBlocking {
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/Documents/machine_learning_notes.pdf",
                displayName = "machine_learning_notes.pdf",
                mimeType = "application/pdf",
                size = 1024,
                lastModified = now - 2 * oneDay,
                content = "Machine learning, supervised learning, and gradient descent algorithms.",
                location = "/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "ML notes.",
                keywords = "machine,learning,notes",
                category = "Education",
                embedding = "0.85,0.50"
            ),
            FileEntity(
                id = 2,
                uri = "/Documents/quarterly_financial_report.pdf",
                displayName = "quarterly_financial_report.pdf",
                mimeType = "application/pdf",
                size = 2048,
                lastModified = now - 25 * oneDay, // 25 days ago
                content = "Quarterly financial budget balance sheet and expense sheets.",
                location = "/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Financial report.",
                keywords = "financial,finance,report,quarterly",
                category = "Finance",
                embedding = "0.10,0.20"
            )
        )

        val chunks = listOf(
            ChunkEntity(id = 1, fileId = 1, chunkIndex = 0, text = "Machine learning and gradient descent algorithms.", embedding = "0.85,0.50"),
            ChunkEntity(id = 2, fileId = 2, chunkIndex = 0, text = "Quarterly financial budget and expense balance sheet.", embedding = "0.10,0.20")
        )

        val mockDao = MockFileDao(files, chunks)
        val mockEmbeddingModel = MockEmbeddingModel()
        val reranker = FeatureScoringReranker(mockDao, mockEmbeddingModel)

        val engine = LocalRetrievalEngine(
            dao = mockDao,
            embeddingModel = mockEmbeddingModel,
            isLocalModeEnabled = MutableStateFlow(true),
            apiKey = MutableStateFlow(""),
            reranker = reranker
        )

        // Test 1: Typo query now matches machine_learning_notes at Top-1
        val (typoResults, _) = engine.searchWithTrace("Find my maching lerning notes")
        assertTrue(typoResults.isNotEmpty())
        assertEquals("machine_learning_notes.pdf", typoResults.first().displayName)

        // Test 2: Historical financial report matches without age penalty regression
        val (financeResults, _) = engine.searchWithTrace("Find financial report")
        assertTrue(financeResults.isNotEmpty())
        assertEquals("quarterly_financial_report.pdf", financeResults.first().displayName)
    }

    private class MockFileDao(val files: List<FileEntity>, val chunks: List<ChunkEntity>) : FileDao {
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
            val t = text.lowercase()
            return when {
                t.contains("machine") || t.contains("learning") || t.contains("maching") || t.contains("lerning") -> floatArrayOf(0.85f, 0.50f)
                t.contains("financial") || t.contains("budget") -> floatArrayOf(0.10f, 0.20f)
                else -> floatArrayOf(0.01f, 0.01f)
            }
        }
        override val isInitialized = true
        override fun close() {}
    }
}
