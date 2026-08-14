package com.nihal.aifilemanager

enum class UserIntent {
    SEARCH,              // Filename or general lookup
    CONTENT_SEARCH,      // Deep semantic / chunk-level content queries
    METADATA_SEARCH,     // Date, time, size, extension constraints
    COMPARE,             // Document comparison & diffing
    SIMILARITY,          // Finding conceptually similar files
    DUPLICATE_ANALYSIS,  // Exact size and hash duplicate detection
    SUMMARIZATION,       // Key takeaway extraction and document summary
    TABLE_ANALYSIS,      // Tabular CSV/TSV extraction and column stats
    FILE_ANALYSIS,       // Word count, reading time, keyword profiling
    FILE_OPERATION,      // Single rename, move, copy, delete
    MULTI_STEP_TASK,     // Multi-action chained workflows (e.g. audit duplicates then delete)
    UNKNOWN              // Low confidence / ambiguous / chit-chat
}

data class PlanStep(
    val stepIndex: Int,
    val toolName: String,
    val arguments: Map<String, String>,
    val description: String
)

data class QueryPlan(
    val query: String,
    val intent: UserIntent,
    val confidence: Float,
    val entities: List<String> = emptyList(),
    val targetFileNames: List<String> = emptyList(),
    val requiredTools: List<String> = emptyList(),
    val temporalConstraints: TemporalIntentInfo? = null,
    val fileTypeConstraints: Set<String> = emptySet(),
    val plannedSteps: List<PlanStep> = emptyList(),
    val requiresClarification: Boolean = false,
    val suggestedClarification: String? = null
)
