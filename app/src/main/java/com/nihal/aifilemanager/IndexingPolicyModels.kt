package com.nihal.aifilemanager

enum class ContentClass {
    TEXT_DOCUMENT,
    PDF_TEXT,
    PDF_SCANNED,
    SPREADSHEET,
    CODE,
    IMAGE,
    VIDEO,
    AUDIO,
    ARCHIVE,
    BINARY,
    UNKNOWN
}

enum class IndexingMode {
    FULL_CONTENT,        // Extract text + chunk + semantic embeddings
    STRUCTURED_CONTENT,  // Header-preserving row chunking + embeddings
    CODE_CONTENT,        // Block/function-aware chunking + embeddings
    METADATA_ONLY,       // Filename, path, ext, size, date only (0 chunks)
    IGNORED              // Excluded from database index completely
}

data class IndexingPolicyConfig(
    val enableMediaMetadata: Boolean = true,      // Index images/videos as METADATA_ONLY
    val enableAudioMetadata: Boolean = true,      // Index audio as METADATA_ONLY
    val enableArchiveMetadata: Boolean = true,    // Index zips as METADATA_ONLY
    val enableCodeIndexing: Boolean = true,       // Index source code as CODE_CONTENT
    val maxFullContentSizeBytes: Long = 25 * 1024 * 1024L, // 25 MB max for full text parsing
    val isOcrEnabled: Boolean = false             // Default false (no OCR in this phase)
)

data class IndexingStats(
    var filesDiscovered: Int = 0,
    var filesEligibleFullContent: Int = 0,
    var filesMetadataOnly: Int = 0,
    var filesSkipped: Int = 0,
    var chunksCreated: Int = 0,
    var embeddingCount: Int = 0,
    var indexingTimeMs: Long = 0L,
    var storageEstimatedBytes: Long = 0L
)
