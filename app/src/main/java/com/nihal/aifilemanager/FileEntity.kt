package com.nihal.aifilemanager

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "indexed_files")
data class FileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val displayName: String,
    val mimeType: String?,
    val size: Long,
    val lastModified: Long,
    val content: String = "",
    
    // AI Metadata Cache
    val summary: String = "",
    val keywords: String = "", // comma-separated keywords
    val category: String = "General",
    val entities: String = "", // comma-separated entities

    // Serialized 768 float vector
    val embedding: String = "" // comma-separated float string (e.g. "-0.012,0.312,...")
)
