package com.nihal.aifilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryPlannerTest {

    @Test
    fun testContentSearchIntent() {
        val plan = QueryPlanner.plan("Find the document where I discussed RAG architecture")
        assertEquals(UserIntent.CONTENT_SEARCH, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertTrue(plan.requiredTools.contains("search_content"))
        assertTrue(plan.entities.contains("rag") || plan.entities.contains("architecture"))
    }

    @Test
    fun testMetadataSearchIntent() {
        val plan = QueryPlanner.plan("Find the PDF I edited last week")
        assertEquals(UserIntent.METADATA_SEARCH, plan.intent)
        assertNotNull(plan.temporalConstraints)
        assertTrue(plan.temporalConstraints!!.hasTemporalIntent)
        assertTrue(plan.fileTypeConstraints.contains("pdf"))
        assertTrue(plan.requiredTools.contains("search_files"))
    }

    @Test
    fun testCompareIntent() {
        val plan = QueryPlanner.plan("Compare my old and new proposal")
        assertEquals(UserIntent.COMPARE, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertEquals(listOf("search_files", "compare_files"), plan.requiredTools)
        assertEquals(2, plan.plannedSteps.size)
        assertEquals("compare_files", plan.plannedSteps[1].toolName)
    }

    @Test
    fun testDuplicateAnalysisIntent() {
        val plan = QueryPlanner.plan("Find duplicate copies of my files")
        assertEquals(UserIntent.DUPLICATE_ANALYSIS, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertEquals(listOf("find_duplicates"), plan.requiredTools)
        assertEquals("find_duplicates", plan.plannedSteps.first().toolName)
    }

    @Test
    fun testSummarizationIntent() {
        val plan = QueryPlanner.plan("Summarize this research paper")
        assertEquals(UserIntent.SUMMARIZATION, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertEquals(listOf("search_files", "summarize_document"), plan.requiredTools)
    }

    @Test
    fun testTableAnalysisIntent() {
        val plan = QueryPlanner.plan("Extract tables and statistics from quarterly report")
        assertEquals(UserIntent.TABLE_ANALYSIS, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertEquals(listOf("search_files", "extract_tables"), plan.requiredTools)
    }

    @Test
    fun testFileAnalysisIntent() {
        val plan = QueryPlanner.plan("Analyze word count and reading time of thesis.docx")
        assertEquals(UserIntent.FILE_ANALYSIS, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertEquals(listOf("search_files", "analyze_file"), plan.requiredTools)
    }

    @Test
    fun testFileOperationIntent() {
        val plan1 = QueryPlanner.plan("delete old_notes.txt")
        assertEquals(UserIntent.FILE_OPERATION, plan1.intent)
        assertEquals(listOf("delete_file"), plan1.requiredTools)

        val plan2 = QueryPlanner.plan("move lecture1.pdf to Archive")
        assertEquals(UserIntent.FILE_OPERATION, plan2.intent)
        assertEquals(listOf("move_file"), plan2.requiredTools)
    }

    @Test
    fun testMultiStepTaskIntent() {
        val plan = QueryPlanner.plan("Find and delete duplicate files")
        assertEquals(UserIntent.MULTI_STEP_TASK, plan.intent)
        assertTrue(plan.confidence >= 0.90f)
        assertEquals(listOf("find_duplicates", "delete_file"), plan.requiredTools)
        assertEquals(2, plan.plannedSteps.size)
        assertEquals("find_duplicates", plan.plannedSteps[0].toolName)
        assertEquals("delete_file", plan.plannedSteps[1].toolName)
    }

    @Test
    fun testGeneralSearchIntent() {
        val plan = QueryPlanner.plan("Find my Campus OS file")
        assertEquals(UserIntent.SEARCH, plan.intent)
        assertTrue(plan.requiredTools.contains("search_files"))
    }

    @Test
    fun testUnknownAndAmbiguousFallback() {
        val plan = QueryPlanner.plan("hello there")
        assertEquals(UserIntent.UNKNOWN, plan.intent)
        assertTrue(plan.confidence < 0.50f)
        // Verifies fallback to safe search rather than hallucinated tool execution
        assertEquals(listOf("search_files"), plan.requiredTools)
    }
}
