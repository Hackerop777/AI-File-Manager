package com.nihal.aifilemanager

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class GraphEntityType {
    FILE,
    PROJECT,
    PERSON,
    TOPIC,
    TECHNOLOGY,
    TASK,
    DOCUMENT,
    FOLDER
}

enum class GraphRelationType {
    RELATED_TO,
    PART_OF,
    REFERENCES,
    DERIVED_FROM,
    SIMILAR_TO,
    LOCATED_IN,
    MENTIONS,
    DEPENDS_ON
}

@Entity(
    tableName = "graph_nodes",
    indices = [Index(value = ["nodeId"], unique = true), Index(value = ["label"])]
)
data class GraphNodeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val nodeId: String,           // Unique identifier, e.g. "file:/storage/campus.pdf", "project:campus_os"
    val nodeType: String,         // GraphEntityType.name
    val label: String,            // Human-readable title or name
    val uri: String? = null,      // Associated file URI if applicable
    val propertiesJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "graph_edges",
    indices = [
        Index(value = ["sourceNodeId"]),
        Index(value = ["targetNodeId"]),
        Index(value = ["sourceNodeId", "targetNodeId", "relationType"], unique = true)
    ]
)
data class GraphEdgeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sourceNodeId: String,
    val targetNodeId: String,
    val relationType: String,     // GraphRelationType.name
    val weight: Float = 1.0f,
    val confidence: Float = 1.0f,
    val provenance: String = "indexer", // "indexer", "user_explicit", "co_occurrence"
    val createdAt: Long = System.currentTimeMillis()
)

data class GraphEdgeWithNode(
    val edge: GraphEdgeEntity,
    val neighborNode: GraphNodeEntity
)
