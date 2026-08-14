package com.nihal.aifilemanager

import android.app.Application
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class FileViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = AppDatabase.getDatabase(application).fileDao()
    private val context = application.applicationContext
    private val sharedPrefs = application.getSharedPreferences("ai_file_manager_prefs", Context.MODE_PRIVATE)

    private val _apiKey = MutableStateFlow(sharedPrefs.getString("gemini_api_key", "") ?: "")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    // Expose the count of indexed files in the database
    val indexedFilesCount: StateFlow<Int> = dao.getAllFiles().map { it.size }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading: StateFlow<Boolean> = _isChatLoading.asStateFlow()

    // Smart Insights state loaded from SharedPreferences cache
    private val _dashboardInsights = MutableStateFlow<DashboardInsights?>(loadSavedInsights())
    val dashboardInsights: StateFlow<DashboardInsights?> = _dashboardInsights.asStateFlow()

    // Local AI Configuration properties (Version 1.4.0 Local)
    private val _isLocalModeEnabled = MutableStateFlow(sharedPrefs.getBoolean("local_mode_enabled", false))
    val isLocalModeEnabled: StateFlow<Boolean> = _isLocalModeEnabled.asStateFlow()

    private val _isEmbeddingModelLoaded = MutableStateFlow(false)
    val isEmbeddingModelLoaded: StateFlow<Boolean> = _isEmbeddingModelLoaded.asStateFlow()

    private val _isLlamaModelLoaded = MutableStateFlow(false)
    val isLlamaModelLoaded: StateFlow<Boolean> = _isLlamaModelLoaded.asStateFlow()

    private val _cpuThreadCount = MutableStateFlow(sharedPrefs.getInt("cpu_thread_count", 4))
    val cpuThreadCount: StateFlow<Int> = _cpuThreadCount.asStateFlow()

    val embeddingModel: EmbeddingModel = LocalEmbeddingService(application)
    val reasoningModel: ReasoningModel = LlamaInferenceService(application)

    val fileIndexer: FileIndexer = LocalFileIndexer(
        context = context,
        dao = dao,
        embeddingModel = embeddingModel,
        isLocalModeEnabled = _isLocalModeEnabled,
        apiKey = _apiKey,
        scope = viewModelScope
    )

    val retrievalEngine: RetrievalEngine = LocalRetrievalEngine(
        dao = dao,
        embeddingModel = embeddingModel,
        isLocalModeEnabled = _isLocalModeEnabled,
        apiKey = _apiKey,
        reranker = FeatureScoringReranker(dao, embeddingModel)
    )

    val toolDispatcher = ToolDispatcher(
        listOf(
            SearchFilesTool(retrievalEngine),
            SearchContentTool(dao),
            ReadFileTool(dao),
            GetFileMetadataTool(dao),
            FindSimilarFilesTool(dao, embeddingModel),
            FindDuplicatesTool(dao),
            CompareFilesTool(dao),
            SummarizeDocumentTool(dao),
            ExtractTablesTool(dao),
            AnalyzeFileTool(dao),
            RenameFileTool(dao),
            MoveFileTool(dao),
            CopyFileTool(dao),
            DeleteFileTool(dao),
            OrganizeFilesTool(dao)
        )
    )

    val chiefOfStaffFacade = ChiefOfStaffFacade(
        embeddingModel = embeddingModel,
        reasoningModel = reasoningModel,
        fileIndexer = fileIndexer,
        retrievalEngine = retrievalEngine,
        toolDispatcher = toolDispatcher
    )

    val chiefOfStaffAgent = ChiefOfStaffAgent(
        facade = chiefOfStaffFacade,
        isLocalMode = _isLocalModeEnabled,
        apiKey = _apiKey,
        maxAgentSteps = 4
    )

    val isScanning: StateFlow<Boolean> = chiefOfStaffFacade.fileIndexer.isScanning
    val scanProgress: StateFlow<String> = chiefOfStaffFacade.fileIndexer.scanProgress

    val latestPipelineTrace: StateFlow<PipelineExecutionTrace?> = PipelineTelemetryHub.latestTrace
    val allPipelineTraces: StateFlow<List<PipelineExecutionTrace>> = PipelineTelemetryHub.allTraces

    val pendingFileAction: StateFlow<PendingFileAction?> = ActionConfirmationManager.pendingAction

    fun confirmPendingAction(onComplete: ((FileOperationResult) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = ActionConfirmationManager.executeConfirmedAction(dao)
            val msg = ChatMessage(
                text = if (result.success) "✅ ${result.message}" else "❌ Action failed: ${result.error ?: result.message}",
                isUser = false
            )
            withContext(Dispatchers.Main) {
                _chatMessages.value = _chatMessages.value + msg
                saveMessageToDb(msg)
                onComplete?.invoke(result)
            }
        }
    }

    fun cancelPendingAction() {
        val action = ActionConfirmationManager.pendingAction.value
        ActionConfirmationManager.clearPendingAction()
        if (action != null) {
            val cancelMsg = ChatMessage(
                text = "🚫 Cancelled action: ${action.description}",
                isUser = false
            )
            _chatMessages.value = _chatMessages.value + cancelMsg
            saveMessageToDb(cancelMsg)
        }
    }

    fun getBenchmarkStats(): PipelineBenchmarkStats = PipelineTelemetryHub.getBenchmarkStats()
    fun getEvidenceReport(trace: PipelineExecutionTrace, targetFileId: Long? = null): String =
        PipelineTelemetryHub.generateEvidenceReport(trace, targetFileId)

    suspend fun getHardwareMetrics(): DeviceHardwareMetrics =
        DeviceHardwareProfiler.sampleMetrics(dao)


    init {
        loadChatHistory()
        initializeLocalAI()
        
        viewModelScope.launch {
            var wasScanning = false
            isScanning.collect { scanning ->
                if (wasScanning && !scanning) {
                    extractDashboardInsights()
                }
                wasScanning = scanning
            }
        }
    }

    private fun initializeLocalAI() {
        viewModelScope.launch(Dispatchers.IO) {
            // Wait 500ms to let the app UI finish launching and drawing smoothly
            delay(500)
            
            val onnxPath = sharedPrefs.getString("onnx_model_path", "") ?: ""
            if (onnxPath.isNotEmpty() && File(onnxPath).exists()) {
                val ok = embeddingModel.initialize(onnxPath)
                withContext(Dispatchers.Main) {
                    _isEmbeddingModelLoaded.value = ok
                }
            }
            
            val llamaUriStr = sharedPrefs.getString("llama_model_uri", "") ?: ""
            if (llamaUriStr.isNotEmpty()) {
                try {
                    val uri = Uri.parse(llamaUriStr)
                    withContext(Dispatchers.Main) {
                        reasoningModel.loadModel(uri) { ok ->
                            _isLlamaModelLoaded.value = ok
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun toggleLocalMode(enabled: Boolean) {
        sharedPrefs.edit().putBoolean("local_mode_enabled", enabled).apply()
        _isLocalModeEnabled.value = enabled
    }

    fun updateCpuThreads(count: Int) {
        sharedPrefs.edit().putInt("cpu_thread_count", count).apply()
        _cpuThreadCount.value = count
    }

    fun importEmbeddingModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val destinationFile = File(context.filesDir, "all-MiniLM-L6-v2.onnx")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    destinationFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                val path = destinationFile.absolutePath
                sharedPrefs.edit().putString("onnx_model_path", path).apply()
                
                withContext(Dispatchers.Main) {
                    val ok = embeddingModel.initialize(path)
                    _isEmbeddingModelLoaded.value = ok
                    Toast.makeText(context, if (ok) "Embedding model loaded!" else "Failed loading ONNX model", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Error importing: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun importLlamaModel(uri: Uri) {
        try {
            val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        sharedPrefs.edit().putString("llama_model_uri", uri.toString()).apply()
        reasoningModel.loadModel(uri) { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                _isLlamaModelLoaded.value = ok
                val msg = if (ok) "LFM2.5 GGUF model loaded successfully!" else "Failed loading GGUF model"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun saveApiKey(newKey: String) {
        sharedPrefs.edit().putString("gemini_api_key", newKey).apply()
        _apiKey.value = newKey
    }

    private fun loadChatHistory() {
        viewModelScope.launch {
            val dbMsgs = withContext(Dispatchers.IO) {
                dao.getChatMessagesSync()
            }
            val allFiles = withContext(Dispatchers.IO) {
                dao.getAllFilesSync()
            }

            val mappedMsgs = dbMsgs.map { dbMsg ->
                val fileIds = dbMsg.referencedFileIds.split(",")
                    .filter { it.isNotBlank() }
                    .mapNotNull { it.toLongOrNull() }

                val matchedFiles = fileIds.mapNotNull { id ->
                    allFiles.find { it.id == id }
                }

                ChatMessage(
                    text = dbMsg.text,
                    isUser = dbMsg.isUser,
                    referencedFiles = matchedFiles,
                    imageUri = dbMsg.imageUri
                )
            }
            _chatMessages.value = mappedMsgs
        }
    }

    private fun saveMessageToDb(msg: ChatMessage) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileIdsString = msg.referencedFiles.map { it.id }.joinToString(",")
                val dbMsg = DbChatMessage(
                    text = msg.text,
                    isUser = msg.isUser,
                    imageUri = msg.imageUri,
                    referencedFileIds = fileIdsString
                )
                dao.insertChatMessage(dbMsg)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun clearChat() {
        _chatMessages.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearChatMessages()
        }
    }

    private fun loadSavedInsights(): DashboardInsights? {
        val json = sharedPrefs.getString("dashboard_insights_json", "") ?: ""
        return if (json.isNotBlank()) parseInsightsJson(json) else null
    }

    private fun parseInsightsJson(json: String): DashboardInsights? {
        return try {
            val root = JSONObject(json)
            
            val billsList = mutableListOf<BillInsight>()
            val billsArray = root.optJSONArray("bills")
            if (billsArray != null) {
                for (i in 0 until billsArray.length()) {
                    val b = billsArray.getJSONObject(i)
                    billsList.add(BillInsight(
                        fileName = b.optString("fileName"),
                        vendor = b.optString("vendor"),
                        amount = b.optString("amount"),
                        date = b.optString("date")
                    ))
                }
            }

            val idCardsList = mutableListOf<IdCardInsight>()
            val idsArray = root.optJSONArray("idCards")
            if (idsArray != null) {
                for (i in 0 until idsArray.length()) {
                    val d = idsArray.getJSONObject(i)
                    idCardsList.add(IdCardInsight(
                        fileName = d.optString("fileName"),
                        title = d.optString("title"),
                        docNumber = d.optString("docNumber"),
                        holderName = d.optString("holderName")
                    ))
                }
            }

            val academicsList = mutableListOf<AcademicInsight>()
            val acaArray = root.optJSONArray("academicDocs")
            if (acaArray != null) {
                for (i in 0 until acaArray.length()) {
                    val a = acaArray.getJSONObject(i)
                    academicsList.add(AcademicInsight(
                        fileName = a.optString("fileName"),
                        subject = a.optString("subject"),
                        topic = a.optString("topic")
                    ))
                }
            }

            DashboardInsights(billsList, idCardsList, academicsList)
        } catch (e: Exception) {
            null
        }
    }

    // Helper for direct REST-based Google Gemini Embeddings API (Option 2)
    private suspend fun getEmbeddingVector(text: String, apiKey: String): FloatArray? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || text.isBlank()) return@withContext null
        try {
            val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/text-embedding-004:embedContent?key=$apiKey")
            val conn = url.openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json; utf-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.doOutput = true

            val requestBody = JSONObject().apply {
                put("content", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", text)
                        })
                    })
                })
            }

            conn.outputStream.use { os ->
                val input = requestBody.toString().toByteArray(Charsets.UTF_8)
                os.write(input, 0, input.size)
            }

            val responseCode = conn.responseCode
            if (responseCode == java.net.HttpURLConnection.HTTP_OK) {
                val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(responseText)
                val embeddingObj = root.optJSONObject("embedding")
                val valuesArray = embeddingObj?.optJSONArray("values")
                if (valuesArray != null) {
                    val floatList = FloatArray(valuesArray.length())
                    for (i in 0 until valuesArray.length()) {
                        floatList[i] = valuesArray.getDouble(i).toFloat()
                    }
                    return@withContext floatList
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext null
    }

    fun scanWholePhoneStorage() {
        chiefOfStaffFacade.fileIndexer.scanWholePhoneStorage()
    }

    private suspend fun extractDashboardInsights() {
        val apiKeyVal = _apiKey.value
        if (apiKeyVal.isBlank()) return
        
        withContext(Dispatchers.IO) {
            try {
                val allFiles = dao.getAllFilesSync()
                if (allFiles.isEmpty()) return@withContext

                // Filter down context to ONLY files categorized under Finance, Identity, or Education (Option 6 & 10)
                // This trims context tokens by ~95%
                val relevantCategories = setOf("Finance", "Identity", "Education")
                val filteredFiles = allFiles.filter { it.category in relevantCategories }
                if (filteredFiles.isEmpty()) return@withContext

                val filesArray = JSONArray()
                for (file in filteredFiles) {
                    val fJson = JSONObject().apply {
                        put("fileName", file.displayName)
                        put("category", file.category)
                        put("summary", file.summary)
                        put("entities", file.entities)
                    }
                    filesArray.put(fJson)
                }

                val prompt = """
                    You are a structured document classifier. Read these filtered document metadata summaries. Group them into three categories:
                    1. Bills/Invoices (vendor name, total amount due, date of bill)
                    2. Identity Cards / Certificates / Licenses (e.g. Aadhaar card, Learner License, PAN, etc. Extract card title, document/registration number, and holder name)
                    3. Academic/Education files (e.g. Python practical reports. Extract subject name and specific topic/practical title)
                    
                    Files Metadata Context:
                    ${filesArray.toString()}
                    
                    You MUST return your output ONLY as a valid JSON object matching this exact schema:
                    {
                      "bills": [
                        {"fileName": "light_bill.pdf", "vendor": "MSEDCL", "amount": "Rs. 1,420", "date": "2026-07-25"}
                      ],
                      "idCards": [
                        {"fileName": "licence_scan.jpg", "title": "Learner License", "docNumber": "MH-12-0948", "holderName": "Nihal"}
                      ],
                      "academicDocs": [
                        {"fileName": "python_prac.txt", "subject": "Python Programming", "topic": "Practical 5: Dictionaries"}
                      ]
                    }
                    If no documents fit a category, return an empty array for that key. Do not output markdown code blocks.
                """.trimIndent()

                val config = generationConfig {
                    responseMimeType = "application/json"
                }

                val generativeModel = GenerativeModel(
                    modelName = "gemini-3.5-flash-lite",
                    apiKey = apiKeyVal,
                    generationConfig = config
                )

                val response = generativeModel.generateContent(prompt)
                val responseText = response.text ?: "{}"

                // Save JSON cache and update StateFlow
                sharedPrefs.edit().putString("dashboard_insights_json", responseText).apply()
                _dashboardInsights.value = parseInsightsJson(responseText)

            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // local Vector helper functions (Option 2 & 3)
    private fun parseEmbedding(embStr: String): FloatArray? {
        if (embStr.isBlank()) return null
        return try {
            embStr.split(",").map { it.toFloat() }.toFloatArray()
        } catch (e: Exception) {
            null
        }
    }

    private fun computeDotProduct(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        val size = minOf(a.size, b.size)
        for (i in 0 until size) {
            sum += a[i] * b[i]
        }
        return sum
    }

    fun sendMessage(query: String, imageUri: Uri? = null) {
        if (query.isBlank() && imageUri == null) return

        // Append User Message with optional image attachment
        val userMsg = ChatMessage(
            text = query.ifBlank { "Analyze attached document" },
            isUser = true,
            imageUri = imageUri?.toString()
        )
        _chatMessages.value = _chatMessages.value + userMsg
        saveMessageToDb(userMsg)

        val currentApiKey = _apiKey.value
        if (!_isLocalModeEnabled.value && currentApiKey.isBlank()) {
            val systemMsg = ChatMessage(
                text = "⚠️ Gemini API Key not set! Configure your API key in settings to activate conversational search.",
                isUser = false
            )
            _chatMessages.value = _chatMessages.value + systemMsg
            return
        }

        _isChatLoading.value = true

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val allFiles = dao.getAllFilesSync()

                    // Load bitmap if image is attached
                    val bitmap: Bitmap? = imageUri?.let { uri ->
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                val source = ImageDecoder.createSource(context.contentResolver, uri)
                                ImageDecoder.decodeBitmap(source)
                            } else {
                                @Suppress("DEPRECATION")
                                MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                            null
                        }
                    }

                    // Format Multi-turn Chat history (last 5 turns)
                    val historyString = StringBuilder()
                    val historyLimit = _chatMessages.value.dropLast(1).takeLast(5)
                    for (msg in historyLimit) {
                        val sender = if (msg.isUser) "User" else "AI Assistant"
                        historyString.append("$sender: ${msg.text}\n")
                    }

                    val rankedFiles = if (query.isNotBlank()) {
                        chiefOfStaffFacade.retrievalEngine.searchSync(query)
                    } else {
                        emptyList()
                    }

                    val isConversational = query.lowercase().let { q ->
                        q.contains("summarize") || q.contains("explain") || q.contains("what is") || 
                        q.contains("why") || q.contains("how to") || q.contains("read") || 
                        q.contains("write") || q.contains("detail") || q.contains("analyze") ||
                        q.contains("meaning") || q.contains("find out") || q.endsWith("?")
                    }

                    if (!isConversational) {
                        val resultText = if (rankedFiles.isEmpty()) {
                            "🔍 **Instant Local Search:**\n\nNo files on external storage matched your query."
                        } else {
                            "🔍 **Instant Local Search:**\n\nI found the following matching files:\n" +
                            rankedFiles.joinToString("\n") { "• **${it.displayName}** (${String.format("%.1f KB", it.size / 1024f)})" }
                        }
                        
                        withContext(Dispatchers.Main) {
                            val resultMsg = ChatMessage(
                                text = resultText,
                                isUser = false,
                                referencedFiles = rankedFiles
                            )
                            _chatMessages.value = _chatMessages.value + resultMsg
                            saveMessageToDb(resultMsg)
                            _isChatLoading.value = false
                        }
                        return@withContext
                    }

                    // Conversational / Analytical query executes the Chief of Staff agent loop
                    val agentResult = chiefOfStaffAgent.execute(
                        query = query,
                        bitmap = bitmap,
                        historyString = historyString.toString(),
                        onStepUpdate = { status ->
                            println("[Agent Loop] $status")
                        }
                    )

                    val matchedFilesList = mutableListOf<FileEntity>()
                    for (id in agentResult.referencedFileIds) {
                        allFiles.find { it.id == id }?.let { matchedFilesList.add(it) }
                    }

                    val executionMeta = if (agentResult.steps.isNotEmpty()) {
                        "\n\n*(Agent execution: completed in ${agentResult.steps.size} steps)*"
                    } else ""

                    val assistantMsg = ChatMessage(
                        text = agentResult.finalAnswer + executionMeta,
                        isUser = false,
                        referencedFiles = matchedFilesList
                    )
                    withContext(Dispatchers.Main) {
                        _chatMessages.value = _chatMessages.value + assistantMsg
                        saveMessageToDb(assistantMsg)
                    }

                } catch (e: Exception) {
                    e.printStackTrace()
                    val errorMsg = ChatMessage(
                        text = "❌ Error processing search: ${e.localizedMessage}. Please verify your network connection and API key.",
                        isUser = false
                    )
                    withContext(Dispatchers.Main) {
                        _chatMessages.value = _chatMessages.value + errorMsg
                    }
                } finally {
                    withContext(Dispatchers.Main) {
                        _isChatLoading.value = false
                    }
                }
            }
        }
    }
}
