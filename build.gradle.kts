import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.attributes.java.TargetJvmEnvironment

plugins {
    id("base")
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.sonarqube)
    alias(libs.plugins.kover)
}

val plantumlConfig: Configuration = configurations.create("plantumlConfig") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(
            TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
            objects.named(TargetJvmEnvironment.STANDARD_JVM)
        )
    }
}

dependencies {
    plantumlConfig(libs.plantuml)
}

tasks.register<JavaExec>("generateDiagrams") {
    group = "documentation"
    description = "Generates SVG diagrams from PlantUML source files."
    classpath = plantumlConfig
    mainClass.set("net.sourceforge.plantuml.Run")

    args(
        "-tsvg",
        "-o", "${projectDir}/docs/architecture/out",
        "${projectDir}/docs/architecture/src/**.puml"
    )
}

// Automatically generate diagrams during build
tasks.named("assemble") {
    dependsOn("generateDiagrams")
}

sonar {
    properties {
        val appBuildDir = project(":app").layout.buildDirectory.get().asFile
        property("sonar.host.url", System.getenv("SONAR_HOST_URL") ?: "http://localhost:9000")
        property("sonar.token", System.getenv("SONAR_TOKEN") ?: "")
        property("sonar.projectKey", "monatsblitz-android")
        property("sonar.projectName", "monatsblitz-android")
        property("sonar.sourceEncoding", "UTF-8")
        property("sonar.android.lint.reportPaths", "app/build/reports/lint-results-debug.xml")
        property("sonar.coverage.exclusions", "**/ui/theme/**,**/infrastructure/api/dto/**")
        property("sonar.coverage.jacoco.xmlReportPaths", listOf(
            "$appBuildDir/reports/kover/reportDebug.xml",
            "$appBuildDir/reports/kover/report.xml",
            "${layout.buildDirectory.get().asFile}/reports/kover/report.xml",
            "$appBuildDir/reports/jacoco/connectedDebugAndroidTestCoverageReport/connectedDebugAndroidTestCoverageReport.xml"
        ).joinToString(","))
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlinx.kover")

    pluginManager.withPlugin("org.sonarqube") {
        extensions.configure<org.sonarqube.gradle.SonarExtension> {
            properties {
                val lintReport = layout.buildDirectory
                    .file("reports/lint-results-debug.xml")
                    .get()
                    .asFile

                property(
                    "sonar.androidLint.reportPaths",
                    lintReport.absolutePath
                )
            }
        }
    }

    // Konfiguration für Android-App-Module
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<com.android.build.api.dsl.ApplicationExtension>("android") {
            lint {
                abortOnError = false
                checkReleaseBuilds = false
            }
        }
    }

    // Konfiguration für Android-Library-Module
    pluginManager.withPlugin("com.android.library") {
        extensions.configure<com.android.build.api.dsl.LibraryExtension>("android") {
            lint {
                abortOnError = false
                checkReleaseBuilds = false
            }
        }
    }
}