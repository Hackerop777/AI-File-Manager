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

class DeviceOptimizationBenchmarkTest {

    private val now = System.currentTimeMillis()

    private val mockFiles = listOf(
        FileEntity(
            id = 1,
            uri = "/Documents/physics.pdf",
            displayName = "physics.pdf",
            mimeType = "application/pdf",
            size = 2048,
            lastModified = now,
            content = "Newtonian physics and kinematics.",
            location = "/Documents",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "Physics notes.",
            keywords = "physics,kinematics",
            category = "Education",
            embedding = "0.8,0.6"
        )
    )

    private val mockChunks = listOf(
        ChunkEntity(id = 1, fileId = 1, chunkIndex = 0, text = "Kinematics equations.", embedding = "0.8,0.6")
    )

    private val mockDao = MockFileDao(mockFiles, mockChunks)
    private val mockEmbeddingModel = MockEmbeddingModel()

    @Before
    fun setup() {
        EmbeddingCache.clear()
    }

    @Test
    fun testEmbeddingCacheQueryHitAndMiss() {
        var computeCount = 0

        // First call -> Miss
        val vec1 = EmbeddingCache.getOrComputeQueryVector("physics query") {
            computeCount++
            floatArrayOf(0.8f, 0.6f)
        }
        assertNotNull(vec1)
        assertEquals(1, computeCount)
        assertEquals(1L, EmbeddingCache.getStats().missCount)
        assertEquals(0L, EmbeddingCache.getStats().hitCount)

        // Second call with same normalized query -> Hit
        val vec2 = EmbeddingCache.getOrComputeQueryVector("  PHYSICS QUERY  ") {
            computeCount++
            floatArrayOf(0.8f, 0.6f)
        }
        assertNotNull(vec2)
        assertEquals(1, computeCount) // compute not called!
        assertEquals(1L, EmbeddingCache.getStats().hitCount)
        assertEquals(0.5, EmbeddingCache.getStats().hitRate, 0.01)
    }

    @Test
    fun testChunkVectorParsingCache() {
        // First parse -> miss
        val v1 = EmbeddingCache.getOrParseChunkVector(101L, "0.1,0.2,0.3")
        assertNotNull(v1)
        assertEquals(3, v1!!.size)
        assertEquals(1L, EmbeddingCache.getStats().missCount)

        // Second lookup -> hit
        val v2 = EmbeddingCache.getOrParseChunkVector(101L, "0.1,0.2,0.3")
        assertNotNull(v2)
        assertEquals(1L, EmbeddingCache.getStats().hitCount)
    }

    @Test
    fun testDeviceHardwareProfilerMetrics() = runBlocking {
        val metrics = DeviceHardwareProfiler.sampleMetrics(mockDao, embeddingDimension = 384)

        assertTrue(metrics.usedHeapMb > 0.0)
        assertTrue(metrics.maxHeapMb > 0.0)
        assertEquals(1, metrics.totalIndexedFiles)
        assertEquals(1, metrics.totalIndexedChunks)
        assertTrue(metrics.vectorDbMemoryEstimateKb > 0.0)
    }

    @Test
    fun testRetrievalWithCachedEmbeddings() = runBlocking {
        val engine = LocalRetrievalEngine(
            dao = mockDao,
            embeddingModel = mockEmbeddingModel,
            isLocalModeEnabled = MutableStateFlow(true),
            apiKey = MutableStateFlow("")
        )

        // Initial search
        val (res1, trace1) = engine.searchWithTrace("physics")
        assertTrue(res1.isNotEmpty())
        assertEquals(1L, res1[0].id)

        // Repeat search (verifying cache speed and correctness)
        val (res2, trace2) = engine.searchWithTrace("physics")
        assertTrue(res2.isNotEmpty())
        assertEquals(1L, res2[0].id)
        assertTrue(EmbeddingCache.getStats().hitCount > 0)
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
        override fun getEmbedding(text: String): FloatArray = floatArrayOf(0.8f, 0.6f)
        override val isInitialized = true
        override fun close() {}
    }
}
