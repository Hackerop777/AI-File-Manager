package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedFileIntelligenceTest {

    private val now = System.currentTimeMillis()

    private val file1 = FileEntity(
        id = 1,
        uri = "/Documents/physics_v1.txt",
        displayName = "physics_v1.txt",
        mimeType = "text/plain",
        size = 1000,
        lastModified = now,
        content = "Newtonian mechanics and force equations.\nVelocity equals acceleration times time.\nEnergy is conserved in closed systems.",
        location = "/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Introductory mechanics notes.",
        keywords = "physics,mechanics,force,velocity",
        category = "Education",
        embedding = "0.8,0.6"
    )

    private val file2 = FileEntity(
        id = 2,
        uri = "/Documents/physics_v2.txt",
        displayName = "physics_v2.txt",
        mimeType = "text/plain",
        size = 1200,
        lastModified = now,
        content = "Newtonian mechanics and force equations.\nVelocity equals acceleration times time.\nRelativistic kinetic energy formula added.",
        location = "/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Advanced mechanics notes.",
        keywords = "physics,mechanics,relativity,energy",
        category = "Education",
        embedding = "0.82,0.58"
    )

    private val duplicateOfFile1 = FileEntity(
        id = 3,
        uri = "/Downloads/physics_v1_backup.txt",
        displayName = "physics_v1_backup.txt",
        mimeType = "text/plain",
        size = 1000,
        lastModified = now,
        content = "Newtonian mechanics and force equations.\nVelocity equals acceleration times time.\nEnergy is conserved in closed systems.",
        location = "/Downloads",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Introductory mechanics notes.",
        keywords = "physics,mechanics,force,velocity",
        category = "Education",
        embedding = "0.8,0.6"
    )

    private val csvFile = FileEntity(
        id = 4,
        uri = "/Documents/sales_q1.csv",
        displayName = "sales_q1.csv",
        mimeType = "text/csv",
        size = 500,
        lastModified = now,
        content = "Month,Units,Revenue\nJanuary,100,5000\nFebruary,150,7500\nMarch,200,10000",
        location = "/Documents",
        isAccessible = true,
        indexingStatus = "INDEXED",
        summary = "Q1 Quarterly Sales Report.",
        keywords = "sales,revenue,quarterly",
        category = "Finance",
        embedding = "0.1,0.2"
    )

    private val allFilesList = listOf(file1, file2, duplicateOfFile1, csvFile)
    private val mockDao = MockFileDao(allFilesList)
    private val mockEmbeddingModel = MockEmbeddingModel()

    @Test
    fun testFindSimilarFilesTool() = runBlocking {
        val tool = FindSimilarFilesTool(mockDao, mockEmbeddingModel)

        val result = tool.execute(mapOf("uri" to "/Documents/physics_v1.txt"))
        assertTrue(result.success)

        val similar = result.data.getJSONArray("similarFiles")
        assertTrue(similar.length() >= 1)

        val firstMatch = similar.getJSONObject(0)
        assertTrue(firstMatch.getString("displayName").contains("physics"))
    }

    @Test
    fun testFindDuplicatesTool() = runBlocking {
        val tool = FindDuplicatesTool(mockDao)

        // All files duplicate scan
        val allResult = tool.execute(emptyMap())
        assertTrue(allResult.success)
        val groups = allResult.data.getJSONArray("duplicateGroups")
        assertTrue(groups.length() >= 1)
        assertTrue(allResult.data.getLong("totalWastedBytes") > 0)

        // Specific file duplicate check
        val targetResult = tool.execute(mapOf("uri" to "/Documents/physics_v1.txt"))
        assertTrue(targetResult.success)
        val targetGroups = targetResult.data.getJSONArray("duplicateGroups")
        assertEquals(1, targetGroups.length())
        assertEquals(1, targetGroups.getJSONObject(0).getInt("duplicateCount"))
    }

    @Test
    fun testCompareFilesTool() = runBlocking {
        val tool = CompareFilesTool(mockDao)

        val result = tool.execute(
            mapOf(
                "uri1" to "/Documents/physics_v1.txt",
                "uri2" to "/Documents/physics_v2.txt"
            )
        )
        assertTrue(result.success)
        val data = result.data

        assertEquals("physics_v1.txt", data.getString("file1"))
        assertEquals("physics_v2.txt", data.getString("file2"))
        assertEquals(2, data.getInt("commonLinesCount"))
        assertEquals(1, data.getInt("uniqueLinesCountFile1"))
        assertEquals(1, data.getInt("uniqueLinesCountFile2"))
        assertFalse(data.getBoolean("isIdenticalContent"))
    }

    @Test
    fun testSummarizeDocumentTool() = runBlocking {
        val tool = SummarizeDocumentTool(mockDao)

        val result = tool.execute(mapOf("uri" to "/Documents/physics_v1.txt"))
        assertTrue(result.success)

        val data = result.data
        assertEquals("physics_v1.txt", data.getString("displayName"))
        assertEquals("Education", data.getString("category"))
        assertTrue(data.getJSONArray("keyExtractedSentences").length() > 0)
    }

    @Test
    fun testExtractTablesTool() = runBlocking {
        val tool = ExtractTablesTool(mockDao)

        val result = tool.execute(mapOf("uri" to "/Documents/sales_q1.csv"))
        assertTrue(result.success)

        val data = result.data
        assertTrue(data.getBoolean("tableDetected"))
        assertEquals("CSV", data.getString("format"))
        assertEquals(3, data.getInt("rowCount"))

        val stats = data.getJSONObject("columnStatistics")
        val revenueStats = stats.getJSONObject("Revenue")
        assertEquals(3, revenueStats.getInt("count"))
        assertEquals(22500.0, revenueStats.getDouble("sum"), 0.01)
        assertEquals("7500.00", revenueStats.getString("mean"))
        assertEquals(5000.0, revenueStats.getDouble("min"), 0.01)
        assertEquals(10000.0, revenueStats.getDouble("max"), 0.01)
    }

    @Test
    fun testAnalyzeFileTool() = runBlocking {
        val tool = AnalyzeFileTool(mockDao)

        val result = tool.execute(mapOf("uri" to "/Documents/physics_v1.txt"))
        assertTrue(result.success)

        val data = result.data
        assertEquals("physics_v1.txt", data.getString("displayName"))
        assertTrue(data.getInt("wordCount") > 5)
        assertEquals(3, data.getInt("lineCount"))
        assertTrue(data.getJSONArray("topKeywords").length() > 0)
    }

    // --- Mock Classes ---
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
        override fun getEmbedding(text: String): FloatArray = floatArrayOf(0.8f, 0.6f)
        override val isInitialized = true
        override fun close() {}
    }
}
