package com.nihal.aifilemanager

data class SearchResult(
    val file: FileEntity,
    val relevanceScore: Double = 0.0,
    val matchReason: String = ""
)
