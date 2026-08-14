package com.nihal.aifilemanager

enum class DeviceTier {
    LOW_END,     // <= 4 GB RAM, <= 4 CPU Cores
    MID_RANGE,   // 6 - 8 GB RAM, 6 - 8 CPU Cores
    HIGH_END     // >= 12 GB RAM, High Performance Cores
}

data class TierOptimizedConfig(
    val tier: DeviceTier,
    val maxConcurrentThreads: Int,
    val embeddingBatchSize: Int,
    val lruCacheEntries: Int,
    val maxContextChars: Int,
    val maxAgentSteps: Int,
    val enableBackgroundProactiveScans: Boolean,
    val maxVectorIndexBatch: Int
)

object DeviceTierOptimizer {

    /**
     * Resolves the hardware tier based on device RAM and CPU core metrics.
     */
    fun resolveTier(totalMemoryMb: Long, availableProcessors: Int): DeviceTier {
        return when {
            totalMemoryMb >= 10000 -> DeviceTier.HIGH_END
            totalMemoryMb in 4500..9999 -> DeviceTier.MID_RANGE
            else -> DeviceTier.LOW_END
        }
    }

    /**
     * Resolves adaptive runtime configuration for a specific device tier.
     */
    fun getConfigForTier(tier: DeviceTier): TierOptimizedConfig {
        return when (tier) {
            DeviceTier.LOW_END -> TierOptimizedConfig(
                tier = DeviceTier.LOW_END,
                maxConcurrentThreads = 1,
                embeddingBatchSize = 8,
                lruCacheEntries = 150,
                maxContextChars = 2000,
                maxAgentSteps = 3,
                enableBackgroundProactiveScans = false,
                maxVectorIndexBatch = 10
            )
            DeviceTier.MID_RANGE -> TierOptimizedConfig(
                tier = DeviceTier.MID_RANGE,
                maxConcurrentThreads = 2,
                embeddingBatchSize = 16,
                lruCacheEntries = 500,
                maxContextChars = 4000,
                maxAgentSteps = 4,
                enableBackgroundProactiveScans = true,
                maxVectorIndexBatch = 25
            )
            DeviceTier.HIGH_END -> TierOptimizedConfig(
                tier = DeviceTier.HIGH_END,
                maxConcurrentThreads = 4,
                embeddingBatchSize = 32,
                lruCacheEntries = 2000,
                maxContextChars = 8000,
                maxAgentSteps = 6,
                enableBackgroundProactiveScans = true,
                maxVectorIndexBatch = 50
            )
        }
    }
}
