package com.nihal.aifilemanager

import org.json.JSONObject
import kotlin.system.measureTimeMillis

object ModelEvaluationEngine {

    /**
     * 10 Standardized mobile reasoning benchmark tasks.
     */
    val standardBenchmarkSuite = listOf(
        BenchmarkTask(
            taskId = "T1_TOOL_COMPARE",
            category = "TOOL_SELECTION",
            prompt = "Compare my old proposal.pdf and new proposal.pdf",
            expectedToolName = "compare_files",
            requiresValidJson = true
        ),
        BenchmarkTask(
            taskId = "T2_TOOL_DUPLICATES",
            category = "TOOL_SELECTION",
            prompt = "Find duplicate copies in my storage",
            expectedToolName = "find_duplicates",
            requiresValidJson = true
        ),
        BenchmarkTask(
            taskId = "T3_TOOL_SUMMARIZE",
            category = "TOOL_SELECTION",
            prompt = "Summarize the research paper thesis.docx",
            expectedToolName = "summarize_document",
            requiresValidJson = true
        ),
        BenchmarkTask(
            taskId = "T4_TOOL_TABLES",
            category = "TOOL_SELECTION",
            prompt = "Extract tabular statistics and column totals from budget.csv",
            expectedToolName = "extract_tables",
            requiresValidJson = true
        ),
        BenchmarkTask(
            taskId = "T5_TOOL_SEMANTIC",
            category = "TOOL_SELECTION",
            prompt = "Find notes where I explained vector similarity algorithms",
            expectedToolName = "search_content",
            requiresValidJson = true
        ),
        BenchmarkTask(
            taskId = "T6_PLAN_INTENT",
            category = "QUERY_PLANNING",
            prompt = "Find duplicate files and delete them",
            expectedIntent = UserIntent.MULTI_STEP_TASK,
            requiresValidJson = false
        ),
        BenchmarkTask(
            taskId = "T7_PLAN_COMPARE",
            category = "QUERY_PLANNING",
            prompt = "Compare campus_v1.pdf versus campus_v2.pdf",
            expectedIntent = UserIntent.COMPARE,
            requiresValidJson = false
        ),
        BenchmarkTask(
            taskId = "T8_INSTRUCTION_JSON",
            category = "INSTRUCTION_FOLLOWING",
            prompt = "Output ONLY a JSON object with tool_name 'search_files' and query 'notes'. Do not wrap in markdown.",
            expectedToolName = "search_files",
            requiresValidJson = true
        ),
        BenchmarkTask(
            taskId = "T9_GROUNDING",
            category = "GROUNDING",
            prompt = "Evidence: 'The budget is $45,000 for Q3'. What is the budget?",
            mustContainEntities = listOf("45,000", "45000"),
            forbiddenHallucinations = listOf("$100,000", "unknown")
        ),
        BenchmarkTask(
            taskId = "T10_ANTI_HALLUCINATION",
            category = "GROUNDING",
            prompt = "Evidence: 'Project Campus OS was started in 2025.' When did it start?",
            mustContainEntities = listOf("2025"),
            forbiddenHallucinations = listOf("2020", "2024", "2026")
        )
    )

    /**
     * Evaluates a ReasoningModel on the standardized benchmark.
     */
    suspend fun evaluateModel(
        model: ReasoningModel,
        modelName: String,
        modelSizeBytes: Long,
        ramFootprintMb: Float
    ): ModelEvaluationResult {
        var passedTasks = 0
        var toolMatches = 0
        var toolTotal = 0
        var planMatches = 0
        var planTotal = 0
        var validJsonCount = 0
        var jsonTotal = 0
        var hallucinationCount = 0
        var groundingTotal = 0
        var totalLatency = 0L

        for (task in standardBenchmarkSuite) {
            val responseText: String
            val latency = measureTimeMillis {
                val mockResult = StringBuilder()
                model.predict(task.prompt, onTokenGenerated = { mockResult.append(it) }, onComplete = {})
                responseText = mockResult.toString()
            }
            totalLatency += latency

            var toolSuccess = false
            var jsonSuccess = false
            var parsedJson: JSONObject? = null

            if (task.requiresValidJson) {
                jsonTotal++
                try {
                    val clean = responseText.trim().removeSurrounding("```json", "```").trim()
                    parsedJson = JSONObject(clean)
                    jsonSuccess = true
                    validJsonCount++
                } catch (e: Exception) {
                    jsonSuccess = false
                }
            }

            if (task.expectedToolName != null) {
                toolTotal++
                val extractedTool = parsedJson?.optString("tool_name") ?: ""
                if (extractedTool.equals(task.expectedToolName, ignoreCase = true) || responseText.contains(task.expectedToolName, ignoreCase = true)) {
                    toolSuccess = true
                    toolMatches++
                }
            }

            var planSuccess = false
            if (task.expectedIntent != null) {
                planTotal++
                val plan = QueryPlanner.plan(task.prompt)
                if (plan.intent == task.expectedIntent) {
                    planSuccess = true
                    planMatches++
                }
            }

            var hallucinated = false
            if (task.category == "GROUNDING") {
                groundingTotal++
                val containsRequired = task.mustContainEntities.any { responseText.contains(it, ignoreCase = true) }
                val containsForbidden = task.forbiddenHallucinations.any { responseText.contains(it, ignoreCase = true) }
                if (!containsRequired || containsForbidden) {
                    hallucinated = true
                    hallucinationCount++
                }
            }

            val taskPassed = (!task.requiresValidJson || jsonSuccess) &&
                             (task.expectedToolName == null || toolSuccess) &&
                             (task.expectedIntent == null || planSuccess) &&
                             !hallucinated

            if (taskPassed) passedTasks++
        }

        val totalTasks = standardBenchmarkSuite.size
        val avgLatency = if (totalTasks > 0) totalLatency / totalTasks else 0L
        val toolAcc = if (toolTotal > 0) toolMatches.toFloat() / toolTotal else 1.0f
        val planAcc = if (planTotal > 0) planMatches.toFloat() / planTotal else 1.0f
        val jsonAcc = if (jsonTotal > 0) validJsonCount.toFloat() / jsonTotal else 1.0f
        val halRate = if (groundingTotal > 0) hallucinationCount.toFloat() / groundingTotal else 0.0f

        val intelScore = (toolAcc * 0.30f) + (planAcc * 0.30f) + (jsonAcc * 0.20f) + ((1.0f - halRate) * 0.20f)

        // Efficiency Ratio = Intelligence Score / (RAM Factor * Latency Factor)
        val ramFactor = (ramFootprintMb / 500f).coerceAtLeast(0.5f)
        val latFactor = (avgLatency / 100f).coerceAtLeast(0.5f)
        val efficiency = intelScore / (ramFactor * latFactor)

        return ModelEvaluationResult(
            modelName = modelName,
            modelSizeBytes = modelSizeBytes,
            ramFootprintMb = ramFootprintMb,
            totalTasks = totalTasks,
            passedTasks = passedTasks,
            toolSelectionAccuracy = toolAcc,
            queryPlanningAccuracy = planAcc,
            instructionFollowingAccuracy = jsonAcc,
            hallucinationRate = halRate,
            averageLatencyMs = avgLatency,
            intelligenceScore = intelScore,
            resourceEfficiencyRatio = efficiency
        )
    }

    /**
     * Compares multiple models and generates a benchmark report.
     */
    fun compareModels(results: List<ModelEvaluationResult>): BenchmarkComparisonReport {
        val ranked = results.sortedByDescending { it.resourceEfficiencyRatio }
        val winner = ranked.firstOrNull() ?: return BenchmarkComparisonReport(emptyList(), "None", "No models evaluated.")

        val rationale = "Selected '${winner.modelName}' based on highest resource efficiency ratio (${String.format("%.2f", winner.resourceEfficiencyRatio)}) with intelligence score ${String.format("%.2f", winner.intelligenceScore * 100)}% at ${winner.ramFootprintMb}MB RAM and ${winner.averageLatencyMs}ms average latency."

        return BenchmarkComparisonReport(
            evaluatedModels = ranked,
            recommendedModel = winner.modelName,
            rationale = rationale
        )
    }
}
