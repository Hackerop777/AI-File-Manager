package com.nihal.aifilemanager

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class FeatureScores(
    val filenameOverlap: Float,
    val semanticSimilarity: Float,
    val keywordDensity: Float,
    val recencyScore: Float
)

data class CandidateDebugInfo(
    val fileId: Long,
    val displayName: String,
    val keywordRank: Int?,
    val keywordScore: Float,
    val semanticRank: Int?,
    val semanticScore: Float,
    val rrfScore: Float,
    val rrfRank: Int,
    val rerankScore: Float,
    val features: FeatureScores,
    val finalRank: Int
)

data class RetrievalTrace(
    val query: String,
    val normalizedTokens: List<String>,
    val keywordLatencyMs: Long,
    val semanticLatencyMs: Long,
    val rrfLatencyMs: Long,
    val rerankLatencyMs: Long,
    val totalRetrievalLatencyMs: Long,
    val candidates: List<CandidateDebugInfo>,
    val totalPoolCount: Int
)

data class AgentStepTrace(
    val stepNumber: Int,
    val decision: String,
    val toolName: String,
    val toolArguments: Map<String, Any>,
    val toolSuccess: Boolean,
    val toolLatencyMs: Long,
    val observationSummary: String
)

data class PipelineExecutionTrace(
    val traceId: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val userQuery: String,
    val isLocalMode: Boolean,
    val retrievalTrace: RetrievalTrace?,
    val agentSteps: List<AgentStepTrace>,
    val lfmInferenceTimeMs: Long,
    val totalPipelineLatencyMs: Long,
    val finalAnswerSnippet: String,
    val referencedFileIds: List<Long>,
    val success: Boolean
)

data class PipelineBenchmarkStats(
    val totalQueries: Int,
    val avgRetrievalLatencyMs: Double,
    val avgAgentLatencyMs: Double,
    val toolSuccessRate: Double,
    val agentSuccessRate: Double
)

object PipelineTelemetryHub {
    private const val MAX_TRACE_HISTORY = 50
    private val traceHistory = mutableListOf<PipelineExecutionTrace>()

    private val _latestTrace = MutableStateFlow<PipelineExecutionTrace?>(null)
    val latestTrace: StateFlow<PipelineExecutionTrace?> = _latestTrace.asStateFlow()

    private val _allTraces = MutableStateFlow<List<PipelineExecutionTrace>>(emptyList())
    val allTraces: StateFlow<List<PipelineExecutionTrace>> = _allTraces.asStateFlow()

    @Synchronized
    fun recordTrace(trace: PipelineExecutionTrace) {
        if (traceHistory.size >= MAX_TRACE_HISTORY) {
            traceHistory.removeAt(0)
        }
        traceHistory.add(trace)
        _latestTrace.value = trace
        _allTraces.value = traceHistory.toList()
    }

    @Synchronized
    fun clearTraces() {
        traceHistory.clear()
        _latestTrace.value = null
        _allTraces.value = emptyList()
    }

    @Synchronized
    fun getBenchmarkStats(): PipelineBenchmarkStats {
        if (traceHistory.isEmpty()) {
            return PipelineBenchmarkStats(0, 0.0, 0.0, 0.0, 0.0)
        }

        val total = traceHistory.size
        val retrievalTraces = traceHistory.mapNotNull { it.retrievalTrace }
        val avgRetrieval = if (retrievalTraces.isNotEmpty()) {
            retrievalTraces.map { it.totalRetrievalLatencyMs }.average()
        } else 0.0

        val avgAgent = traceHistory.map { it.totalPipelineLatencyMs }.average()

        val allSteps = traceHistory.flatMap { it.agentSteps }
        val toolSuccessRate = if (allSteps.isNotEmpty()) {
            allSteps.count { it.toolSuccess }.toDouble() / allSteps.size
        } else 1.0

        val agentSuccessRate = traceHistory.count { it.success }.toDouble() / total

        return PipelineBenchmarkStats(
            totalQueries = total,
            avgRetrievalLatencyMs = avgRetrieval,
            avgAgentLatencyMs = avgAgent,
            toolSuccessRate = toolSuccessRate,
            agentSuccessRate = agentSuccessRate
        )
    }

    /**
     * Answers: "Why did Chief of Staff select this file?"
     * Generates a deterministic mathematical evidence report for a chosen file or the top candidate.
     */
    fun generateEvidenceReport(trace: PipelineExecutionTrace, targetFileId: Long? = null): String {
        val rTrace = trace.retrievalTrace
        if (rTrace == null || rTrace.candidates.isEmpty()) {
            return "No retrieval candidates were captured for query '${trace.userQuery}'."
        }

        val target = if (targetFileId != null) {
            rTrace.candidates.find { it.fileId == targetFileId }
        } else {
            rTrace.candidates.firstOrNull()
        } ?: return "Candidate file ID $targetFileId not found in candidate pool."

        val sb = StringBuilder()
        sb.append("=== CHIEF OF STAFF DECISION EVIDENCE REPORT ===\n")
        sb.append("Query: \"${trace.userQuery}\"\n")
        sb.append("Normalized Tokens: [${rTrace.normalizedTokens.joinToString(", ")}]\n")
        sb.append("Target File: ${target.displayName} (ID: ${target.fileId})\n")
        sb.append("Final Selected Rank: #${target.finalRank} (of ${rTrace.totalPoolCount} candidates)\n\n")

        sb.append("--- 1. FIRST-STAGE RETRIEVAL SIGNALS ---\n")
        sb.append("• Keyword Search Rank: ${target.keywordRank?.let { "#$it" } ?: "Not ranked"} (Score: ${String.format("%.1f", target.keywordScore)})\n")
        sb.append("• Semantic Vector Rank: ${target.semanticRank?.let { "#$it" } ?: "Not ranked"} (Cosine Sim: ${String.format("%.3f", target.semanticScore)})\n")
        sb.append("• RRF Fusion Score: ${String.format("%.4f", target.rrfScore)} (RRF Rank: #${target.rrfRank})\n\n")

        sb.append("--- 2. SECOND-STAGE ML RERANKER WEIGHT BREAKDOWN ---\n")
        sb.append("• Total Combined Reranker Score: ${String.format("%.3f", target.rerankScore)}\n")
        sb.append("  - Filename Token Overlap (Weight 40%): ${String.format("%.1f%%", target.features.filenameOverlap * 100)} (Contribution: +${String.format("%.3f", target.features.filenameOverlap * 0.40f)})\n")
        sb.append("  - Semantic Chunk Match   (Weight 35%): ${String.format("%.1f%%", target.features.semanticSimilarity * 100)} (Contribution: +${String.format("%.3f", target.features.semanticSimilarity * 0.35f)})\n")
        sb.append("  - Keyword Density Match  (Weight 15%): ${String.format("%.1f%%", target.features.keywordDensity * 100)} (Contribution: +${String.format("%.3f", target.features.keywordDensity * 0.15f)})\n")
        sb.append("  - Recency Age Decay      (Weight 10%): ${String.format("%.1f%%", target.features.recencyScore * 100)} (Contribution: +${String.format("%.3f", target.features.recencyScore * 0.10f)})\n\n")

        sb.append("--- 3. LATENCY WATERFALL ---\n")
        sb.append("• Keyword Index Scan:  ${rTrace.keywordLatencyMs} ms\n")
        sb.append("• Semantic Dot Product: ${rTrace.semanticLatencyMs} ms\n")
        sb.append("• RRF Fusion Blend:    ${rTrace.rrfLatencyMs} ms\n")
        sb.append("• ML Feature Rerank:   ${rTrace.rerankLatencyMs} ms\n")
        sb.append("• Total Retrieval:     ${rTrace.totalRetrievalLatencyMs} ms\n")
        sb.append("• LFM Agent Inference: ${trace.lfmInferenceTimeMs} ms\n")
        sb.append("• Total Pipeline:      ${trace.totalPipelineLatencyMs} ms\n")
        sb.append("===============================================")

        return sb.toString()
    }
}
