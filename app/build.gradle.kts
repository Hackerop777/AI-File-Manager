plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
}

android {
    namespace = "com.nihal.aifilemanager"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.nihal.aifilemanager.local"
        minSdk = 33
        targetSdk = 36
        versionCode = 2
        versionName = "2.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
      compose = true
      aidl = false
      buildConfig = false
      shaders = false
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
      }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation("org.json:json:20240303")

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Room Database
  implementation("androidx.room:room-runtime:${libs.versions.room.get()}")
  implementation("androidx.room:room-ktx:${libs.versions.room.get()}")
  ksp("androidx.room:room-compiler:${libs.versions.room.get()}")

  // PDF Text Extraction
  implementation("com.tom-roush:pdfbox-android:2.0.27.0")

  // Coroutines & Lifecycle
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

  // ML Kit OCR (Text Recognition)
  implementation("com.google.mlkit:text-recognition:16.0.0")
  
  // Coroutines support for ML Kit
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

  // Google AI SDK (Online Gemini API)
  implementation("com.google.ai.client.generativeai:generativeai:0.9.0")

  // ONNX Runtime for Local Embeddings (all-MiniLM-L6-v2)
  implementation("com.microsoft.onnxruntime:onnxruntime-android:1.18.0")

  // llama.cpp JNI Wrapper for Local Generative Model (LFM2.5-2.6B GGUF)
  implementation("io.github.ljcamargo:llamacpp-kotlin:0.4.0")
}
