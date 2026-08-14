package com.nihal.aifilemanager

import java.util.LinkedHashMap

object EmbeddingCache {
    private const val MAX_QUERY_CACHE_SIZE = 256
    private const val MAX_CHUNK_CACHE_SIZE = 4096

    private var hitCount: Long = 0
    private var missCount: Long = 0

    // LRU Cache for query embeddings
    private val queryVectorCache = object : LinkedHashMap<String, FloatArray>(MAX_QUERY_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean {
            return size > MAX_QUERY_CACHE_SIZE
        }
    }

    // LRU Cache for pre-parsed chunk vectors (keyed by chunk ID)
    private val chunkVectorCache = object : LinkedHashMap<Long, FloatArray>(MAX_CHUNK_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, FloatArray>?): Boolean {
            return size > MAX_CHUNK_CACHE_SIZE
        }
    }

    @Synchronized
    fun getOrComputeQueryVector(query: String, compute: (String) -> FloatArray?): FloatArray? {
        val normalized = query.trim().lowercase()
        val cached = queryVectorCache[normalized]
        if (cached != null) {
            hitCount++
            return cached
        }
        missCount++
        val computed = compute(normalized)
        if (computed != null && computed.isNotEmpty()) {
            queryVectorCache[normalized] = computed
        }
        return computed
    }

    @Synchronized
    fun getOrParseChunkVector(chunkId: Long, embeddingStr: String): FloatArray? {
        val cached = chunkVectorCache[chunkId]
        if (cached != null) {
            hitCount++
            return cached
        }
        missCount++
        if (embeddingStr.isBlank()) return null
        return try {
            val parsed = embeddingStr.split(",").map { it.toFloat() }.toFloatArray()
            if (chunkId > 0) {
                chunkVectorCache[chunkId] = parsed
            }
            parsed
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun getStats(): CacheStats {
        val total = hitCount + missCount
        val hitRate = if (total > 0) hitCount.toDouble() / total else 0.0
        return CacheStats(
            hitCount = hitCount,
            missCount = missCount,
            hitRate = hitRate,
            queryCacheSize = queryVectorCache.size,
            chunkCacheSize = chunkVectorCache.size
        )
    }

    @Synchronized
    fun clear() {
        queryVectorCache.clear()
        chunkVectorCache.clear()
        hitCount = 0
        missCount = 0
    }

    data class CacheStats(
        val hitCount: Long,
        val missCount: Long,
        val hitRate: Double,
        val queryCacheSize: Int,
        val chunkCacheSize: Int
    )
}
