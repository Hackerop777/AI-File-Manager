package com.nihal.aifilemanager

class PersonalKnowledgeGraph(
    private val graphDao: GraphDao
) {

    /**
     * Extracts high-confidence nodes and edges for an indexed file.
     * Links file -> folder (LOCATED_IN), file -> project (PART_OF), file -> topics (MENTIONS).
     */
    suspend fun indexFileRelations(file: FileEntity) {
        val fileNodeId = "file:${file.uri}"
        val folderNodeId = "folder:${file.location}"
        val folderLabel = file.location.substringAfterLast('/').ifBlank { "Root" }

        val fileNode = GraphNodeEntity(
            nodeId = fileNodeId,
            nodeType = GraphEntityType.FILE.name,
            label = file.displayName,
            uri = file.uri
        )
        val folderNode = GraphNodeEntity(
            nodeId = folderNodeId,
            nodeType = GraphEntityType.FOLDER.name,
            label = folderLabel
        )

        graphDao.insertNodes(listOf(fileNode, folderNode))

        // 1. File LOCATED_IN Folder
        val edgeLocatedIn = GraphEdgeEntity(
            sourceNodeId = fileNodeId,
            targetNodeId = folderNodeId,
            relationType = GraphRelationType.LOCATED_IN.name,
            provenance = "indexer"
        )
        graphDao.insertEdge(edgeLocatedIn)

        // 2. Project Detection Heuristic from Folder or Path tokens
        val pathTokens = file.uri.split("/").filter { it.length >= 3 && !setOf("storage", "emulated", "0", "documents", "download").contains(it.lowercase()) }
        for (token in pathTokens) {
            val tokenClean = token.replace(Regex("[_\\-]"), " ")
            if (tokenClean.contains("campus os", ignoreCase = true) || tokenClean.contains("project", ignoreCase = true) || tokenClean.contains("thesis", ignoreCase = true)) {
                val projKey = tokenClean.lowercase().replace(" ", "_")
                val projNodeId = "project:$projKey"
                val projNode = GraphNodeEntity(
                    nodeId = projNodeId,
                    nodeType = GraphEntityType.PROJECT.name,
                    label = tokenClean.capitalizeWords()
                )
                graphDao.insertNode(projNode)

                val projEdge = GraphEdgeEntity(
                    sourceNodeId = fileNodeId,
                    targetNodeId = projNodeId,
                    relationType = GraphRelationType.PART_OF.name,
                    provenance = "indexer"
                )
                graphDao.insertEdge(projEdge)
            }
        }

        // 3. Document Topics (MENTIONS)
        if (file.keywords.isNotBlank()) {
            val keywords = file.keywords.split(",").map { it.trim() }.filter { it.length >= 3 }.take(3)
            for (kw in keywords) {
                val topicNodeId = "topic:${kw.lowercase().replace(" ", "_")}"
                val topicNode = GraphNodeEntity(
                    nodeId = topicNodeId,
                    nodeType = GraphEntityType.TOPIC.name,
                    label = kw.capitalizeWords()
                )
                graphDao.insertNode(topicNode)

                val topicEdge = GraphEdgeEntity(
                    sourceNodeId = fileNodeId,
                    targetNodeId = topicNodeId,
                    relationType = GraphRelationType.MENTIONS.name,
                    provenance = "indexer"
                )
                graphDao.insertEdge(topicEdge)
            }
        }
    }

    /**
     * Manually adds a validated explicit relationship between two entities.
     */
    suspend fun addExplicitRelation(
        sourceUriOrId: String,
        targetEntityLabel: String,
        relationType: GraphRelationType,
        targetType: GraphEntityType = GraphEntityType.PROJECT
    ) {
        val sourceNodeId = if (sourceUriOrId.startsWith("file:") || sourceUriOrId.contains(":")) sourceUriOrId else "file:$sourceUriOrId"
        val targetNodeId = "${targetType.name.lowercase()}:${targetEntityLabel.lowercase().replace(" ", "_")}"

        var sourceNode = graphDao.getNode(sourceNodeId)
        if (sourceNode == null) {
            sourceNode = GraphNodeEntity(
                nodeId = sourceNodeId,
                nodeType = GraphEntityType.FILE.name,
                label = sourceUriOrId.substringAfterLast('/')
            )
            graphDao.insertNode(sourceNode)
        }

        val targetNode = GraphNodeEntity(
            nodeId = targetNodeId,
            nodeType = targetType.name,
            label = targetEntityLabel.capitalizeWords()
        )
        graphDao.insertNode(targetNode)

        val edge = GraphEdgeEntity(
            sourceNodeId = sourceNodeId,
            targetNodeId = targetNodeId,
            relationType = relationType.name,
            provenance = "user_explicit"
        )
        graphDao.insertEdge(edge)
    }

    /**
     * Finds entities directly connected to a given node by label or ID.
     */
    suspend fun findRelatedEntities(
        queryOrLabel: String,
        relationType: GraphRelationType? = null
    ): List<GraphEdgeWithNode> {
        val matchingNodes = graphDao.searchNodes(queryOrLabel)
        if (matchingNodes.isEmpty()) return emptyList()

        val results = mutableListOf<GraphEdgeWithNode>()
        for (node in matchingNodes) {
            val edges = if (relationType != null) {
                graphDao.getEdgesForNodeWithRelation(node.nodeId, relationType.name)
            } else {
                graphDao.getEdgesForNode(node.nodeId)
            }

            for (edge in edges) {
                val neighborId = if (edge.sourceNodeId == node.nodeId) edge.targetNodeId else edge.sourceNodeId
                val neighborNode = graphDao.getNode(neighborId)
                if (neighborNode != null) {
                    results.add(GraphEdgeWithNode(edge, neighborNode))
                }
            }
        }
        return results.distinctBy { "${it.edge.sourceNodeId}->${it.edge.targetNodeId}:${it.edge.relationType}" }
    }

    /**
     * Generates a relational synthesis explaining how an entity connects to files and concepts.
     */
    suspend fun explainRelationships(queryOrLabel: String): String {
        val connected = findRelatedEntities(queryOrLabel)
        if (connected.isEmpty()) {
            return "No explicit knowledge graph connections found for '$queryOrLabel'."
        }

        val sb = StringBuilder()
        sb.append("Knowledge Graph Relations for '$queryOrLabel':\n")
        for (item in connected) {
            sb.append("• [${item.neighborNode.nodeType}] ${item.neighborNode.label} (${item.edge.relationType})\n")
        }
        return sb.toString()
    }

    suspend fun clear() = graphDao.clearGraph()

    private fun String.capitalizeWords(): String {
        return this.split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }
}
