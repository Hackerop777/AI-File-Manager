package com.nihal.aifilemanager

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalSetupScreen(
    viewModel: FileViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val localModeEnabled by viewModel.isLocalModeEnabled.collectAsState()
    val isEmbeddingLoaded by viewModel.isEmbeddingModelLoaded.collectAsState()
    val isLlamaLoaded by viewModel.isLlamaModelLoaded.collectAsState()
    val cpuThreadCount by viewModel.cpuThreadCount.collectAsState()

    var threadsSliderValue by remember { mutableStateOf(cpuThreadCount.toFloat()) }

    // Picker for local GGUF model
    val ggufPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importLlamaModel(uri)
        }
    }

    // Picker for local ONNX embedding model
    val onnxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importEmbeddingModel(uri)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
        title = {
            Text(
                text = "🌌 Local AI Setup & Config",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                // Mode Toggle Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Local AI Mode",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Performs on-device vector embedding and verification",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                    Switch(
                        checked = localModeEnabled,
                        onCheckedChange = { viewModel.toggleLocalMode(it) }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Models section
                Text(
                    text = "Local Models",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Embedding Model Box
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("1. Embedding Model (ONNX)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(
                                text = if (isEmbeddingLoaded) "✓ Active" else "✗ Missing",
                                color = if (isEmbeddingLoaded) Color(0xFF10B981) else Color(0xFFEF4444),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Model used for semantic similarity mapping (e.g., all-MiniLM-L6-v2.onnx)",
                            fontSize = 10.sp,
                            color = Color.Gray
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onnxPickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(if (isEmbeddingLoaded) "Re-import ONNX" else "Import ONNX File", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Llama GGUF Model Box
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("2. Generative Model (GGUF)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(
                                text = if (isLlamaLoaded) "✓ Loaded" else "✗ Unloaded",
                                color = if (isLlamaLoaded) Color(0xFF10B981) else Color(0xFFEF4444),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Model used for chat verification & answers (e.g., LFM2.5-2.6B-Q4_K_M.gguf)",
                            fontSize = 10.sp,
                            color = Color.Gray
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { ggufPickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(if (isLlamaLoaded) "Re-import GGUF" else "Import GGUF File", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Thread Settings
                Text(
                    text = "Hardware Optimization",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("CPU Thread Allocation:", fontSize = 11.sp)
                    Text("${threadsSliderValue.toInt()} Threads", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Slider(
                    value = threadsSliderValue,
                    onValueChange = {
                        threadsSliderValue = it
                        viewModel.updateCpuThreads(it.toInt())
                    },
                    valueRange = 1f..8f,
                    steps = 6
                )
                
                Spacer(modifier = Modifier.height(10.dp))
                
                Text(
                    text = "🔒 Privacy Isolation Status:\n" +
                            "When Local Mode is active, no cloud vector sync or Gemini remote API calls are triggered. All operations happen inside on-device runtime sandboxes.",
                    fontSize = 9.sp,
                    color = Color.Gray,
                    lineHeight = 12.sp
                )
            }
        }
    )
}
