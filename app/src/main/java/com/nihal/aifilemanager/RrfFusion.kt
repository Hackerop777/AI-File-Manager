package com.nihal.aifilemanager

object RrfFusion {
    private const val K = 60

    /**
     * Combines multiple ranked lists of items using Reciprocal Rank Fusion.
     * Each list must be ordered from highest relevance (rank 1 at index 0) to lowest.
     * Returns a list of items paired with their combined RRF score, sorted descending.
     */
    fun <T> fuse(vararg rankedLists: List<T>): List<Pair<T, Float>> {
        val scores = mutableMapOf<T, Float>()

        for (list in rankedLists) {
            list.forEachIndexed { index, item ->
                val rank = index + 1
                val rrfContrib = 1f / (K + rank)
                scores[item] = scores.getOrDefault(item, 0f) + rrfContrib
            }
        }

        return scores.entries
            .map { Pair(it.key, it.value) }
            .sortedByDescending { it.second }
    }
}
