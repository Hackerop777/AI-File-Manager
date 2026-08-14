package com.nihal.aifilemanager

data class DeviceHardwareMetrics(
    val usedHeapMb: Double,
    val totalAllocatedHeapMb: Double,
    val maxHeapMb: Double,
    val totalIndexedFiles: Int,
    val totalIndexedChunks: Int,
    val vectorDbMemoryEstimateKb: Double,
    val cacheHitRate: Double,
    val cacheHits: Long,
    val cacheMisses: Long,
    val queryCacheEntries: Int,
    val chunkCacheEntries: Int
)

object DeviceHardwareProfiler {

    suspend fun sampleMetrics(dao: FileDao, embeddingDimension: Int = 384): DeviceHardwareMetrics {
        val runtime = Runtime.getRuntime()
        val totalMemory = runtime.totalMemory()
        val freeMemory = runtime.freeMemory()
        val maxMemory = runtime.maxMemory()

        val usedBytes = totalMemory - freeMemory
        val usedHeapMb = usedBytes / (1024.0 * 1024.0)
        val totalAllocatedHeapMb = totalMemory / (1024.0 * 1024.0)
        val maxHeapMb = maxMemory / (1024.0 * 1024.0)

        val allFiles = dao.getAllFilesSync()
        val allChunks = dao.getAllChunksSync()

        val totalFiles = allFiles.size
        val totalChunks = allChunks.size

        // Vector memory estimate: chunks * (dimension * 4 bytes float array + object overhead ~64 bytes)
        val vectorBytes = totalChunks * (embeddingDimension * 4 + 64)
        val vectorDbMemoryEstimateKb = vectorBytes / 1024.0

        val cacheStats = EmbeddingCache.getStats()

        return DeviceHardwareMetrics(
            usedHeapMb = usedHeapMb,
            totalAllocatedHeapMb = totalAllocatedHeapMb,
            maxHeapMb = maxHeapMb,
            totalIndexedFiles = totalFiles,
            totalIndexedChunks = totalChunks,
            vectorDbMemoryEstimateKb = vectorDbMemoryEstimateKb,
            cacheHitRate = cacheStats.hitRate,
            cacheHits = cacheStats.hitCount,
            cacheMisses = cacheStats.missCount,
            queryCacheEntries = cacheStats.queryCacheSize,
            chunkCacheEntries = cacheStats.chunkCacheSize
        )
    }
}
