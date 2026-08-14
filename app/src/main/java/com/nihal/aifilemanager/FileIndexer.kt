package com.nihal.aifilemanager

import kotlinx.coroutines.flow.StateFlow

interface FileIndexer {
    val isScanning: StateFlow<Boolean>
    val scanProgress: StateFlow<String>
    fun scanWholePhoneStorage()
}
