package com.nihal.aifilemanager

data class ConversationTurn(
    val userQuery: String,
    val agentAnswer: String,
    val referencedFileIds: List<Long> = emptyList(),
    val referencedFileNames: List<String> = emptyList(),
    val toolUsed: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class ActiveContextState(
    val lastReferencedFiles: List<String> = emptyList(), // e.g. ["campus_os_v2.pdf"]
    val activeProject: String? = null,                   // e.g. "Campus OS"
    val activeTopic: String? = null,                     // e.g. "Presentation"
    val lastAction: String? = null,                      // e.g. "search_files"
    val recentTurns: List<ConversationTurn> = emptyList()// Up to 3 turns
)

data class ContextBudgetConfig(
    val maxTotalChars: Int = 4000,
    val maxTaskContextChars: Int = 500,
    val maxRecentTurnsChars: Int = 1000,
    val maxMemoryChars: Int = 500,
    val maxEvidenceChars: Int = 1500
)

data class AssembledAgentContext(
    val resolvedQuery: String,
    val activeTaskContext: String,
    val recentTurnsSummary: String,
    val relevantMemoryContext: String,
    val totalCharsUsed: Int
)
