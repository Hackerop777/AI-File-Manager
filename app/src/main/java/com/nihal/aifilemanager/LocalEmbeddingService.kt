package com.nihal.aifilemanager

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.LongBuffer
import kotlin.math.sqrt

class LocalEmbeddingService(private val context: Context) : EmbeddingModel {
    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var tokenizer: BertTokenizer? = null
    
    override val dimension = 384
    
    override var isInitialized = false
        private set

    override fun initialize(modelPath: String): Boolean {
        return try {
            if (isInitialized) {
                close()
            }
            val modelFile = File(modelPath)
            if (!modelFile.exists()) return false

            env = OrtEnvironment.getEnvironment()
            session = env?.createSession(modelPath)
            tokenizer = BertTokenizer(context)
            isInitialized = true
            true
        } catch (e: Exception) {
            e.printStackTrace()
            close()
            false
        }
    }

    override fun getEmbedding(text: String): FloatArray? {
        if (!isInitialized || env == null || session == null || tokenizer == null) {
            return null
        }

        return try {
            val (inputIds, attentionMask) = tokenizer!!.tokenize(text, maxLength = 128)
            val shape = longArrayOf(1, inputIds.size.toLong())

            val inputIdsBuffer = LongBuffer.wrap(inputIds)
            val attentionMaskBuffer = LongBuffer.wrap(attentionMask)
            val tokenTypeIdsBuffer = LongBuffer.wrap(LongArray(inputIds.size) { 0L })

            val inputIdsTensor = OnnxTensor.createTensor(env, inputIdsBuffer, shape)
            val attentionMaskTensor = OnnxTensor.createTensor(env, attentionMaskBuffer, shape)
            val tokenTypeIdsTensor = OnnxTensor.createTensor(env, tokenTypeIdsBuffer, shape)

            val inputs = mapOf(
                "input_ids" to inputIdsTensor,
                "attention_mask" to attentionMaskTensor,
                "token_type_ids" to tokenTypeIdsTensor
            )

            session!!.run(inputs).use { results ->
                val outputTensor = results.get(0) as OnnxTensor
                val outputValue = outputTensor.value as Array<Array<FloatArray>> // shape [1, seq_len, 384]

                // Mean Pooling
                val embedding = FloatArray(384) { 0f }
                var activeCount = 0

                for (i in inputIds.indices) {
                    if (attentionMask[i] == 1L) {
                        activeCount++
                        for (d in 0 until 384) {
                            embedding[d] += outputValue[0][i][d]
                        }
                    }
                }

                if (activeCount > 0) {
                    for (d in 0 until 384) {
                        embedding[d] /= activeCount
                    }
                }

                // L2 Normalization
                var sumSq = 0f
                for (d in 0 until 384) {
                    sumSq += embedding[d] * embedding[d]
                }
                val norm = sqrt(sumSq)
                if (norm > 0f) {
                    for (d in 0 until 384) {
                        embedding[d] /= norm
                    }
                }

                embedding
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    override fun close() {
        try {
            session?.close()
            env?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            session = null
            env = null
            tokenizer = null
            isInitialized = false
        }
    }
}
