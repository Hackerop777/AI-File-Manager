package com.nihal.aifilemanager

enum class SuggestionType {
    DUPLICATES_DETECTED,      // e.g. "Your Downloads folder contains 5 duplicate copies"
    VERSION_SPRAWL,           // e.g. "You have 3 versions of the same presentation"
    STALE_FILES,              // e.g. "You haven't opened these 8 project files in 6 months"
    PROJECT_RELATION,         // e.g. "These 3 files appear related to your active Campus OS project"
    STORAGE_OPTIMIZATION      // e.g. "Large unused temporary files can be archived"
}

data class AssistantSuggestion(
    val id: String,
    val type: SuggestionType,
    val title: String,
    val description: String,
    val affectedFiles: List<FileEntity> = emptyList(),
    val suggestedActionPrompt: String? = null,
    val potentialSavingsBytes: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val isDismissed: Boolean = false
)

data class BackgroundAssistanceConfig(
    val isEnabled: Boolean = true,
    val maxSuggestionsToSurface: Int = 5,
    val staleThresholdDays: Int = 180,       // 6 months
    val minStaleSizeMb: Int = 5,             // 5 MB threshold
    val maxScanLatencyMs: Long = 1000L       // 1 second execution cap
)
