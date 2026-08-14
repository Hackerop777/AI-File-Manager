package com.nihal.aifilemanager

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PersonalKnowledgeGraphTest {

    private val nodesStore = mutableMapOf<String, GraphNodeEntity>()
    private val edgesStore = mutableListOf<GraphEdgeEntity>()
    private val mockGraphDao = MockGraphDao(nodesStore, edgesStore)
    private val knowledgeGraph = PersonalKnowledgeGraph(mockGraphDao)

    @Before
    fun setup() {
        nodesStore.clear()
        edgesStore.clear()
    }

    @Test
    fun testIndexFileCreatesFolderAndProjectRelations() = runBlocking {
        val file = FileEntity(
            id = 1,
            uri = "/storage/emulated/0/Documents/Campus_OS/architecture.pdf",
            displayName = "architecture.pdf",
            mimeType = "application/pdf",
            size = 2048,
            lastModified = System.currentTimeMillis(),
            content = "Campus OS kernel architecture design.",
            location = "/storage/emulated/0/Documents/Campus_OS",
            isAccessible = true,
            indexingStatus = "INDEXED",
            summary = "Campus OS architecture.",
            keywords = "kernel,architecture,os",
            category = "Documents",
            embedding = "0.8,0.8"
        )

        knowledgeGraph.indexFileRelations(file)

        // Verifies file node, folder node, project node, and topic nodes are created
        val fileNode = nodesStore["file:/storage/emulated/0/Documents/Campus_OS/architecture.pdf"]
        assertNotNull(fileNode)
        assertEquals("architecture.pdf", fileNode!!.label)

        val folderNode = nodesStore["folder:/storage/emulated/0/Documents/Campus_OS"]
        assertNotNull(folderNode)

        val projectNode = nodesStore["project:campus_os"]
        assertNotNull(projectNode)
        assertTrue(projectNode!!.label.equals("Campus OS", ignoreCase = true))

        // Verifies edges
        assertTrue(edgesStore.any { it.relationType == GraphRelationType.LOCATED_IN.name })
        assertTrue(edgesStore.any { it.relationType == GraphRelationType.PART_OF.name && it.targetNodeId == "project:campus_os" })
        assertTrue(edgesStore.any { it.relationType == GraphRelationType.MENTIONS.name })
    }

    @Test
    fun testExplicitRelationsAndRelationalLookups() = runBlocking {
        // Link file to Campus OS project explicitly
        knowledgeGraph.addExplicitRelation(
            sourceUriOrId = "/storage/emulated/0/Documents/presentation.pptx",
            targetEntityLabel = "Campus OS",
            relationType = GraphRelationType.PART_OF,
            targetType = GraphEntityType.PROJECT
        )

        knowledgeGraph.addExplicitRelation(
            sourceUriOrId = "/storage/emulated/0/Documents/README.md",
            targetEntityLabel = "Campus OS",
            relationType = GraphRelationType.REFERENCES,
            targetType = GraphEntityType.PROJECT
        )

        // Query entities connected to "Campus OS"
        val related = knowledgeGraph.findRelatedEntities("Campus OS")
        assertTrue(related.size >= 2)
        assertTrue(related.any { it.neighborNode.label == "presentation.pptx" && it.edge.relationType == GraphRelationType.PART_OF.name })
        assertTrue(related.any { it.neighborNode.label == "README.md" && it.edge.relationType == GraphRelationType.REFERENCES.name })

        // Check human-readable explanation
        val explanation = knowledgeGraph.explainRelationships("Campus OS")
        assertTrue(explanation.contains("Knowledge Graph Relations for 'Campus OS'"))
        assertTrue(explanation.contains("presentation.pptx"))
        assertTrue(explanation.contains("README.md"))
    }

    @Test
    fun testKnowledgeGraphToolsDispatch() = runBlocking {
        knowledgeGraph.addExplicitRelation(
            sourceUriOrId = "/storage/emulated/0/Documents/thesis.docx",
            targetEntityLabel = "Machine Learning",
            relationType = GraphRelationType.RELATED_TO,
            targetType = GraphEntityType.TOPIC
        )

        val queryTool = QueryKnowledgeGraphTool(knowledgeGraph)
        val result = queryTool.execute(mapOf("entity" to "Machine Learning"))
        assertTrue(result.success)
        assertTrue(result.data.getJSONArray("connections").length() >= 1)

        val addTool = AddFileRelationTool(knowledgeGraph)
        val addResult = addTool.execute(
            mapOf(
                "fileUri" to "/storage/emulated/0/Documents/survey.pdf",
                "targetEntity" to "Machine Learning",
                "relationType" to "PART_OF"
            )
        )
        assertTrue(addResult.success)
    }

    private class MockGraphDao(
        val nodes: MutableMap<String, GraphNodeEntity>,
        val edges: MutableList<GraphEdgeEntity>
    ) : GraphDao {
        private var currentId = 1L

        override suspend fun insertNode(node: GraphNodeEntity): Long {
            val id = if (node.id == 0L) currentId++ else node.id
            val n = node.copy(id = id)
            nodes[node.nodeId] = n
            return id
        }

        override suspend fun insertNodes(nodesList: List<GraphNodeEntity>) {
            nodesList.forEach { insertNode(it) }
        }

        override suspend fun getNode(nodeId: String): GraphNodeEntity? = nodes[nodeId]

        override suspend fun searchNodes(query: String): List<GraphNodeEntity> {
            val q = query.lowercase()
            return nodes.values.filter { it.label.lowercase().contains(q) || it.nodeId.lowercase().contains(q) }
        }

        override fun getAllNodes(): Flow<List<GraphNodeEntity>> = flow { emit(nodes.values.toList()) }
        override suspend fun getAllNodesSync(): List<GraphNodeEntity> = nodes.values.toList()

        override suspend fun insertEdge(edge: GraphEdgeEntity): Long {
            val id = if (edge.id == 0L) currentId++ else edge.id
            val e = edge.copy(id = id)
            edges.removeAll { it.sourceNodeId == edge.sourceNodeId && it.targetNodeId == edge.targetNodeId && it.relationType == edge.relationType }
            edges.add(e)
            return id
        }

        override suspend fun insertEdges(edgesList: List<GraphEdgeEntity>) {
            edgesList.forEach { insertEdge(it) }
        }

        override suspend fun getOutEdges(sourceNodeId: String): List<GraphEdgeEntity> {
            return edges.filter { it.sourceNodeId == sourceNodeId }
        }

        override suspend fun getInEdges(targetNodeId: String): List<GraphEdgeEntity> {
            return edges.filter { it.targetNodeId == targetNodeId }
        }

        override suspend fun getEdgesForNode(nodeId: String): List<GraphEdgeEntity> {
            return edges.filter { it.sourceNodeId == nodeId || it.targetNodeId == nodeId }
        }

        override suspend fun getEdgesForNodeWithRelation(nodeId: String, relationType: String): List<GraphEdgeEntity> {
            return edges.filter { (it.sourceNodeId == nodeId || it.targetNodeId == nodeId) && it.relationType == relationType }
        }

        override suspend fun getAllEdgesSync(): List<GraphEdgeEntity> = edges

        override suspend fun deleteNode(nodeId: String) {
            nodes.remove(nodeId)
            deleteEdgesForNode(nodeId)
        }

        override suspend fun deleteEdgesForNode(nodeId: String) {
            edges.removeAll { it.sourceNodeId == nodeId || it.targetNodeId == nodeId }
        }

        override suspend fun clearAllNodes() {
            nodes.clear()
        }

        override suspend fun clearAllEdges() {
            edges.clear()
        }
    }
}
