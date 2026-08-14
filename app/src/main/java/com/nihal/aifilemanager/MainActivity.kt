package com.nihal.aifilemanager

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        
        // Prompt Manage External Storage (All Files Access) on Android 11+
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            if (!android.os.Environment.isExternalStorageManager()) {
                try {
                    val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = android.net.Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
        }

        setContent {
            AppTheme {
                AppScreen()
            }
        }
    }
}

// Light & Dark theme color system configurations (Slate / Blue)
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF3B82F6),
            background = Color(0xFF0F172A),
            surface = Color(0xFF1E293B),
            onBackground = Color(0xFFF8FAFC),
            onSurface = Color(0xFFF8FAFC),
            secondaryContainer = Color(0xFF334155),
            surfaceVariant = Color(0xFF1E293B)
        ),
        content = content
    )
}

data class FileCategory(val name: String, val icon: String, val color: Color, val filter: (FileEntity) -> Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(viewModel: FileViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current

    // Collect variables from View Model
    val chatMessages by viewModel.chatMessages.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()
    val isChatLoading by viewModel.isChatLoading.collectAsState()
    val apiKey by viewModel.apiKey.collectAsState()
    val localModeEnabled by viewModel.isLocalModeEnabled.collectAsState()
    val isEmbeddingLoaded by viewModel.isEmbeddingModelLoaded.collectAsState()
    val isLlamaLoaded by viewModel.isLlamaModelLoaded.collectAsState()

    var showSettings by remember { mutableStateOf(false) }
    var apiKeyInput by remember(apiKey) { mutableStateOf(apiKey) }
    var isApiKeyVisible by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showLocalSetup by remember { mutableStateOf(false) }
    var showPipelineDebug by remember { mutableStateOf(false) }

    // Dialog & browser states
    var selectedCategoryForView by remember { mutableStateOf<FileCategory?>(null) }
    var browsingDirectoryByFile by remember { mutableStateOf<File?>(null) }
    var selectedFileForDetail by remember { mutableStateOf<FileEntity?>(null) }

    // Message/input states
    var messageText by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }

    // Fetch database items directly to count categories locally
    val db = remember { AppDatabase.getDatabase(context) }
    val allFilesState = db.fileDao().getAllFiles().collectAsState(initial = emptyList())
    val allFiles = allFilesState.value

    // Dark Mode forced colors
    val isDarkMode = true
    val backgroundColor = Color(0xFF090D16)
    val cardColor = Color(0xFF131A2A)
    val textColor = Color(0xFFF8FAFC)
    val textSubColor = Color(0xFF94A3B8)
    val dividerColor = Color(0xFF1E293B)

    // Voice recognition setup
    val speechRecognizerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrEmpty()) {
                messageText = spokenText
            }
        }
    }

    fun startVoiceInput() {
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak to Local AI...")
        }
        try {
            speechRecognizerLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Voice input not supported on this device", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "AI File Manager Local",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = textColor
                        )
                        Text(
                            text = if (isScanning) scanProgress else "🌌 Local AI Engine Synced",
                            fontSize = 11.sp,
                            color = textSubColor
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && 
                                !android.os.Environment.isExternalStorageManager()) {
                                try {
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                        data = android.net.Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                    context.startActivity(intent)
                                }
                            } else {
                                viewModel.scanWholePhoneStorage()
                            }
                        },
                        enabled = !isScanning
                    ) {
                        Text("🔄", fontSize = 18.sp)
                    }
                    IconButton(onClick = { showClearConfirm = true }) {
                        Text("🗑️", fontSize = 18.sp)
                    }
                    IconButton(onClick = { showLocalSetup = true }) {
                        Text("⚙️", fontSize = 18.sp)
                    }
                    IconButton(onClick = { showPipelineDebug = true }) {
                        Text("📊", fontSize = 18.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = cardColor,
                    titleContentColor = textColor
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // Message lists
                val chatListState = rememberLazyListState()
                LaunchedEffect(chatMessages.size, isChatLoading) {
                    if (chatMessages.isNotEmpty()) {
                        chatListState.animateScrollToItem(chatMessages.size - 1)
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (chatMessages.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("🤖 Local AI Conversational Search", fontWeight = FontWeight.Bold, color = textColor)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Ask questions about your local documents:\n• 'Find my python practicals'\n• 'Show my light bill details'",
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                                color = textSubColor
                            )
                        }
                    } else {
                        LazyColumn(
                            state = chatListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            items(chatMessages) { message ->
                                ChatBubble(message = message, onFileClick = { selectedFileForDetail = it })
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }
                }

                if (isChatLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (localModeEnabled) "Local AI is reading and reasoning..." else "Gemini is scanning files...",
                            fontSize = 11.sp,
                            color = Color(0xFF3B82F6),
                            fontStyle = FontStyle.Italic
                        )
                    }
                }

                // Pending action confirmation card
                val pendingAction by viewModel.pendingFileAction.collectAsState()
                pendingAction?.let { action ->
                    ActionConfirmationCard(
                        action = action,
                        onConfirm = { viewModel.confirmPendingAction() },
                        onCancel = { viewModel.cancelPendingAction() }
                    )
                }

                // Attach image preview panel
                attachedImageUri?.let { uri ->
                    AttachedImagePreview(uri = uri, onRemove = { attachedImageUri = null })
                }

                // Bottom Chat input Panel
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val attachedImagePicker = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.GetContent()
                    ) { uri: Uri? ->
                        if (uri != null) attachedImageUri = uri
                    }

                    IconButton(onClick = { attachedImagePicker.launch("image/*") }) {
                        Text("📷", fontSize = 18.sp)
                    }
                    IconButton(onClick = { startVoiceInput() }) {
                        Text("🎤", fontSize = 18.sp)
                    }
                    OutlinedTextField(
                        value = messageText,
                        onValueChange = { messageText = it },
                        placeholder = { Text("Ask Local AI to find files...", color = textSubColor) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = textColor,
                            unfocusedTextColor = textColor,
                            focusedBorderColor = Color(0xFF3B82F6),
                            unfocusedBorderColor = dividerColor
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        maxLines = 3
                    )
                    Button(
                        onClick = {
                            if (messageText.isNotBlank() || attachedImageUri != null) {
                                viewModel.sendMessage(messageText.trim(), attachedImageUri)
                                messageText = ""
                                attachedImageUri = null
                                focusManager.clearFocus()
                            }
                        },
                        enabled = (messageText.isNotBlank() || attachedImageUri != null) && !isChatLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                    ) {
                        Text("Send", fontSize = 12.sp)
                    }
                }
            }

            // Settings Dialog Panel
            if (showSettings) {
                Dialog(onDismissRequest = { showSettings = false }) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = cardColor)
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text("🔑 Settings & Credentials", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = textColor)
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it },
                                label = { Text("Google Gemini API Key") },
                                singleLine = true,
                                visualTransformation = if (isApiKeyVisible) PasswordVisualTransformation() else VisualTransformation.None,
                                trailingIcon = {
                                    IconButton(onClick = { isApiKeyVisible = !isApiKeyVisible }) {
                                        Text(if (isApiKeyVisible) "🙈" else "👁️")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Button(
                                    onClick = { showClearConfirm = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                                ) {
                                    Text("Clear Chat")
                                }
                                Button(
                                    onClick = {
                                        viewModel.saveApiKey(apiKeyInput.trim())
                                        showSettings = false
                                    }
                                ) {
                                    Text("Save")
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "🔒 Sandbox Isolation:\n" +
                                        "Scans are stored locally in Room SQLite database. SSL HTTPS connections route directly to Google's backend API endpoints.",
                                fontSize = 9.sp,
                                color = textSubColor
                            )
                        }
                    }
                }
            }

            // Clear Chat confirmation Dialog
            if (showClearConfirm) {
                AlertDialog(
                    onDismissRequest = { showClearConfirm = false },
                    title = { Text("Clear Chat Logs?") },
                    text = { Text("This deletes all active chat records locally. Files remain unaffected.") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                viewModel.clearChat()
                                showClearConfirm = false
                                showSettings = false
                            }
                        ) {
                            Text("Delete", color = Color.Red)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearConfirm = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            // Indexed Category Details viewer
            selectedCategoryForView?.let { cat ->
                val files = allFiles.filter(cat.filter)
                Dialog(onDismissRequest = { selectedCategoryForView = null }) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.85f),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = cardColor)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${cat.icon} ${cat.name}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = textColor)
                                TextButton(onClick = { selectedCategoryForView = null }) {
                                    Text("Close")
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            if (files.isEmpty()) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text("No files indexed in this category", color = textSubColor)
                                }
                            } else {
                                LazyColumn(modifier = Modifier.weight(1f)) {
                                    items(files) { file ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedFileForDetail = file
                                                }
                                                .padding(vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("📄", fontSize = 20.sp)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(file.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, color = textColor, fontWeight = FontWeight.SemiBold)
                                                Text(String.format("%.1f KB", file.size / 1024f), fontSize = 10.sp, color = textSubColor)
                                            }
                                        }
                                        HorizontalDivider(color = dividerColor)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Real-time Local Storage File Browser Directory Dialog
            browsingDirectoryByFile?.let { directory ->
                FolderBrowserDialog(
                    directory = directory,
                    onDismiss = { browsingDirectoryByFile = null },
                    onFileClick = { selectedFileForDetail = it },
                    cardColor = cardColor,
                    textColor = textColor,
                    textSubColor = textSubColor,
                    dividerColor = dividerColor
                )
            }

            // File detail dialog
            selectedFileForDetail?.let { file ->
                FileContentDialog(file = file, onDismiss = { selectedFileForDetail = null })
            }

            // Local AI Setup Dialog Dashboard (Version 1.4.0 Local)
            if (showLocalSetup) {
                LocalSetupScreen(
                    viewModel = viewModel,
                    onDismiss = { showLocalSetup = false }
                )
            }

            if (showPipelineDebug) {
                PipelineDebugDialog(
                    viewModel = viewModel,
                    onDismiss = { showPipelineDebug = false }
                )
            }
        }
    }
}

// Category Grid Card UI helper Composable
@Composable
fun CategoryGridCard(
    cat: FileCategory,
    allFiles: List<FileEntity>,
    textColor: Color,
    textSubColor: Color,
    cardColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val count = allFiles.count(cat.filter)
    var isPressed by remember { mutableStateOf(false) }
    val scaleState by animateFloatAsState(if (isPressed) 0.92f else 1.0f, label = "GridScale")

    Card(
        modifier = modifier
            .height(95.dp)
            .scale(scaleState)
            .clickable {
                onClick()
            },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(cat.color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(cat.icon, fontSize = 18.sp)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = cat.name,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$count",
                fontSize = 11.sp,
                color = textSubColor
            )
        }
    }
}

// Real-time Local Storage File Browser Directory Dialog Helper
@Composable
fun FolderBrowserDialog(
    directory: File,
    onDismiss: () -> Unit,
    onFileClick: (FileEntity) -> Unit,
    cardColor: Color,
    textColor: Color,
    textSubColor: Color,
    dividerColor: Color
) {
    var currentDir by remember { mutableStateOf(directory) }
    
    // Read actual files in current directory in real-time
    val filesList = remember(currentDir) {
        try {
            currentDir.listFiles()?.filter { !it.name.startsWith(".") }?.sortedWith(
                compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }
            ) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = cardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("📁", fontSize = 20.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = currentDir.name.ifBlank { "Storage" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = textColor
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                // Breadcrumbs showing navigation path
                val externalPath = Environment.getExternalStorageDirectory().absolutePath
                val breadcrumb = currentDir.absolutePath.replace(externalPath, "Internal Storage")
                Text(
                    text = breadcrumb,
                    fontSize = 10.sp,
                    color = textSubColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                
                // Back button if we are inside a subdirectory of the external root path
                if (currentDir.absolutePath != externalPath) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                currentDir.parentFile?.let { currentDir = it }
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("↩️", fontSize = 16.sp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(".. Go back", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textColor)
                    }
                    HorizontalDivider(color = dividerColor)
                }

                if (filesList.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Empty Folder", color = textSubColor)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(filesList) { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (file.isDirectory) {
                                            currentDir = file
                                        } else {
                                            // Build a temporary FileEntity to view/open this file
                                            val mime = when (file.extension.lowercase()) {
                                                "pdf" -> "application/pdf"
                                                "txt" -> "text/plain"
                                                "jpg", "jpeg" -> "image/jpeg"
                                                "png" -> "image/png"
                                                else -> "application/octet-stream"
                                            }
                                            val tempEntity = FileEntity(
                                                uri = file.absolutePath,
                                                displayName = file.name,
                                                mimeType = mime,
                                                size = file.length(),
                                                lastModified = file.lastModified(),
                                                content = "[Use Smart Search to read full document content]"
                                            )
                                            onFileClick(tempEntity)
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (file.isDirectory) "📁" else "📄", fontSize = 20.sp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor
                                    )
                                    val details = if (file.isDirectory) {
                                        "Folder"
                                    } else {
                                        String.format("%.1f KB", file.length() / 1024f)
                                    }
                                    Text(details, fontSize = 10.sp, color = textSubColor)
                                }
                                if (file.isDirectory) {
                                    Text(">", color = textSubColor)
                                }
                            }
                            HorizontalDivider(color = dividerColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AttachedImagePreview(uri: Uri, onRemove: () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(uri) {
        try {
            val inputStream = context.contentResolver.openInputStream(uri)
            BitmapFactory.decodeStream(inputStream)
        } catch (e: Exception) {
            null
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Preview Image",
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        } else {
            Text("🖼️", fontSize = 20.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Visual Attachment Ready",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(24.dp)) {
            Text("❌", fontSize = 11.sp)
        }
    }
}

@Composable
fun ChatBubble(message: ChatMessage, onFileClick: (FileEntity) -> Unit) {
    val context = LocalContext.current
    val bubbleShape = if (message.isUser) {
        RoundedCornerShape(12.dp, 12.dp, 0.dp, 12.dp)
    } else {
        RoundedCornerShape(12.dp, 12.dp, 12.dp, 0.dp)
    }
    
    val alignment = if (message.isUser) Alignment.End else Alignment.Start
    val containerColor = if (message.isUser) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (message.isUser) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Box(
            modifier = Modifier
                .clip(bubbleShape)
                .background(containerColor)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .widthIn(max = 280.dp)
        ) {
            Column {
                // If message contains an imageUri, draw it inside the bubble
                message.imageUri?.let { imgUriString ->
                    val imgUri = Uri.parse(imgUriString)
                    val bitmap = remember(imgUri) {
                        try {
                            val inputStream = context.contentResolver.openInputStream(imgUri)
                            BitmapFactory.decodeStream(inputStream)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    bitmap?.let { b ->
                        Image(
                            bitmap = b.asImageBitmap(),
                            contentDescription = "Chat image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                
                Text(
                    text = message.text,
                    color = contentColor,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Attached referenced files list
        if (message.referencedFiles.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "📎 REFERENCED DOCUMENTS:",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Gray,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                message.referencedFiles.forEach { file ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clickable { onFileClick(file) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("📄", fontSize = 14.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val sizeText = String.format("%.1f KB", file.size / 1024f)
                                Text(
                                    text = sizeText,
                                    fontSize = 9.sp,
                                    color = Color.Gray
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FileContentDialog(file: FileEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = "📄 File Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Name: ${file.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Location: ${file.uri}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "INDEXED CONTENT TEXT:",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .padding(8.dp)
                ) {
                    val scrollState = rememberScrollState()
                    Text(
                        text = if (file.content.isBlank()) "[No text extracted from this file]" else file.content,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            try {
                                val javaFile = File(file.uri)
                                val authority = "${context.packageName}.fileprovider"
                                val contentUri = FileProvider.getUriForFile(context, authority, javaFile)
                                val mime = file.mimeType ?: "application/octet-stream"
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(contentUri, mime)
                                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Cannot open file: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    ) {
                        Text("Open Document 📄")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    }
}
