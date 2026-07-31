package com.nihal.aifilemanager

data class ChatMessage(
    val text: String,
    val isUser: Boolean,
    val referencedFiles: List<FileEntity> = emptyList(),
    val imageUri: String? = null // local image URI if attached
)
