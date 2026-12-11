import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import org.gradle.jvm.toolchain.JavaLanguageVersion

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

ktlint {
    baseline.set(file("config/ktlint-baseline.xml"))
    val buildOutput = layout.buildDirectory.get().asFile
    filter {
        exclude { it.file.startsWith(buildOutput) }
    }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(file("config/detekt.yml"))
    baseline = file("config/detekt-baseline.xml")
    source.setFrom("src")
}

kover {
    reports {
        filters {
            includes {
                packages("com.kraat.lostfilmnewtv")
            }
            excludes {
                androidGeneratedClasses()
                classes(
                    "*_Factory*",
                    "*Module_Provide*Factory*",
                    "*_AssistedFactory_Impl",
                    "*_MembersInjector",
                    "*.Hilt_*",
                    "*.*_HiltModules*",
                    "*_GeneratedInjector",
                    "*_HiltComponents*",
                    "*.data.db.*_Impl*",
                )
            }
        }
        // Порог зафиксирован чуть ниже фактического покрытия на 2026-12-10
        // (LINE 74.4%, INSTRUCTION 73.2% на debug unit-тестах), чтобы ловить
        // регрессии, а не шум. Поднимать при росте покрытия.
        verify {
            rule {
                minBound(72, kotlinx.kover.gradle.plugin.dsl.CoverageUnit.LINE)
                minBound(71, kotlinx.kover.gradle.plugin.dsl.CoverageUnit.INSTRUCTION)
            }
        }
    }
}

val releaseVersionCodeProvider = providers.gradleProperty("releaseVersionCode").orElse("1")
val releaseVersionNameProvider = providers.gradleProperty("releaseVersionName").orElse("0.1.0")
val releaseKeystorePathProvider = providers.environmentVariable("ANDROID_KEYSTORE_PATH")
val releaseKeystoreBase64Provider = providers.environmentVariable("ANDROID_KEYSTORE_BASE64")
val releaseKeystorePasswordProvider = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAliasProvider = providers.environmentVariable("ANDROID_KEY_ALIAS")
val releaseKeyPasswordProvider = providers.environmentVariable("ANDROID_KEY_PASSWORD")
fun decodeReleaseKeystore(): File? {
    val explicitPath = releaseKeystorePathProvider.orNull
    if (!explicitPath.isNullOrBlank()) {
        return file(explicitPath)
    }

    val base64Value = releaseKeystoreBase64Provider.orNull ?: return null
    val outputFile = layout.buildDirectory.file(
        "generated/signing/release-keystore.jks",
    ).get().asFile

    if (!outputFile.exists()) {
        outputFile.parentFile.mkdirs()
        outputFile.writeBytes(Base64.getDecoder().decode(base64Value))
    }

    return outputFile
}

val releaseKeystoreFile = decodeReleaseKeystore()
val hasReleaseSigning = releaseKeystoreFile != null &&
    !releaseKeystorePasswordProvider.orNull.isNullOrBlank() &&
    !releaseKeyAliasProvider.orNull.isNullOrBlank() &&
    !releaseKeyPasswordProvider.orNull.isNullOrBlank()

ksp {
    arg("room.schemaLocation", file("schemas").path)
}

android {
    namespace = "com.kraat.lostfilmnewtv"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kraat.lostfilmnewtv"
        minSdk = 28
        targetSdk = 36
        versionCode = releaseVersionCodeProvider.get().toInt()
        versionName = releaseVersionNameProvider.get()
        testInstrumentationRunner = "com.kraat.lostfilmnewtv.HiltTestRunner"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePasswordProvider.orNull
                keyAlias = releaseKeyAliasProvider.orNull
                keyPassword = releaseKeyPasswordProvider.orNull
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Локальное время сборки: по версии сразу видно, когда собран APK
            // (раньше стоял UTC, из-за чего время расходилось с поясом ТВ на 2 часа).
            versionNameSuffix =
                "-debug-${DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd HH:mm",
                ).format(LocalDateTime.now(ZoneId.systemDefault()))}"
        }
        release {
            // Enable release shrinking to reduce APK size and strip unused bytecode/resources.
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                // Без ключа локальный release-APK unsigned и не устанавливается
                // на устройство — а именно его собирает baselineprofile-плагин
                // (вариант nonMinifiedRelease) при генерации профиля. Debug-подпись
                // здесь нужна только для локальной генерации, не для публикации.
                signingConfig = signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs =
            listOf(
                "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
                "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            )
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets.named("test") {
        resources.srcDir("schemas")
    }

    testOptions {
        animationsDisabled = true
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// Robolectric SDK 36 (targetSdk 36) requires a Java 21 runtime for unit tests,
// while the app itself targets JVM 17. Run test tasks on a Java 21 toolchain
// when one is available; Gradle auto-provisions it otherwise.
tasks.withType<Test>().configureEach {
    javaLauncher.set(
        javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(21))
        },
    )
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.tvprovider)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.jsoup)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    ksp(libs.androidx.room.compiler)
    implementation(libs.hilt.android)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.android.compiler)
    implementation(libs.hilt.work)
    ksp(libs.hilt.work.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit4)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.android.compiler)
    testImplementation(libs.mockito.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.android.compiler)
}
