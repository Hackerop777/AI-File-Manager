package com.nihal.aifilemanager

interface Reranker {
    /**
     * Reranks candidate files based on query features, metadata, and relevance.
     * Returns the sorted list of candidates from highest relevance to lowest.
     */
    suspend fun rerank(query: String, candidates: List<FileEntity>): List<FileEntity>
}
