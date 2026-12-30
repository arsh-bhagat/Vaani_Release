import java.net.URL
import java.security.MessageDigest
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bithead.shelter"
    compileSdk = 35

    aaptOptions {
        noCompress("tflite")
    }


    defaultConfig {
        applicationId = "com.bithead.shelter"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("vaani-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("debug") }
        release { isMinifyEnabled = false }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        mlModelBinding = true
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.biometric:biometric-ktx:1.2.0-alpha05")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    val cameraVersion = "1.4.2"
    implementation("androidx.camera:camera-camera2:$cameraVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraVersion")
    implementation("androidx.camera:camera-view:$cameraVersion")
    implementation("androidx.camera:camera-video:$cameraVersion")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("org.tensorflow:tensorflow-lite-task-audio:0.4.4")
    implementation("org.tensorflow:tensorflow-lite:2.13.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Jetpack Compose — polished, animated UI
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

// Versioned, byte-pinned asset. Gradle offline builds reuse the verified local download.
val voiceAssets = layout.buildDirectory.dir("generated/voiceAssets")
val englishArchive = "vosk-model-small-en-us-0.15.zip"
val englishDigest = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
val voiceCache = gradle.gradleUserHomeDir.resolve("vaani-models/$englishArchive")
val offlineBuild = gradle.startParameter.isOffline
val bundleEnglishVoice by tasks.registering {
    inputs.property("sha256", englishDigest)
    outputs.dir(voiceAssets)
    doLast {
        fun verified(file: File): Boolean {
            if (!file.isFile) return false
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) } == englishDigest
        }
        if (!verified(voiceCache)) {
            check(!offlineBuild) { "Build online once or supply the English model at $voiceCache" }
            voiceCache.parentFile.mkdirs()
            val temp = File.createTempFile("vosk", ".zip", voiceCache.parentFile)
            try {
                URL("https://alphacephei.com/vosk/models/$englishArchive").openConnection().apply {
                    connectTimeout = 15000
                    readTimeout = 60000
                }.getInputStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
                check(verified(temp)) { "Unexpected English speech model checksum" }
                temp.copyTo(voiceCache, overwrite = true)
            } finally { temp.delete() }
        }
        voiceCache.copyTo(voiceAssets.get().file(englishArchive).asFile, overwrite = true)
    }
}
android.sourceSets["main"].assets.srcDir(bundleEnglishVoice)
tasks.named("preBuild").configure { dependsOn(bundleEnglishVoice) }
