plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
// Same catalogue scene drawn by optimised Compose, RenderNode/Canvas and OpenGL ES.
// Run with scripts/perf (see docs/PERFORMANCE_REPORT.md).
android {
    namespace = "com.nuviocinema.renderbench"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.nuviocinema.renderbench"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }
    buildTypes { release {
        isMinifyEnabled = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        signingConfig = signingConfigs.getByName("debug")
    } }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.05.01"))
    implementation(libs.androidx.compose.ui)
    implementation("androidx.compose.foundation:foundation")
    implementation(libs.androidx.activity.compose)
}
