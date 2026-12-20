plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.astralite"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.astralite"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "0.0.2"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Офлайн-модель на телефоне (MediaPipe LLM Inference)
    implementation("com.google.mediapipe:tasks-genai:0.10.24")
}