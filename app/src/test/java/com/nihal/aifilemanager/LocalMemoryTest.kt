package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalMemoryTest {

    private val memoryStore = mutableMapOf<String, MemoryEntity>()
    private val mockDao = MockMemoryDao(memoryStore)
    private val memoryManager = LocalMemoryManager(mockDao)

    @Before
    fun setup() {
        memoryStore.clear()
    }

    @Test
    fun testMemoryImportanceEvaluationAndStorage() = runBlocking {
        // High importance preference should be saved
        val savedPref = memoryManager.remember(
            category = MemoryCategory.USER_PREFERENCE,
            key = "user.summary_style",
            content = "Always prefer concise bullet point summaries."
        )
        assertTrue(savedPref)
        assertNotNull(memoryStore["user.summary_style"])

        // Trivial noise should be rejected (< 0.4 score)
        val rejectedNoise = memoryManager.remember(
            category = MemoryCategory.IMPORTANT_FACT,
            key = "temp.noise",
            content = "hi"
        )
        assertFalse(rejectedNoise)
        assertFalse(memoryStore.containsKey("temp.noise"))
    }

    @Test
    fun testRelevanceBasedMemoryRetrieval() = runBlocking {
        // Store multiple distinct memories
        memoryManager.remember(
            category = MemoryCategory.PROJECT_CONTEXT,
            key = "project.campus_os",
            content = "Campus OS presentation and kernel architecture notes."
        )
        memoryManager.remember(
            category = MemoryCategory.USER_PREFERENCE,
            key = "user.theme",
            content = "User prefers dark mode UI."
        )
        memoryManager.remember(
            category = MemoryCategory.DECISION,
            key = "decision.retrieval_fusion",
            content = "Decided to use Reciprocal Rank Fusion for vector and keyword ranking."
        )

        // Query for "Campus OS" should prioritize project.campus_os
        val relevant = memoryManager.retrieveRelevantMemories("Find my Campus OS slides", topK = 2)
        assertTrue(relevant.isNotEmpty())
        assertEquals("project.campus_os", relevant.first().memoryKey)
        assertEquals(MemoryCategory.PROJECT_CONTEXT.name, relevant.first().category)
    }

    @Test
    fun testPromptContextFormatting() = runBlocking {
        val memories = listOf(
            MemoryEntity(
                id = 1,
                category = MemoryCategory.USER_PREFERENCE.name,
                memoryKey = "user.summary_style",
                content = "Prefers bullet points."
            ),
            MemoryEntity(
                id = 2,
                category = MemoryCategory.PROJECT_CONTEXT.name,
                memoryKey = "project.campus_os",
                content = "Campus OS research document."
            )
        )

        val formatted = memoryManager.formatPromptContext(memories)
        assertTrue(formatted.contains("Relevant Local Context:"))
        assertTrue(formatted.contains("[USER_PREFERENCE] user.summary_style: Prefers bullet points."))
        assertTrue(formatted.contains("[PROJECT_CONTEXT] project.campus_os: Campus OS research document."))
    }

    @Test
    fun testUserControlDeletionAndClearing() = runBlocking {
        memoryManager.remember(
            category = MemoryCategory.IMPORTANT_FACT,
            key = "fact.school",
            content = "User attends Engineering University."
        )
        memoryManager.remember(
            category = MemoryCategory.PROJECT_CONTEXT,
            key = "project.rag",
            content = "Building local RAG engine."
        )
        assertEquals(2, memoryStore.size)

        // Delete single key
        memoryManager.deleteMemoryByKey("fact.school")
        assertEquals(1, memoryStore.size)
        assertFalse(memoryStore.containsKey("fact.school"))

        // Clear all memories
        memoryManager.clearAllMemories()
        assertEquals(0, memoryStore.size)
    }

    private class MockMemoryDao(val store: MutableMap<String, MemoryEntity>) : MemoryDao {
        private var currentId = 1L

        override suspend fun insertMemory(memory: MemoryEntity): Long {
            val id = if (memory.id == 0L) currentId++ else memory.id
            val entity = memory.copy(id = id)
            store[memory.memoryKey] = entity
            return id
        }

        override suspend fun insertMemories(memories: List<MemoryEntity>) {
            memories.forEach { insertMemory(it) }
        }

        override suspend fun updateMemory(memory: MemoryEntity) {
            store[memory.memoryKey] = memory
        }

        override fun getAllMemories(): Flow<List<MemoryEntity>> = flow {
            emit(store.values.filter { !it.isArchived })
        }

        override suspend fun getAllMemoriesSync(): List<MemoryEntity> {
            return store.values.filter { !it.isArchived }
        }

        override suspend fun getMemoriesByCategory(category: String): List<MemoryEntity> {
            return store.values.filter { it.category == category && !it.isArchived }
        }

        override suspend fun getMemoryByKey(key: String): MemoryEntity? {
            return store[key]?.takeIf { !it.isArchived }
        }

        override suspend fun searchMemories(query: String): List<MemoryEntity> {
            return store.values.filter {
                (it.content.contains(query, ignoreCase = true) || it.memoryKey.contains(query, ignoreCase = true)) && !it.isArchived
            }
        }

        override suspend fun deleteMemoryById(id: Long) {
            val keyToRemove = store.entries.firstOrNull { it.value.id == id }?.key
            if (keyToRemove != null) store.remove(keyToRemove)
        }

        override suspend fun deleteMemoryByKey(key: String) {
            store.remove(key)
        }

        override suspend fun clearAllMemories() {
            store.clear()
        }

        override suspend fun archiveOldMemories(cutoffTime: Long) {
            for ((k, v) in store) {
                if (v.lastAccessed < cutoffTime && v.importanceScore < 0.7f) {
                    store[k] = v.copy(isArchived = true)
                }
            }
        }
    }
}
