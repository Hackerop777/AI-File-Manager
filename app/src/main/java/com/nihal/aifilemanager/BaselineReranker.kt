package com.nihal.aifilemanager

class BaselineReranker : Reranker {
    override suspend fun rerank(query: String, candidates: List<FileEntity>): List<FileEntity> {
        if (candidates.isEmpty()) return emptyList()
        val q = query.lowercase().trim()
        
        return candidates.sortedWith(
            compareByDescending<FileEntity> { file ->
                val nameLower = file.displayName.lowercase()
                when {
                    nameLower == q -> 3f
                    nameLower.contains(q) -> 2f
                    else -> 0f
                }
            }.thenByDescending {
                it.lastModified
            }
        )
    }
}
