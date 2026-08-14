package com.nihal.aifilemanager

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt
import kotlin.system.measureTimeMillis

class LocalRetrievalEngine(
    private val dao: FileDao,
    private val embeddingModel: EmbeddingModel,
    private val isLocalModeEnabled: StateFlow<Boolean>,
    private val apiKey: StateFlow<String>,
    private val reranker: Reranker? = null
) : RetrievalEngine {

    override fun search(query: String): Flow<List<FileEntity>> = flow {
        emit(searchSync(query))
    }

    override suspend fun searchSync(query: String): List<FileEntity> {
        val (results, _) = searchWithTrace(query)
        return results
    }

    suspend fun searchWithTrace(query: String): Pair<List<FileEntity>, RetrievalTrace> = withContext(Dispatchers.IO) {
        if (query.isBlank()) {
            val emptyTrace = RetrievalTrace(query, emptyList(), 0, 0, 0, 0, 0, emptyList(), 0)
            return@withContext Pair(emptyList(), emptyTrace)
        }

        val totalStart = System.currentTimeMillis()
        try {
            val allFiles = dao.getAllFilesSync()
            if (allFiles.isEmpty()) {
                val emptyTrace = RetrievalTrace(query, emptyList(), 0, 0, 0, 0, 0, emptyList(), 0)
                return@withContext Pair(emptyList(), emptyTrace)
            }

            // 1. Metadata constraints & Temporal Intent
            val constraints = parseQueryMetadataConstraints(query)

            // 2. Keyword Search (with Typo-Tolerant Candidate Expansion)
            var rankedListA: List<Pair<FileEntity, Float>> = emptyList()
            val keywordTime = measureTimeMillis {
                rankedListA = performKeywordSearchScored(query, allFiles)
            }

            // 3. Semantic Search with timing and score tracking
            var rankedListB: List<Pair<FileEntity, Float>> = emptyList()
            val semanticTime = measureTimeMillis {
                rankedListB = performSemanticSearchScored(query)
            }

            // 4. Reciprocal Rank Fusion (RRF)
            val rrfCandidatesA = rankedListA.map { it.first }
            val rrfCandidatesB = rankedListB.map { it.first }
            var fusedResults: List<Pair<FileEntity, Float>> = emptyList()
            val rrfTime = measureTimeMillis {
                fusedResults = RrfFusion.fuse(rrfCandidatesA, rrfCandidatesB)
            }

            var finalCandidates = fusedResults.map { it.first }
            if (finalCandidates.isEmpty()) {
                finalCandidates = rrfCandidatesA.ifEmpty { rrfCandidatesB }
            }

            // Apply metadata & temporal constraints
            finalCandidates = finalCandidates.filter { file ->
                var keep = true
                if (constraints.allowedExtensions.isNotEmpty()) {
                    val ext = file.uri.substringAfterLast('.', "").lowercase()
                    if (!constraints.allowedExtensions.contains(ext)) keep = false
                }
                if (constraints.minModifiedTime > 0L) {
                    if (file.lastModified < constraints.minModifiedTime) keep = false
                }
                if (constraints.maxModifiedTime < Long.MAX_VALUE) {
                    if (file.lastModified > constraints.maxModifiedTime) keep = false
                }
                if (constraints.requiredFolderKeyword.isNotEmpty()) {
                    if (!file.location.contains(constraints.requiredFolderKeyword, ignoreCase = true)) keep = false
                }
                keep
            }

            // 5. ML / Heuristic Reranker (Second-stage, optional)
            val keywordRankMap = rankedListA.mapIndexed { idx, p -> p.first.id to (idx + 1 to p.second) }.toMap()
            val semanticRankMap = rankedListB.mapIndexed { idx, p -> p.first.id to (idx + 1 to p.second) }.toMap()
            val rrfRankMap = fusedResults.mapIndexed { idx, p -> p.first.id to (idx + 1 to p.second) }.toMap()

            var rerankedCandidates: List<FileEntity> = finalCandidates
            val candidateDebugInfos = mutableListOf<CandidateDebugInfo>()

            val rerankTime = measureTimeMillis {
                if (reranker is FeatureScoringReranker && finalCandidates.isNotEmpty()) {
                    val scoredDetails = reranker.rerankWithDetails(query, finalCandidates)
                    rerankedCandidates = scoredDetails.map { it.first }
                    scoredDetails.forEachIndexed { finalIdx, (file, details) ->
                        val kwInfo = keywordRankMap[file.id]
                        val semInfo = semanticRankMap[file.id]
                        val rrfInfo = rrfRankMap[file.id]

                        candidateDebugInfos.add(
                            CandidateDebugInfo(
                                fileId = file.id,
                                displayName = file.displayName,
                                keywordRank = kwInfo?.first,
                                keywordScore = kwInfo?.second ?: 0f,
                                semanticRank = semInfo?.first,
                                semanticScore = semInfo?.second ?: 0f,
                                rrfScore = rrfInfo?.second ?: 0f,
                                rrfRank = rrfInfo?.first ?: (finalIdx + 1),
                                rerankScore = details.totalScore,
                                features = details.features,
                                finalRank = finalIdx + 1
                            )
                        )
                    }
                } else if (reranker != null && finalCandidates.isNotEmpty()) {
                    rerankedCandidates = reranker.rerank(query, finalCandidates)
                    rerankedCandidates.forEachIndexed { finalIdx, file ->
                        val kwInfo = keywordRankMap[file.id]
                        val semInfo = semanticRankMap[file.id]
                        val rrfInfo = rrfRankMap[file.id]
                        candidateDebugInfos.add(
                            CandidateDebugInfo(
                                fileId = file.id,
                                displayName = file.displayName,
                                keywordRank = kwInfo?.first,
                                keywordScore = kwInfo?.second ?: 0f,
                                semanticRank = semInfo?.first,
                                semanticScore = semInfo?.second ?: 0f,
                                rrfScore = rrfInfo?.second ?: 0f,
                                rrfRank = rrfInfo?.first ?: (finalIdx + 1),
                                rerankScore = 0f,
                                features = FeatureScores(0f, 0f, 0f, 0f),
                                finalRank = finalIdx + 1
                            )
                        )
                    }
                } else {
                    finalCandidates.forEachIndexed { finalIdx, file ->
                        val kwInfo = keywordRankMap[file.id]
                        val semInfo = semanticRankMap[file.id]
                        val rrfInfo = rrfRankMap[file.id]
                        candidateDebugInfos.add(
                            CandidateDebugInfo(
                                fileId = file.id,
                                displayName = file.displayName,
                                keywordRank = kwInfo?.first,
                                keywordScore = kwInfo?.second ?: 0f,
                                semanticRank = semInfo?.first,
                                semanticScore = semInfo?.second ?: 0f,
                                rrfScore = rrfInfo?.second ?: 0f,
                                rrfRank = rrfInfo?.first ?: (finalIdx + 1),
                                rerankScore = 0f,
                                features = FeatureScores(0f, 0f, 0f, 0f),
                                finalRank = finalIdx + 1
                            )
                        )
                    }
                }
            }

            val totalLatency = System.currentTimeMillis() - totalStart

            val trace = RetrievalTrace(
                query = query,
                normalizedTokens = FuzzyQueryExpander.expand(query).allSearchTokens.toList(),
                keywordLatencyMs = keywordTime,
                semanticLatencyMs = semanticTime,
                rrfLatencyMs = rrfTime,
                rerankLatencyMs = rerankTime,
                totalRetrievalLatencyMs = totalLatency,
                candidates = candidateDebugInfos,
                totalPoolCount = finalCandidates.size
            )

            logDebug("RetrievalEngine", "Query: '$query' (Latency: ${totalLatency}ms, Candidates: ${candidateDebugInfos.size})")

            val topResults = rerankedCandidates.take(10)
            return@withContext Pair(topResults, trace)

        } catch (e: Exception) {
            e.printStackTrace()
            val totalLatency = System.currentTimeMillis() - totalStart
            val errorTrace = RetrievalTrace(query, emptyList(), 0, 0, 0, 0, totalLatency, emptyList(), 0)
            return@withContext Pair(emptyList(), errorTrace)
        }
    }

    private fun logDebug(tag: String, msg: String) {
        try {
            Log.d(tag, msg)
        } catch (e: RuntimeException) {
            println("[$tag] $msg")
        }
    }

    private fun performKeywordSearchScored(query: String, allFiles: List<FileEntity>): List<Pair<FileEntity, Float>> {
        val expanded = FuzzyQueryExpander.expand(query)
        val exactTokens = expanded.originalTokens
        val expansionTokens = expanded.expandedTokens

        if (exactTokens.isEmpty() && expansionTokens.isEmpty()) return emptyList()

        val scored = allFiles.map { file ->
            var score = 0f
            // 1. Exact token matching (Full Weight)
            for (token in exactTokens) {
                if (file.displayName.lowercase().contains(token)) score += 10f
                if (file.location.lowercase().contains(token)) score += 3f
                if (file.keywords.lowercase().contains(token)) score += 4f
                if (file.summary.lowercase().contains(token)) score += 2f
                if (file.content.lowercase().contains(token)) score += 1f
            }
            // 2. Fuzzy/Typo Expansion matching (Calibrated Candidate Expansion)
            for (token in expansionTokens) {
                if (file.displayName.lowercase().contains(token)) score += 7f
                if (file.location.lowercase().contains(token)) score += 2f
                if (file.keywords.lowercase().contains(token)) score += 3f
                if (file.summary.lowercase().contains(token)) score += 1.5f
                if (file.content.lowercase().contains(token)) score += 0.8f
            }
            Pair(file, score)
        }.filter { it.second > 0f }
         .sortedByDescending { it.second }

        return scored
    }

    private suspend fun performSemanticSearchScored(query: String): List<Pair<FileEntity, Float>> {
        val expanded = FuzzyQueryExpander.expand(query)
        val queryVector = EmbeddingCache.getOrComputeQueryVector(query) { q ->
            if (isLocalModeEnabled.value) {
                embeddingModel.getEmbedding(q)
            } else {
                runBlocking(Dispatchers.IO) { getEmbeddingVector(q, apiKey.value) }
            }
        }

        if (queryVector == null || queryVector.isEmpty()) return emptyList()

        val allChunks = dao.getAllChunksSync()
        if (allChunks.isEmpty()) return emptyList()

        val fileScores = mutableMapOf<Long, Float>()

        for (chunk in allChunks) {
            val chunkVector = EmbeddingCache.getOrParseChunkVector(chunk.id, chunk.embedding)
            if (chunkVector != null) {
                val similarity = computeDotProduct(queryVector, chunkVector)
                if (similarity > 0.35f) {
                    val currentMax = fileScores.getOrDefault(chunk.fileId, 0f)
                    if (similarity > currentMax) {
                        fileScores[chunk.fileId] = similarity
                    }
                }
            }
        }

        if (fileScores.isEmpty()) return emptyList()

        val allFiles = dao.getAllFilesSync().associateBy { it.id }
        val sortedFiles = fileScores.entries
            .mapNotNull { entry -> allFiles[entry.key]?.let { Pair(it, entry.value) } }
            .sortedByDescending { it.second }

        return sortedFiles
    }

    private fun parseQueryMetadataConstraints(query: String): QueryConstraints {
        val q = query.lowercase()
        val allowedExtensions = mutableSetOf<String>()
        var requiredFolderKeyword = ""

        // Explicit file format filters
        if (q.contains("pdf")) {
            allowedExtensions.add("pdf")
        }
        if (q.contains("spreadsheet") || q.contains("excel") || q.contains("sheet") || q.contains("xlsx") || q.contains("xls") || q.contains("csv")) {
            allowedExtensions.addAll(listOf("xls", "xlsx", "csv"))
        }
        if (q.contains("powerpoint") || q.contains("presentation") || q.contains("slides") || q.contains("pptx") || q.contains("ppt")) {
            allowedExtensions.addAll(listOf("ppt", "pptx"))
        }
        if (q.contains("word doc") || q.contains(".docx") || q.contains(".doc") || q.contains("ms word")) {
            allowedExtensions.addAll(listOf("doc", "docx"))
        }
        if (q.contains(".txt") || q.contains("txt file") || q.contains("plain text")) {
            allowedExtensions.add("txt")
        }

        // Folder filters (explicit keyword mentions)
        if (q.contains("in downloads") || q.contains("from downloads")) {
            requiredFolderKeyword = "Download"
        } else if (q.contains("in documents") || q.contains("from documents")) {
            requiredFolderKeyword = "Document"
        }

        // Conditional Temporal Intent
        val temporalIntent = TemporalIntentDetector.analyze(query)

        return QueryConstraints(
            allowedExtensions = allowedExtensions,
            minModifiedTime = temporalIntent.minTimestamp,
            maxModifiedTime = temporalIntent.maxTimestamp,
            requiredFolderKeyword = requiredFolderKeyword
        )
    }

    data class QueryConstraints(
        val allowedExtensions: Set<String> = emptySet(),
        val minModifiedTime: Long = 0L,
        val maxModifiedTime: Long = Long.MAX_VALUE,
        val requiredFolderKeyword: String = ""
    )

    private fun computeDotProduct(v1: FloatArray, v2: FloatArray): Float {
        var dot = 0f
        var n1 = 0f
        var n2 = 0f
        val len = minOf(v1.size, v2.size)
        for (i in 0 until len) {
            dot += v1[i] * v2[i]
            n1 += v1[i] * v1[i]
            n2 += v2[i] * v2[i]
        }
        val denom = sqrt(n1.toDouble()) * sqrt(n2.toDouble())
        return if (denom > 0.0) (dot / denom).toFloat() else 0f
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
