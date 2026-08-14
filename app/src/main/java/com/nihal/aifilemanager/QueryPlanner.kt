package com.nihal.aifilemanager

object QueryPlanner {

    /**
     * Analyzes user query and produces a structured execution plan.
     */
    fun plan(query: String): QueryPlan {
        val q = query.trim().lowercase()
        if (q.isBlank()) {
            return QueryPlan(
                query = query,
                intent = UserIntent.UNKNOWN,
                confidence = 0.0f,
                requiresClarification = true,
                suggestedClarification = "What would you like me to find or do with your files?"
            )
        }

        val temporalInfo = TemporalIntentDetector.analyze(query)
        val fileTypeConstraints = extractFileTypeConstraints(q)
        val entities = extractNamedEntities(query)

        // 1. Multi-Step Task: Duplicates cleanup / chained actions
        if ((q.contains("duplicate") || q.contains("duplicates")) && (q.contains("delete") || q.contains("remove") || q.contains("clean"))) {
            return QueryPlan(
                query = query,
                intent = UserIntent.MULTI_STEP_TASK,
                confidence = 0.95f,
                entities = entities,
                requiredTools = listOf("find_duplicates", "delete_file"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "find_duplicates", emptyMap(), "Scan storage for identical duplicate copies"),
                    PlanStep(1, "delete_file", emptyMap(), "Stage duplicate copies for deletion after user confirmation")
                )
            )
        }

        // 2. Duplicate Analysis
        if (q.contains("duplicate") || q.contains("duplicates") || q.contains("copies of") || q.contains("clones") || q.contains("identical files")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.DUPLICATE_ANALYSIS,
                confidence = 0.95f,
                entities = entities,
                requiredTools = listOf("find_duplicates"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "find_duplicates", emptyMap(), "Identify duplicate files by SHA-256 hash and size")
                )
            )
        }

        // 3. Document Comparison / Diffing
        if (q.contains("compare") || q.contains("diff") || q.contains("difference") || q.contains(" vs ") || q.contains("versus") || q.contains("older version") || q.contains("changes between")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.COMPARE,
                confidence = 0.92f,
                entities = entities,
                requiredTools = listOf("search_files", "compare_files"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Locate candidate file versions to compare"),
                    PlanStep(1, "compare_files", emptyMap(), "Compute structural and semantic line differences")
                )
            )
        }

        // 4. Similarity Search
        if (q.contains("similar") || q.contains("related to") || q.contains("resemble") || q.contains("like this")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.SIMILARITY,
                confidence = 0.90f,
                entities = entities,
                requiredTools = listOf("search_files", "find_similar_files"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Locate reference source document"),
                    PlanStep(1, "find_similar_files", emptyMap(), "Retrieve most similar files using cosine and Jaccard distance")
                )
            )
        }

        // 5. Document Summarization
        if (q.contains("summarize") || q.contains("summary") || q.contains("tl;dr") || q.contains("tldr") || q.contains("key points") || q.contains("brief overview") || q.contains("takeaways")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.SUMMARIZATION,
                confidence = 0.93f,
                entities = entities,
                requiredTools = listOf("search_files", "summarize_document"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Find target document to summarize"),
                    PlanStep(1, "summarize_document", emptyMap(), "Extract high-scoring informative key sentences")
                )
            )
        }

        // 6. Table & Spreadsheet Analysis
        if (q.contains("table") || q.contains("tables") || q.contains("statistics") || q.contains("column") || q.contains("sum of") || q.contains("average") || q.contains("total of") || q.contains("stats")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.TABLE_ANALYSIS,
                confidence = 0.90f,
                entities = entities,
                requiredTools = listOf("search_files", "extract_tables"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Locate CSV/TSV table or sheet"),
                    PlanStep(1, "extract_tables", emptyMap(), "Parse rows and compute statistical numerical column aggregates")
                )
            )
        }

        // 7. File Analysis (Metrics, Word Count, Profiling)
        if (q.contains("analyze") || q.contains("analysis") || q.contains("word count") || q.contains("reading time") || q.contains("file stats") || q.contains("inspect")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.FILE_ANALYSIS,
                confidence = 0.90f,
                entities = entities,
                requiredTools = listOf("search_files", "analyze_file"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Locate document to inspect"),
                    PlanStep(1, "analyze_file", emptyMap(), "Profile word metrics, keywords, and estimated reading time")
                )
            )
        }

        // 8. Controlled File Operations
        if (q.startsWith("delete ") || q.startsWith("remove ") || q.startsWith("rename ") || q.startsWith("move ") || q.startsWith("copy ") || q.startsWith("organize ")) {
            val operationTool = when {
                q.startsWith("delete ") || q.startsWith("remove ") -> "delete_file"
                q.startsWith("rename ") -> "rename_file"
                q.startsWith("move ") -> "move_file"
                q.startsWith("copy ") -> "copy_file"
                else -> "organize_files"
            }
            return QueryPlan(
                query = query,
                intent = UserIntent.FILE_OPERATION,
                confidence = 0.95f,
                entities = entities,
                requiredTools = listOf(operationTool),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, operationTool, emptyMap(), "Stage controlled file modification for user confirmation")
                )
            )
        }

        // 9. Content Search (Deep Semantic / Paragraph / Subject inquiries)
        if (q.contains("where i ") || q.contains("discussed") || q.contains("explained") || q.contains("notes about") || q.contains("concept") || q.contains("section on") || q.contains("lecture about") || q.contains("topic of") || q.contains("regarding")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.CONTENT_SEARCH,
                confidence = 0.92f,
                entities = entities,
                requiredTools = listOf("search_content"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_content", mapOf("query" to query), "Perform hybrid chunk-level vector and keyword semantic search")
                )
            )
        }

        // 10. Metadata Search (Specific temporal or file type constraints)
        if (temporalInfo.hasTemporalIntent || fileTypeConstraints.isNotEmpty()) {
            return QueryPlan(
                query = query,
                intent = UserIntent.METADATA_SEARCH,
                confidence = 0.88f,
                entities = entities,
                requiredTools = listOf("search_files"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Query indexed documents filtered by metadata and date boundaries")
                )
            )
        }

        // 11. General Search (Default Lookup)
        if (q.startsWith("find ") || q.startsWith("show ") || q.startsWith("search ") || q.startsWith("get ") || q.startsWith("where is ") || q.startsWith("list ")) {
            return QueryPlan(
                query = query,
                intent = UserIntent.SEARCH,
                confidence = 0.85f,
                entities = entities,
                requiredTools = listOf("search_files"),
                temporalConstraints = temporalInfo,
                fileTypeConstraints = fileTypeConstraints,
                plannedSteps = listOf(
                    PlanStep(0, "search_files", mapOf("query" to query), "Retrieve matching files across index")
                )
            )
        }

        // 12. Fallback / Low Confidence
        return QueryPlan(
            query = query,
            intent = UserIntent.UNKNOWN,
            confidence = 0.40f,
            entities = entities,
            requiredTools = listOf("search_files"),
            temporalConstraints = temporalInfo,
            fileTypeConstraints = fileTypeConstraints,
            requiresClarification = false, // Safe broad search fallback
            plannedSteps = listOf(
                PlanStep(0, "search_files", mapOf("query" to query), "Execute safe broad candidate search")
            )
        )
    }

    /**
     * Converts a query plan into a dependency-linked MultiStepPlan.
     */
    fun createMultiStepPlan(query: String): MultiStepPlan {
        val plan = plan(query)
        val steps = mutableListOf<StepDefinition>()

        when (plan.intent) {
            UserIntent.COMPARE -> {
                steps.add(StepDefinition(0, "search_files", "Search candidate documents to compare", mapOf("query" to query)))
                steps.add(StepDefinition(1, "compare_files", "Compare structural and semantic differences", dependsOnStepId = 0))
            }
            UserIntent.SUMMARIZATION -> {
                steps.add(StepDefinition(0, "search_files", "Locate document to summarize", mapOf("query" to query)))
                steps.add(StepDefinition(1, "summarize_document", "Extract summary and representative sentences", dependsOnStepId = 0))
            }
            UserIntent.TABLE_ANALYSIS -> {
                steps.add(StepDefinition(0, "search_files", "Locate tabular CSV/TSV document", mapOf("query" to query)))
                steps.add(StepDefinition(1, "extract_tables", "Extract table data and column statistics", dependsOnStepId = 0))
            }
            UserIntent.FILE_ANALYSIS -> {
                steps.add(StepDefinition(0, "search_files", "Locate target document", mapOf("query" to query)))
                steps.add(StepDefinition(1, "analyze_file", "Analyze word counts, keywords, and reading time", dependsOnStepId = 0))
            }
            UserIntent.SIMILARITY -> {
                steps.add(StepDefinition(0, "search_files", "Locate reference document", mapOf("query" to query)))
                steps.add(StepDefinition(1, "find_similar_files", "Find similar files across index", dependsOnStepId = 0))
            }
            UserIntent.MULTI_STEP_TASK -> {
                steps.add(StepDefinition(0, "find_duplicates", "Identify duplicate storage copies"))
                steps.add(StepDefinition(1, "delete_file", "Stage duplicate files for user deletion confirmation", dependsOnStepId = 0, isDestructive = true, safetyCheckRequired = true))
            }
            UserIntent.DUPLICATE_ANALYSIS -> {
                steps.add(StepDefinition(0, "find_duplicates", "Scan storage for duplicate files"))
            }
            UserIntent.CONTENT_SEARCH -> {
                steps.add(StepDefinition(0, "search_content", "Perform semantic chunk search", mapOf("query" to query)))
            }
            else -> {
                steps.add(StepDefinition(0, "search_files", "Search files by keyword and metadata", mapOf("query" to query)))
            }
        }

        return MultiStepPlan(
            goal = query,
            steps = steps,
            maxExecutionTimeMs = 10000L,
            maxResultSizeBytes = 10000,
            maxContextChars = 4000
        )
    }

    private fun extractFileTypeConstraints(q: String): Set<String> {
        val types = mutableSetOf<String>()
        if (q.contains("pdf")) types.add("pdf")
        if (q.contains("csv") || q.contains("spreadsheet") || q.contains("excel") || q.contains("sheet") || q.contains("xlsx") || q.contains("xls")) {
            types.addAll(listOf("csv", "xlsx", "xls"))
        }
        if (q.contains("doc") || q.contains("docx") || q.contains("word")) {
            types.addAll(listOf("doc", "docx"))
        }
        if (q.contains("ppt") || q.contains("pptx") || q.contains("presentation") || q.contains("slides") || q.contains("powerpoint")) {
            types.addAll(listOf("ppt", "pptx"))
        }
        if (q.contains("text") || q.contains("txt") || q.contains("notes")) {
            types.add("txt")
        }
        return types
    }

    private fun extractNamedEntities(query: String): List<String> {
        val ignored = setOf("find", "show", "search", "get", "where", "is", "my", "the", "a", "an", "and", "or", "in", "from", "on", "about", "for", "with", "pdf", "file", "files", "document", "documents")
        return query.split(Regex("[\\s_\\-\\.,;?!\"'()]+"))
            .map { it.trim() }
            .filter { it.length >= 3 && !ignored.contains(it.lowercase()) }
    }
}
