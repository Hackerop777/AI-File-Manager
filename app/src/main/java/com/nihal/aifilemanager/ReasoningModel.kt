package com.nihal.aifilemanager

import android.net.Uri

interface ReasoningModel {
    val isModelLoaded: Boolean
    fun loadModel(modelUri: Uri, onLoaded: (Boolean) -> Unit)
    fun predict(prompt: String, onTokenGenerated: (String) -> Unit, onComplete: () -> Unit)
    fun cancelPrediction()
}
