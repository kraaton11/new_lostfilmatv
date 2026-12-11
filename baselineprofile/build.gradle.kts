plugins {
    id("com.android.test")
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.kraat.lostfilmnewtv.baselineprofile"
    compileSdk = 37

    defaultConfig {
        minSdk = 28
        targetSdk = 35

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments += mapOf(
            "androidx.profileinstaller" to "androidx.profileinstaller.ProfileInstallReceiver",
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    targetProjectPath = ":app"
    experimentalProperties["android.experimental.profile.enabled"] = true
}

dependencies {
    // BaselineProfileRule живёт в benchmark-macro; macro-junit4 тянет его транзитивно.
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.test.core)
    implementation(libs.androidx.junit)
    implementation(libs.androidx.test.runner)
}
