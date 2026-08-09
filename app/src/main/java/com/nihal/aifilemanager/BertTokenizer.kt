package com.nihal.aifilemanager

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

class BertTokenizer(context: Context) {
    private val vocab = HashMap<String, Int>()
    
    init {
        try {
            val assetManager = context.assets
            val inputStream = assetManager.open("vocab.txt")
            val reader = BufferedReader(InputStreamReader(inputStream))
            var index = 0
            var line: String? = reader.readLine()
            while (line != null) {
                vocab[line] = index
                index++
                line = reader.readLine()
            }
            reader.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun tokenize(text: String, maxLength: Int = 128): Pair<LongArray, LongArray> {
        val inputIds = ArrayList<Long>()
        val attentionMask = ArrayList<Long>()

        val clsTokenId = vocab["[CLS]"]?.toLong() ?: 101L
        val sepTokenId = vocab["[SEP]"]?.toLong() ?: 102L
        val unkTokenId = vocab["[UNK]"]?.toLong() ?: 100L

        inputIds.add(clsTokenId)
        attentionMask.add(1L)

        // Split text by spaces and punctuation, keeping words lowercase
        val words = text.lowercase().split(Regex("[\\s\\p{Punct}]+")).filter { it.isNotEmpty() }

        for (word in words) {
            var start = 0
            var isUnknown = false
            val wordPieces = ArrayList<Long>()

            while (start < word.length) {
                var end = word.length
                var curId = -1

                while (start < end) {
                    var substr = word.substring(start, end)
                    if (start > 0) {
                        substr = "##$substr"
                    }
                    val id = vocab[substr]
                    if (id != null) {
                        curId = id
                        break
                    }
                    end--
                }

                if (curId == -1) {
                    isUnknown = true
                    break
                }

                wordPieces.add(curId.toLong())
                start = end
            }

            if (isUnknown) {
                inputIds.add(unkTokenId)
                attentionMask.add(1L)
            } else {
                for (id in wordPieces) {
                    if (inputIds.size < maxLength - 1) {
                        inputIds.add(id)
                        attentionMask.add(1L)
                    }
                }
            }

            if (inputIds.size >= maxLength - 1) {
                break
            }
        }

        inputIds.add(sepTokenId)
        attentionMask.add(1L)

        // Pad to maxLength
        while (inputIds.size < maxLength) {
            inputIds.add(0L)
            attentionMask.add(0L)
        }

        return Pair(inputIds.toLongArray(), attentionMask.toLongArray())
    }
}
