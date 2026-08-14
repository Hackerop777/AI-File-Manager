package com.nihal.aifilemanager

import org.json.JSONArray
import org.json.JSONObject

class QueryKnowledgeGraphTool(
    private val knowledgeGraph: PersonalKnowledgeGraph
) : Tool {
    override val name = "query_knowledge_graph"
    override val description = "Queries relational connections between files, projects, topics, and folders."
    override val parameters = mapOf(
        "entity" to "String (entity name or project, e.g. 'Campus OS')",
        "relationship" to "String? (optional: RELATED_TO, PART_OF, REFERENCES, LOCATED_IN, MENTIONS, DEPENDS_ON)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val entity = args["entity"] as? String
        return !entity.isNullOrBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        val entity = args["entity"] as? String ?: return ToolResult(success = false, error = "Missing entity parameter.")
        val relString = args["relationship"] as? String
        val relType = relString?.let {
            try {
                GraphRelationType.valueOf(it.uppercase())
            } catch (e: Exception) {
                null
            }
        }

        val connected = knowledgeGraph.findRelatedEntities(entity, relType)
        val jsonArray = JSONArray()
        for (item in connected) {
            jsonArray.put(JSONObject().apply {
                put("label", item.neighborNode.label)
                put("type", item.neighborNode.nodeType)
                put("nodeId", item.neighborNode.nodeId)
                put("uri", item.neighborNode.uri ?: "")
                put("relation", item.edge.relationType)
                put("confidence", item.edge.confidence)
            })
        }

        val explanation = knowledgeGraph.explainRelationships(entity)

        return ToolResult(
            success = true,
            data = JSONObject().put("entity", entity).put("connections", jsonArray).put("explanation", explanation)
        )
    }
}

class AddFileRelationTool(
    private val knowledgeGraph: PersonalKnowledgeGraph
) : Tool {
    override val name = "add_file_relation"
    override val description = "Explicitly links a file to a project, topic, or concept in the knowledge graph."
    override val parameters = mapOf(
        "fileUri" to "String (URI of the source file)",
        "targetEntity" to "String (name of the target project or topic)",
        "relationType" to "String (PART_OF, RELATED_TO, REFERENCES, DEPENDS_ON)"
    )

    override fun validate(args: Map<String, Any>): Boolean {
        val fileUri = args["fileUri"] as? String
        val targetEntity = args["targetEntity"] as? String
        return !fileUri.isNullOrBlank() && !targetEntity.isNullOrBlank()
    }

    override suspend fun execute(args: Map<String, Any>): ToolResult {
        val fileUri = args["fileUri"] as? String ?: return ToolResult(success = false, error = "Missing fileUri parameter.")
        val targetEntity = args["targetEntity"] as? String ?: return ToolResult(success = false, error = "Missing targetEntity parameter.")
        val relString = (args["relationType"] as? String)?.uppercase() ?: "RELATED_TO"
        val relationType = try {
            GraphRelationType.valueOf(relString)
        } catch (e: Exception) {
            GraphRelationType.RELATED_TO
        }

        knowledgeGraph.addExplicitRelation(fileUri, targetEntity, relationType)
        return ToolResult(
            success = true,
            data = JSONObject().put("status", "LINKED").put("source", fileUri).put("target", targetEntity).put("relation", relationType.name)
        )
    }
}
