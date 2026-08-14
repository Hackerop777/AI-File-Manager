package com.nihal.aifilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RrfFusionTest {

    @Test
    fun testRrfFusionDeterministicRanking() {
        // Keyword Search Ranked List (Rank 1: docA, Rank 2: docB)
        val listA = listOf("docA", "docB")
        
        // Vector Search Ranked List (Rank 1: docC, Rank 2: docA)
        val listB = listOf("docC", "docA")

        val fused = RrfFusion.fuse(listA, listB)

        // RRF score calculations:
        // docA: 1/(60+1) + 1/(60+2) = 1/61 + 1/62 = 0.01639 + 0.01613 = 0.03252
        // docC: 1/(60+1) = 1/61 = 0.01639
        // docB: 1/(60+2) = 1/62 = 0.01613
        
        assertEquals(3, fused.size)
        assertEquals("docA", fused[0].first) // docA should be first since it appears in both lists
        assertEquals("docC", fused[1].first) // docC should be second (rank 1 in listB)
        assertEquals("docB", fused[2].first) // docB should be third (rank 2 in listA)
        
        assertTrue(fused[0].second > fused[1].second)
        assertTrue(fused[1].second > fused[2].second)
    }

    @Test
    fun testRrfFusionSingleList() {
        val list = listOf("docX", "docY")
        val fused = RrfFusion.fuse(list)
        
        assertEquals(2, fused.size)
        assertEquals("docX", fused[0].first)
        assertEquals("docY", fused[1].first)
    }
}
