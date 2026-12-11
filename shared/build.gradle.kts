import java.io.File
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

private val CONFIG_KEYS = listOf(
    "SUPABASE_URL",
    "SUPABASE_ANON_KEY",
    "DEMO_SUPERVISOR_EMAIL",
    "DEMO_SUPERVISOR_PASSWORD",
    "DEMO_MANAGER_EMAIL",
    "DEMO_MANAGER_PASSWORD",
)

val localEnvFile = rootProject.layout.projectDirectory.file(".env.local")
val supabaseConfigDir = layout.buildDirectory.dir("generated/supabaseConfig/commonMain/kotlin")

val generateSupabaseConfig = tasks.register("generateSupabaseConfig") {
    val envPath = localEnvFile.asFile
    val outputPath = supabaseConfigDir.get().asFile.absolutePath
    val packagePath = "org/example/project/config"
    val keys = CONFIG_KEYS.toList()
    val fallback = keys.associateWith { providers.environmentVariable(it).orElse("").get() }

    if (envPath.exists()) {
        inputs.file(envPath)
    }
    fallback.forEach { (key, value) -> inputs.property(key, value) }
    outputs.dir(outputPath)

    doLast {
        val values = mutableMapOf<String, String>()
        if (envPath.exists()) {
            envPath.readLines().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val separator = line.indexOf('=')
                if (separator <= 0) return@forEach
                val key = line.substring(0, separator).trim()
                val value = line.substring(separator + 1).trim().trim('"', '\'')
                values[key] = value
            }
        }

        fun valueOf(key: String): String =
            values[key]?.takeIf { it.isNotBlank() }
                ?: fallback[key]?.takeIf { it.isNotBlank() }
                ?: ""

        fun kotlinString(value: String): String = buildString {
            append('"')
            value.forEach { char ->
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '$' -> append("\\$")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(char)
                }
            }
            append('"')
        }

        val targetDir = File(outputPath).resolve(packagePath)
        targetDir.mkdirs()
        val body = buildString {
            appendLine("package org.example.project.config")
            appendLine()
            appendLine("object AppBuildConfig {")
            keys.forEach { key ->
                appendLine("    const val $key: String = ${kotlinString(valueOf(key))}")
            }
            appendLine("}")
        }
        targetDir.resolve("AppBuildConfig.kt").writeText(body)
    }
}
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

compose.resources {
    packageOfResClass = "org.example.project.generated.resources"
}

kotlin {
    js {
        browser()
        binaries.executable()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }
    android {
        namespace = "org.example.project.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(generateSupabaseConfig)
        }
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
            implementation(libs.ktor.client.okhttp)
        }
        commonMain.dependencies {
            implementation(project.dependencies.platform(libs.supabase.bom))
            implementation(libs.supabase.postgrest)
            implementation(libs.supabase.auth)
            implementation(libs.supabase.realtime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jsMain.dependencies {
            implementation(libs.ktor.client.js)
            implementation(libs.wrappers.browser)
        }
        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.testRunner)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}
