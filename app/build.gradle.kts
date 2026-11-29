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
        versionCode = 8
        versionName = "0.7.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    // A fixed debug key lets new CI builds update the app without erasing Ubuntu.
    val debugKey = file("debug.keystore")
    if (debugKey.exists()) signingConfigs.getByName("debug").storeFile = debugKey
    buildFeatures { compose = true }
    // PRoot must be extracted to nativeLibraryDir to be executable.
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("com.github.termux.termux-app:terminal-view:v0.118.0")
}
