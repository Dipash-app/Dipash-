plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

fun setting(name: String): String? = (project.findProperty(name) as String?) ?: System.getenv(name)

android {
    namespace = "app.dipash.pipstudio"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.dipash.pipstudio"
        minSdk = 26
        targetSdk = 35
        versionCode = (setting("VERSION_CODE") ?: "1").toInt()
        versionName = setting("VERSION_NAME") ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing comes from environment variables or Gradle properties only, never from files in the repo.
    val releaseStore = setting("PIP_SIGNING_STORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = releaseStore
            storePassword = setting("PIP_SIGNING_STORE_PASSWORD")
            keyAlias = setting("PIP_SIGNING_KEY_ALIAS")
            keyPassword = setting("PIP_SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            // phones are 64-bit ARM; leaving out the other engine builds keeps the APK small
            ndk { abiFilters += listOf("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseStore != null) "release" else "debug")
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", setting("ROBOLECTRIC_REPO") ?: "https://maven-central.storage-download.googleapis.com/maven2")
            it.systemProperty("pip.out", setting("PIP_TEST_OUT") ?: "")
            it.maxHeapSize = "2g"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Google sign-in + YouTube permission; Play services keeps the tokens, the app never stores them.
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    // Gemini Nano, the on-phone AI built into newer Android phones (Galaxy S24, Pixel 9…), for the scene director
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    // Gemma and other open models from a model file, offline, on phones without Gemini Nano for apps (Galaxy S24…)
    implementation("com.google.mediapipe:tasks-genai:0.10.35")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
