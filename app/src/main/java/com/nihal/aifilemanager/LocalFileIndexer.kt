package com.nihal.aifilemanager

import android.content.Context
import android.os.Environment
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.generationConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.system.measureTimeMillis

class LocalFileIndexer(
    private val context: Context,
    private val dao: FileDao,
    private val embeddingModel: EmbeddingModel,
    private val isLocalModeEnabled: StateFlow<Boolean>,
    private val apiKey: StateFlow<String>,
    private val scope: CoroutineScope,
    private val policyConfig: IndexingPolicyConfig = IndexingPolicyConfig()
) : FileIndexer {

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanProgress = MutableStateFlow("Initializing...")
    override val scanProgress: StateFlow<String> = _scanProgress.asStateFlow()

    private val _lastStats = MutableStateFlow(IndexingStats())
    val lastStats: StateFlow<IndexingStats> = _lastStats.asStateFlow()

    override fun scanWholePhoneStorage() {
        scope.launch {
            _isScanning.value = true
            _scanProgress.value = "Initializing storage scan..."
            val apiKeyVal = apiKey.value
            val stats = IndexingStats()

            val scanDuration = measureTimeMillis {
                withContext(Dispatchers.IO) {
                    try {
                        // 1. Load existing files from database
                        val existingFiles = dao.getAllFilesSync()
                        val existingMap = existingFiles.associateBy { it.uri }

                        // 2. Discover all storage files recursively
                        _scanProgress.value = "Discovering files across storage..."
                        val root = Environment.getExternalStorageDirectory()
                        val allFoundFiles = mutableListOf<File>()

                        fun walk(dir: File) {
                            try {
                                if (!dir.exists() || !dir.canRead()) return
                                val list = dir.listFiles() ?: return
                                for (file in list) {
                                    try {
                                        if (file.isDirectory) {
                                            val name = file.name
                                            when {
                                                name.startsWith(".") -> continue
                                                name.equals("Android", ignoreCase = true) -> continue
                                                name.equals("cache", ignoreCase = true) -> continue
                                                name.equals("temp", ignoreCase = true) -> continue
                                                name.equals("tmp", ignoreCase = true) -> continue
                                                name.equals("System Volume Information", ignoreCase = true) -> continue
                                                else -> walk(file)
                                            }
                                        } else {
                                            allFoundFiles.add(file)
                                        }
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }

                        walk(root)
                        stats.filesDiscovered = allFoundFiles.size

                        val foundUris = allFoundFiles.map { it.absolutePath }.toSet()

                        // 3. Identify and prune Deleted Files
                        val deletedEntities = existingFiles.filter { !foundUris.contains(it.uri) }.toMutableList()
                        val urisToDelete = deletedEntities.map { it.uri }.toMutableList()

                        if (urisToDelete.isNotEmpty()) {
                            _scanProgress.value = "Pruning ${urisToDelete.size} deleted files from index..."
                            dao.deleteFilesByUris(urisToDelete)
                        }

                        // 4. Identify New and Modified Files
                        val newOrModifiedFiles = mutableListOf<File>()
                        val newFiles = mutableListOf<File>()

                        for (file in allFoundFiles) {
                            val cached = existingMap[file.absolutePath]
                            val isAccessible = try { file.canRead() } catch (e: Exception) { false }
                            if (cached == null || cached.lastModified != file.lastModified() || cached.size != file.length() || cached.isAccessible != isAccessible) {
                                newOrModifiedFiles.add(file)
                                if (cached == null) {
                                    newFiles.add(file)
                                }
                            }
                        }

                        // 5. Detect Moved Files
                        val movedMappings = mutableMapOf<File, FileEntity>()
                        for (newFile in newFiles) {
                            val matchedDeleted = deletedEntities.find {
                                it.size == newFile.length() && 
                                it.lastModified == newFile.lastModified() && 
                                it.displayName == newFile.name
                            }
                            if (matchedDeleted != null) {
                                movedMappings[newFile] = matchedDeleted
                                deletedEntities.remove(matchedDeleted)
                                urisToDelete.remove(matchedDeleted.uri)
                            }
                        }

                        // 6. Define Generative Model for AI Metadata Cache (if cloud API is enabled)
                        val textModel = if (apiKeyVal.isNotBlank()) {
                            GenerativeModel(
                                modelName = "gemini-3.5-flash-lite",
                                apiKey = apiKeyVal,
                                generationConfig = generationConfig { responseMimeType = "application/json" }
                            )
                        } else null

                        // 7. Process files through IndexingPolicyEngine
                        val totalToProcess = newOrModifiedFiles.size
                        var processedCount = 0

                        for (file in newOrModifiedFiles) {
                            try {
                                processedCount++
                                _scanProgress.value = "Indexing $processedCount of $totalToProcess ('${file.name}')"

                                val isAccessible = try { file.canRead() } catch (e: Exception) { false }
                                if (!isAccessible) {
                                    val inaccessibleEntity = FileEntity(
                                        uri = file.absolutePath,
                                        displayName = file.name,
                                        mimeType = null,
                                        size = 0,
                                        lastModified = 0,
                                        content = "",
                                        location = file.parent ?: "",
                                        isAccessible = false,
                                        indexingStatus = "INACCESSIBLE",
                                        summary = "File is not accessible due to system permissions"
                                    )
                                    dao.insertFile(inaccessibleEntity)
                                    stats.filesSkipped++
                                    continue
                                }

                                // Restore original metadata if file was moved
                                val movedCache = movedMappings[file]
                                if (movedCache != null) {
                                    val movedEntity = FileEntity(
                                        uri = file.absolutePath,
                                        displayName = file.name,
                                        mimeType = movedCache.mimeType,
                                        size = file.length(),
                                        lastModified = file.lastModified(),
                                        content = movedCache.content,
                                        location = file.parent ?: "",
                                        isAccessible = true,
                                        indexingStatus = movedCache.indexingStatus,
                                        summary = movedCache.summary,
                                        keywords = movedCache.keywords,
                                        category = movedCache.category,
                                        entities = movedCache.entities,
                                        embedding = movedCache.embedding
                                    )
                                    val fileId = dao.insertFile(movedEntity)
                                    val oldChunks = dao.getChunksForFile(movedCache.id)
                                    val newChunks = oldChunks.map {
                                        it.copy(id = 0, fileId = fileId)
                                    }
                                    dao.insertChunks(newChunks)
                                    continue
                                }

                                // Deterministic Classification and Policy Resolution
                                val contentClass = IndexingPolicyEngine.classifyFile(file.name)
                                val indexingMode = IndexingPolicyEngine.determineIndexingMode(contentClass, file.length(), policyConfig)
                                val mimeType = IndexingPolicyEngine.resolveMimeType(file.name, contentClass)

                                if (indexingMode == IndexingMode.IGNORED) {
                                    stats.filesSkipped++
                                    continue
                                }

                                val nameKeywords = file.name.split(Regex("[._\\-\\s]+")).filter { it.length > 2 }.joinToString(",")

                                if (indexingMode == IndexingMode.METADATA_ONLY) {
                                    // Index for keyword search only — zero chunks / embeddings
                                    val metadataEntity = FileEntity(
                                        uri = file.absolutePath,
                                        displayName = file.name,
                                        mimeType = mimeType,
                                        size = file.length(),
                                        lastModified = file.lastModified(),
                                        content = "",
                                        location = file.parent ?: "",
                                        isAccessible = true,
                                        indexingStatus = "METADATA_ONLY",
                                        summary = "Metadata only: ${file.name}",
                                        keywords = nameKeywords,
                                        category = contentClass.name,
                                        entities = "",
                                        embedding = ""
                                    )
                                    dao.insertFile(metadataEntity)
                                    dao.deleteChunksForFile(metadataEntity.id)
                                    stats.filesMetadataOnly++
                                    continue
                                }

                                // Full / Structured / Code Content Indexing
                                stats.filesEligibleFullContent++
                                val extractedText = TextExtractor.extractTextFromFile(context, file)

                                var summaryVal = ""
                                var keywordsVal = nameKeywords
                                var categoryVal = when (contentClass) {
                                    ContentClass.SPREADSHEET -> "Spreadsheet"
                                    ContentClass.CODE -> "Code"
                                    else -> "Documents"
                                }
                                var entitiesVal = ""
                                var embeddingVal = ""

                                if (isLocalModeEnabled.value) {
                                    summaryVal = "Local indexed document: ${file.name}"
                                } else if (apiKeyVal.isNotBlank() && extractedText.isNotBlank()) {
                                    try {
                                        val metaPrompt = """
                                            Analyze the following document filename and text content. Extract:
                                            1. A 1-sentence concise summary.
                                            2. 5-8 relevant search keywords.
                                            3. A category (choose exactly one: Finance, Education, Identity, Medical, General, Code, Spreadsheet).
                                            4. Key entities (names, document numbers, invoice totals, or registration statuses).
                                            
                                            File: ${file.name}
                                            Content: ${extractedText.take(1500)}
                                            
                                            You MUST return your response ONLY as a valid JSON object matching this exact schema:
                                            {
                                              "summary": "Brief summary text here.",
                                              "keywords": ["keyword1", "keyword2", "keyword3"],
                                              "category": "Education",
                                              "entities": ["entity1", "entity2"]
                                            }
                                            Do not wrap in markdown blocks.
                                        """.trimIndent()

                                        val metaResponse = textModel?.generateContent(metaPrompt)
                                        val metaJsonStr = metaResponse?.text ?: "{}"
                                        val metaJson = JSONObject(metaJsonStr)

                                        summaryVal = metaJson.optString("summary", "")
                                        val kwArray = metaJson.optJSONArray("keywords")
                                        if (kwArray != null) {
                                            val kwList = mutableListOf<String>()
                                            for (i in 0 until kwArray.length()) kwList.add(kwArray.getString(i))
                                            keywordsVal = (nameKeywords.split(",") + kwList).distinct().joinToString(",")
                                        }
                                        categoryVal = metaJson.optString("category", categoryVal)
                                        val entArray = metaJson.optJSONArray("entities")
                                        if (entArray != null) {
                                            val entList = mutableListOf<String>()
                                            for (i in 0 until entArray.length()) entList.add(entArray.getString(i))
                                            entitiesVal = entList.joinToString(",")
                                        }
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }

                                val entity = FileEntity(
                                    uri = file.absolutePath,
                                    displayName = file.name,
                                    mimeType = mimeType,
                                    size = file.length(),
                                    lastModified = file.lastModified(),
                                    content = extractedText.take(100000),
                                    location = file.parent ?: "",
                                    isAccessible = true,
                                    indexingStatus = "INDEXED",
                                    summary = summaryVal,
                                    keywords = keywordsVal,
                                    category = categoryVal,
                                    entities = entitiesVal,
                                    embedding = embeddingVal
                                )
                                val fileId = dao.insertFile(entity)

                                if (extractedText.isNotBlank()) {
                                    val chunks = TextChunker.chunkDocument(
                                        text = extractedText,
                                        filename = file.name,
                                        mimeType = mimeType,
                                        targetSize = 500,
                                        overlap = 50
                                    )
                                    val chunkEntities = chunks.map { chunk ->
                                        var chunkEmbeddingVal = ""
                                        if (isLocalModeEnabled.value) {
                                            val localValues = embeddingModel.getEmbedding(chunk.text)
                                            if (localValues != null && localValues.isNotEmpty()) {
                                                chunkEmbeddingVal = localValues.joinToString(",")
                                                stats.embeddingCount++
                                            }
                                        } else if (apiKeyVal.isNotBlank()) {
                                            val values = getEmbeddingVector(chunk.text, apiKeyVal)
                                            if (values != null && values.isNotEmpty()) {
                                                chunkEmbeddingVal = values.joinToString(",")
                                                stats.embeddingCount++
                                            }
                                        }
                                        ChunkEntity(
                                            fileId = fileId,
                                            chunkIndex = chunk.chunkIndex,
                                            text = chunk.text,
                                            pageNumber = chunk.pageNumber,
                                            startOffset = chunk.startOffset,
                                            endOffset = chunk.endOffset,
                                            charCount = chunk.charCount,
                                            embedding = chunkEmbeddingVal
                                        )
                                    }
                                    dao.insertChunks(chunkEntities)
                                    stats.chunksCreated += chunkEntities.size
                                    stats.storageEstimatedBytes += chunkEntities.sumOf { it.text.length.toLong() * 2 }
                                }

                            } catch (e: Exception) {
                                e.printStackTrace()
                                val failedEntity = FileEntity(
                                    uri = file.absolutePath,
                                    displayName = file.name,
                                    mimeType = null,
                                    size = file.length(),
                                    lastModified = file.lastModified(),
                                    content = "",
                                    location = file.parent ?: "",
                                    isAccessible = true,
                                    indexingStatus = "FAILED",
                                    summary = "Processing failed: ${e.localizedMessage}"
                                )
                                dao.insertFile(failedEntity)
                                stats.filesSkipped++
                            }
                        }

                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }

            stats.indexingTimeMs = scanDuration
            _lastStats.value = stats
            _scanProgress.value = "Indexing complete (${stats.filesEligibleFullContent} full, ${stats.filesMetadataOnly} metadata only in ${scanDuration}ms)"
            _isScanning.value = false
        }
    }

    private suspend fun getEmbeddingVector(text: String, apiKeyVal: String): FloatArray? = withContext(Dispatchers.IO) {
        if (apiKeyVal.isBlank() || text.isBlank()) return@withContext null
        try {
            val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/text-embedding-004:embedContent?key=$apiKeyVal")
            val conn = url.openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json; utf-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.doOutput = true

            val requestBody = JSONObject().apply {
                put("content", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", text)
                        })
                    })
                })
            }

            conn.outputStream.use { os ->
                val input = requestBody.toString().toByteArray(Charsets.UTF_8)
                os.write(input, 0, input.size)
            }

            val responseCode = conn.responseCode
            if (responseCode == java.net.HttpURLConnection.HTTP_OK) {
                conn.inputStream.reader().use { reader ->
                    val responseJson = JSONObject(reader.readText())
                    val embeddingObj = responseJson.getJSONObject("embedding")
                    val valuesArray = embeddingObj.getJSONArray("values")
                    val floatList = FloatArray(valuesArray.length())
                    for (i in 0 until valuesArray.length()) {
                        floatList[i] = valuesArray.getDouble(i).toFloat()
                    }
                    return@withContext floatList
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext null
    }
}
