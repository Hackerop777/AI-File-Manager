package com.nihal.aifilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionHardeningTest {

    @Test
    fun testDeviceTierClassification() {
        assertEquals(DeviceTier.LOW_END, DeviceTierOptimizer.resolveTier(totalMemoryMb = 3000, availableProcessors = 4))
        assertEquals(DeviceTier.MID_RANGE, DeviceTierOptimizer.resolveTier(totalMemoryMb = 6000, availableProcessors = 8))
        assertEquals(DeviceTier.HIGH_END, DeviceTierOptimizer.resolveTier(totalMemoryMb = 12000, availableProcessors = 8))
    }

    @Test
    fun testAdaptiveTierConfigurations() {
        val lowConfig = DeviceTierOptimizer.getConfigForTier(DeviceTier.LOW_END)
        assertEquals(1, lowConfig.maxConcurrentThreads)
        assertEquals(2000, lowConfig.maxContextChars)
        assertFalse(lowConfig.enableBackgroundProactiveScans)

        val midConfig = DeviceTierOptimizer.getConfigForTier(DeviceTier.MID_RANGE)
        assertEquals(2, midConfig.maxConcurrentThreads)
        assertEquals(4000, midConfig.maxContextChars)
        assertTrue(midConfig.enableBackgroundProactiveScans)

        val highConfig = DeviceTierOptimizer.getConfigForTier(DeviceTier.HIGH_END)
        assertEquals(4, highConfig.maxConcurrentThreads)
        assertEquals(8000, highConfig.maxContextChars)
        assertEquals(2000, highConfig.lruCacheEntries)
    }

    @Test
    fun testProductionBenchmarksAcrossAllTiers() {
        val lowMetrics = ProductionBenchmarkRunner.runBenchmark(DeviceTier.LOW_END, numTestChunks = 30)
        val midMetrics = ProductionBenchmarkRunner.runBenchmark(DeviceTier.MID_RANGE, numTestChunks = 30)
        val highMetrics = ProductionBenchmarkRunner.runBenchmark(DeviceTier.HIGH_END, numTestChunks = 30)

        // Verifies zero crashes
        assertEquals(0.0f, lowMetrics.crashRate, 0.001f)
        assertEquals(0.0f, midMetrics.crashRate, 0.001f)
        assertEquals(0.0f, highMetrics.crashRate, 0.001f)

        // Verifies low latency bounds across tiers
        assertTrue(lowMetrics.hybridSearchLatencyMs < 100L)
        assertTrue(midMetrics.hybridSearchLatencyMs < 50L)
        assertTrue(highMetrics.hybridSearchLatencyMs < 20L)

        // Verifies warm start is instant (< 100ms)
        assertTrue(lowMetrics.warmStartMs < 100L)
        assertTrue(midMetrics.warmStartMs < 50L)
        assertTrue(highMetrics.warmStartMs < 25L)

        // Storage overhead is bounded
        assertTrue(lowMetrics.storageOverheadPercent < 10.0f)
    }
}
