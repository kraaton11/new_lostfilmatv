plugins {
    id("com.android.test")
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.kraat.lostfilmnewtv.baselineprofile"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 28
        targetSdk = 36

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments += mapOf(
            "androidx.profileinstaller" to "androidx.profileinstaller.ProfileInstallReceiver",
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
