package com.nihal.aifilemanager

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * FeatureScoringReranker
 * 
 * NOTE: This is a deterministic FEATURE-BASED / HEURISTIC RERANKER with calibrated baseline weights:
 * - Filename Token Overlap (Typo-Tolerant): 40%
 * - Semantic Chunk Match: 35%
 * - Keyword Density Match: 15%
 * - Conditional Recency/Temporal Intent: 10%
 *
 * It serves as a fast, zero-dependency second-stage scoring baseline on mobile hardware.
 */
class FeatureScoringReranker(
    private val dao: FileDao,
    private val embeddingModel: EmbeddingModel? = null
) : Reranker {

    data class ScoredDetails(
        val totalScore: Float,
        val features: FeatureScores
    )

    suspend fun scoreCandidate(query: String, file: FileEntity, queryVector: FloatArray?): ScoredDetails {
        val expandedQuery = FuzzyQueryExpander.expand(query)
        val qTokens = expandedQuery.allSearchTokens.filter { it.length > 2 }
        if (qTokens.isEmpty()) {
            return ScoredDetails(0f, FeatureScores(0f, 0f, 0f, 0f))
        }
        val now = System.currentTimeMillis()

        // Feature 1: Filename Token Overlap (with typo-tolerant expanded tokens)
        val nameTokens = file.displayName.lowercase().split(Regex("[\\s_\\-\\.]+"))
        val overlapCount = qTokens.count { token -> nameTokens.any { it.contains(token) } }
        val filenameOverlap = if (qTokens.isNotEmpty()) overlapCount.toFloat() / qTokens.size else 0f

        // Feature 2: Conditional Recency Decay (Only applied when query contains explicit temporal intent)
        val temporalIntent = TemporalIntentDetector.analyze(query, now)
        val ageDays = max(0f, (now - file.lastModified).toFloat() / (24 * 3600 * 1000f))
        val recencyScore = when {
            !temporalIntent.hasTemporalIntent -> 1.0f // Neutral when no temporal constraint
            temporalIntent.preferOldest -> min(1.0f, ageDays / 30f)
            else -> 1f / (1f + ln(1f + ageDays / 30f))
        }

        // Feature 3: Keyword Density Match
        val kwList = file.keywords.lowercase().split(",")
        val kwMatchCount = qTokens.count { token -> kwList.any { it.contains(token) } }
        val keywordDensity = if (kwList.isNotEmpty() && kwList[0].isNotBlank()) {
            kwMatchCount.toFloat() / kwList.size
        } else 0f

        // Feature 4: Semantic Chunk Match
        var maxChunkSimilarity = 0f
        if (queryVector != null && queryVector.isNotEmpty()) {
            val chunks = dao.getChunksForFile(file.id)
            for (chunk in chunks) {
                val chunkVec = parseEmbedding(chunk.embedding)
                if (chunkVec != null) {
                    val sim = computeDotProduct(queryVector, chunkVec)
                    if (sim > maxChunkSimilarity) {
                        maxChunkSimilarity = sim
                    }
                }
            }
        }

        // Weighted combination:
        // Filename Overlap: 40%
        // Semantic Chunk Match: 35%
        // Keyword Density: 15%
        // Recency Score: 10%
        val totalScore = (0.40f * filenameOverlap) + 
                         (0.35f * maxChunkSimilarity) + 
                         (0.15f * keywordDensity) + 
                         (0.10f * recencyScore)

        return ScoredDetails(
            totalScore = totalScore,
            features = FeatureScores(
                filenameOverlap = filenameOverlap,
                semanticSimilarity = maxChunkSimilarity,
                keywordDensity = keywordDensity,
                recencyScore = recencyScore
            )
        )
    }

    suspend fun rerankWithDetails(query: String, candidates: List<FileEntity>): List<Pair<FileEntity, ScoredDetails>> {
        if (candidates.isEmpty()) return emptyList()
        val queryVector = embeddingModel?.getEmbedding(query)
        return candidates.map { file ->
            Pair(file, scoreCandidate(query, file, queryVector))
        }.sortedByDescending { it.second.totalScore }
    }

    override suspend fun rerank(query: String, candidates: List<FileEntity>): List<FileEntity> {
        return rerankWithDetails(query, candidates).map { it.first }
    }

    private fun parseEmbedding(embeddingStr: String): FloatArray? {
        if (embeddingStr.isBlank()) return null
        return try {
            embeddingStr.split(",").map { it.toFloat() }.toFloatArray()
        } catch (e: Exception) {
            null
        }
    }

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
}
