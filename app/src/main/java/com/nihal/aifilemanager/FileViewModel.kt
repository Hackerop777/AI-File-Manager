package com.nihal.aifilemanager

import android.app.Application
import android.content.Context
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading: StateFlow<Boolean> = _isChatLoading.asStateFlow()

    // Smart Insights state loaded from SharedPreferences cache
    private val _dashboardInsights = MutableStateFlow<DashboardInsights?>(loadSavedInsights())
    val dashboardInsights: StateFlow<DashboardInsights?> = _dashboardInsights.asStateFlow()

    init {
        loadChatHistory()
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

    fun scanWholePhoneStorage() {
        viewModelScope.launch {
            _isScanning.value = true
            val indexedFiles = withContext(Dispatchers.IO) {
                val root = Environment.getExternalStorageDirectory()
                val matchedFiles = mutableListOf<File>()

                fun walk(dir: File) {
                    val list = dir.listFiles() ?: return
                    for (file in list) {
                        if (file.isDirectory) {
                            val name = file.name
                            when {
                                name.startsWith(".") -> continue
                                name.equals("Android", ignoreCase = true) -> continue
                                name.equals("cache", ignoreCase = true) -> continue
                                name.equals("temp", ignoreCase = true) -> continue
                                name.equals("tmp", ignoreCase = true) -> continue
                                name.equals("Podcasts", ignoreCase = true) -> continue
                                name.equals("Alarms", ignoreCase = true) -> continue
                                name.equals("Ringtones", ignoreCase = true) -> continue
                                name.equals("Notifications", ignoreCase = true) -> continue
                                name.equals("Music", ignoreCase = true) -> continue
                                name.equals("Movies", ignoreCase = true) -> continue
                                name.equals("System Volume Information", ignoreCase = true) -> continue
                                name.equals("DCIM", ignoreCase = true) || name.equals("Pictures", ignoreCase = true) -> {
                                    val screenshotsDir = File(file, "Screenshots")
                                    if (screenshotsDir.exists() && screenshotsDir.isDirectory) {
                                        walk(screenshotsDir)
                                    }
                                }
                                else -> walk(file)
                            }
                        } else {
                            val ext = file.extension.lowercase()
                            if (ext == "pdf" || ext == "txt" || ext == "jpg" || ext == "png" || ext == "jpeg") {
                                matchedFiles.add(file)
                            }
                        }
                    }
                }

                walk(root)

                matchedFiles.map { file ->
                    val extractedText = TextExtractor.extractTextFromFile(context, file)
                    val mimeType = when (file.extension.lowercase()) {
                        "pdf" -> "application/pdf"
                        "txt" -> "text/plain"
                        "jpg", "jpeg" -> "image/jpeg"
                        "png" -> "image/png"
                        else -> null
                    }

                    FileEntity(
                        uri = file.absolutePath,
                        displayName = file.name,
                        mimeType = mimeType,
                        size = file.length(),
                        lastModified = file.lastModified(),
                        content = extractedText
                    )
                }
            }

            withContext(Dispatchers.IO) {
                dao.clearAllFiles()
                dao.insertFiles(indexedFiles)
            }
            
            // Run automatic AI background insights extraction once scanning completes
            extractDashboardInsights()
            
            _isScanning.value = false
        }
    }

    private suspend fun extractDashboardInsights() {
        val apiKeyVal = _apiKey.value
        if (apiKeyVal.isBlank()) return
        
        withContext(Dispatchers.IO) {
            try {
                val allFiles = dao.getAllFilesSync()
                if (allFiles.isEmpty()) return@withContext

                val filesArray = JSONArray()
                for (file in allFiles) {
                    val fJson = JSONObject().apply {
                        put("fileName", file.displayName)
                        put("snippet", file.content.take(1000))
                    }
                    filesArray.put(fJson)
                }

                val prompt = """
                    You are a structured document classifier. Read these files' names and text content snippets. Extract key information into three categories:
                    1. Bills/Invoices (vendor name, total amount due, date of bill)
                    2. Identity Cards / Certificates / Licenses (e.g. Aadhar card, Learner License, PAN, etc. Extract card title, document/registration number, and holder name)
                    3. Academic/Education files (e.g. Python practical reports. Extract subject name and specific topic/practical title)
                    
                    Files Context:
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
                    modelName = "gemini-2.5-flash",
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
        if (currentApiKey.isBlank()) {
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
                    val historyLimit = _chatMessages.value.dropLast(1).takeLast(5) // Get history (excluding current userMsg)
                    for (msg in historyLimit) {
                        val sender = if (msg.isUser) "User" else "AI Assistant"
                        historyString.append("$sender: ${msg.text}\n")
                    }

                    // Format Indexed Room Files Context
                    val filesArray = JSONArray()
                    for (file in allFiles) {
                        val fileJson = JSONObject().apply {
                            put("id", file.id)
                            put("displayName", file.displayName)
                            put("mimeType", file.mimeType ?: "Unknown")
                            put("contentSnippet", file.content.take(1200))
                        }
                        filesArray.put(fileJson)
                    }

                    // Instruction prompt injection
                    val systemInstructions = """
                        You are an advanced conversational AI Phone Scanner and document assistant. You answer user queries using the local files indexed on their phone and any attached images.
                        
                        Conversation History:
                        ${historyString.toString()}
                        
                        Current User Query: "${query.ifBlank { "Analyze attached document" }}"
                        
                        Indexed Files Context:
                        ${filesArray.toString()}
                        
                        Read the files context. Answer the user query conversationally. Handle typos (e.g. 'Learner Lisence' -> 'Learner License' or 'python practical'). 
                        If the user attached an image, prioritize describing and analyzing the attached image alongside the files context.
                        
                        You MUST return your response ONLY as a valid JSON object matching this exact schema:
                        {
                          "answer": "Write your detailed markdown formatted response here.",
                          "referenced_file_ids": [1, 3]
                        }
                        
                        If no files are relevant or found, explain that in the 'answer' field and return an empty array for 'referenced_file_ids'. Do not wrap the JSON output in code blocks.
                    """.trimIndent()

                    val config = generationConfig {
                        responseMimeType = "application/json"
                    }

                    val generativeModel = GenerativeModel(
                        modelName = "gemini-2.5-flash",
                        apiKey = currentApiKey,
                        generationConfig = config
                    )

                    // Execute multimodal content call if bitmap exists, otherwise text-only
                    val response = if (bitmap != null) {
                        val inputContent = content {
                            image(bitmap)
                            text(systemInstructions)
                        }
                        generativeModel.generateContent(inputContent)
                    } else {
                        generativeModel.generateContent(systemInstructions)
                    }

                    val responseText = response.text ?: "{}"
                    val jsonResponse = JSONObject(responseText)
                    val answer = jsonResponse.optString("answer", "I couldn't process an answer.")
                    val referencedIds = jsonResponse.optJSONArray("referenced_file_ids")
                    val matchedFilesList = mutableListOf<FileEntity>()

                    if (referencedIds != null) {
                        for (i in 0 until referencedIds.length()) {
                            val id = referencedIds.getLong(i)
                            val matchingFile = allFiles.find { it.id == id }
                            if (matchingFile != null) {
                                matchedFilesList.add(matchingFile)
                            }
                        }
                    }

                    val assistantMsg = ChatMessage(
                        text = answer,
                        isUser = false,
                        referencedFiles = matchedFilesList
                    )

                    _chatMessages.value = _chatMessages.value + assistantMsg
                    saveMessageToDb(assistantMsg)

                } catch (e: Exception) {
                    e.printStackTrace()
                    val errorMsg = ChatMessage(
                        text = "❌ Error processing search: ${e.localizedMessage}. Please verify your network connection and API key.",
                        isUser = false
                    )
                    _chatMessages.value = _chatMessages.value + errorMsg
                } finally {
                    _isChatLoading.value = false
                }
            }
        }
    }
}
