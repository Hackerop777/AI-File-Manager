package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow

interface RetrievalEngine {
    fun search(query: String): Flow<List<FileEntity>>
    suspend fun searchSync(query: String): List<FileEntity>
}
