package com.nihal.aifilemanager

import java.io.File

object IndexingPolicyEngine {

    private val textExtensions = setOf("txt", "doc", "docx", "rtf", "odt", "md", "tex", "log")
    private val spreadsheetExtensions = setOf("csv", "tsv", "xls", "xlsx", "ods")
    private val codeExtensions = setOf("kt", "java", "py", "js", "ts", "cpp", "c", "h", "cs", "html", "css", "json", "xml", "sh", "sql", "yaml", "yml", "gradle")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "svg", "raw")
    private val videoExtensions = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "flv")
    private val audioExtensions = setOf("mp3", "wav", "m4a", "flac", "aac", "ogg", "opus")
    private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
    private val binaryExtensions = setOf("apk", "exe", "bin", "iso", "so", "dex", "jar", "class", "dll")

    /**
     * Deterministically classifies any file into its ContentClass.
     */
    fun classifyFile(filename: String): ContentClass {
        val ext = filename.substringAfterLast(".", "").lowercase()
        return when {
            ext == "pdf" -> ContentClass.PDF_TEXT
            textExtensions.contains(ext) -> ContentClass.TEXT_DOCUMENT
            spreadsheetExtensions.contains(ext) -> ContentClass.SPREADSHEET
            codeExtensions.contains(ext) -> ContentClass.CODE
            imageExtensions.contains(ext) -> ContentClass.IMAGE
            videoExtensions.contains(ext) -> ContentClass.VIDEO
            audioExtensions.contains(ext) -> ContentClass.AUDIO
            archiveExtensions.contains(ext) -> ContentClass.ARCHIVE
            binaryExtensions.contains(ext) -> ContentClass.BINARY
            else -> ContentClass.UNKNOWN
        }
    }

    /**
     * Determines the IndexingMode based on ContentClass, file size, and configuration policy.
     */
    fun determineIndexingMode(
        contentClass: ContentClass,
        fileSizeBytes: Long,
        config: IndexingPolicyConfig = IndexingPolicyConfig()
    ): IndexingMode {
        // Enforce maximum file size guardrail for deep parsing
        if (fileSizeBytes > config.maxFullContentSizeBytes) {
            return IndexingMode.METADATA_ONLY
        }

        return when (contentClass) {
            ContentClass.TEXT_DOCUMENT, ContentClass.PDF_TEXT -> IndexingMode.FULL_CONTENT
            ContentClass.SPREADSHEET -> IndexingMode.STRUCTURED_CONTENT
            ContentClass.CODE -> if (config.enableCodeIndexing) IndexingMode.CODE_CONTENT else IndexingMode.METADATA_ONLY
            ContentClass.PDF_SCANNED -> if (config.isOcrEnabled) IndexingMode.FULL_CONTENT else IndexingMode.METADATA_ONLY
            ContentClass.IMAGE, ContentClass.VIDEO -> if (config.enableMediaMetadata) IndexingMode.METADATA_ONLY else IndexingMode.IGNORED
            ContentClass.AUDIO -> if (config.enableAudioMetadata) IndexingMode.METADATA_ONLY else IndexingMode.IGNORED
            ContentClass.ARCHIVE -> if (config.enableArchiveMetadata) IndexingMode.METADATA_ONLY else IndexingMode.IGNORED
            ContentClass.BINARY, ContentClass.UNKNOWN -> IndexingMode.METADATA_ONLY
        }
    }

    /**
     * Resolves standard MIME type for any content class and extension.
     */
    fun resolveMimeType(filename: String, contentClass: ContentClass): String {
        val ext = filename.substringAfterLast(".", "").lowercase()
        return when (contentClass) {
            ContentClass.PDF_TEXT, ContentClass.PDF_SCANNED -> "application/pdf"
            ContentClass.TEXT_DOCUMENT -> when (ext) {
                "doc", "docx" -> "application/msword"
                "md" -> "text/markdown"
                else -> "text/plain"
            }
            ContentClass.SPREADSHEET -> when (ext) {
                "csv" -> "text/csv"
                "tsv" -> "text/tab-separated-values"
                "xls", "xlsx" -> "application/vnd.ms-excel"
                else -> "text/csv"
            }
            ContentClass.CODE -> "text/plain"
            ContentClass.IMAGE -> "image/$ext"
            ContentClass.VIDEO -> "video/$ext"
            ContentClass.AUDIO -> "audio/$ext"
            ContentClass.ARCHIVE -> "application/zip"
            ContentClass.BINARY -> "application/octet-stream"
            ContentClass.UNKNOWN -> "application/octet-stream"
        }
    }
}
