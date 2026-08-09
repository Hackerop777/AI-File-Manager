# 🤖 Gemini Conversational AI Phone Scanner & RAG Assistant

[![Download APK](https://img.shields.io/badge/Download-APK%20v1.0.1-green?style=for-the-badge&logo=android)](https://github.com/Hackerop777/AI-File-Manager/releases/latest)

An advanced, AI-powered document scanner and conversational search companion for Android. This application indexes your device storage (PDFs, TXT files, and OCR text extracted from screenshots) into a secure local SQLite database, allowing you to search, query, and analyze your documents conversationally using **Google Gemini 3.5 Flash Lite**.

---

## 🌟 Key Features

*   **💬 Conversational Document Search (RAG)**: Chat with your phone's repository. Ask questions like *"Find my python practicals"* or *"What is my learner license registration number?"* and the AI will scan files, resolve typos, and answer accurately.
*   **📊 Smart Insights Dashboard**: A dedicated, automated cockpit that uses Gemini to analyze your indexed documents and structure them into categorized tables:
    *   **Invoices & Bills 💳**: Vendor name, total amount, and billing date.
    *   **ID Cards & Certificates 🪪**: License numbers, Aadhaar details, and certificate titles.
    *   **Academics 🎓**: Coding practicals, subjects, and topics.
*   **📷 Visual Document Attachment**: Click the camera icon in the chat bar to attach screenshots or photos. Gemini will analyze the image visually alongside your local files.
*   **🎤 Speech-to-Text Voice Dictation**: Press the microphone button to dictate your document queries hands-free using Android's native speech recognition overlays.
*   **📄 Direct Document Opener**: Open matching files (like PDFs or images) directly inside system viewers from the AI search details popups without leaving the app.
*   **🗑️ Persistent Chat History**: Message logs are stored locally so you can resume chats after restarting the app.

---

## 🔒 Privacy & Security Model

Your personal documents and private files deserve maximum protection. The app implements a strict security layout:
1. **On-Device SQLite Sandbox**: Scanned document texts, image paths, and chat history are saved exclusively on-device in a sandboxed Room database. No other Android application can access this database.
2. **Direct HTTPS Transmission**: All API calls are sent securely via HTTPS directly from your phone to Google's official Gemini endpoint. There are **no middleman servers, broker services, or cloud vector databases** tracking your files.
3. **Protected API Keys**: Your Gemini API key is stored in sandboxed shared preferences and is hidden with a password toggle (`👁️` eye icon) to prevent shoulder-surfing.
4. **No Model Training**: Under Google AI Studio Terms of Service, developer key API payloads are **not used to train Google's generative models**, maintaining document confidentiality.

---

## 🛠️ Technology Stack

*   **UI Framework**: Jetpack Compose (Material Design 3)
*   **Database**: Room Database (SQLite)
*   **AI Engine**: Google Generative AI Android SDK (`gemini-3.5-flash-lite`)
*   **PDF Parsing**: PDFBox for Android
*   **OCR Engine**: Google ML Kit Text Recognition API (for screenshots/scanned JPEG/PNGs)
*   **Language**: Kotlin (Gradle build system)

---

## 🚀 Setup & Installation

### Prerequisites
*   Android Device (Android 8.0 / API 26 or higher)
*   Google Gemini API Key (get a free key at [Google AI Studio](https://aistudio.google.com/))
*   [Java Development Kit (JDK 17)](https://www.oracle.com/java/technologies/downloads/)
*   Android SDK

### Build from Source
1. Clone the repository:
   ```bash
   git clone https://github.com/yourusername/GeminiAIPhoneScanner.git
   cd GeminiAIPhoneScanner
   ```
2. Set up environmental paths (example for Windows PowerShell):
   ```powershell
   $env:JAVA_HOME="C:\Program Files\Java\jdk-17"
   ```
3. Compile the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
   The compiled APK will be generated at:
   `app/build/outputs/apk/debug/app-debug.apk`

4. Install directly on your connected phone via ADB:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

---

## 📖 How to Use

1. Launch the application on your phone.
2. Tap the **Settings icon (⚙️)** in the top right.
3. Paste your Gemini API key and tap **Save Key**.
4. Grant the **All Files Access** permission (needed to scan documents inside your downloads, documents, and screenshots folders).
5. Tap **Sync Storage Documents** to parse your device files (PDFs, text files, and images).
6. Swap between:
   *   **💬 Chat**: Ask questions, snap images, or dictate commands.
   *   **📊 Insights**: Review auto-categorized bills, licenses, and coding tasks.
