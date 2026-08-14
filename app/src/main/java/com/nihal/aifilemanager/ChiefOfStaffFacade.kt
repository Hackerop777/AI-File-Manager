package com.nihal.aifilemanager

class ChiefOfStaffFacade(
    val embeddingModel: EmbeddingModel,
    val reasoningModel: ReasoningModel,
    val fileIndexer: FileIndexer,
    val retrievalEngine: RetrievalEngine,
    val toolDispatcher: ToolDispatcher
)
