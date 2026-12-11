import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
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

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared"))

            implementation(libs.compose.ui)
        }
    }
}

mapOf(
    "jsBrowserDistribution" to "dist/js/productionExecutable",
    "wasmJsBrowserDistribution" to "dist/wasmJs/productionExecutable",
).forEach { (taskName, distributionPath) ->
    val distribution = layout.buildDirectory.dir(distributionPath)
    tasks.matching { it.name == taskName }.configureEach {
        doLast {
            val directory = distribution.get().asFile
            val index = directory.resolve("index.html")
            val stamp = System.currentTimeMillis().toString()
            // Accept previously stamped links when the distribution is rebuilt in place.
            val assetReference = Regex("""(href="styles\.css|src="webApp\.js)(?:\?v=\d+)?""" + '"')
            val html = index.readText(Charsets.UTF_8).replace(assetReference) { match ->
                "${match.groupValues[1]}?v=$stamp\""
            }
            index.writeText(html, Charsets.UTF_8)
            directory.resolve(".nojekyll").writeText("", Charsets.UTF_8)
        }
    }
}
