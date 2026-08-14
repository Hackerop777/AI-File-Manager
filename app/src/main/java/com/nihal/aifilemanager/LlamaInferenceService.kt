package com.nihal.aifilemanager

import android.content.Context
import android.net.Uri
import org.nehuatl.llamacpp.LlamaHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.launch

class LlamaInferenceService(private val context: Context) : ReasoningModel {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val llmFlow = MutableSharedFlow<LlamaHelper.LLMEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private var llamaHelper: LlamaHelper? = null
    private var activeJob: Job? = null
    
    override var isModelLoaded = false
        private set

    override fun loadModel(modelUri: Uri, onLoaded: (Boolean) -> Unit) {
        try {
            llamaHelper = LlamaHelper(context.contentResolver, scope, llmFlow)
            scope.launch {
                llamaHelper?.load(
                    path = modelUri.toString(),
                    contextLength = 4096
                ) { id ->
                    isModelLoaded = true
                    onLoaded(true)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            isModelLoaded = false
            onLoaded(false)
        }
    }

    override fun predict(prompt: String, onTokenGenerated: (String) -> Unit, onComplete: () -> Unit) {
        if (llamaHelper == null || !isModelLoaded) {
            onComplete()
            return
        }

        activeJob?.cancel()

        activeJob = scope.launch {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            var isRunning = true
            var tokenCount = 0
            val collectJob = launch {
                llmFlow.collect { event ->
                    if (!isRunning) return@collect
                    when (event) {
                        is LlamaHelper.LLMEvent.Ongoing -> {
                            tokenCount++
                            if (tokenCount > 500) {
                                isRunning = false
                                onComplete()
                                this@launch.cancel()
                                return@collect
                            }
                            onTokenGenerated(event.word)
                        }
                        is LlamaHelper.LLMEvent.Done -> {
                            isRunning = false
                            onComplete()
                            this@launch.cancel()
                        }
                        is LlamaHelper.LLMEvent.Error -> {
                            isRunning = false
                            onComplete()
                            this@launch.cancel()
                        }
                        else -> {}
                    }
                }
            }
            
            try {
                llamaHelper?.predict(prompt)
            } catch (e: Exception) {
                e.printStackTrace()
                collectJob.cancel()
                onComplete()
            }
        }
    }

    override fun cancelPrediction() {
        activeJob?.cancel()
        activeJob = null
    }
}
