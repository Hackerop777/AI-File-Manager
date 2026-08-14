package com.nihal.aifilemanager

object TextChunker {

    data class ChunkInfo(
        val text: String,
        val chunkIndex: Int,
        val pageNumber: Int = 0,
        val startOffset: Int = 0,
        val endOffset: Int = 0,
        val charCount: Int = 0,
        val contentType: String = "text"
    )

    /**
     * Structure-aware document chunker supporting:
     * - CSV/TSV (header-preserving row grouping)
     * - Markdown (heading and section boundaries)
     * - PDF (page-aware paragraph boundaries)
     * - Generic Text (sentence & paragraph sliding window fallback)
     */
    fun chunkDocument(
        text: String,
        filename: String = "",
        mimeType: String? = null,
        targetSize: Int = 500,
        overlap: Int = 50
    ): List<ChunkInfo> {
        if (text.isBlank()) return emptyList()

        val ext = filename.substringAfterLast(".", "").lowercase()

        return when {
            ext == "csv" || ext == "tsv" || mimeType == "text/csv" || mimeType == "text/tab-separated-values" -> {
                chunkTabularContent(text, ext == "tsv", targetSize)
            }
            ext == "md" || mimeType == "text/markdown" -> {
                chunkMarkdownContent(text, targetSize, overlap)
            }
            text.contains("[Page ") || text.contains("--- Page ") -> {
                chunkPageAwareDocument(text, targetSize, overlap)
            }
            else -> {
                chunkText(text, targetSize, overlap)
            }
        }
    }

    /**
     * CSV / TSV Chunker:
     * Preserves the header row and prepends it to each row group chunk.
     */
    private fun chunkTabularContent(text: String, isTsv: Boolean, targetSize: Int): List<ChunkInfo> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val header = lines.first()
        val dataRows = lines.drop(1)
        val chunks = mutableListOf<ChunkInfo>()

        if (dataRows.isEmpty()) {
            return listOf(ChunkInfo(text = header, chunkIndex = 0, charCount = header.length, contentType = "table_header"))
        }

        var chunkIndex = 0
        var currentChunkBuilder = StringBuilder()
        currentChunkBuilder.append("[Table Schema: ").append(header).append("]\n")

        var rowRangeStart = 1
        var currentRowCount = 0

        for (i in dataRows.indices) {
            val row = dataRows[i]
            if (currentChunkBuilder.length + row.length + 1 > targetSize && currentRowCount > 0) {
                val chunkStr = currentChunkBuilder.toString().trim()
                chunks.add(
                    ChunkInfo(
                        text = chunkStr,
                        chunkIndex = chunkIndex++,
                        charCount = chunkStr.length,
                        contentType = "csv_rows_$rowRangeStart-${rowRangeStart + currentRowCount - 1}"
                    )
                )
                currentChunkBuilder = StringBuilder()
                currentChunkBuilder.append("[Table Schema: ").append(header).append("]\n")
                rowRangeStart = i + 1
                currentRowCount = 0
            }
            currentChunkBuilder.append(row).append("\n")
            currentRowCount++
        }

        if (currentChunkBuilder.isNotEmpty() && currentRowCount > 0) {
            val chunkStr = currentChunkBuilder.toString().trim()
            chunks.add(
                ChunkInfo(
                    text = chunkStr,
                    chunkIndex = chunkIndex,
                    charCount = chunkStr.length,
                    contentType = "csv_rows_$rowRangeStart-${rowRangeStart + currentRowCount - 1}"
                )
            )
        }

        return chunks
    }

    /**
     * Markdown Chunker:
     * Splits cleanly on `#`, `##`, `###` headings and section paragraphs.
     */
    private fun chunkMarkdownContent(text: String, targetSize: Int, overlap: Int): List<ChunkInfo> {
        val sections = text.split(Regex("(?<=\\n)(?=#+\\s)"))
        val chunks = mutableListOf<ChunkInfo>()
        var chunkIndex = 0

        for (section in sections) {
            val trimmedSection = section.trim()
            if (trimmedSection.isEmpty()) continue

            if (trimmedSection.length <= targetSize) {
                chunks.add(
                    ChunkInfo(
                        text = trimmedSection,
                        chunkIndex = chunkIndex++,
                        charCount = trimmedSection.length,
                        contentType = "markdown_section"
                    )
                )
            } else {
                // Section exceeds targetSize, split by paragraphs
                val subChunks = chunkText(trimmedSection, targetSize, overlap)
                for (sub in subChunks) {
                    chunks.add(sub.copy(chunkIndex = chunkIndex++, contentType = "markdown_paragraph"))
                }
            }
        }

        return if (chunks.isNotEmpty()) chunks else chunkText(text, targetSize, overlap)
    }

    /**
     * Page-Aware Document Chunker:
     * Parses explicit page markers and preserves pageNumber on ChunkInfo.
     */
    private fun chunkPageAwareDocument(text: String, targetSize: Int, overlap: Int): List<ChunkInfo> {
        val pageRegex = Regex("\\[Page (\\d+)\\]|--- Page (\\d+) ---")
        val pages = text.split(pageRegex)
        val chunks = mutableListOf<ChunkInfo>()
        var chunkIndex = 0
        var pageNumber = 1

        val matches = pageRegex.findAll(text).toList()

        for (i in pages.indices) {
            val pageText = pages[i].trim()
            if (pageText.isEmpty()) continue

            if (i > 0 && i - 1 < matches.size) {
                val match = matches[i - 1]
                val numStr = match.groupValues.getOrNull(1)?.ifEmpty { null } ?: match.groupValues.getOrNull(2)
                pageNumber = numStr?.toIntOrNull() ?: (i + 1)
            }

            val pageChunks = chunkText(pageText, targetSize, overlap)
            for (pChunk in pageChunks) {
                chunks.add(
                    pChunk.copy(
                        chunkIndex = chunkIndex++,
                        pageNumber = pageNumber,
                        contentType = "pdf_page_$pageNumber"
                    )
                )
            }
        }

        return if (chunks.isNotEmpty()) chunks else chunkText(text, targetSize, overlap)
    }

    /**
     * Standard Paragraph and Sentence Sliding Window Fallback.
     */
    fun chunkText(
        text: String,
        targetSize: Int = 500,
        overlap: Int = 50
    ): List<ChunkInfo> {
        val chunks = mutableListOf<ChunkInfo>()
        if (text.isBlank()) return chunks

        val paragraphs = text.split(Regex("(\r?\n){2,}"))
        var currentChunkText = StringBuilder()
        var chunkIndex = 0
        var searchOffset = 0

        fun addChunk(chunkStr: String) {
            val cleanStr = chunkStr.trim()
            if (cleanStr.isEmpty()) return

            val foundIndex = text.indexOf(cleanStr, searchOffset)
            val start = if (foundIndex >= 0) foundIndex else searchOffset
            val end = start + cleanStr.length
            if (foundIndex >= 0) {
                searchOffset = foundIndex + 1
            }

            chunks.add(
                ChunkInfo(
                    text = cleanStr,
                    chunkIndex = chunkIndex++,
                    startOffset = start,
                    endOffset = end,
                    charCount = cleanStr.length
                )
            )
        }

        for (paragraph in paragraphs) {
            val trimmedParagraph = paragraph.trim()
            if (trimmedParagraph.isEmpty()) continue

            if (trimmedParagraph.length > targetSize) {
                if (currentChunkText.isNotEmpty()) {
                    addChunk(currentChunkText.toString())
                    currentChunkText = StringBuilder()
                }

                var offset = 0
                while (offset < trimmedParagraph.length) {
                    val end = minOf(offset + targetSize, trimmedParagraph.length)
                    val segment = trimmedParagraph.substring(offset, end)
                    addChunk(segment)
                    offset += (targetSize - overlap)
                }
            } else {
                if (currentChunkText.length + trimmedParagraph.length + 2 > targetSize && currentChunkText.isNotEmpty()) {
                    addChunk(currentChunkText.toString())

                    val prevStr = currentChunkText.toString().trim()
                    val overlapText = prevStr.takeLast(minOf(overlap, prevStr.length))
                    currentChunkText = StringBuilder(overlapText)
                    if (overlapText.isNotEmpty()) {
                        currentChunkText.append("\n\n")
                    }
                    currentChunkText.append(trimmedParagraph)
                } else {
                    if (currentChunkText.isNotEmpty()) {
                        currentChunkText.append("\n\n")
                    }
                    currentChunkText.append(trimmedParagraph)
                }
            }
        }

        if (currentChunkText.isNotEmpty()) {
            addChunk(currentChunkText.toString())
        }

        return chunks
    }
}
