import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import java.net.URI
import java.security.MessageDigest
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.bithead.shelter"
    compileSdk = 36
    // All setup languages must work offline, even on a Play install in another locale.
    bundle { language { enableSplit = false } }
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.bithead.shelter"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("vaaniVersionCode").orElse("4").get().toInt()
            .also { require(it in 1..2100000000) }
        versionName = providers.gradleProperty("vaaniVersionName").orElse("1.0").get()
            .also { require(it.isNotBlank()) }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Use the Android plugin's local debug key. Upload signing runs outside Gradle.
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = null
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

ksp {
    arg("room.schemaLocation", file("schemas").absolutePath)
}

// Lock the actual resolved application classpaths including transitive dependencies.
val lockedClasspaths = listOf(
    "releaseRuntimeClasspath", "releaseCompileClasspath",
    "debugRuntimeClasspath", "debugCompileClasspath"
)
configurations.matching { it.name in lockedClasspaths }.configureEach {
    resolutionStrategy.activateDependencyLocking()
}
dependencyLocking { lockMode.set(LockMode.STRICT) }

tasks.register("resolveAppLocks") {
    group = "verification"
    doLast {
        lockedClasspaths.forEach { name ->
            val graph = configurations.getByName(name).incoming.resolutionResult
            graph.allDependencies.filterIsInstance<UnresolvedDependencyResult>().forEach { throw it.failure }
        }
    }
}

dependencies {
    ksp("androidx.room:room-compiler:2.6.1")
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
                URI("https://alphacephei.com/vosk/models/$englishArchive").toURL().openConnection().apply {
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
