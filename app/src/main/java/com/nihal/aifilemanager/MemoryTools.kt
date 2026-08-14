package com.nihal.aifilemanager

import org.json.JSONArray
import org.json.JSONObject

class RememberFactTool(
    private val memoryManager: LocalMemoryManager
) : Tool {
    override val name = "remember_fact"
    override val description = "Persistently stores an important fact, user preference, project detail, or decision in local memory."
    override val parameters = mapOf(
        "key" to "String (unique identifier, e.g. 'project.campus_os')",
        "value" to "String (the fact or preference to remember)",
        "category" to "String (USER_PREFERENCE, PROJECT_CONTEXT, TASK_CONTEXT, IMPORTANT_FACT, DECISION, FILE_RELATIONSHIP)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val key = args["key"] as? String
        val value = args["value"] as? String
        return !key.isNullOrBlank() && !value.isNullOrBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        val key = args["key"] as? String ?: return ToolResult(success = false, error = "Missing key parameter.")
        val value = args["value"] as? String ?: return ToolResult(success = false, error = "Missing value parameter.")
        val catString = (args["category"] as? String)?.uppercase() ?: "IMPORTANT_FACT"
        val category = try {
            MemoryCategory.valueOf(catString)
        } catch (e: Exception) {
            MemoryCategory.IMPORTANT_FACT
        }

        val stored = memoryManager.remember(category, key, value)
        return if (stored) {
            ToolResult(
                success = true,
                data = JSONObject().put("status", "SAVED").put("key", key).put("category", category.name).put("content", value)
            )
        } else {
            ToolResult(
                success = false,
                error = "Candidate memory was rejected due to low importance or blank content."
            )
        }
    }
}

class RecallMemoriesTool(
    private val memoryManager: LocalMemoryManager
) : Tool {
    override val name = "recall_memories"
    override val description = "Searches persistent local memory for relevant facts, preferences, or project contexts."
    override val parameters = mapOf("query" to "String (keywords or topic to recall)")

    override fun validate(args: Map<String, Any>): Boolean {
        val query = args["query"] as? String
        return !query.isNullOrBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        val query = args["query"] as? String ?: return ToolResult(success = false, error = "Missing query parameter.")
        val memories = memoryManager.retrieveRelevantMemories(query, topK = 5)

        val jsonArray = JSONArray()
        for (m in memories) {
            jsonArray.put(JSONObject().apply {
                put("key", m.memoryKey)
                put("category", m.category)
                put("content", m.content)
                put("importance", m.importanceScore)
            })
        }

        return ToolResult(
            success = true,
            data = JSONObject().put("memories", jsonArray).put("count", memories.size)
        )
    }
}

class ForgetMemoryTool(
    private val memoryManager: LocalMemoryManager
) : Tool {
    override val name = "forget_memory"
    override val description = "Deletes a specific memory from local persistent storage by key."
    override val parameters = mapOf("key" to "String (identifier of the memory to remove)")

    override fun validate(args: Map<String, Any>): Boolean {
        val key = args["key"] as? String
        return !key.isNullOrBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        val key = args["key"] as? String ?: return ToolResult(success = false, error = "Missing key parameter.")
        memoryManager.deleteMemoryByKey(key)
        return ToolResult(
            success = true,
            data = JSONObject().put("status", "DELETED").put("key", key)
        )
    }
}
