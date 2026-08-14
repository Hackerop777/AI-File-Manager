package com.nihal.aifilemanager

import org.json.JSONObject

data class ToolResult(
    val success: Boolean,
    val data: JSONObject = JSONObject(),
    val error: String? = null,
    val metadata: Map<String, Any> = emptyMap(),
    val executionTimeMs: Long = 0L
)

interface Tool {
    val name: String
    val description: String
    val parameters: Map<String, String> // parameterName to type description (e.g. "query" to "String")
    fun validate(args: Map<String, Any>): Boolean
    suspend fun execute(args: Map<String, Any>): ToolResult
}
