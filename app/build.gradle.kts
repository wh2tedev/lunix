plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "org.lunix"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.lunix"
        minSdk = 26
        targetSdk = 35
        versionCode = 20
        versionName = "0.15.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    // A fixed debug key lets new CI builds update the app without erasing Ubuntu.
    val debugKey = file("debug.keystore")
    if (debugKey.exists()) signingConfigs.getByName("debug").storeFile = debugKey
    // The release key comes only from the environment and is never committed.
    System.getenv("KEYSTORE_FILE")?.let { path ->
        val release = signingConfigs.create("release") {
            storeFile = file(path)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "lunix"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = release
    }
    buildFeatures { compose = true }
    // PRoot must be extracted to nativeLibraryDir to be executable.
    packaging {
        jniLibs {
            useLegacyPackaging = true
            // Prefer our 16 KB aligned build over the copy inside the Termux AAR.
            pickFirsts += "lib/arm64-v8a/libtermux.so"
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.animation:animation")
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("com.github.termux.termux-app:terminal-view:v0.118.0")
}
