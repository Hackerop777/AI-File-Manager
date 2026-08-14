package com.nihal.aifilemanager

class ToolDispatcher(toolsList: List<Tool>) {
    private val registry = toolsList.associateBy { it.name }

    val registeredTools: List<Tool>
        get() = registry.values.toList()

    fun getTool(name: String): Tool? = registry[name]

    /**
     * Validates arguments and executes the requested tool.
     * Catches execution exceptions and returns them as safe ToolResults.
     */
    suspend fun dispatch(toolName: String, args: Map<String, Any>): ToolResult {
        val tool = registry[toolName]
        if (tool == null) {
            return ToolResult(
                success = false,
                error = "Security Error: Tool '$toolName' is not registered in this system."
            )
        }

        return try {
            if (!tool.validate(args)) {
                ToolResult(
                    success = false,
                    error = "Validation Error: Argument types/values did not pass validation checks for tool '$toolName'."
                )
            } else {
                tool.execute(args)
            }
        } catch (e: Exception) {
            ToolResult(
                success = false,
                error = "Execution Error: Exception caught during tool '$toolName' run: ${e.localizedMessage}"
            )
        }
    }
}
