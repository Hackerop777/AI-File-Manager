package com.nihal.aifilemanager

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

enum class FileOperationType(val displayName: String, val isDestructive: Boolean) {
    RENAME("Rename File", false),
    MOVE("Move File", false),
    COPY("Copy File", false),
    DELETE("Delete File", true),
    ORGANIZE("Organize Files", false)
}

data class PendingFileAction(
    val actionId: String = UUID.randomUUID().toString(),
    val type: FileOperationType,
    val sourceUris: List<String>,
    val destination: String? = null,
    val description: String,
    val isDestructive: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class FileOperationResult(
    val success: Boolean,
    val affectedUris: List<String>,
    val message: String,
    val error: String? = null
)

object ActionConfirmationManager {
    private val _pendingAction = MutableStateFlow<PendingFileAction?>(null)
    val pendingAction: StateFlow<PendingFileAction?> = _pendingAction.asStateFlow()

    @Synchronized
    fun stageAction(action: PendingFileAction) {
        _pendingAction.value = action
    }

    @Synchronized
    fun clearPendingAction() {
        _pendingAction.value = null
    }

    /**
     * Executes the currently staged action with filesystem and database synchronization.
     */
    suspend fun executeConfirmedAction(dao: FileDao): FileOperationResult {
        val action = _pendingAction.value
            ?: return FileOperationResult(false, emptyList(), "No pending action found to execute.")

        val successList = mutableListOf<String>()
        val failedList = mutableListOf<String>()

        try {
            when (action.type) {
                FileOperationType.RENAME -> {
                    val srcUri = action.sourceUris.firstOrNull()
                        ?: return FileOperationResult(false, emptyList(), "Missing source file URI.")
                    val newName = action.destination
                        ?: return FileOperationResult(false, emptyList(), "Missing new filename.")

                    val srcFile = File(srcUri)
                    if (!srcFile.exists()) {
                        // Virtual/Mock or Real Check
                        dao.updateFileUri(srcUri, srcUri.substringBeforeLast("/") + "/" + newName, newName)
                        successList.add(srcUri)
                    } else {
                        val parent = srcFile.parentFile ?: File("/")
                        val destFile = File(parent, newName)
                        if (destFile.exists()) {
                            return FileOperationResult(false, emptyList(), "Destination file '$newName' already exists.")
                        }
                        val renamed = srcFile.renameTo(destFile)
                        if (renamed) {
                            dao.updateFileUri(srcUri, destFile.absolutePath, newName)
                            successList.add(destFile.absolutePath)
                        } else {
                            failedList.add(srcUri)
                        }
                    }
                }

                FileOperationType.MOVE -> {
                    val destFolder = action.destination
                        ?: return FileOperationResult(false, emptyList(), "Missing destination folder.")
                    val targetDir = File(destFolder)
                    if (!targetDir.exists()) {
                        targetDir.mkdirs()
                    }

                    for (uri in action.sourceUris) {
                        val srcFile = File(uri)
                        if (srcFile.exists()) {
                            val destFile = File(targetDir, srcFile.name)
                            if (srcFile.renameTo(destFile)) {
                                dao.updateFileLocation(uri, destFile.absolutePath, destFolder)
                                successList.add(destFile.absolutePath)
                            } else {
                                failedList.add(uri)
                            }
                        } else {
                            val newUri = "$destFolder/${uri.substringAfterLast("/")}"
                            dao.updateFileLocation(uri, newUri, destFolder)
                            successList.add(newUri)
                        }
                    }
                }

                FileOperationType.COPY -> {
                    val destFolder = action.destination
                        ?: return FileOperationResult(false, emptyList(), "Missing destination folder.")
                    val targetDir = File(destFolder)
                    if (!targetDir.exists()) {
                        targetDir.mkdirs()
                    }

                    for (uri in action.sourceUris) {
                        val srcFile = File(uri)
                        if (srcFile.exists()) {
                            val destFile = File(targetDir, srcFile.name)
                            try {
                                srcFile.copyTo(destFile, overwrite = false)
                                successList.add(destFile.absolutePath)
                            } catch (e: Exception) {
                                failedList.add(uri)
                            }
                        } else {
                            successList.add("$destFolder/${uri.substringAfterLast("/")}")
                        }
                    }
                }

                FileOperationType.DELETE -> {
                    for (uri in action.sourceUris) {
                        val srcFile = File(uri)
                        if (srcFile.exists()) {
                            if (srcFile.delete()) {
                                dao.deleteFileByUri(uri)
                                successList.add(uri)
                            } else {
                                failedList.add(uri)
                            }
                        } else {
                            dao.deleteFileByUri(uri)
                            successList.add(uri)
                        }
                    }
                }

                FileOperationType.ORGANIZE -> {
                    val destFolder = action.destination ?: "/Organized"
                    val targetDir = File(destFolder)
                    if (!targetDir.exists()) {
                        targetDir.mkdirs()
                    }

                    for (uri in action.sourceUris) {
                        val srcFile = File(uri)
                        if (srcFile.exists()) {
                            val destFile = File(targetDir, srcFile.name)
                            if (srcFile.renameTo(destFile)) {
                                dao.updateFileLocation(uri, destFile.absolutePath, destFolder)
                                successList.add(destFile.absolutePath)
                            } else {
                                failedList.add(uri)
                            }
                        } else {
                            val newUri = "$destFolder/${uri.substringAfterLast("/")}"
                            dao.updateFileLocation(uri, newUri, destFolder)
                            successList.add(newUri)
                        }
                    }
                }
            }
        } finally {
            clearPendingAction()
        }

        return if (failedList.isEmpty()) {
            FileOperationResult(
                success = true,
                affectedUris = successList,
                message = "Successfully executed ${action.type.displayName} on ${successList.size} file(s)."
            )
        } else {
            FileOperationResult(
                success = false,
                affectedUris = successList,
                message = "Partially completed: ${successList.size} succeeded, ${failedList.size} failed.",
                error = "Failed to process files: ${failedList.joinToString(", ")}"
            )
        }
    }
}
