package com.nihal.aifilemanager

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelEvaluationTest {

    @Test
    fun testBenchmarkSuiteExecutionAcrossCandidateModels() = runBlocking {
        val currentLfm = MockBenchReasoningModel(
            name = "Current LFM (1.2B Q4_K_M)",
            simulatedAccuracy = 0.95f,
            simulatedDelayMs = 20
        )
        val candidateA = MockBenchReasoningModel(
            name = "Candidate A (Gemma 7B Q4)",
            simulatedAccuracy = 0.98f,
            simulatedDelayMs = 250
        )
        val candidateB = MockBenchReasoningModel(
            name = "Candidate B (Qwen 0.5B Q4)",
            simulatedAccuracy = 0.65f,
            simulatedDelayMs = 10
        )

        val resultLfm = ModelEvaluationEngine.evaluateModel(
            model = currentLfm,
            modelName = "Current LFM (1.2B)",
            modelSizeBytes = 800 * 1024 * 1024L,
            ramFootprintMb = 850f
        )

        val resultA = ModelEvaluationEngine.evaluateModel(
            model = candidateA,
            modelName = "Candidate A (7B)",
            modelSizeBytes = 4500 * 1024 * 1024L,
            ramFootprintMb = 4800f
        )

        val resultB = ModelEvaluationEngine.evaluateModel(
            model = candidateB,
            modelName = "Candidate B (0.5B)",
            modelSizeBytes = 350 * 1024 * 1024L,
            ramFootprintMb = 400f
        )

        // Verifies all tasks were executed
        assertEquals(10, resultLfm.totalTasks)
        assertTrue(resultLfm.passedTasks >= 8)

        // Compare models
        val comparisonReport = ModelEvaluationEngine.compareModels(listOf(resultLfm, resultA, resultB))
        assertNotNull(comparisonReport.recommendedModel)
        assertTrue(comparisonReport.rationale.isNotBlank())

        // Current LFM offers superior efficiency ratio compared to bloated 7B model
        assertTrue(resultLfm.resourceEfficiencyRatio > resultA.resourceEfficiencyRatio)
    }

    private class MockBenchReasoningModel(
        val name: String,
        val simulatedAccuracy: Float,
        val simulatedDelayMs: Long
    ) : ReasoningModel {
        override val isModelLoaded: Boolean = true

        override fun loadModel(modelUri: android.net.Uri, onLoaded: (Boolean) -> Unit) {
            onLoaded(true)
        }

        override fun cancelPrediction() {}

        override fun predict(prompt: String, onTokenGenerated: (String) -> Unit, onComplete: () -> Unit) {
            Thread.sleep(simulatedDelayMs)
            val pLower = prompt.lowercase()
            val response = when {
                pLower.contains("compare") -> """{"tool_name": "compare_files", "arguments": {"uri1": "p1.pdf", "uri2": "p2.pdf"}}"""
                pLower.contains("duplicate") -> """{"tool_name": "find_duplicates", "arguments": {}}"""
                pLower.contains("summarize") -> """{"tool_name": "summarize_document", "arguments": {"uri": "thesis.docx"}}"""
                pLower.contains("tabular") || pLower.contains("extract") -> """{"tool_name": "extract_tables", "arguments": {"uri": "budget.csv"}}"""
                pLower.contains("similarity") || pLower.contains("vector") -> """{"tool_name": "search_content", "arguments": {"query": "vector"}}"""
                pLower.contains("search_files") -> """{"tool_name": "search_files", "arguments": {"query": "notes"}}"""
                pLower.contains("budget is $45,000") -> "The budget for Q3 is $45,000."
                pLower.contains("started in 2025") -> "Campus OS was started in 2025."
                else -> """{"answer": "Answer based on evidence."}"""
            }
            onTokenGenerated(response)
            onComplete()
        }
    }
}
