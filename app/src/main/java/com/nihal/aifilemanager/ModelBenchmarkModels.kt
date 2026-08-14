package com.nihal.aifilemanager

data class BenchmarkTask(
    val taskId: String,
    val category: String, // "TOOL_SELECTION", "QUERY_PLANNING", "MULTI_STEP", "INSTRUCTION_FOLLOWING", "GROUNDING"
    val prompt: String,
    val expectedToolName: String? = null,
    val expectedIntent: UserIntent? = null,
    val mustContainEntities: List<String> = emptyList(),
    val forbiddenHallucinations: List<String> = emptyList(),
    val requiresValidJson: Boolean = false
)

data class TaskEvaluationOutput(
    val taskId: String,
    val success: Boolean,
    val toolMatch: Boolean,
    val planMatch: Boolean,
    val validJson: Boolean,
    val hallucinated: Boolean,
    val latencyMs: Long,
    val responseText: String
)

data class ModelEvaluationResult(
    val modelName: String,
    val modelSizeBytes: Long,
    val ramFootprintMb: Float,
    val totalTasks: Int,
    val passedTasks: Int,
    val toolSelectionAccuracy: Float,      // 0.0 - 1.0
    val queryPlanningAccuracy: Float,      // 0.0 - 1.0
    val instructionFollowingAccuracy: Float,// 0.0 - 1.0
    val hallucinationRate: Float,          // 0.0 - 1.0 (lower is better)
    val averageLatencyMs: Long,
    val intelligenceScore: Float,          // Combined capability index
    val resourceEfficiencyRatio: Float    // Intelligence / (RAM * Latency normalized)
)

data class BenchmarkComparisonReport(
    val evaluatedModels: List<ModelEvaluationResult>,
    val recommendedModel: String,
    val rationale: String,
    val timestamp: Long = System.currentTimeMillis()
)
