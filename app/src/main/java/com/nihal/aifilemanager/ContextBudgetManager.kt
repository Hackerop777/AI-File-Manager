package com.nihal.aifilemanager

class ContextBudgetManager(
    private val config: ContextBudgetConfig = ContextBudgetConfig()
) {

    /**
     * Assembles a strictly bounded and prioritized context block for the agent prompt.
     * Priority: Task Focus > Recent Turns > Relevant Memory > General History.
     */
    fun assembleContext(
        resolvedQuery: String,
        activeState: ActiveContextState,
        relevantMemories: List<MemoryEntity> = emptyList(),
        evidenceChunks: List<String> = emptyList()
    ): AssembledAgentContext {
        val taskBuilder = StringBuilder()
        if (activeState.lastReferencedFiles.isNotEmpty() || activeState.activeProject != null) {
            taskBuilder.append("Active Focus Context:\n")
            if (activeState.activeProject != null) {
                taskBuilder.append("- Active Project: ").append(activeState.activeProject).append("\n")
            }
            if (activeState.lastReferencedFiles.isNotEmpty()) {
                taskBuilder.append("- Current Active Files: ").append(activeState.lastReferencedFiles.joinToString(", ")).append("\n")
            }
        }
        val taskContext = taskBuilder.toString().take(config.maxTaskContextChars)

        // 2. Recent Turns (Sliding window of up to 3 turns)
        val turnsBuilder = StringBuilder()
        if (activeState.recentTurns.isNotEmpty()) {
            turnsBuilder.append("Recent Conversation Context:\n")
            for (turn in activeState.recentTurns) {
                turnsBuilder.append("User: \"").append(turn.userQuery).append("\"\n")
                turnsBuilder.append("Chief: \"").append(turn.agentAnswer.take(150)).append("\"\n")
            }
        }
        val turnsContext = turnsBuilder.toString().take(config.maxRecentTurnsChars)

        // 3. Relevant Persistent Memory
        val memoryBuilder = StringBuilder()
        if (relevantMemories.isNotEmpty()) {
            memoryBuilder.append("Relevant Stored Memories:\n")
            for (m in relevantMemories) {
                memoryBuilder.append("- [").append(m.category).append("] ").append(m.memoryKey).append(": ").append(m.content).append("\n")
            }
        }
        val memoryContext = memoryBuilder.toString().take(config.maxMemoryChars)

        val totalUsed = taskContext.length + turnsContext.length + memoryContext.length

        return AssembledAgentContext(
            resolvedQuery = resolvedQuery,
            activeTaskContext = taskContext,
            recentTurnsSummary = turnsContext,
            relevantMemoryContext = memoryContext,
            totalCharsUsed = totalUsed
        )
    }

    /**
     * Formats the assembled context for direct injection into the system prompt.
     */
    fun formatPrompt(assembled: AssembledAgentContext): String {
        val sb = StringBuilder()
        if (assembled.activeTaskContext.isNotBlank()) {
            sb.append(assembled.activeTaskContext).append("\n")
        }
        if (assembled.recentTurnsSummary.isNotBlank()) {
            sb.append(assembled.recentTurnsSummary).append("\n")
        }
        if (assembled.relevantMemoryContext.isNotBlank()) {
            sb.append(assembled.relevantMemoryContext).append("\n")
        }
        return sb.toString()
    }
}
