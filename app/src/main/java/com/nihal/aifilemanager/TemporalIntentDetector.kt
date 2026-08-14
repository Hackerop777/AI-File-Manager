package com.nihal.aifilemanager

data class TemporalIntentInfo(
    val hasTemporalIntent: Boolean,
    val preferNewest: Boolean = false,
    val preferOldest: Boolean = false,
    val minTimestamp: Long = 0L,
    val maxTimestamp: Long = Long.MAX_VALUE
)

object TemporalIntentDetector {

    private val oneDay = 24 * 3600 * 1000L
    private val oneWeek = 7 * oneDay
    private val oneMonth = 30 * oneDay
    private val oneYear = 365 * oneDay

    fun analyze(query: String, currentTime: Long = System.currentTimeMillis()): TemporalIntentInfo {
        val q = query.lowercase()

        // 1. Check for explicit recent/latest keywords
        val isRecent = q.contains("recent") || q.contains("recently") ||
                       q.contains("latest") || q.contains("newest") ||
                       q.contains("today") || q.contains("yesterday")

        // 2. Check for explicit past windows
        val isLastWeek = q.contains("last week") || q.contains("past week") || q.contains("this week")
        val isLastMonth = q.contains("last month") || q.contains("past month") || q.contains("this month")
        val isLastYear = q.contains("last year") || q.contains("past year") || q.contains("this year")

        // 3. Check for explicit historical/old keywords
        val isOld = q.contains("old") || q.contains("older") || q.contains("archive") || q.contains("archived") || q.contains("legacy")

        val hasIntent = isRecent || isLastWeek || isLastMonth || isLastYear || isOld

        if (!hasIntent) {
            return TemporalIntentInfo(hasTemporalIntent = false)
        }

        var minTime = 0L
        var maxTime = Long.MAX_VALUE

        when {
            q.contains("today") -> {
                minTime = currentTime - oneDay
            }
            q.contains("yesterday") -> {
                minTime = currentTime - 2 * oneDay
                maxTime = currentTime - oneDay
            }
            isLastWeek -> {
                minTime = currentTime - oneWeek
            }
            isLastMonth -> {
                minTime = currentTime - oneMonth
            }
            isLastYear -> {
                minTime = currentTime - oneYear
            }
            isRecent -> {
                minTime = currentTime - 14 * oneDay
            }
            isOld -> {
                // Keep maxTime unbounded so candidates are ranked relatively rather than hard-dropped
                maxTime = Long.MAX_VALUE
            }
        }

        return TemporalIntentInfo(
            hasTemporalIntent = true,
            preferNewest = isRecent || isLastWeek || isLastMonth || isLastYear,
            preferOldest = isOld,
            minTimestamp = minTime,
            maxTimestamp = maxTime
        )
    }
}
