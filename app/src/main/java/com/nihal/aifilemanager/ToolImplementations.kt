package com.nihal.aifilemanager

import org.json.JSONArray
import org.json.JSONObject
import kotlin.system.measureTimeMillis

class SearchFilesTool(
    private val retrievalEngine: RetrievalEngine,
    private val onTraceCaptured: ((RetrievalTrace) -> Unit)? = null
) : Tool {
    override val name = "search_files"
    override val description = "Searches for indexed documents using hybrid semantic and keyword matching."
    override val parameters = mapOf("query" to "String (keywords or phrases to search)")

    override fun validate(args: Map<String, Any>): Boolean {
        val query = args["query"]
        return query is String && query.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid query parameter supplied.")
        }
        val query = args["query"] as String
        var results: List<FileEntity>
        var retrievalTrace: RetrievalTrace? = null
        val time = measureTimeMillis {
            if (retrievalEngine is LocalRetrievalEngine) {
                val (res, trace) = retrievalEngine.searchWithTrace(query)
                results = res
                retrievalTrace = trace
                onTraceCaptured?.invoke(trace)
            } else {
                results = retrievalEngine.searchSync(query)
            }
        }

        val jsonArray = JSONArray()
        for (file in results) {
            jsonArray.put(JSONObject().apply {
                put("id", file.id)
                put("uri", file.uri)
                put("displayName", file.displayName)
                put("category", file.category)
                put("summary", file.summary)
            })
        }

        return ToolResult(
            success = true,
            data = JSONObject().put("files", jsonArray),
            metadata = if (retrievalTrace != null) mapOf("retrievalTrace" to retrievalTrace!!) else emptyMap(),
            executionTimeMs = time
        )
    }
}

class SearchContentTool(private val dao: FileDao) : Tool {
    override val name = "search_content"
    override val description = "Searches inside document chunk text content for exact matching keywords."
    override val parameters = mapOf("query" to "String (space-separated keywords)")

    override fun validate(args: Map<String, Any>): Boolean {
        val query = args["query"]
        return query is String && query.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid query parameter supplied.")
        }
        val query = args["query"] as String
        var matches: List<ChunkEntity>
        val time = measureTimeMillis {
            val allChunks = dao.getAllChunksSync()
            val tokens = query.lowercase().split(" ").filter { it.isNotBlank() }
            matches = allChunks.filter { chunk ->
                tokens.any { token -> chunk.text.lowercase().contains(token) }
            }.take(10)
        }

        val allFiles = dao.getAllFilesSync().associateBy { it.id }
        val jsonArray = JSONArray()
        for (chunk in matches) {
            val file = allFiles[chunk.fileId]
            jsonArray.put(JSONObject().apply {
                put("chunkIndex", chunk.chunkIndex)
                put("fileName", file?.displayName ?: "Unknown")
                put("fileUri", file?.uri ?: "Unknown")
                put("text", chunk.text.take(300))
            })
        }

        return ToolResult(
            success = true,
            data = JSONObject().put("matches", jsonArray),
            executionTimeMs = time
        )
    }
}

class ReadFileTool(private val dao: FileDao) : Tool {
    override val name = "read_file"
    override val description = "Reads the full text contents of a secure indexed document. Limited to 15,000 characters."
    override val parameters = mapOf("uri" to "String (absolute path of the document)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid uri parameter supplied.")
        }
        val uri = args["uri"] as String
        var content = ""
        val time = measureTimeMillis {
            val allFiles = dao.getAllFilesSync()
            val target = allFiles.find { it.uri == uri }
            if (target == null) {
                content = "Security Error: Attempted to access unindexed or restricted document path."
            } else {
                content = if (target.isAccessible) {
                    target.content.take(15000)
                } else {
                    "File is not accessible due to system permission restrictions."
                }
            }
        }

        val success = !content.startsWith("Security Error")
        return ToolResult(
            success = success,
            data = JSONObject().put("content", content),
            error = if (!success) content else null,
            executionTimeMs = time
        )
    }
}

class GetFileMetadataTool(private val dao: FileDao) : Tool {
    override val name = "get_file_metadata"
    override val description = "Fetches comprehensive metadata for a specific document file."
    override val parameters = mapOf("uri" to "String (absolute path of the document)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid uri parameter supplied.")
        }
        val uri = args["uri"] as String
        var resultObj: JSONObject? = null
        val time = measureTimeMillis {
            val allFiles = dao.getAllFilesSync()
            val target = allFiles.find { it.uri == uri }
            if (target != null) {
                resultObj = JSONObject().apply {
                    put("id", target.id)
                    put("uri", target.uri)
                    put("displayName", target.displayName)
                    put("mimeType", target.mimeType ?: "Unknown")
                    put("sizeBytes", target.size)
                    put("lastModified", target.lastModified)
                    put("location", target.location)
                    put("indexingStatus", target.indexingStatus)
                    put("summary", target.summary)
                    put("keywords", target.keywords)
                    put("category", target.category)
                }
            }
        }

        return ToolResult(
            success = resultObj != null,
            data = resultObj ?: JSONObject(),
            error = if (resultObj == null) "File metadata not found in database index." else null,
            executionTimeMs = time
        )
    }
}
