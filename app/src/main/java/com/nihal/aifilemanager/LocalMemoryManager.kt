package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow

class LocalMemoryManager(
    private val memoryDao: MemoryDao
) {

    /**
     * Evaluates a candidate memory against importance heuristics and stores it if eligible.
     */
    suspend fun remember(
        category: MemoryCategory,
        key: String,
        content: String,
        importanceScore: Float = evaluateImportance(content),
        source: String = "user_explicit"
    ): Boolean {
        if (importanceScore < 0.4f || content.isBlank() || key.isBlank()) {
            return false // Reject low-importance or empty candidate
        }

        val existing = memoryDao.getMemoryByKey(key)
        val memoryToSave = if (existing != null) {
            existing.copy(
                content = content,
                importanceScore = maxOf(existing.importanceScore, importanceScore),
                lastAccessed = System.currentTimeMillis(),
                accessCount = existing.accessCount + 1
            )
        } else {
            MemoryEntity(
                category = category.name,
                memoryKey = key,
                content = content.trim(),
                importanceScore = importanceScore,
                source = source,
                timestamp = System.currentTimeMillis(),
                lastAccessed = System.currentTimeMillis(),
                accessCount = 1
            )
        }

        memoryDao.insertMemory(memoryToSave)
        return true
    }

    /**
     * Retrieves only the most relevant memories for a user query.
     */
    suspend fun retrieveRelevantMemories(query: String, topK: Int = 3): List<MemoryEntity> {
        val qTokens = query.lowercase().split(Regex("[\\s_\\-\\.,;?!\"'()]+")).filter { it.length >= 3 }
        val allMemories = memoryDao.getAllMemoriesSync()

        if (allMemories.isEmpty()) return emptyList()

        val scored = allMemories.map { memory ->
            val keyLower = memory.memoryKey.lowercase()
            val contentLower = memory.content.lowercase()
            val catLower = memory.category.lowercase()

            var matchScore = 0.0f
            for (token in qTokens) {
                if (keyLower.contains(token)) matchScore += 0.4f
                if (contentLower.contains(token)) matchScore += 0.3f
                if (catLower.contains(token)) matchScore += 0.2f
            }

            // Blend with stored importance score
            val finalScore = matchScore + (memory.importanceScore * 0.5f)
            Pair(memory, finalScore)
        }

        val topMemories = scored.filter { it.second > 0.4f }
            .sortedByDescending { it.second }
            .take(topK)
            .map { it.first }

        // Update last accessed for retrieved memories
        for (m in topMemories) {
            memoryDao.updateMemory(m.copy(lastAccessed = System.currentTimeMillis(), accessCount = m.accessCount + 1))
        }

        return topMemories
    }

    /**
     * Formats retrieved memories for bounded injection into the system prompt.
     */
    fun formatPromptContext(memories: List<MemoryEntity>): String {
        if (memories.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("Relevant Local Context:\n")
        for (m in memories) {
            sb.append("- [${m.category}] ${m.memoryKey}: ${m.content}\n")
        }
        return sb.toString()
    }

    /**
     * Determines whether text contains high-value persistent information.
     */
    fun evaluateImportance(content: String): Float {
        val c = content.lowercase().trim()
        if (c.length < 5) return 0.1f

        var score = 0.5f
        if (c.contains("prefer") || c.contains("always") || c.contains("never")) score += 0.25f
        if (c.contains("project") || c.contains("architecture") || c.contains("presentation")) score += 0.20f
        if (c.contains("important") || c.contains("remember") || c.contains("key")) score += 0.20f
        if (c.contains("decided") || c.contains("decision") || c.contains("use")) score += 0.15f

        return score.coerceIn(0.0f, 1.0f)
    }

    // User Control APIs
    fun getAllMemoriesFlow(): Flow<List<MemoryEntity>> = memoryDao.getAllMemories()
    suspend fun getAllMemories(): List<MemoryEntity> = memoryDao.getAllMemoriesSync()
    suspend fun deleteMemory(id: Long) = memoryDao.deleteMemoryById(id)
    suspend fun deleteMemoryByKey(key: String) = memoryDao.deleteMemoryByKey(key)
    suspend fun clearAllMemories() = memoryDao.clearAllMemories()
    suspend fun decayOldMemories(olderThanDays: Int = 30) {
        val cutoff = System.currentTimeMillis() - (olderThanDays * 24 * 3600 * 1000L)
        memoryDao.archiveOldMemories(cutoff)
    }
}
