package com.nihal.aifilemanager

class ConversationContextTracker(
    private val maxHistoryTurns: Int = 3
) {

    private val turnsHistory = mutableListOf<ConversationTurn>()
    private var activeState = ActiveContextState()

    fun getActiveState(): ActiveContextState = activeState

    /**
     * Records a completed turn and updates active focus entities.
     */
    fun recordTurn(turn: ConversationTurn) {
        turnsHistory.add(turn)
        while (turnsHistory.size > maxHistoryTurns) {
            turnsHistory.removeAt(0)
        }

        val updatedFiles = if (turn.referencedFileNames.isNotEmpty()) {
            turn.referencedFileNames
        } else {
            activeState.lastReferencedFiles
        }

        // Infer active project if mentioned
        val projectMatch = if (turn.userQuery.contains("campus os", ignoreCase = true) || turn.agentAnswer.contains("campus os", ignoreCase = true)) {
            "Campus OS"
        } else {
            activeState.activeProject
        }

        activeState = ActiveContextState(
            lastReferencedFiles = updatedFiles,
            activeProject = projectMatch,
            activeTopic = activeState.activeTopic,
            lastAction = turn.toolUsed,
            recentTurns = turnsHistory.toList()
        )
    }

    /**
     * Resolves pronouns and anaphoric references using recent turn history.
     */
    fun resolveCoreferences(query: String): String {
        val qLower = query.lowercase().trim()
        val lastFile = activeState.lastReferencedFiles.firstOrNull() ?: ""
        val activeProj = activeState.activeProject ?: ""

        if (lastFile.isBlank() && activeProj.isBlank()) {
            return query // Nothing in context to substitute
        }

        var resolved = query

        // 1. "compare it with the older one" / "compare this with older version"
        if (qLower.contains("compare it") || qLower.contains("compare this")) {
            val baseName = lastFile.substringBeforeLast('.')
            resolved = resolved.replace(Regex("\\b(it|this|that)\\b", RegexOption.IGNORE_CASE), lastFile)
            if (qLower.contains("older one") || qLower.contains("older version") || qLower.contains("previous one")) {
                resolved = resolved.replace(Regex("\\b(older one|older version|previous one|earlier version)\\b", RegexOption.IGNORE_CASE), "older $baseName")
            }
            return resolved
        }

        // 2. "summarize it" / "summarize this" / "summarize that document"
        if (qLower.startsWith("summarize ") || qLower.startsWith("analyze ") || qLower.startsWith("read ")) {
            resolved = resolved.replace(Regex("\\b(that file|this file|that document|this document|the document|it|this|that)\\b", RegexOption.IGNORE_CASE), lastFile)
            return resolved
        }

        // 3. "delete it" / "move it to..."
        if (qLower.startsWith("delete ") || qLower.startsWith("remove ") || qLower.startsWith("move ") || qLower.startsWith("copy ") || qLower.startsWith("rename ")) {
            resolved = resolved.replace(Regex("\\b(that file|this file|that document|this document|the document|it|this|that)\\b", RegexOption.IGNORE_CASE), lastFile)
            return resolved
        }

        // 4. Standalone "it" / "that file" substitution if reference exists
        if (qLower.contains(" it ") || qLower.endsWith(" it") || qLower.contains(" that file ") || qLower.contains(" this file ")) {
            resolved = resolved.replace(Regex("\\b(that file|this file|that document|this document)\\b", RegexOption.IGNORE_CASE), lastFile)
            if (lastFile.isNotBlank()) {
                resolved = resolved.replace(Regex("\\bit\\b", RegexOption.IGNORE_CASE), lastFile)
            }
        }

        return resolved
    }

    /**
     * Clears conversational context state.
     */
    fun clear() {
        turnsHistory.clear()
        activeState = ActiveContextState()
    }
}
