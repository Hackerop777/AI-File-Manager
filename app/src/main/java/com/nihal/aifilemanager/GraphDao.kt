package com.nihal.aifilemanager

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface GraphDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNode(node: GraphNodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNodes(nodes: List<GraphNodeEntity>)

    @Query("SELECT * FROM graph_nodes WHERE nodeId = :nodeId LIMIT 1")
    suspend fun getNode(nodeId: String): GraphNodeEntity?

    @Query("SELECT * FROM graph_nodes WHERE label LIKE '%' || :query || '%' OR nodeId LIKE '%' || :query || '%'")
    suspend fun searchNodes(query: String): List<GraphNodeEntity>

    @Query("SELECT * FROM graph_nodes")
    fun getAllNodes(): Flow<List<GraphNodeEntity>>

    @Query("SELECT * FROM graph_nodes")
    suspend fun getAllNodesSync(): List<GraphNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEdge(edge: GraphEdgeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEdges(edges: List<GraphEdgeEntity>)

    @Query("SELECT * FROM graph_edges WHERE sourceNodeId = :sourceNodeId")
    suspend fun getOutEdges(sourceNodeId: String): List<GraphEdgeEntity>

    @Query("SELECT * FROM graph_edges WHERE targetNodeId = :targetNodeId")
    suspend fun getInEdges(targetNodeId: String): List<GraphEdgeEntity>

    @Query("SELECT * FROM graph_edges WHERE sourceNodeId = :nodeId OR targetNodeId = :nodeId")
    suspend fun getEdgesForNode(nodeId: String): List<GraphEdgeEntity>

    @Query("SELECT * FROM graph_edges WHERE (sourceNodeId = :nodeId OR targetNodeId = :nodeId) AND relationType = :relationType")
    suspend fun getEdgesForNodeWithRelation(nodeId: String, relationType: String): List<GraphEdgeEntity>

    @Query("SELECT * FROM graph_edges")
    suspend fun getAllEdgesSync(): List<GraphEdgeEntity>

    @Query("DELETE FROM graph_nodes WHERE nodeId = :nodeId")
    suspend fun deleteNode(nodeId: String)

    @Query("DELETE FROM graph_edges WHERE sourceNodeId = :nodeId OR targetNodeId = :nodeId")
    suspend fun deleteEdgesForNode(nodeId: String)

    @Query("DELETE FROM graph_nodes")
    suspend fun clearAllNodes()

    @Query("DELETE FROM graph_edges")
    suspend fun clearAllEdges()

    @Transaction
    suspend fun clearGraph() {
        clearAllEdges()
        clearAllNodes()
    }
}
