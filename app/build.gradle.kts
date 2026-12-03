import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kover)
    id("jacoco")
}

configure<JacocoPluginExtension> {
    toolVersion = "0.8.12"
}

kover {
    reports {
        filters {
            excludes {
                classes(
                    "de.kindermaenner.monatsblitz.infrastructure.persistence.room.*_Impl*",
                    "de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.*_Impl*",
                    "de.kindermaenner.monatsblitz.ui.theme.*",
                    "de.kindermaenner.monatsblitz.infrastructure.api.dto.*"
                )
                packages(
                    "de.kindermaenner.monatsblitz.ui.theme",
                    "de.kindermaenner.monatsblitz.infrastructure.api.dto"
                )
            }
        }
    }
}

android {
    namespace = "de.kindermaenner.monatsblitz"
    compileSdk = 37

    val localProperties = Properties()
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localProperties.load(FileInputStream(localPropertiesFile))
    }
    val apiKey = localProperties.getProperty("API_KEY_MONATSBLITZ", "DEBUG_KEY")

    val propVersionName = project.findProperty("versionName") as? String
    val propVersionCode = (project.findProperty("versionCode") as? String)?.toIntOrNull()

    val keystorePath = System.getenv("RELEASE_KEYSTORE")
    val keystorePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
    val hasReleaseKey = !keystorePath.isNullOrBlank() && file(keystorePath).exists()

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "monatsblitz-android"
                keyPassword = keystorePassword
            }
        }
    }

    defaultConfig {
        applicationId = "de.kindermaenner.monatsblitz"
        minSdk = 26
        targetSdk = 36
        versionCode = propVersionCode ?: 1
        versionName = propVersionName ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "API_KEY", "\"$apiKey\"")
    }

    buildTypes {
        debug {
            enableAndroidTestCoverage = true
        }
        release {
            isMinifyEnabled = true
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }

            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

androidComponents {
    onVariants(selector().all()) { variant ->
        val versionName = android.defaultConfig.versionName

        variant.outputs.forEach { output ->
            output.outputFileName.set(
                "monatsblitz-${variant.name}-v${versionName}.apk"
            )
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.runtime)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.navigation.compose)
    androidTestImplementation(libs.androidx.navigation.testing)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.retrofit.adapter.java8)
    implementation(libs.okhttp)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.play.services.code.scanner)
    
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)

    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.mockk.agent)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    jvmArgs(
        "-XX:+EnableDynamicAgentLoading",
        "-Xshare:off"
    )
}

tasks.register<JacocoReport>("connectedDebugAndroidTestCoverageReport") {
    dependsOn("connectedDebugAndroidTest")
    group = "Reporting"
    description = "Generate Jacoco coverage reports for instrumented tests."

    reports {
        xml.required.set(true)
        html.required.set(true)
    }

    val buildDir = layout.buildDirectory

    val allDebugClasses = fileTree(buildDir) {
        include("**/intermediates/**/debug/**/classes/**")
        include("**/intermediates/kotlin_classes/debug/**")
        include("**/classes/kotlin/debug/**")
        // Exclude common generated/system classes
        exclude("**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*")
    }
    classDirectories.setFrom(allDebugClasses)

    sourceDirectories.setFrom(files("$projectDir/src/main/java", "$projectDir/src/main/kotlin"))

    executionData.setFrom(fileTree(buildDir) {
        include("**/outputs/code_coverage/**/*.ec")
        include("**/outputs/connected_android_test_additional_output/**/*.ec")
    })
}
