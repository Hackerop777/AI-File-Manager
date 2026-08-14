package com.nihal.aifilemanager

import org.json.JSONArray
import org.json.JSONObject
import kotlin.system.measureTimeMillis

class RenameFileTool(private val dao: FileDao) : Tool {
    override val name = "rename_file"
    override val description = "Proposes renaming a specific document file. Requires user confirmation before execution."
    override val parameters = mapOf(
        "uri" to "String (URI of the file to rename)",
        "newName" to "String (New display name including extension)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        val newName = args["newName"]
        return uri is String && uri.isNotBlank() && newName is String && newName.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Both 'uri' and 'newName' parameters are required.")
        }
        val uri = args["uri"] as String
        val newName = args["newName"] as String

        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "File '$uri' is not indexed or cannot be modified.")

        val time = measureTimeMillis {
            val pendingAction = PendingFileAction(
                type = FileOperationType.RENAME,
                sourceUris = listOf(uri),
                destination = newName,
                description = "Rename '${target.displayName}' to '$newName'",
                isDestructive = false
            )
            ActionConfirmationManager.stageAction(pendingAction)
        }

        val resultJson = JSONObject().apply {
            put("actionRequired", "USER_CONFIRMATION")
            put("operation", "rename_file")
            put("targetFile", target.displayName)
            put("newName", newName)
            put("status", "STAGED_AWAITING_CONFIRMATION")
            put("preview", "Prepared to rename '${target.displayName}' to '$newName'. Waiting for user confirmation.")
        }

        return ToolResult(
            success = true,
            data = resultJson,
            metadata = mapOf("requiresConfirmation" to true),
            executionTimeMs = time
        )
    }
}

class MoveFileTool(private val dao: FileDao) : Tool {
    override val name = "move_file"
    override val description = "Proposes moving a document to a new target folder. Requires user confirmation."
    override val parameters = mapOf(
        "uri" to "String (URI of the file to move)",
        "destinationFolder" to "String (Destination folder path, e.g. /Documents/Projects)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        val dest = args["destinationFolder"]
        return uri is String && uri.isNotBlank() && dest is String && dest.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Both 'uri' and 'destinationFolder' parameters are required.")
        }
        val uri = args["uri"] as String
        val dest = args["destinationFolder"] as String

        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "File '$uri' is not indexed.")

        val time = measureTimeMillis {
            val pendingAction = PendingFileAction(
                type = FileOperationType.MOVE,
                sourceUris = listOf(uri),
                destination = dest,
                description = "Move '${target.displayName}' to '$dest'",
                isDestructive = false
            )
            ActionConfirmationManager.stageAction(pendingAction)
        }

        val resultJson = JSONObject().apply {
            put("actionRequired", "USER_CONFIRMATION")
            put("operation", "move_file")
            put("targetFile", target.displayName)
            put("destinationFolder", dest)
            put("status", "STAGED_AWAITING_CONFIRMATION")
            put("preview", "Prepared to move '${target.displayName}' to '$dest'. Waiting for user confirmation.")
        }

        return ToolResult(
            success = true,
            data = resultJson,
            metadata = mapOf("requiresConfirmation" to true),
            executionTimeMs = time
        )
    }
}

class CopyFileTool(private val dao: FileDao) : Tool {
    override val name = "copy_file"
    override val description = "Proposes copying a document to a destination folder. Requires user confirmation."
    override val parameters = mapOf(
        "uri" to "String (URI of the source file)",
        "destinationFolder" to "String (Destination folder path)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        val dest = args["destinationFolder"]
        return uri is String && uri.isNotBlank() && dest is String && dest.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Both 'uri' and 'destinationFolder' parameters are required.")
        }
        val uri = args["uri"] as String
        val dest = args["destinationFolder"] as String

        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "File '$uri' is not indexed.")

        val time = measureTimeMillis {
            val pendingAction = PendingFileAction(
                type = FileOperationType.COPY,
                sourceUris = listOf(uri),
                destination = dest,
                description = "Copy '${target.displayName}' to '$dest'",
                isDestructive = false
            )
            ActionConfirmationManager.stageAction(pendingAction)
        }

        val resultJson = JSONObject().apply {
            put("actionRequired", "USER_CONFIRMATION")
            put("operation", "copy_file")
            put("targetFile", target.displayName)
            put("destinationFolder", dest)
            put("status", "STAGED_AWAITING_CONFIRMATION")
            put("preview", "Prepared to copy '${target.displayName}' to '$dest'. Waiting for user confirmation.")
        }

        return ToolResult(
            success = true,
            data = resultJson,
            metadata = mapOf("requiresConfirmation" to true),
            executionTimeMs = time
        )
    }
}

class DeleteFileTool(private val dao: FileDao) : Tool {
    override val name = "delete_file"
    override val description = "Proposes deleting a document file. Destructive action that strictly requires explicit user confirmation."
    override val parameters = mapOf("uri" to "String (URI of the file to delete)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Missing 'uri' parameter for deletion.")
        }
        val uri = args["uri"] as String
        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "File '$uri' is not indexed or cannot be deleted.")

        val time = measureTimeMillis {
            val pendingAction = PendingFileAction(
                type = FileOperationType.DELETE,
                sourceUris = listOf(uri),
                description = "Delete file '${target.displayName}' permanently",
                isDestructive = true
            )
            ActionConfirmationManager.stageAction(pendingAction)
        }

        val resultJson = JSONObject().apply {
            put("actionRequired", "USER_CONFIRMATION")
            put("operation", "delete_file")
            put("targetFile", target.displayName)
            put("isDestructive", true)
            put("status", "STAGED_AWAITING_CONFIRMATION")
            put("preview", "⚠️ WARNING: Prepared to permanently delete '${target.displayName}'. Explicit user confirmation required.")
        }

        return ToolResult(
            success = true,
            data = resultJson,
            metadata = mapOf("requiresConfirmation" to true, "isDestructive" to true),
            executionTimeMs = time
        )
    }
}

class OrganizeFilesTool(private val dao: FileDao) : Tool {
    override val name = "organize_files"
    override val description = "Proposes organizing multiple matching files into a destination folder. Requires user confirmation."
    override val parameters = mapOf(
        "uris" to "List<String> (List of document URIs to organize)",
        "destinationFolder" to "String (Target folder to organize files into)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val dest = args["destinationFolder"]
        val uris = args["uris"]
        return dest is String && dest.isNotBlank() && (uris is List<*> || uris is JSONArray || uris is String)
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Both 'uris' and 'destinationFolder' parameters are required.")
        }
        val dest = args["destinationFolder"] as String
        val rawUris = args["uris"]

        val urisList: List<String> = when (rawUris) {
            is List<*> -> rawUris.mapNotNull { it?.toString() }
            is JSONArray -> (0 until rawUris.length()).map { rawUris.getString(it) }
            is String -> rawUris.split(",").map { it.trim() }
            else -> emptyList()
        }

        if (urisList.isEmpty()) {
            return ToolResult(success = false, error = "No valid file URIs provided to organize.")
        }

        val allFiles = dao.getAllFilesSync()
        val matchedFiles = allFiles.filter { urisList.contains(it.uri) }
        if (matchedFiles.isEmpty()) {
            return ToolResult(success = false, error = "None of the specified files are indexed in the database.")
        }

        val time = measureTimeMillis {
            val pendingAction = PendingFileAction(
                type = FileOperationType.ORGANIZE,
                sourceUris = matchedFiles.map { it.uri },
                destination = dest,
                description = "Move ${matchedFiles.size} files to '$dest'",
                isDestructive = false
            )
            ActionConfirmationManager.stageAction(pendingAction)
        }

        val resultJson = JSONObject().apply {
            put("actionRequired", "USER_CONFIRMATION")
            put("operation", "organize_files")
            put("fileCount", matchedFiles.size)
            put("files", JSONArray(matchedFiles.map { it.displayName }))
            put("destinationFolder", dest)
            put("status", "STAGED_AWAITING_CONFIRMATION")
            put("preview", "I found ${matchedFiles.size} matching files. Move them to '$dest'? Awaiting confirmation.")
        }

        return ToolResult(
            success = true,
            data = resultJson,
            metadata = mapOf("requiresConfirmation" to true),
            executionTimeMs = time
        )
    }
}
