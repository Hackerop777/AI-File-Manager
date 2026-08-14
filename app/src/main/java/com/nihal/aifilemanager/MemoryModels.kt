package com.nihal.aifilemanager

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MemoryCategory {
    USER_PREFERENCE,   // e.g. prefers concise summaries, dark mode, bullet points
    PROJECT_CONTEXT,   // e.g. active project "Campus OS", related root folders
    TASK_CONTEXT,      // e.g. preparing presentation for Friday review
    IMPORTANT_FACT,    // e.g. user is building on-device Android agents
    RECENT_ACTIVITY,   // e.g. compared campus_v1.pdf with campus_v2.pdf
    DECISION,          // e.g. decided to keep RRF as primary fusion method
    FILE_RELATIONSHIP  // e.g. presentation depends on README.md and architecture docs
}

@Entity(tableName = "local_memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val category: String,           // MemoryCategory.name
    val memoryKey: String,          // Key identifier (e.g. "project.campus_os")
    val content: String,            // Stored memory text / fact
    val importanceScore: Float = 0.5f, // 0.0 to 1.0 threshold
    val confidence: Float = 1.0f,
    val source: String = "user_explicit", // "user_explicit" or "agent_inferred"
    val timestamp: Long = System.currentTimeMillis(),
    val lastAccessed: Long = System.currentTimeMillis(),
    val accessCount: Int = 1,
    val isArchived: Boolean = false
)
