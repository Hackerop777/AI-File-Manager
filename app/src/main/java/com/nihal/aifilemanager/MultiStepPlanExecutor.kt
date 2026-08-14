package com.nihal.aifilemanager

import org.json.JSONArray
import org.json.JSONObject
import kotlin.system.measureTimeMillis

class MultiStepPlanExecutor(
    private val dispatcher: ToolDispatcher
) {

    /**
     * Executes a multi-step plan with dependency resolution, variable propagation,
     * timeout bounding, and failure recovery.
     */
    suspend fun executePlan(
        plan: MultiStepPlan,
        onStepProgress: (String) -> Unit = {}
    ): MultiStepExecutionResult {
        val totalStart = System.currentTimeMillis()
        val stepOutputs = mutableListOf<StepExecutionOutput>()
        val outputHistory = mutableMapOf<Int, JSONObject>()
        val executedSignatures = mutableSetOf<String>()

        for (step in plan.steps) {
            val elapsed = System.currentTimeMillis() - totalStart
            if (elapsed >= plan.maxExecutionTimeMs) {
                return MultiStepExecutionResult(
                    goal = plan.goal,
                    success = false,
                    stepOutputs = stepOutputs,
                    finalSynthesis = "Execution timed out after ${elapsed}ms (Limit: ${plan.maxExecutionTimeMs}ms).",
                    totalExecutionTimeMs = elapsed,
                    failureReason = "TIMEOUT"
                )
            }

            onStepProgress("Executing step ${step.stepId + 1} of ${plan.steps.size}: ${step.description}...")

            // 1. Dependency Resolution & Argument Filling
            val resolvedArgs = mutableMapOf<String, String>()
            resolvedArgs.putAll(step.arguments)

            if (step.dependsOnStepId != null) {
                val parentOutput = outputHistory[step.dependsOnStepId]
                if (parentOutput == null) {
                    return MultiStepExecutionResult(
                        goal = plan.goal,
                        success = false,
                        stepOutputs = stepOutputs,
                        finalSynthesis = "Dependency failure: Step ${step.stepId} requires output from missing Step ${step.dependsOnStepId}.",
                        totalExecutionTimeMs = System.currentTimeMillis() - totalStart,
                        failureReason = "MISSING_DEPENDENCY"
                    )
                }

                // Resolve mapped parameters
                val candidatesArray = parentOutput.optJSONArray("files") ?: parentOutput.optJSONArray("candidates")
                if (candidatesArray != null && candidatesArray.length() > 0) {
                    if (step.toolName == "compare_files") {
                        if (candidatesArray.length() >= 2) {
                            resolvedArgs["uri1"] = candidatesArray.getJSONObject(0).optString("uri")
                            resolvedArgs["uri2"] = candidatesArray.getJSONObject(1).optString("uri")
                        } else if (candidatesArray.length() == 1) {
                            resolvedArgs["uri1"] = candidatesArray.getJSONObject(0).optString("uri")
                            resolvedArgs["uri2"] = candidatesArray.getJSONObject(0).optString("uri")
                        }
                    } else {
                        val firstUri = candidatesArray.getJSONObject(0).optString("uri")
                        if (firstUri.isNotBlank()) {
                            resolvedArgs["uri"] = firstUri
                        }
                    }
                } else if (parentOutput.optString("uri").isNotBlank()) {
                    resolvedArgs["uri"] = parentOutput.optString("uri")
                }
            }

            // 2. Duplicate Tool Call Protection
            val callSig = "${step.toolName}:${resolvedArgs.entries.sortedBy { it.key }.joinToString { "${it.key}=${it.value}" }}"
            if (executedSignatures.contains(callSig)) {
                onStepProgress("Skipping duplicate tool invocation: $callSig")
                continue
            }
            executedSignatures.add(callSig)

            // 3. Execute Tool
            var toolResult: ToolResult
            val stepTime = measureTimeMillis {
                toolResult = dispatcher.dispatch(step.toolName, resolvedArgs)
            }

            val obsString = if (toolResult.success) toolResult.data.toString() else (toolResult.error ?: "Tool execution failed")
            val truncatedObs = obsString.take(plan.maxResultSizeBytes)
            val stepOutput = StepExecutionOutput(
                stepId = step.stepId,
                toolName = step.toolName,
                success = toolResult.success,
                outputData = emptyMap(),
                observation = truncatedObs,
                executionTimeMs = stepTime,
                failureStrategy = if (toolResult.success) FailureStrategy.TERMINATE else FailureStrategy.CHANGE_STRATEGY
            )
            stepOutputs.add(stepOutput)
            outputHistory[step.stepId] = toolResult.data

            // 4. Failure Recovery Policy
            if (!toolResult.success) {
                // If candidate search found 0 files, attempt broad fallback query
                if (step.toolName == "search_files" && resolvedArgs.containsKey("query")) {
                    onStepProgress("Search produced 0 results. Changing strategy to broad token search...")
                    val broadQuery = resolvedArgs["query"]?.split(" ")?.filter { it.length > 3 }?.joinToString(" ") ?: ""
                    val fallbackResult = dispatcher.dispatch("search_files", mapOf("query" to broadQuery))
                    if (fallbackResult.success && fallbackResult.data.optJSONArray("candidates")?.length() ?: 0 > 0) {
                        outputHistory[step.stepId] = fallbackResult.data
                        continue
                    }
                }

                // If fatal error or non-recoverable, terminate safely
                return MultiStepExecutionResult(
                    goal = plan.goal,
                    success = false,
                    stepOutputs = stepOutputs,
                    finalSynthesis = "Failed at step '${step.description}': ${toolResult.error ?: "Tool execution failed"}",
                    totalExecutionTimeMs = System.currentTimeMillis() - totalStart,
                    failureReason = toolResult.error ?: "TOOL_EXECUTION_FAILURE"
                )
            }
        }

        val totalTime = System.currentTimeMillis() - totalStart
        val synthesisBuilder = StringBuilder()
        synthesisBuilder.append("Goal Completed: ").append(plan.goal).append("\n\n")
        synthesisBuilder.append("Execution Summary:\n")
        for (out in stepOutputs) {
            synthesisBuilder.append("• ").append(out.toolName).append(": ").append(out.observation.take(300)).append("\n")
        }

        return MultiStepExecutionResult(
            goal = plan.goal,
            success = true,
            stepOutputs = stepOutputs,
            finalSynthesis = synthesisBuilder.toString().take(plan.maxContextChars),
            totalExecutionTimeMs = totalTime
        )
    }
}
