package com.nihal.aifilemanager

import java.util.UUID

object BackgroundAssistanceEngine {

    private const val ONE_DAY_MS = 24 * 3600 * 1000L

    /**
     * Executes proactive local file audits and returns non-intrusive actionable suggestions.
     * Guaranteed read-only: does NOT modify, delete, or move any user files.
     */
    fun runAssistanceScan(
        files: List<FileEntity>,
        activeProject: String? = null,
        config: BackgroundAssistanceConfig = BackgroundAssistanceConfig(),
        currentTime: Long = System.currentTimeMillis()
    ): List<AssistantSuggestion> {
        if (!config.isEnabled || files.isEmpty()) return emptyList()

        val suggestions = mutableListOf<AssistantSuggestion>()

        // 1. Duplicate File Audit
        val duplicateSuggestion = auditDuplicates(files)
        if (duplicateSuggestion != null) suggestions.add(duplicateSuggestion)

        // 2. Version Sprawl Audit
        val versionSuggestion = auditVersionSprawl(files)
        if (versionSuggestion != null) suggestions.add(versionSuggestion)

        // 3. Stale Files Audit (> 180 days)
        val staleSuggestion = auditStaleFiles(files, config, currentTime)
        if (staleSuggestion != null) suggestions.add(staleSuggestion)

        // 4. Project Relation Audit
        if (!activeProject.isNullOrBlank()) {
            val projectSuggestion = auditProjectRelations(files, activeProject)
            if (projectSuggestion != null) suggestions.add(projectSuggestion)
        }

        return suggestions.take(config.maxSuggestionsToSurface)
    }

    private fun auditDuplicates(files: List<FileEntity>): AssistantSuggestion? {
        val duplicatesGroup = files.groupBy { it.size }
            .filter { it.key > 1024 && it.value.size >= 2 }

        val duplicateFiles = mutableListOf<FileEntity>()
        var wastedBytes = 0L

        for ((size, group) in duplicatesGroup) {
            val copyStripped = group.groupBy { file ->
                file.displayName.lowercase()
                    .replace(Regex("[_\\-\\s]*(copy|\\(\\d+\\)|dup|duplicate)", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("[_\\- ]"), "")
            }
            for ((_, matchingFiles) in copyStripped) {
                if (matchingFiles.size >= 2) {
                    duplicateFiles.addAll(matchingFiles.drop(1))
                    wastedBytes += size * (matchingFiles.size - 1)
                }
            }
        }

        if (duplicateFiles.isEmpty()) return null

        val wastedMb = wastedBytes / (1024 * 1024)
        return AssistantSuggestion(
            id = UUID.randomUUID().toString(),
            type = SuggestionType.DUPLICATES_DETECTED,
            title = "Duplicate Files Detected",
            description = "Found ${duplicateFiles.size} duplicate file copies taking up ~${wastedMb} MB of storage.",
            affectedFiles = duplicateFiles,
            suggestedActionPrompt = "Find and review duplicate files to clean up storage",
            potentialSavingsBytes = wastedBytes
        )
    }

    private fun auditVersionSprawl(files: List<FileEntity>): AssistantSuggestion? {
        val versionPattern = Regex("(.*)[_\\-\\. ](v\\d+|final|draft|copy|old|new|rev\\d+)\\.([a-zA-Z0-9]+)$", RegexOption.IGNORE_CASE)

        val sprawlGroups = files.mapNotNull { file ->
            val match = versionPattern.find(file.displayName)
            if (match != null) {
                val baseTitle = match.groupValues[1].lowercase().trim()
                val ext = match.groupValues[3].lowercase()
                Pair("$baseTitle.$ext", file)
            } else null
        }.groupBy({ it.first }, { it.second })
         .filter { it.value.size >= 2 }

        val sprawlFiles = sprawlGroups.values.flatten()
        if (sprawlFiles.isEmpty()) return null

        val topGroup = sprawlGroups.entries.maxByOrNull { it.value.size } ?: return null
        return AssistantSuggestion(
            id = UUID.randomUUID().toString(),
            type = SuggestionType.VERSION_SPRAWL,
            title = "Multiple Versions of '${topGroup.key}'",
            description = "You have ${topGroup.value.size} versions of the same document: ${topGroup.value.joinToString(", ") { it.displayName }}.",
            affectedFiles = topGroup.value,
            suggestedActionPrompt = "Compare versions of ${topGroup.key} to review changes",
            potentialSavingsBytes = topGroup.value.drop(1).sumOf { it.size }
        )
    }

    private fun auditStaleFiles(
        files: List<FileEntity>,
        config: BackgroundAssistanceConfig,
        currentTime: Long
    ): AssistantSuggestion? {
        val staleCutoff = currentTime - (config.staleThresholdDays * ONE_DAY_MS)
        val minSizeBytes = config.minStaleSizeMb * 1024 * 1024L

        val staleFiles = files.filter { it.lastModified < staleCutoff && it.size >= minSizeBytes }
        if (staleFiles.size < 2) return null

        val totalStaleMb = staleFiles.sumOf { it.size } / (1024 * 1024)
        return AssistantSuggestion(
            id = UUID.randomUUID().toString(),
            type = SuggestionType.STALE_FILES,
            title = "Stale Files Unused for 6+ Months",
            description = "${staleFiles.size} large files totaling ${totalStaleMb} MB haven't been accessed in over 6 months.",
            affectedFiles = staleFiles,
            suggestedActionPrompt = "Review old project archives to free storage",
            potentialSavingsBytes = staleFiles.sumOf { it.size }
        )
    }

    private fun auditProjectRelations(files: List<FileEntity>, activeProject: String): AssistantSuggestion? {
        val projTokens = activeProject.lowercase().split(Regex("[_\\-\\s]+")).filter { it.length >= 3 }
        if (projTokens.isEmpty()) return null

        val unorganizedRelated = files.filter { file ->
            val nameLower = file.displayName.lowercase()
            val locationLower = file.location.lowercase()
            val matchesName = projTokens.any { nameLower.contains(it) }
            val outsideFolder = !locationLower.contains(projTokens.first())
            matchesName && outsideFolder
        }

        if (unorganizedRelated.size < 2) return null

        return AssistantSuggestion(
            id = UUID.randomUUID().toString(),
            type = SuggestionType.PROJECT_RELATION,
            title = "Files Related to '$activeProject'",
            description = "Found ${unorganizedRelated.size} files in other folders that appear related to your $activeProject project: ${unorganizedRelated.take(3).joinToString(", ") { it.displayName }}.",
            affectedFiles = unorganizedRelated,
            suggestedActionPrompt = "Organize related files into $activeProject folder"
        )
    }
}
