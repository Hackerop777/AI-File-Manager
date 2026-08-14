package com.nihal.aifilemanager

object FuzzyQueryExpander {

    // Common standard document/file vocabulary for fast offline correction
    private val standardVocabulary = setOf(
        "machine", "learning", "presentation", "document", "architecture",
        "proposal", "report", "financial", "assignment", "homework",
        "lecture", "mechanics", "kinematics", "physics", "chemistry",
        "biology", "algebra", "vectors", "matrix", "matrices", "calculus",
        "python", "kotlin", "java", "javascript", "android", "project",
        "resume", "invoice", "receipt", "budget", "quarterly", "statement",
        "research", "submission", "hackathon", "syllabus", "meeting",
        "notes", "slides", "spreadsheets", "dataset", "database",
        "design", "diagram", "system", "campus", "college", "university"
    )

    data class ExpandedQuery(
        val originalTokens: List<String>,
        val expandedTokens: Set<String>,
        val corrections: Map<String, String>
    ) {
        val allSearchTokens: Set<String> get() = originalTokens.toSet() + expandedTokens
    }

    /**
     * Expands query tokens with typo-tolerant corrections based on corpus vocabulary.
     * Uses Damerau-Levenshtein distance <= 2 with length guardrails to prevent false positives.
     */
    fun expand(query: String, corpusVocab: Set<String> = emptySet()): ExpandedQuery {
        val ignoredTokens = setOf("pdf", "doc", "docx", "txt", "png", "jpg", "jpeg", "ppt", "pptx", "xls", "xlsx", "find", "show", "list", "file", "files", "search", "the", "for", "and", "with")
        val rawTokens = query.lowercase().split(Regex("[\\s_\\-\\.]+"))
            .map { it.replace(Regex("[^a-z0-9]"), "") }
            .filter { it.length >= 3 && !ignoredTokens.contains(it) }

        val activeVocab = standardVocabulary + corpusVocab
        val expandedTokens = mutableSetOf<String>()
        val corrections = mutableMapOf<String, String>()

        for (token in rawTokens) {
            // 1. Exact match in vocabulary -> No expansion needed
            if (activeVocab.contains(token)) {
                continue
            }

            // 2. Substring match (e.g. "pres" -> "presentation")
            val prefixMatch = activeVocab.firstOrNull { it.startsWith(token) && it.length <= token.length + 3 }
            if (prefixMatch != null) {
                expandedTokens.add(prefixMatch)
                corrections[token] = prefixMatch
                continue
            }

            // 3. Fast Damerau-Levenshtein Distance Check (Max edit distance 1 for len <= 4, max 2 for len >= 5)
            val maxDistance = if (token.length <= 4) 1 else 2
            var bestMatch: String? = null
            var lowestDist = Int.MAX_VALUE

            for (word in activeVocab) {
                if (kotlin.math.abs(word.length - token.length) > maxDistance) continue
                val dist = damerauLevenshtein(token, word)
                if (dist <= maxDistance && dist < lowestDist) {
                    lowestDist = dist
                    bestMatch = word
                }
            }

            if (bestMatch != null) {
                expandedTokens.add(bestMatch)
                corrections[token] = bestMatch
            }
        }

        return ExpandedQuery(
            originalTokens = rawTokens,
            expandedTokens = expandedTokens,
            corrections = corrections
        )
    }

    private fun damerauLevenshtein(s1: String, s2: String): Int {
        val d = Array(s1.length + 1) { IntArray(s2.length + 1) }

        for (i in 0..s1.length) d[i][0] = i
        for (j in 0..s2.length) d[0][j] = j

        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                d[i][j] = minOf(
                    d[i - 1][j] + 1,       // deletion
                    d[i][j - 1] + 1,       // insertion
                    d[i - 1][j - 1] + cost // substitution
                )
                // Transposition
                if (i > 1 && j > 1 && s1[i - 1] == s2[j - 2] && s1[i - 2] == s2[j - 1]) {
                    d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + cost)
                }
            }
        }
        return d[s1.length][s2.length]
    }
}
