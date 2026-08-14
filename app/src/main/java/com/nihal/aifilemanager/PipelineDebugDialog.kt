package com.nihal.aifilemanager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun PipelineDebugDialog(
    viewModel: FileViewModel,
    onDismiss: () -> Unit
) {
    val latestTrace by viewModel.latestPipelineTrace.collectAsState()
    val allTraces by viewModel.allPipelineTraces.collectAsState()
    val benchmarkStats = viewModel.getBenchmarkStats()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedTrace by remember(latestTrace) { mutableStateOf(latestTrace) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("⚡", fontSize = 20.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pipeline Observability & Debugger",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Text("✕", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Tabs
                TabRow(
                    selectedTabIndex = selectedTab,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("⚡ Trace Waterfall") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("📊 Candidates") }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("📈 Benchmarks") }
                    )
                }

                val currentTrace = selectedTrace ?: latestTrace

                if (currentTrace == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No query traces captured yet.\nSend a query in the chat to see real-time pipeline telemetry.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    when (selectedTab) {
                        0 -> TraceWaterfallView(currentTrace, viewModel)
                        1 -> CandidateScoresView(currentTrace)
                        2 -> BenchmarkStatsView(benchmarkStats, allTraces.size, viewModel)
                    }
                }
            }
        }
    }
}

@Composable
fun TraceWaterfallView(
    trace: PipelineExecutionTrace,
    viewModel: FileViewModel
) {
    val rTrace = trace.retrievalTrace

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Query: \"${trace.userQuery}\"",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    if (rTrace != null) {
                        Text(
                            text = "Normalized Tokens: [${rTrace.normalizedTokens.joinToString(", ")}]",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Mode: ${if (trace.isLocalMode) "Local GGUF" else "Gemini API"} | Total Latency: ${trace.totalPipelineLatencyMs} ms",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (rTrace != null) {
            item {
                Text(
                    text = "Retrieval Latency Waterfall",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                WaterfallRow("Keyword Search (Token matching)", rTrace.keywordLatencyMs, rTrace.totalRetrievalLatencyMs)
                WaterfallRow("Semantic Search (Cosine similarity)", rTrace.semanticLatencyMs, rTrace.totalRetrievalLatencyMs)
                WaterfallRow("RRF Rank Fusion", rTrace.rrfLatencyMs, rTrace.totalRetrievalLatencyMs)
                WaterfallRow("ML Feature Reranking", rTrace.rerankLatencyMs, rTrace.totalRetrievalLatencyMs)
                WaterfallRow("Total Retrieval Time", rTrace.totalRetrievalLatencyMs, trace.totalPipelineLatencyMs, isTotal = true)
                WaterfallRow("LFM Agent Inference", trace.lfmInferenceTimeMs, trace.totalPipelineLatencyMs, isTotal = true)
            }
        }

        if (trace.agentSteps.isNotEmpty()) {
            item {
                Text(
                    text = "Agent Execution Steps (${trace.agentSteps.size} steps)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            items(trace.agentSteps) { step ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Step ${step.stepNumber}: ${step.toolName}",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${step.toolLatencyMs} ms | ${if (step.toolSuccess) "SUCCESS" else "FAILED"}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (step.toolSuccess) Color(0xFF2E7D32) else Color(0xFFC62828)
                            )
                        }
                        Text(
                            text = "Args: ${step.toolArguments}",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Observation: ${step.observationSummary}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Decision Evidence Report (Why this file was selected)",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            val evidence = viewModel.getEvidenceReport(trace)
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = evidence,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color(0xFFE0E0E0),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
fun WaterfallRow(
    label: String,
    stageMs: Long,
    parentMs: Long,
    isTotal: Boolean = false
) {
    val pct = if (parentMs > 0) (stageMs.toFloat() / parentMs.toFloat()).coerceIn(0f, 1f) else 0f
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = if (isTotal) 13.sp else 12.sp,
                fontWeight = if (isTotal) FontWeight.Bold else FontWeight.Normal
            )
            Text(
                text = "$stageMs ms",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(pct)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (isTotal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
            )
        }
    }
}

@Composable
fun CandidateScoresView(trace: PipelineExecutionTrace) {
    val candidates = trace.retrievalTrace?.candidates ?: emptyList()

    if (candidates.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("No candidate scoring records available for this trace.")
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(candidates) { candidate ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "#${candidate.finalRank} ${candidate.displayName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Score: ${String.format("%.3f", candidate.rerankScore)}",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Keyword Rank: ${candidate.keywordRank?.let { "#$it" } ?: "N/A"} (${candidate.keywordScore.toInt()} pts)",
                            fontSize = 11.sp
                        )
                        Text(
                            text = "Semantic Rank: ${candidate.semanticRank?.let { "#$it" } ?: "N/A"} (Sim: ${String.format("%.2f", candidate.semanticScore)})",
                            fontSize = 11.sp
                        )
                        Text(
                            text = "RRF Rank: #${candidate.rrfRank}",
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ML Features: Overlap ${(candidate.features.filenameOverlap * 100).toInt()}% (40%) | Semantic ${(candidate.features.semanticSimilarity * 100).toInt()}% (35%) | Keyword ${(candidate.features.keywordDensity * 100).toInt()}% (15%) | Recency ${(candidate.features.recencyScore * 100).toInt()}% (10%)",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun BenchmarkStatsView(stats: PipelineBenchmarkStats, bufferCount: Int, viewModel: FileViewModel) {
    val hwMetrics by produceState<DeviceHardwareMetrics?>(initialValue = null) {
        value = viewModel.getHardwareMetrics()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "Pipeline Latency & Success Rates",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
        item { BenchmarkMetricCard("Total Queries Profiled", "${stats.totalQueries} (Buffer: $bufferCount/50)") }
        item { BenchmarkMetricCard("Average Retrieval Latency", "${String.format("%.2f", stats.avgRetrievalLatencyMs)} ms") }
        item { BenchmarkMetricCard("Average End-to-End Latency", "${String.format("%.2f", stats.avgAgentLatencyMs)} ms") }
        item { BenchmarkMetricCard("Tool Call Success Rate", "${String.format("%.1f", stats.toolSuccessRate * 100)}%") }
        item { BenchmarkMetricCard("Agent Goal Completion Rate", "${String.format("%.1f", stats.agentSuccessRate * 100)}%") }

        if (hwMetrics != null) {
            val hw = hwMetrics!!
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "On-Device RAM & Storage Profiler",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
            item { BenchmarkMetricCard("Used JVM Heap", "${String.format("%.1f", hw.usedHeapMb)} MB / ${String.format("%.1f", hw.maxHeapMb)} MB") }
            item { BenchmarkMetricCard("Vector Database Memory", "${String.format("%.2f", hw.vectorDbMemoryEstimateKb)} KB (${hw.totalIndexedChunks} chunks)") }
            item { BenchmarkMetricCard("Embedding Cache Hit Rate", "${String.format("%.1f", hw.cacheHitRate * 100)}% (${hw.cacheHits} hits / ${hw.cacheMisses} misses)") }
            item { BenchmarkMetricCard("Cached Vector Entries", "Queries: ${hw.queryCacheEntries} | Chunks: ${hw.chunkCacheEntries}") }
        }
    }
}

@Composable
fun BenchmarkMetricCard(title: String, value: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, fontSize = 13.sp)
            Text(
                text = value,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
