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

class IntelligentIndexingPolicyTest {

    @Test
    fun testDeterministicContentClassification() {
        assertEquals(ContentClass.PDF_TEXT, IndexingPolicyEngine.classifyFile("rag_paper.pdf"))
        assertEquals(ContentClass.TEXT_DOCUMENT, IndexingPolicyEngine.classifyFile("notes.txt"))
        assertEquals(ContentClass.TEXT_DOCUMENT, IndexingPolicyEngine.classifyFile("thesis.docx"))
        assertEquals(ContentClass.TEXT_DOCUMENT, IndexingPolicyEngine.classifyFile("README.md"))
        assertEquals(ContentClass.SPREADSHEET, IndexingPolicyEngine.classifyFile("budget.csv"))
        assertEquals(ContentClass.SPREADSHEET, IndexingPolicyEngine.classifyFile("balance.xlsx"))
        assertEquals(ContentClass.CODE, IndexingPolicyEngine.classifyFile("App.kt"))
        assertEquals(ContentClass.CODE, IndexingPolicyEngine.classifyFile("script.py"))
        assertEquals(ContentClass.IMAGE, IndexingPolicyEngine.classifyFile("scanned_receipt.jpg"))
        assertEquals(ContentClass.IMAGE, IndexingPolicyEngine.classifyFile("diagram.png"))
        assertEquals(ContentClass.VIDEO, IndexingPolicyEngine.classifyFile("lecture_recording.mp4"))
        assertEquals(ContentClass.AUDIO, IndexingPolicyEngine.classifyFile("voice_memo.mp3"))
        assertEquals(ContentClass.ARCHIVE, IndexingPolicyEngine.classifyFile("project_backup.zip"))
        assertEquals(ContentClass.BINARY, IndexingPolicyEngine.classifyFile("app-release.apk"))
    }

    @Test
    fun testIndexingModeEligibilityResolution() {
        val defaultConfig = IndexingPolicyConfig()

        // 1. Text and PDF receive FULL_CONTENT
        assertEquals(IndexingMode.FULL_CONTENT, IndexingPolicyEngine.determineIndexingMode(ContentClass.PDF_TEXT, 1024, defaultConfig))
        assertEquals(IndexingMode.FULL_CONTENT, IndexingPolicyEngine.determineIndexingMode(ContentClass.TEXT_DOCUMENT, 2048, defaultConfig))

        // 2. Spreadsheets receive STRUCTURED_CONTENT
        assertEquals(IndexingMode.STRUCTURED_CONTENT, IndexingPolicyEngine.determineIndexingMode(ContentClass.SPREADSHEET, 512, defaultConfig))

        // 3. Code receives CODE_CONTENT
        assertEquals(IndexingMode.CODE_CONTENT, IndexingPolicyEngine.determineIndexingMode(ContentClass.CODE, 4096, defaultConfig))

        // 4. Media, Audio, Archives receive METADATA_ONLY (zero chunks)
        assertEquals(IndexingMode.METADATA_ONLY, IndexingPolicyEngine.determineIndexingMode(ContentClass.IMAGE, 5000000, defaultConfig))
        assertEquals(IndexingMode.METADATA_ONLY, IndexingPolicyEngine.determineIndexingMode(ContentClass.VIDEO, 50000000, defaultConfig))
        assertEquals(IndexingMode.METADATA_ONLY, IndexingPolicyEngine.determineIndexingMode(ContentClass.AUDIO, 10000000, defaultConfig))
        assertEquals(IndexingMode.METADATA_ONLY, IndexingPolicyEngine.determineIndexingMode(ContentClass.ARCHIVE, 20000000, defaultConfig))

        // 5. Oversized documents receive METADATA_ONLY guardrail
        val largePdfSize = 30 * 1024 * 1024L // 30 MB > 25 MB max
        assertEquals(IndexingMode.METADATA_ONLY, IndexingPolicyEngine.determineIndexingMode(ContentClass.PDF_TEXT, largePdfSize, defaultConfig))

        // 6. User-configurable disable media metadata -> IGNORED
        val strictDocConfig = IndexingPolicyConfig(enableMediaMetadata = false, enableAudioMetadata = false)
        assertEquals(IndexingMode.IGNORED, IndexingPolicyEngine.determineIndexingMode(ContentClass.IMAGE, 1024, strictDocConfig))
        assertEquals(IndexingMode.IGNORED, IndexingPolicyEngine.determineIndexingMode(ContentClass.AUDIO, 1024, strictDocConfig))
    }

    @Test
    fun testMetadataOnlyFilesSearchableByKeywordWithoutSemanticPollution() = runBlocking {
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/storage/emulated/0/DCIM/vacation_family_photo.jpg",
                displayName = "vacation_family_photo.jpg",
                mimeType = "image/jpeg",
                size = 4096000,
                lastModified = System.currentTimeMillis(),
                content = "",
                location = "/storage/emulated/0/DCIM",
                isAccessible = true,
                indexingStatus = "METADATA_ONLY",
                summary = "Metadata only: vacation_family_photo.jpg",
                keywords = "vacation,family,photo",
                category = "IMAGE",
                embedding = ""
            ),
            FileEntity(
                id = 2,
                uri = "/storage/emulated/0/Documents/rag_architecture.pdf",
                displayName = "rag_architecture.pdf",
                mimeType = "application/pdf",
                size = 1048576,
                lastModified = System.currentTimeMillis(),
                content = "RAG architecture design, chunk-level embeddings, and reciprocal rank fusion.",
                location = "/storage/emulated/0/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "RAG design.",
                keywords = "rag,architecture,design",
                category = "PDF_TEXT",
                embedding = "0.9,0.4"
            )
        )

        // Only document 2 has chunks in database. Image 1 has 0 chunks.
        val chunks = listOf(
            ChunkEntity(id = 1, fileId = 2, chunkIndex = 0, text = "RAG architecture design and chunk-level embeddings.", embedding = "0.9,0.4")
        )

        val mockDao = MockFileDao(files, chunks)
        val mockEmbedding = MockEmbeddingModel()
        val engine = LocalRetrievalEngine(
            dao = mockDao,
            embeddingModel = mockEmbedding,
            isLocalModeEnabled = MutableStateFlow(true),
            apiKey = MutableStateFlow("")
        )

        // 1. Keyword search for image by filename finds the image
        val (keywordResults, _) = engine.searchWithTrace("Find vacation family photo")
        assertTrue(keywordResults.isNotEmpty())
        assertEquals("vacation_family_photo.jpg", keywordResults.first().displayName)

        // 2. Semantic conceptual search finds document without image polluting results
        val (semanticResults, _) = engine.searchWithTrace("Find vector retrieval architecture")
        assertTrue(semanticResults.isNotEmpty())
        assertEquals("rag_architecture.pdf", semanticResults.first().displayName)
        assertFalse(semanticResults.any { it.displayName == "vacation_family_photo.jpg" })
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
                t.contains("rag") || t.contains("architecture") || t.contains("retrieval") -> floatArrayOf(0.9f, 0.4f)
                else -> floatArrayOf(0.01f, 0.01f)
            }
        }
        override val isInitialized = true
        override fun close() {}
    }
}
