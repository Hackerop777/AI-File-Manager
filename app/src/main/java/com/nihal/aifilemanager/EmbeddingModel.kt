package com.nihal.aifilemanager

interface EmbeddingModel {
    val dimension: Int
    val isInitialized: Boolean
    fun initialize(modelPath: String): Boolean
    fun getEmbedding(text: String): FloatArray?
    fun close()
}
