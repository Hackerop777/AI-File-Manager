package com.nihal.aifilemanager

enum class FailureStrategy {
    RETRY,             // Retry once if transient error
    CHANGE_STRATEGY,   // Fall back to alternative tool or broader query
    ASK_USER,          // Ambiguous candidates or missing parameter requires user input
    TERMINATE          // Abort execution safely without side effects
}

data class StepDefinition(
    val stepId: Int,
    val toolName: String,
    val description: String,
    val arguments: Map<String, String> = emptyMap(),
    val dependsOnStepId: Int? = null,
    val argumentMapping: Map<String, String> = emptyMap(), // e.g. "uri" -> "output.candidates[0].uri"
    val isDestructive: Boolean = false,
    val safetyCheckRequired: Boolean = false
)

data class MultiStepPlan(
    val goal: String,
    val steps: List<StepDefinition>,
    val maxExecutionTimeMs: Long = 10000L, // 10s max
    val maxResultSizeBytes: Int = 10000,    // 10 KB max observation size
    val maxContextChars: Int = 4000         // Bounded LFM context
)

data class StepExecutionOutput(
    val stepId: Int,
    val toolName: String,
    val success: Boolean,
    val outputData: Map<String, Any> = emptyMap(),
    val observation: String,
    val executionTimeMs: Long,
    val failureStrategy: FailureStrategy = FailureStrategy.TERMINATE
)

data class MultiStepExecutionResult(
    val goal: String,
    val success: Boolean,
    val stepOutputs: List<StepExecutionOutput>,
    val finalSynthesis: String,
    val totalExecutionTimeMs: Long,
    val failureReason: String? = null
)
