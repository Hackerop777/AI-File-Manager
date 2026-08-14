package com.nihal.aifilemanager

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "file_chunks",
    foreignKeys = [
        ForeignKey(
            entity = FileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["fileId"])]
)
data class ChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileId: Long,
    val chunkIndex: Int,
    val text: String,
    val pageNumber: Int = 0,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val charCount: Int = 0,
    val embedding: String = "" // comma-separated vector representation
)
