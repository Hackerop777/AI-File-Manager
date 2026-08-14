package com.nihal.aifilemanager

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.system.measureTimeMillis

class FindSimilarFilesTool(
    private val dao: FileDao,
    private val embeddingModel: EmbeddingModel? = null
) : Tool {
    override val name = "find_similar_files"
    override val description = "Finds documents semantically or content-wise similar to a given indexed document."
    override val parameters = mapOf("uri" to "String (URI or path of the reference document)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid or missing 'uri' parameter.")
        }
        val uri = args["uri"] as String
        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "Reference file '$uri' is not indexed in the database.")

        var similarFilesJson = JSONArray()
        val time = measureTimeMillis {
            val targetEmbedding = parseEmbedding(target.embedding)
            val targetKeywords = target.keywords.lowercase().split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()

            val scored = allFiles.filter { it.id != target.id }.map { other ->
                var score = 0f
                val otherEmbedding = parseEmbedding(other.embedding)
                if (targetEmbedding != null && otherEmbedding != null) {
                    val sim = computeDotProduct(targetEmbedding, otherEmbedding)
                    score += sim * 0.70f
                }

                // Keyword overlap score (30%)
                val otherKeywords = other.keywords.lowercase().split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
                if (targetKeywords.isNotEmpty() && otherKeywords.isNotEmpty()) {
                    val intersection = targetKeywords.intersect(otherKeywords).size
                    val union = targetKeywords.union(otherKeywords).size
                    if (union > 0) {
                        score += (intersection.toFloat() / union) * 0.30f
                    }
                }

                Triple(other, score, targetKeywords.intersect(otherKeywords))
            }.filter { it.second > 0.25f }
             .sortedByDescending { it.second }
             .take(5)

            for ((file, score, commonKw) in scored) {
                similarFilesJson.put(JSONObject().apply {
                    put("id", file.id)
                    put("displayName", file.displayName)
                    put("uri", file.uri)
                    put("similarityScore", String.format("%.2f", score))
                    put("commonKeywords", JSONArray(commonKw))
                    put("category", file.category)
                })
            }
        }

        return ToolResult(
            success = true,
            data = JSONObject().put("similarFiles", similarFilesJson),
            executionTimeMs = time
        )
    }

    private fun parseEmbedding(embeddingStr: String): FloatArray? {
        if (embeddingStr.isBlank()) return null
        return try {
            embeddingStr.split(",").map { it.toFloat() }.toFloatArray()
        } catch (e: Exception) {
            null
        }
    }

    private fun computeDotProduct(v1: FloatArray, v2: FloatArray): Float {
        var dot = 0f
        var n1 = 0f
        var n2 = 0f
        val len = minOf(v1.size, v2.size)
        for (i in 0 until len) {
            dot += v1[i] * v2[i]
            n1 += v1[i] * v1[i]
            n2 += v2[i] * v2[i]
        }
        val denom = sqrt(n1.toDouble()) * sqrt(n2.toDouble())
        return if (denom > 0.0) (dot / denom).toFloat() else 0f
    }
}

class FindDuplicatesTool(private val dao: FileDao) : Tool {
    override val name = "find_duplicates"
    override val description = "Scans indexed files for exact or near-identical duplicate copies to identify wasted space."
    override val parameters = mapOf("uri" to "String (optional: specific file URI to check duplicates for; if omitted, scans all files)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri == null || (uri is String && uri.isNotBlank())
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        val targetUri = args["uri"] as? String
        val allFiles = dao.getAllFilesSync()
        if (allFiles.isEmpty()) {
            return ToolResult(success = true, data = JSONObject().put("duplicateGroups", JSONArray()).put("totalWastedBytes", 0))
        }

        val groupsJson = JSONArray()
        var totalWastedBytes = 0L

        val time = measureTimeMillis {
            fun computeContentHash(content: String): String {
                if (content.isBlank()) return ""
                val md = MessageDigest.getInstance("SHA-256")
                val bytes = md.digest(content.toByteArray(Charsets.UTF_8))
                return bytes.joinToString("") { "%02x".format(it) }
            }

            if (targetUri != null) {
                val target = allFiles.find { it.uri == targetUri }
                    ?: return ToolResult(success = false, error = "File '$targetUri' is not in the database index.")

                val targetHash = computeContentHash(target.content)
                val dupes = allFiles.filter { other ->
                    other.id != target.id && (
                        (targetHash.isNotEmpty() && computeContentHash(other.content) == targetHash) ||
                        (target.size == other.size && target.displayName.equals(other.displayName, ignoreCase = true))
                    )
                }

                if (dupes.isNotEmpty()) {
                    val wasted = dupes.sumOf { it.size }
                    totalWastedBytes += wasted
                    groupsJson.put(JSONObject().apply {
                        put("primaryFile", target.displayName)
                        put("primaryUri", target.uri)
                        put("duplicateCount", dupes.size)
                        put("wastedBytes", wasted)
                        put("duplicates", JSONArray(dupes.map { it.uri }))
                    })
                }
            } else {
                // Group all files by content hash or (size + name)
                val contentGroups = allFiles.groupBy { file ->
                    val hash = computeContentHash(file.content)
                    if (hash.isNotEmpty()) hash else "${file.size}_${file.displayName.lowercase()}"
                }

                for ((_, group) in contentGroups) {
                    if (group.size > 1) {
                        val primary = group.first()
                        val duplicates = group.drop(1)
                        val wasted = duplicates.sumOf { it.size }
                        totalWastedBytes += wasted

                        groupsJson.put(JSONObject().apply {
                            put("primaryFile", primary.displayName)
                            put("primaryUri", primary.uri)
                            put("duplicateCount", duplicates.size)
                            put("wastedBytes", wasted)
                            put("duplicates", JSONArray(duplicates.map { it.uri }))
                        })
                    }
                }
            }
        }

        return ToolResult(
            success = true,
            data = JSONObject().apply {
                put("duplicateGroups", groupsJson)
                put("totalWastedBytes", totalWastedBytes)
                put("totalWastedFormatted", String.format("%.2f KB", totalWastedBytes / 1024f))
            },
            executionTimeMs = time
        )
    }
}

class CompareFilesTool(private val dao: FileDao) : Tool {
    override val name = "compare_files"
    override val description = "Performs a deterministic structural, textual, and semantic diff between two documents."
    override val parameters = mapOf(
        "uri1" to "String (URI of the first document)",
        "uri2" to "String (URI of the second document)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val u1 = args["uri1"]
        val u2 = args["uri2"]
        return u1 is String && u1.isNotBlank() && u2 is String && u2.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Both 'uri1' and 'uri2' string parameters are required.")
        }
        val uri1 = args["uri1"] as String
        val uri2 = args["uri2"] as String

        val allFiles = dao.getAllFilesSync()
        val file1 = allFiles.find { it.uri == uri1 }
            ?: return ToolResult(success = false, error = "Document 1 '$uri1' not found in database.")
        val file2 = allFiles.find { it.uri == uri2 }
            ?: return ToolResult(success = false, error = "Document 2 '$uri2' not found in database.")

        var resultJson: JSONObject? = null
        val time = measureTimeMillis {
            val lines1 = file1.content.lines().map { it.trim() }.filter { it.isNotBlank() }.toSet()
            val lines2 = file2.content.lines().map { it.trim() }.filter { it.isNotBlank() }.toSet()

            val commonLines = lines1.intersect(lines2)
            val uniqueTo1 = lines1.subtract(lines2)
            val uniqueTo2 = lines2.subtract(lines1)

            val tokens1 = file1.content.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
            val tokens2 = file2.content.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()

            val tokenIntersection = tokens1.intersect(tokens2).size
            val tokenUnion = tokens1.union(tokens2).size
            val jaccardSim = if (tokenUnion > 0) tokenIntersection.toFloat() / tokenUnion else 1.0f

            resultJson = JSONObject().apply {
                put("file1", file1.displayName)
                put("file2", file2.displayName)
                put("jaccardWordSimilarity", String.format("%.2f%%", jaccardSim * 100))
                put("sizeDifferenceBytes", kotlin.math.abs(file1.size - file2.size))
                put("commonLinesCount", commonLines.size)
                put("uniqueLinesCountFile1", uniqueTo1.size)
                put("uniqueLinesCountFile2", uniqueTo2.size)
                put("uniqueSampleLinesFile1", JSONArray(uniqueTo1.take(3)))
                put("uniqueSampleLinesFile2", JSONArray(uniqueTo2.take(3)))
                put("isIdenticalContent", uniqueTo1.isEmpty() && uniqueTo2.isEmpty() && lines1.isNotEmpty())
            }
        }

        return ToolResult(
            success = true,
            data = resultJson ?: JSONObject(),
            executionTimeMs = time
        )
    }
}

class SummarizeDocumentTool(private val dao: FileDao) : Tool {
    override val name = "summarize_document"
    override val description = "Extracts precomputed summaries, key themes, and salient extractive sentences from a document."
    override val parameters = mapOf("uri" to "String (URI of the document)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid or missing 'uri' parameter.")
        }
        val uri = args["uri"] as String
        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "Document '$uri' is not indexed.")

        var resultJson: JSONObject? = null
        val time = measureTimeMillis {
            // Extractive summary: pick top 3 most significant sentences based on keyword frequencies
            val sentences = target.content.split(Regex("(?<=[.!?])\\s+"))
                .map { it.trim() }
                .filter { it.length > 20 }

            val wordFreq = mutableMapOf<String, Int>()
            val stopWords = setOf("the", "and", "this", "that", "with", "from", "for", "have", "were", "they", "will", "what")
            for (w in target.content.lowercase().split(Regex("\\W+"))) {
                if (w.length > 3 && !stopWords.contains(w)) {
                    wordFreq[w] = (wordFreq[w] ?: 0) + 1
                }
            }

            val scoredSentences = sentences.map { s ->
                var score = 0
                for (w in s.lowercase().split(Regex("\\W+"))) {
                    score += wordFreq[w] ?: 0
                }
                Pair(s, score)
            }.sortedByDescending { it.second }.take(3).map { it.first }

            resultJson = JSONObject().apply {
                put("displayName", target.displayName)
                put("category", target.category)
                put("cachedSummary", target.summary.ifBlank { "No cached summary available" })
                put("keywords", target.keywords)
                put("keyExtractedSentences", JSONArray(scoredSentences))
                put("totalLengthChars", target.content.length)
            }
        }

        return ToolResult(
            success = true,
            data = resultJson ?: JSONObject(),
            executionTimeMs = time
        )
    }
}

class ExtractTablesTool(private val dao: FileDao) : Tool {
    override val name = "extract_tables"
    override val description = "Deterministically extracts structured tabular data (CSV, TSV, tables) and calculates statistical column aggregates."
    override val parameters = mapOf("uri" to "String (URI of the spreadsheet or tabular document)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid or missing 'uri' parameter.")
        }
        val uri = args["uri"] as String
        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "Document '$uri' is not indexed.")

        var resultJson: JSONObject? = null
        val time = measureTimeMillis {
            val lines = target.content.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) {
                resultJson = JSONObject().apply {
                    put("tableDetected", false)
                    put("message", "Document is empty.")
                }
                return@measureTimeMillis
            }

            // Determine delimiter: CSV (','), TSV ('\t'), or Markdown ('|')
            val sample = lines.take(5)
            val isPipe = sample.count { it.startsWith("|") && it.endsWith("|") } >= 2
            val isTab = sample.count { it.contains("\t") } >= 2
            val isComma = sample.count { it.count { c -> c == ',' } >= 2 } >= 2

            val rows: List<List<String>> = when {
                isPipe -> lines.filter { it.startsWith("|") && !it.contains("---") }.map { line ->
                    line.trim('|').split("|").map { it.trim() }
                }
                isTab -> lines.map { it.split("\t").map { col -> col.trim() } }
                isComma -> lines.map { it.split(",").map { col -> col.trim() } }
                else -> emptyList()
            }

            if (rows.size < 2) {
                resultJson = JSONObject().apply {
                    put("tableDetected", false)
                    put("message", "No structured tabular or CSV patterns detected in this file.")
                }
                return@measureTimeMillis
            }

            val headers = rows.first()
            val dataRows = rows.drop(1)

            val statsObj = JSONObject()
            headers.forEachIndexed { colIdx, headerName ->
                val values = dataRows.mapNotNull { row ->
                    if (colIdx < row.size) row[colIdx].toDoubleOrNull() else null
                }
                if (values.size >= 2) {
                    val count = values.size
                    val sum = values.sum()
                    val mean = sum / count
                    val min = values.minOrNull() ?: 0.0
                    val max = values.maxOrNull() ?: 0.0

                    statsObj.put(headerName.ifBlank { "Column_$colIdx" }, JSONObject().apply {
                        put("type", "numeric")
                        put("count", count)
                        put("sum", sum)
                        put("mean", String.format("%.2f", mean))
                        put("min", min)
                        put("max", max)
                    })
                } else {
                    statsObj.put(headerName.ifBlank { "Column_$colIdx" }, JSONObject().apply {
                        put("type", "text")
                        put("count", dataRows.size)
                    })
                }
            }

            resultJson = JSONObject().apply {
                put("tableDetected", true)
                put("format", if (isPipe) "Markdown Table" else if (isTab) "TSV" else "CSV")
                put("headers", JSONArray(headers))
                put("rowCount", dataRows.size)
                put("sampleRows", JSONArray(dataRows.take(3).map { JSONArray(it) }))
                put("columnStatistics", statsObj)
            }
        }

        return ToolResult(
            success = true,
            data = resultJson ?: JSONObject(),
            executionTimeMs = time
        )
    }
}

class AnalyzeFileTool(private val dao: FileDao) : Tool {
    override val name = "analyze_file"
    override val description = "Performs deterministic comprehensive structural and linguistic analysis of an indexed document."
    override val parameters = mapOf("uri" to "String (URI of the document)")

    override fun validate(args: Map<String, Any>): Boolean {
        val uri = args["uri"]
        return uri is String && uri.isNotBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        if (!validate(args)) {
            return ToolResult(success = false, error = "Invalid or missing 'uri' parameter.")
        }
        val uri = args["uri"] as String
        val allFiles = dao.getAllFilesSync()
        val target = allFiles.find { it.uri == uri }
            ?: return ToolResult(success = false, error = "Document '$uri' not found in database.")

        var resultObj: JSONObject? = null
        val time = measureTimeMillis {
            val content = target.content
            val words = content.split(Regex("\\s+")).filter { it.isNotBlank() }
            val wordCount = words.size
            val charCount = content.length
            val lineCount = content.lines().size
            val estimatedReadingTimeMin = ceil(wordCount / 200.0).toInt()

            val stopWords = setOf("the", "and", "this", "that", "with", "from", "for", "have", "were", "they", "will", "what", "about", "there")
            val topKeywords = words.map { it.lowercase().replace(Regex("[^a-z0-9]"), "") }
                .filter { it.length > 3 && !stopWords.contains(it) }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(5)
                .map { "${it.key} (${it.value}x)" }

            resultObj = JSONObject().apply {
                put("displayName", target.displayName)
                put("uri", target.uri)
                put("mimeType", target.mimeType ?: "Unknown")
                put("category", target.category)
                put("sizeBytes", target.size)
                put("wordCount", wordCount)
                put("characterCount", charCount)
                put("lineCount", lineCount)
                put("estimatedReadingTimeMinutes", estimatedReadingTimeMin)
                put("topKeywords", JSONArray(topKeywords))
                put("indexingStatus", target.indexingStatus)
            }
        }

        return ToolResult(
            success = true,
            data = resultObj ?: JSONObject(),
            executionTimeMs = time
        )
    }
}
