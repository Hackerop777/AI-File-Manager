package com.nihal.aifilemanager

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_messages")
data class DbChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val isUser: Boolean,
    val imageUri: String? = null,
    val referencedFileIds: String = "" // comma-separated list of IDs (e.g. "1,3,4")
)
