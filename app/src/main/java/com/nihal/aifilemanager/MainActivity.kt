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
    val isChatLoading by viewModel.isChatLoading.collectAsState()
    val apiKey by viewModel.apiKey.collectAsState()
    val indexedCount by viewModel.indexedFilesCount.collectAsState()

    // Fetch database items directly to count categories locally
    val db = remember { AppDatabase.getDatabase(context) }
    val allFilesState = db.fileDao().getAllFiles().collectAsState(initial = emptyList())
    val allFiles = allFilesState.value

    // GUI state triggers
    var isDarkMode by remember { mutableStateOf(true) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    
    // Browsing triggers
    var selectedCategoryForView by remember { mutableStateOf<FileCategory?>(null) }
    var browsingDirectoryByFile by remember { mutableStateOf<File?>(null) }
    var selectedFileForDetail by remember { mutableStateOf<FileEntity?>(null) }
    
    // Inputs
    var apiKeyInput by remember(apiKey) { mutableStateOf(apiKey) }
    var messageText by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
    var isApiKeyVisible by remember { mutableStateOf(false) }

    // Dynamic storage bytes calculation using StatFs (queries external storage root for full accuracy)
    val storageStats = remember(isScanning) {
        try {
            val path = Environment.getExternalStorageDirectory()
            val stat = StatFs(path.path)
            val blockSize = stat.blockSizeLong
            val totalBlocks = stat.blockCountLong
            val availableBlocks = stat.availableBlocksLong
            val totalBytes = totalBlocks * blockSize
            val availableBytes = availableBlocks * blockSize
            val usedBytes = totalBytes - availableBytes
            
            val totalGB = totalBytes / (1024f * 1024f * 1024f)
            val usedGB = usedBytes / (1024f * 1024f * 1024f)
            
            Pair(usedGB, totalGB)
        } catch (e: Exception) {
            Pair(58.8f, 128.0f)
        }
    }

    // Dynamic animated storage progress
    var progressTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(storageStats) {
        progressTarget = storageStats.first / storageStats.second
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
        label = "StorageProgress"
    )

    // Storage permission checks
    var isStoragePermissionGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                true
            }
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isStoragePermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Environment.isExternalStorageManager()
                } else {
                    true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Launcher Result activities
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) attachedImageUri = uri
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val speechResults = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!speechResults.isNullOrEmpty()) {
                messageText = speechResults[0]
            }
        }
    }

    fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to AI File Manager...")
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Voice search not available on device", Toast.LENGTH_SHORT).show()
        }
    }

    // Color definitions based on Dark/Light mode
    val backgroundColor = if (isDarkMode) Color(0xFF0F172A) else Color(0xFFF1F5F9)
    val cardColor = if (isDarkMode) Color(0xFF1E293B) else Color(0xFFFFFFFF)
    val textColor = if (isDarkMode) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSubColor = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)
    val dividerColor = if (isDarkMode) Color(0xFF334155) else Color(0xFFE2E8F0)

    val categories = listOf(
        FileCategory("Photos", "🖼️", Color(0xFF3B82F6)) { it.mimeType?.startsWith("image/") == true },
        FileCategory("Videos", "🎥", Color(0xFF8B5CF6)) { it.mimeType?.startsWith("video/") == true },
        FileCategory("Audio", "🎵", Color(0xFFF59E0B)) { it.mimeType?.startsWith("audio/") == true },
        FileCategory("Documents", "📄", Color(0xFF10B981)) { it.mimeType == "application/pdf" || it.mimeType == "text/plain" },
        FileCategory("APKs", "🤖", Color(0xFFEF4444)) { it.displayName.endsWith(".apk", ignoreCase = true) },
        FileCategory("Archives", "📦", Color(0xFFEC4899)) {
            it.displayName.endsWith(".zip", ignoreCase = true) ||
            it.displayName.endsWith(".rar", ignoreCase = true) ||
            it.displayName.endsWith(".7z", ignoreCase = true)
        }
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar(
                containerColor = cardColor,
                tonalElevation = 8.dp
            ) {
                NavigationBarItem(
                    selected = true,
                    onClick = { /* Stay on Files tab */ },
                    icon = { Text("📁", fontSize = 20.sp) },
                    label = { Text("Files", fontWeight = FontWeight.Bold, color = textColor) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { showChatSheet = true },
                    icon = { Text("🌌", fontSize = 20.sp) },
                    label = { Text("Smart Search", color = textSubColor) }
                )
            }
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
                    .verticalScroll(rememberScrollState())
            ) {
                // Header Bar (My Files)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "My Files",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                    Row {
                        IconButton(onClick = { isDarkMode = !isDarkMode }) {
                            Text(if (isDarkMode) "☀️" else "🌙", fontSize = 20.sp)
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Text("⚙️", fontSize = 20.sp)
                        }
                    }
                }

                // Storage Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .shadow(4.dp, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "All files",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = String.format("%.1f GB", storageStats.first),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF3B82F6)
                            )
                            Text(
                                text = String.format(" | %.0f GB", storageStats.second),
                                fontSize = 14.sp,
                                color = textSubColor,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        
                        // Animated storage bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(dividerColor)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress)
                                    .background(Color(0xFF3B82F6))
                            )
                        }
                    }
                }

                // Categories Grid
                Text(
                    text = "Categories",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                
                // FIXED: Replaced LazyVerticalGrid with static Column/Row layout
                // This resolves the scroll-nesting performance bug completely, providing perfectly smooth scrolls!
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CategoryGridCard(categories[0], allFiles, textColor, textSubColor, cardColor, modifier = Modifier.weight(1f)) {
                            selectedCategoryForView = categories[0]
                        }
                        CategoryGridCard(categories[1], allFiles, textColor, textSubColor, cardColor, modifier = Modifier.weight(1f)) {
                            selectedCategoryForView = categories[1]
                        }
                        CategoryGridCard(categories[2], allFiles, textColor, textSubColor, cardColor, modifier = Modifier.weight(1f)) {
                            selectedCategoryForView = categories[2]
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CategoryGridCard(categories[3], allFiles, textColor, textSubColor, cardColor, modifier = Modifier.weight(1f)) {
                            selectedCategoryForView = categories[3]
                        }
                        CategoryGridCard(categories[4], allFiles, textColor, textSubColor, cardColor, modifier = Modifier.weight(1f)) {
                            selectedCategoryForView = categories[4]
                        }
                        CategoryGridCard(categories[5], allFiles, textColor, textSubColor, cardColor, modifier = Modifier.weight(1f)) {
                            selectedCategoryForView = categories[5]
                        }
                    }
                }

                // Storage permissions prompt
                if (!isStoragePermissionGranted) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFEF4444).copy(alpha = 0.2f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("📂 Storage Permission Required", fontWeight = FontWeight.Bold, color = textColor)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Grant All Files Access to index and browse local documents, invoices, and codes.", fontSize = 11.sp, color = textSubColor)
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        try {
                                            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                                addCategory("android.intent.category.DEFAULT")
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                            context.startActivity(intent)
                                        }
                                    }
                                }
                            ) {
                                Text("Grant Permission")
                            }
                        }
                    }
                }

                // Sources list (Access all folders on storage dynamically!)
                Text(
                    text = "Sources",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor)
                ) {
                    Column {
                        // Fixed Folder path mappings (using actual system folder names e.g. "Download")
                        val sourceFolders = listOf(
                            Pair("Download", "Downloads"),
                            Pair("Documents", "Documents"),
                            Pair("DCIM", "DCIM (Camera)"),
                            Pair("Pictures", "Pictures"),
                            Pair("WhatsApp", "WhatsApp")
                        )
                        
                        sourceFolders.forEachIndexed { idx, pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        // Browses the actual files on device storage in real-time!
                                        val path = File(Environment.getExternalStorageDirectory(), pair.first)
                                        if (path.exists() && path.isDirectory) {
                                            browsingDirectoryByFile = path
                                        } else {
                                            Toast.makeText(context, "${pair.second} folder is empty or not created yet", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("📁", fontSize = 18.sp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(pair.second, color = textColor, fontWeight = FontWeight.SemiBold)
                                }
                                Text(">", color = textSubColor)
                            }
                            if (idx < sourceFolders.size - 1) {
                                HorizontalDivider(color = dividerColor)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(100.dp)) // Padding to scroll past FAB
            }

            // Pulsing Rotating Cosmic AI Milky Way FAB (Bottom Right)
            val infiniteTransition = rememberInfiniteTransition(label = "MilkyWayRotation")
            val rotationAngle by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(8000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "GalaxyRotate"
            )

            val breathingScale by infiniteTransition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "BreathingScale"
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 16.dp, end = 16.dp)
                    .scale(breathingScale)
                    .size(68.dp)
                    .shadow(12.dp, CircleShape)
                    .drawBehind {
                        drawCircle(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFFEC4899)),
                                tileMode = androidx.compose.ui.graphics.TileMode.Mirror
                            )
                        )
                    }
                    .rotate(rotationAngle)
                    .border(3.dp, Color(0xFF0F172A).copy(alpha = 0.5f), CircleShape)
                    .clickable {
                        showChatSheet = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🌌", fontSize = 24.sp)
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
                                visualTransformation = if (isApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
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

            // Conversational AI Assistant Bottom Sheet panel (Opens the chat search)
            if (showChatSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showChatSheet = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = cardColor,
                    dragHandle = { BottomSheetDefaults.DragHandle(color = dividerColor) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.9f)
                            .padding(horizontal = 16.dp)
                    ) {
                        // Conversational Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("AI Search Companion", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = textColor)
                                Text(if (isScanning) "⏳ Running full scan..." else "🔄 Device Synced", fontSize = 10.sp, color = textSubColor)
                            }
                            Button(
                                onClick = { viewModel.scanWholePhoneStorage() },
                                enabled = !isScanning,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(if (isScanning) "Indexing..." else "Sync Storage")
                            }
                        }

                        HorizontalDivider(color = dividerColor)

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
                                    Text("🤖 Gemini Conversational Search", fontWeight = FontWeight.Bold, color = textColor)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        "Scan storage and ask questions like:\n• 'Find my python practicals'\n• 'Show my light bill details'",
                                        textAlign = TextAlign.Center,
                                        fontSize = 12.sp,
                                        color = textSubColor
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = chatListState,
                                    modifier = Modifier.fillMaxSize()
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
                                Text("Gemini is reading and scanning...", fontSize = 11.sp, color = Color(0xFF3B82F6), fontStyle = FontStyle.Italic)
                            }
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
                                placeholder = { Text("Ask Gemini to find files...") },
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
                                modifier = Modifier.height(56.dp)
                            ) {
                                Text("Send")
                            }
                        }
                    }
                }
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
